package com.gameocr.app.translate

import android.content.Context
import com.gameocr.app.billing.TokenUsageProviders
import com.gameocr.app.billing.TokenUsageRecorder
import com.gameocr.app.data.appString
import com.gameocr.app.data.translationPrompt
import com.gameocr.app.R
import com.gameocr.app.data.Languages
import com.gameocr.app.data.Settings
import com.gameocr.app.data.withApiTimeout
import com.gameocr.app.util.RuntimePerformanceDiagnostics
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import timber.log.Timber

/** Anthropic Messages API compatible translator. */
@Singleton
class AnthropicTranslator @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val cache: TranslationCache,
    private val performanceDiagnostics: RuntimePerformanceDiagnostics,
    private val tokenUsageRecorder: TokenUsageRecorder,
) : Translator {

    override val supportsStructuredContextBatch: Boolean = true

    override fun handlesTranslationFailureRetry(settings: Settings): Boolean =
        shouldUseStructuredBatch(settings)

    override fun batchPromptScope(settings: Settings): BatchPromptScope =
        if (shouldUseStructuredBatch(settings)) {
            BatchPromptScope.SHARED_PAGE
        } else {
            BatchPromptScope.ISOLATED_ITEMS
        }

    override suspend fun translateBatch(
        sources: List<String>,
        settings: Settings,
    ): List<String?> = if (shouldUseStructuredBatch(settings)) {
        translateStructuredBatch(sources, settings) { }
    } else {
        super.translateBatch(sources, settings)
    }

    override suspend fun translateBatchIncremental(
        sources: List<String>,
        settings: Settings,
        onUpdate: (BatchTranslationUpdate) -> Unit,
    ): List<String?> = if (shouldUseStructuredBatch(settings)) {
        translateStructuredBatch(sources, settings, onUpdate)
    } else {
        super.translateBatchIncremental(sources, settings, onUpdate)
    }

    private suspend fun translateStructuredBatch(
        sources: List<String>,
        settings: Settings,
        onUpdate: (BatchTranslationUpdate) -> Unit,
    ): List<String?> {
        if (sources.isEmpty()) return emptyList()
        validate(settings)
        val capabilityKey = RemoteStructuredOutputCapability.anthropicKey(settings)
        if (
            settings.runtimeTranslationVisualContext == null &&
            !RemoteStructuredOutputCapability.tracker.shouldAttemptStructured(capabilityKey)
        ) {
            Timber.w(
                "Anthropic structuredBatch bypassed count=%d model=%s reason=capability_cooldown",
                sources.size,
                settings.anthropicModel,
            )
            return translateStructuredFallbackIndividually(
                sources = sources,
                settings = settings.copy(runtimeTranslationVisualContext = null),
                onUpdate = onUpdate,
                translateOne = ::translate,
            )
        }
        Timber.i(
            "Anthropic structuredBatch started count=%d model=%s",
            sources.size,
            settings.anthropicModel,
        )
        var completeStructuredBatchObserved = false
        val results = try {
            StructuredBatchTranslationRunner.translate(
                sources = sources,
                json = json,
                onUpdate = onUpdate,
                retryEnabled = settings.retryFailedTranslation,
                shouldRetryTransportFailure = StructuredBatchTransportRetryPolicy::shouldRetry,
                onParsed = { attempt, parsed ->
                    completeStructuredBatchObserved =
                        completeStructuredBatchObserved || parsed.batchComplete
                    Timber.i(
                        "Anthropic structuredBatch parsed ids=%s candidates=%d accepted=%d complete=%s unresolved=%s duplicates=%s unknown=%s structured=%s",
                        attempt.activeIds,
                        parsed.candidateCount,
                        parsed.translationsByIndex.size,
                        parsed.batchComplete,
                        parsed.unresolvedIndexes.map { it + 1 },
                        parsed.duplicateIds,
                        parsed.unknownIds,
                        parsed.structuredPayloadFound,
                    )
                },
            ) { attempt ->
                executeStructuredBatchAttempt(attempt, settings)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (!settings.retryFailedTranslation) throw error
            Timber.w(
                error,
                "Anthropic structuredBatch fallback count=%d model=%s reason=transport_failure",
                sources.size,
                settings.anthropicModel,
            )
            return translateStructuredFallbackIndividually(
                sources = sources,
                settings = settings.copy(runtimeTranslationVisualContext = null),
                onUpdate = onUpdate,
                translateOne = ::translate,
            )
        }
        RemoteStructuredOutputCapability.tracker.record(
            capabilityKey,
            completeStructuredBatchObserved,
        )
        if (results.any { !it.isNullOrBlank() } || !settings.retryFailedTranslation) return results
        Timber.w(
            "Anthropic structuredBatch fallback count=%d model=%s reason=no_accepted_results",
            sources.size,
            settings.anthropicModel,
        )
        return translateStructuredFallbackIndividually(
            sources = sources,
            settings = settings.copy(runtimeTranslationVisualContext = null),
            onUpdate = onUpdate,
            translateOne = ::translate,
        )
    }

    private suspend fun executeStructuredBatchAttempt(
        attempt: StructuredBatchAttempt,
        settings: Settings,
        allowVisualFallback: Boolean = true,
    ): String {
        val visualContext = settings.runtimeTranslationVisualContext
        val resolvedRequest = resolveRequest(
            text = visualContext?.let { visual ->
                VisualTranslationPromptPolicy.buildUserPayload(visual, attempt.activeIds)
            } ?: StructuredBatchPromptPolicy.buildUserPayload(
                attempt,
                settings.openAiRequestOptions,
            ),
            settings = settings,
            runtimeContext = visualContext?.let { visual ->
                VisualTranslationPromptPolicy.buildSystemSuffix(
                    visual = visual,
                    context = settings.runtimeTranslationPromptContext,
                    options = settings.openAiRequestOptions,
                    activeSources = attempt.allSources,
                )
            } ?: StructuredBatchPromptPolicy.buildSystemSuffix(
                    settings.runtimeTranslationPromptContext,
                    settings.openAiRequestOptions,
                    activeSources = attempt.allSources,
                ),
            textAlreadyPrepared = true,
        )
        val stream = settings.streamingTranslate
        val request = buildAnthropicMessageRequest(
            settings = settings,
            systemPrompt = resolvedRequest.systemMessage,
            userText = resolvedRequest.userMessage,
            maxTokens = resolvedRequest.maxTokens ?: TRANSLATION_MAX_TOKENS,
            temperature = resolvedRequest.temperature,
            stream = stream,
            json = json,
            topP = resolvedRequest.topP,
            thinkingControl = RemoteThinkingPolicy.anthropic(settings.openAiRequestOptions),
            conversationMessages = resolvedRequest.conversationMessages,
            visualContext = settings.runtimeTranslationVisualContext,
        )
        val requestId = UUID.randomUUID().toString().take(8)
        val startedAt = System.currentTimeMillis()
        TranslationRequestAudit.log(
            requestId, "ANTHROPIC", "translation_batch", stream, request,
        )
        Timber.i(
            "Anthropic request=%s started kind=translation_batch ids=%s model=%s",
            requestId,
            attempt.activeIds,
            settings.anthropicModel,
        )
        val translated = try {
            withContext(Dispatchers.IO) {
                client.withApiTimeout(resolvedRequest.timeoutSeconds).newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val raw = response.body?.string().orEmpty()
                        if (
                            settings.runtimeTranslationVisualContext != null &&
                            VisualRequestFallbackPolicy.shouldRetryWithoutImage(response.code)
                        ) {
                            throw VisualContextRejectedException(
                                "HTTP ${response.code}: ${anthropicErrorDetail(raw, json)}"
                            )
                        }
                        throw TranslationException("HTTP ${response.code}: ${anthropicErrorDetail(raw, json)}")
                    }
                    if (stream) {
                        readStructuredAnthropicStream(response, requestId, startedAt, settings)
                    } else {
                        val raw = response.body?.string().orEmpty()
                        val parsed = parseAnthropicResponse(raw, json)
                            ?: throw TranslationException(appContext.appString(R.string.err_anthropic_no_text))
                        recordInferenceMetrics(parsed.usage, startedAt, settings)
                        parsed.text
                    }
                }
            }.also { translated ->
                TranslationRequestAudit.logStructuredResponse(
                    requestId = requestId,
                    engine = "ANTHROPIC",
                    body = translated,
                )
                Timber.i(
                    "Anthropic request=%s completed kind=translation_batch elapsedMs=%d outputChars=%d",
                    requestId,
                    System.currentTimeMillis() - startedAt,
                    translated.length,
                )
            }
        } catch (error: CancellationException) {
            Timber.i(
                "Anthropic request=%s cancelled kind=translation_batch elapsedMs=%d",
                requestId,
                System.currentTimeMillis() - startedAt,
            )
            throw error
        } catch (error: VisualContextRejectedException) {
            if (allowVisualFallback && settings.runtimeTranslationVisualContext != null) {
                Timber.w(
                    error,
                    "Anthropic request=%s rejected visual context; retry once with text only",
                    requestId,
                )
                return executeStructuredBatchAttempt(
                    attempt = attempt,
                    settings = settings.copy(runtimeTranslationVisualContext = null),
                    allowVisualFallback = false,
                )
            }
            throw error
        } catch (error: Throwable) {
            Timber.w(
                error,
                "Anthropic request=%s failed kind=translation_batch elapsedMs=%d",
                requestId,
                System.currentTimeMillis() - startedAt,
            )
            throw error
        }
        val visualResult = visualContext?.let { visual ->
            VisualTranslationResponsePolicy.validateAndNormalize(
                raw = translated,
                context = visual,
                expectedIndexes = attempt.activeIndexes,
                json = json,
            ).also { result ->
                Timber.i(
                    "Anthropic request=%s visualAnalysis complete=%s orderedIds=%s ocrCorrections=%s",
                    requestId,
                    result.complete,
                    result.orderedIds,
                    result.ocrCorrections.map(VisualOcrCorrection::id),
                )
            }
        }
        val normalizedTranslated = visualResult?.normalizedPayload ?: translated
        val visualResponseComplete = visualResult?.complete ?: StructuredBatchResponseParser.parse(
            raw = translated,
            expectedIndexes = attempt.activeIndexes,
            json = json,
        ).batchComplete
        if (VisualResponseFallbackPolicy.shouldRetryWithoutImage(
                visualContextPresent = settings.runtimeTranslationVisualContext != null,
                fallbackAllowed = allowVisualFallback,
                structuredResponseComplete = visualResponseComplete,
            )
        ) {
            Timber.w(
                "Anthropic request=%s visual response invalid; retry once with text only",
                requestId,
            )
            return executeStructuredBatchAttempt(
                attempt = attempt,
                settings = settings.copy(runtimeTranslationVisualContext = null),
                allowVisualFallback = false,
            )
        }
        return normalizedTranslated
    }

    private fun shouldUseStructuredBatch(settings: Settings): Boolean =
        settings.runtimeTranslationPromptContext.currentPage.isNotEmpty() ||
            settings.runtimeTranslationVisualContext != null

    private fun readStructuredAnthropicStream(
        response: okhttp3.Response,
        requestId: String,
        startedAt: Long,
        settings: Settings,
    ): String {
        val body = response.body
            ?: throw TranslationException(appContext.appString(R.string.err_anthropic_empty_body))
        val accumulated = StringBuilder()
        var firstTokenLogged = false
        var lineCount = 0
        var keepAliveCount = 0
        var dataEventCount = 0
        var contentEventCount = 0
        var malformedEventCount = 0
        var usage: AnthropicUsage? = null
        var firstTokenMs: Long? = null
        var endReason = "eof"
        try {
            body.source().use { source ->
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    lineCount += 1
                    if (line.startsWith(':')) {
                        keepAliveCount += 1
                        continue
                    }
                    if (!line.startsWith("data:")) continue
                    dataEventCount += 1
                    val payload = line.substring(5).trim()
                    when (val event = parseAnthropicStreamEvent(payload, json)) {
                        is AnthropicStreamEvent.Text -> {
                            contentEventCount += 1
                            if (!firstTokenLogged) {
                                firstTokenLogged = true
                                firstTokenMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                                Timber.i(
                                    "Anthropic request=%s firstTokenMs=%d kind=translation_batch",
                                    requestId,
                                    System.currentTimeMillis() - startedAt,
                                )
                            }
                            accumulated.append(event.value)
                        }
                        is AnthropicStreamEvent.Metrics -> usage = mergeAnthropicUsage(usage, event.usage)
                        is AnthropicStreamEvent.Error -> {
                            endReason = "server_error"
                            throw TranslationException("Anthropic stream error: ${event.detail}")
                        }
                        is AnthropicStreamEvent.Malformed -> {
                            malformedEventCount += 1
                            if (malformedEventCount <= MAX_LOGGED_MALFORMED_STREAM_EVENTS) {
                                TranslationRequestAudit.logMalformedStreamEvent(
                                    requestId = requestId,
                                    engine = "ANTHROPIC",
                                    eventIndex = malformedEventCount,
                                    payload = event.payload,
                                )
                            }
                        }
                        AnthropicStreamEvent.Stop -> {
                            endReason = "done"
                            break
                        }
                        AnthropicStreamEvent.Ignore -> Unit
                    }
                }
            }
        } catch (error: Throwable) {
            if (endReason != "server_error") {
                endReason = "error:${error.javaClass.simpleName}"
            }
            throw error
        } finally {
            Timber.i(
                "Anthropic request=%s streamSummary kind=translation_batch elapsedMs=%d end=%s " +
                    "lines=%d keepAlive=%d dataEvents=%d contentEvents=%d malformed=%d outputChars=%d",
                requestId,
                System.currentTimeMillis() - startedAt,
                endReason,
                lineCount,
                keepAliveCount,
                dataEventCount,
                contentEventCount,
                malformedEventCount,
                accumulated.length,
            )
        }
        if (accumulated.isNotEmpty()) {
            recordInferenceMetrics(usage, startedAt, settings, firstTokenMs)
        }
        return accumulated.toString().trim()
            .takeIf(String::isNotEmpty)
            ?: throw TranslationException(appContext.appString(R.string.err_anthropic_no_text))
    }

    override suspend fun translate(source: String, settings: Settings): String? {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return null
        validate(settings)

        val resolvedRequest = resolveRequest(trimmed, settings)
        val cacheKey = cache.key(
            trimmed,
            "anthropic:${settings.anthropicModel}",
            settings.targetLang,
            resolvedRequest.cacheFingerprint,
        )
        cache.get(cacheKey, settings)?.let { return it }
        val request = buildAnthropicMessageRequest(
            settings = settings,
            systemPrompt = resolvedRequest.systemMessage,
            userText = resolvedRequest.userMessage,
            maxTokens = resolvedRequest.maxTokens ?: TRANSLATION_MAX_TOKENS,
            temperature = resolvedRequest.temperature,
            stream = false,
            json = json,
            topP = resolvedRequest.topP,
            thinkingControl = RemoteThinkingPolicy.anthropic(settings.openAiRequestOptions),
            conversationMessages = resolvedRequest.conversationMessages,
        )
        val requestId = UUID.randomUUID().toString().take(8)
        val startedAt = System.currentTimeMillis()
        TranslationRequestAudit.log(
            requestId, "ANTHROPIC", "translation", false, request,
        )
        val translated = withContext(Dispatchers.IO) {
            client.withApiTimeout(resolvedRequest.timeoutSeconds).newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw TranslationException("HTTP ${response.code}: ${anthropicErrorDetail(raw, json)}")
                }
                val parsed = parseAnthropicResponse(raw, json)
                    ?: throw TranslationException(appContext.appString(R.string.err_anthropic_no_text))
                recordInferenceMetrics(parsed.usage, startedAt, settings)
                parsed.text
            }
        }
        cache.put(cacheKey, translated, settings)
        return translated
    }

    override fun translateStream(source: String, settings: Settings): Flow<String> = flow {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return@flow
        validate(settings)

        val resolvedRequest = resolveRequest(trimmed, settings)
        val cacheKey = cache.key(
            trimmed,
            "anthropic:${settings.anthropicModel}",
            settings.targetLang,
            resolvedRequest.cacheFingerprint,
        )
        cache.get(cacheKey, settings)?.let {
            emit(it)
            return@flow
        }
        val request = buildAnthropicMessageRequest(
            settings = settings,
            systemPrompt = resolvedRequest.systemMessage,
            userText = resolvedRequest.userMessage,
            maxTokens = resolvedRequest.maxTokens ?: TRANSLATION_MAX_TOKENS,
            temperature = resolvedRequest.temperature,
            stream = true,
            json = json,
            topP = resolvedRequest.topP,
            thinkingControl = RemoteThinkingPolicy.anthropic(settings.openAiRequestOptions),
            conversationMessages = resolvedRequest.conversationMessages,
        )
        val requestId = UUID.randomUUID().toString().take(8)
        val startedAt = System.currentTimeMillis()
        TranslationRequestAudit.log(
            requestId, "ANTHROPIC", "translation", true, request,
        )
        val response = client.withApiTimeout(resolvedRequest.timeoutSeconds)
            .newCall(request)
            .execute()
        if (!response.isSuccessful) {
            val raw = response.body?.string().orEmpty()
            response.close()
            throw TranslationException("HTTP ${response.code}: ${anthropicErrorDetail(raw, json)}")
        }
        val body = response.body ?: run {
            response.close()
            throw TranslationException(appContext.appString(R.string.err_anthropic_empty_body))
        }

        val accumulated = StringBuilder()
        var malformedEventCount = 0
        var usage: AnthropicUsage? = null
        var firstTokenMs: Long? = null
        try {
            body.source().use { sourceBuffer ->
                while (!sourceBuffer.exhausted()) {
                    val line = sourceBuffer.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.substring(5).trim()
                    when (val event = parseAnthropicStreamEvent(payload, json)) {
                        is AnthropicStreamEvent.Text -> {
                            if (firstTokenMs == null) {
                                firstTokenMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                            }
                            accumulated.append(event.value)
                            emit(accumulated.toString())
                        }
                        is AnthropicStreamEvent.Metrics -> usage = mergeAnthropicUsage(usage, event.usage)
                        is AnthropicStreamEvent.Error ->
                            throw TranslationException("Anthropic stream error: ${event.detail}")
                        is AnthropicStreamEvent.Malformed -> {
                            malformedEventCount += 1
                            if (malformedEventCount <= MAX_LOGGED_MALFORMED_STREAM_EVENTS) {
                                TranslationRequestAudit.logMalformedStreamEvent(
                                    requestId = requestId,
                                    engine = "ANTHROPIC",
                                    eventIndex = malformedEventCount,
                                    payload = event.payload,
                                )
                            }
                        }
                        AnthropicStreamEvent.Stop -> break
                        AnthropicStreamEvent.Ignore -> Unit
                    }
                }
            }
        } finally {
            response.close()
        }
        if (accumulated.isNotEmpty()) {
            recordInferenceMetrics(usage, startedAt, settings, firstTokenMs)
            cache.put(cacheKey, accumulated.toString(), settings)
        }
    }.flowOn(Dispatchers.IO)

    private fun recordInferenceMetrics(
        usage: AnthropicUsage?,
        startedAtMs: Long,
        settings: Settings,
        firstTokenMs: Long? = null,
    ) {
        performanceDiagnostics.recordLlmInference(
            firstTokenMs = firstTokenMs,
            totalMs = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L),
            inputTokens = usage?.inputTokens,
            outputTokens = usage?.outputTokens,
        )
        tokenUsageRecorder.record(
            provider = TokenUsageProviders.fromBaseUrl(settings.anthropicBaseUrl),
            model = settings.anthropicModel,
            usage = usage?.toTokenUsage(),
            startedAtMs = startedAtMs,
        )
    }

    internal suspend fun fetchModelIds(settings: Settings): List<String> = withContext(Dispatchers.IO) {
        require(connectionValidationMessage(settings) == null)
        val listClient = client.withApiTimeout(settings.apiTimeoutSeconds).newBuilder()
            .followRedirects(false).followSslRedirects(false).build()
        listClient.newCall(buildAnthropicModelsRequest(settings)).execute().use { response ->
            if (!response.isSuccessful) throw java.io.IOException("HTTP ${response.code}")
            parseAnthropicModelIds(response.body?.string().orEmpty(), json)
        }
    }

    override suspend fun testConnection(settings: Settings): TestResult {
        connectionValidationMessage(settings)?.let { return TestResult(false, it) }
        val timedClient = client.withApiTimeout(settings.apiTimeoutSeconds)
        val models = try {
            fetchModelIds(settings)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            emptyList()
        }
        if (models.isNotEmpty()) {
            return TestResult(
                success = true,
                message = appContext.appString(
                    R.string.settings_test_ok_anthropic_models_format,
                    models.size,
                ),
                models = models,
            )
        }
        if (settings.anthropicModel.isBlank()) {
            return TestResult(false, appContext.appString(R.string.err_anthropic_no_model))
        }

        val request = buildAnthropicMessageRequest(
            settings = settings,
            systemPrompt = "Connectivity check.",
            userText = "Reply OK",
            maxTokens = 1,
            temperature = 0.0,
            stream = false,
            json = json,
            thinkingControl = RemoteThinkingPolicy.anthropic(
                settings.openAiRequestOptions.copy(thinkingModeEnabled = false),
            ),
        )
        return runCatching {
            val startedAt = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                timedClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@use TestResult(
                            false,
                            "HTTP ${response.code}: ${anthropicErrorDetail(raw, json)}",
                        )
                    }
                    val latency = System.currentTimeMillis() - startedAt
                    TestResult(
                        true,
                        appContext.appString(
                            R.string.settings_test_ok_anthropic_message_format,
                            settings.anthropicModel,
                            latency.toInt(),
                        ),
                    )
                }
            }
        }.getOrElse { error ->
            TestResult(false, error.message ?: error.javaClass.simpleName)
        }
    }

    override suspend fun translateWord(source: String, settings: Settings): WordResult? =
        requestWordResult(source, settings, compact = false)

    override suspend fun translateWordCompact(source: String, settings: Settings): WordResult? =
        requestWordResult(source, settings, compact = true)

    private suspend fun requestWordResult(
        source: String,
        settings: Settings,
        compact: Boolean,
    ): WordResult? {
        val trimmed = source.trim()
        if (trimmed.isEmpty() || validationMessage(settings) != null) return null

        val targetDisplay = Languages.nameOf(appContext, settings.targetLang)
        val sourceDisplay = Languages.nameOf(appContext, settings.sourceLang)
        val systemPrompt = DictionaryPromptPolicy.resolve(
            appContext,
            settings.runtimeTranslationContext,
            sourceDisplay,
            targetDisplay,
            compact,
        )
        val request = buildAnthropicMessageRequest(
            settings = settings,
            systemPrompt = systemPrompt,
            userText = trimmed,
            maxTokens = if (compact) COMPACT_DICTIONARY_MAX_TOKENS else DICTIONARY_MAX_TOKENS,
            temperature = 0.0,
            stream = false,
            json = json,
            thinkingControl = RemoteThinkingPolicy.anthropic(settings.openAiRequestOptions),
            visualContext = settings.runtimeTranslationVisualContext,
        )
        val requestId = UUID.randomUUID().toString().take(8)
        TranslationRequestAudit.log(
            requestId, "ANTHROPIC", if (compact) "dictionary_compact" else "dictionary", false, request,
        )
        val wordStartedAt = System.currentTimeMillis()
        val raw = runCatching {
            withContext(Dispatchers.IO) {
                client.withApiTimeout(settings.apiTimeoutSeconds).newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Timber.w("Anthropic translateWord HTTP %d: %s", response.code, body.take(200))
                        return@use null
                    }
                    parseAnthropicResponse(body, json)
                        ?.also { recordInferenceMetrics(it.usage, wordStartedAt, settings) }
                        ?.text
                }
            }
        }.getOrNull() ?: return null
        return parseWordResult(raw, json)
    }

    private fun validate(settings: Settings) {
        validationMessage(settings)?.let { throw TranslationException(it) }
    }

    private fun validationMessage(settings: Settings): String? = when {
        settings.anthropicBaseUrl.isBlank() -> appContext.appString(R.string.err_anthropic_no_base_url)
        settings.anthropicApiKey.isBlank() -> appContext.appString(R.string.err_anthropic_no_api_key)
        settings.anthropicModel.isBlank() -> appContext.appString(R.string.err_anthropic_no_model)
        else -> null
    }

    private fun connectionValidationMessage(settings: Settings): String? = when {
        settings.anthropicBaseUrl.isBlank() -> appContext.appString(R.string.err_anthropic_no_base_url)
        settings.anthropicApiKey.isBlank() -> appContext.appString(R.string.err_anthropic_no_api_key)
        else -> null
    }

    private fun resolveRequest(
        text: String,
        settings: Settings,
        runtimeContext: String = settings.runtimeTranslationContext,
        textAlreadyPrepared: Boolean = false,
    ): ResolvedOpenAiRequest {
        val targetDisplay = Languages.nameOf(appContext, settings.targetLang)
        val sourceDisplay = Languages.nameOf(appContext, settings.sourceLang)
        return OpenAiRequestPolicy.resolve(
            text = text,
            systemPromptTemplate = appContext.translationPrompt(
                settings.promptTemplate,
                appContext.appString(R.string.default_prompt),
            ),
            sourceDisplay = sourceDisplay,
            targetDisplay = targetDisplay,
            runtimeContext = runtimeContext,
            options = settings.openAiRequestOptions,
            defaultSystemPromptSuffix = appContext.appString(R.string.settings_openai_system_suffix_default),
            networkRequestTimeoutSeconds = settings.apiTimeoutSeconds,
            textAlreadyPrepared = textAlreadyPrepared,
            conversationHistory = settings.runtimeTranslationPromptContext
                .takeIf { it.currentPage.isEmpty() }
                ?.previousFrame
                .orEmpty(),
        ).copy(
            visualContextFingerprint = settings.runtimeTranslationVisualContext?.let { visual ->
                "visual:v${visual.promptVersion}:${visual.sha256}:${visual.combineIntoSingleOutput}"
            }.orEmpty(),
        )
    }

    private companion object {
        const val TRANSLATION_MAX_TOKENS = 4096
        const val DICTIONARY_MAX_TOKENS = 800
        const val COMPACT_DICTIONARY_MAX_TOKENS = 240
        const val MAX_LOGGED_MALFORMED_STREAM_EVENTS = 3
    }
}
