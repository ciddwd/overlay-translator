package com.gameocr.app.translate

import android.os.SystemClock
import com.arm.aichat.InferenceEngine
import com.gameocr.app.BuildConfig
import com.gameocr.app.billing.TokenUsage
import com.gameocr.app.billing.TokenUsageProviders
import com.gameocr.app.billing.TokenUsageRecorder
import com.gameocr.app.data.Settings
import com.gameocr.app.data.TranslationContextMode
import com.gameocr.app.llm.LlamaEngineHolder
import com.gameocr.app.llm.LlamaMultiSequence
import com.gameocr.app.llm.LlamaPromptMetrics
import com.gameocr.app.llm.LlmModelKind
import com.gameocr.app.util.InferenceTiming
import com.gameocr.app.util.RuntimePerformanceDiagnostics
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import timber.log.Timber

/**
 * 端侧 llama.cpp Translator 通用基类。把 [LlamaEngineHolder] 的 token-by-token Flow 拼成
 * 累积译文（符合 [Translator.translateStream] 的"每次发射全量当前译文"约定）。
 *
 * 具体引擎（[HyMt2Translator] / [SakuraGalTranslator]）只负责：
 * - 声明绑定哪个 [LlmModelKind]；
 * - 给出 system prompt（HY-MT 无 / Sakura 有翻译角色约束）；
 * - 给出 user prompt（Hy-MT2 使用官方翻译模板；Sakura 使用 ACGN 翻译模板）。
 *
 * 当前 binding 的生成接口只直接接收最大输出长度；模型专用采样参数由
 * [com.gameocr.app.llm.LocalLlmSamplingPolicy] 在加载模型前传给 native 层。
 * [Settings.localLlmContextSize] 用作批译的逻辑 token 预算；模型管理页提供请求级配置时，
 * 同时用于加载对应的 native context，旧的未管理调用保留原有容量规则。
 */
abstract class LocalLlamaTranslator(
    protected val holder: LlamaEngineHolder,
    private val cache: TranslationCache,
    private val performanceDiagnostics: RuntimePerformanceDiagnostics,
    private val tokenUsageRecorder: TokenUsageRecorder,
) : Translator {

    protected abstract val modelKind: LlmModelKind
    private val requestedBatchSize: Int
        get() = BuildConfig.LOCAL_LLM_BATCH_SIZE

    /**
     * 该引擎要不要 system prompt。返回 null 表示不设（Hy-MT2 走纯 user prompt）。
     *
     * **必须返回静态字符串**——binding 的 [com.arm.aichat.InferenceEngine.setSystemPrompt] 是
     * 一次性 API：loadModel 后只能调用唯一一次（_readyForSystemPrompt 标志位用过即弃）。
     * 所以我们让 system prompt 跟 [modelKind] 绑定，loadModel 时由 [LlamaEngineHolder]
     * 立即调一次后续就不再调；不能依赖运行时 settings 改变 system prompt（变了也无法重设）。
     */
    protected abstract val systemPrompt: String?

    protected abstract fun buildUserPrompt(source: String, settings: Settings): String

    protected open fun nativeContextSize(settings: Settings): Int? =
        settings.runtimeLocalModelConfig?.let { settings.localLlmContextSize.coerceIn(512, 4096) }

    /** Trims only the oldest continuous-history turns and measures with the loaded model tokenizer. */
    protected suspend fun trimContinuousHistoryForPrompts(
        promptSources: List<String>,
        settings: Settings,
    ): Settings {
        val context = settings.runtimeTranslationPromptContext
        if (
            settings.translationContextMode != TranslationContextMode.CONTINUOUS_CONTEXT ||
            context.previousFrame.isEmpty() ||
            promptSources.isEmpty()
        ) return settings
        return holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) {
            val capacity = minOf(
                settings.localLlmContextSize,
                LlamaPromptMetrics.contextSizeTokens(),
            )
            val maxPromptTokens = (
                capacity - settings.localLlmMaxNewTokens - CONTINUOUS_CONTEXT_HEADROOM_TOKENS
                ).coerceAtLeast(0)
            val withoutHistory = settings.copy(
                runtimeTranslationPromptContext = context.copy(previousFrame = emptyList()),
            )
            val basePromptTokens = promptSources.maxOf { source ->
                LlamaPromptMetrics.countUserPromptTokens(
                    managedRuntimePrompt(buildUserPrompt(source, withoutHistory), withoutHistory)
                )
            }
            val selected = DialogueHistoryTokenBudgetPolicy.selectNewest(
                turns = context.previousFrame,
                maxTokens = (maxPromptTokens - basePromptTokens).coerceAtLeast(0),
                tokenCount = { turn ->
                    LlamaPromptMetrics.countTextTokens(
                        buildString {
                            append("Source: ").append(turn.source)
                            turn.translation?.let { append("\nTranslation: ").append(it) }
                        }
                    )
                },
            ).toMutableList()
            var candidate = settings.copy(
                runtimeTranslationPromptContext = context.copy(previousFrame = selected),
            )
            while (selected.isNotEmpty()) {
                val fits = promptSources.all { source ->
                    LlamaPromptMetrics.countUserPromptTokens(
                        managedRuntimePrompt(buildUserPrompt(source, candidate), candidate)
                    ) <= maxPromptTokens
                }
                if (fits) break
                selected.removeAt(0)
                candidate = settings.copy(
                    runtimeTranslationPromptContext = context.copy(previousFrame = selected),
                )
            }
            Timber.tag(PERF_TAG).i(
                "continuous history budget kind=%s capacity=%d maxPrompt=%d basePrompt=%d turns=%d/%d trimmed=%d",
                modelKind.name,
                capacity,
                maxPromptTokens,
                basePromptTokens,
                selected.size,
                context.previousFrame.size,
                context.previousFrame.size - selected.size,
            )
            candidate
        }
    }

    protected sealed interface GeneratedOutputValidation {
        data object Accepted : GeneratedOutputValidation

        sealed interface Invalid : GeneratedOutputValidation {
            val reason: String
        }

        data class Retryable(
            override val reason: String,
            val fallbackText: String,
        ) : Invalid

        data class Rejected(override val reason: String) : Invalid
    }

    private data class ResolvedGeneratedOutput(
        val text: String?,
        val cacheable: Boolean,
    ) {
        companion object {
            val FAILED = ResolvedGeneratedOutput(text = null, cacheable = false)
        }
    }

    /** Engines with a final-output policy must not expose unvalidated partial generations. */
    protected open val bufferGeneratedOutputUntilValidated: Boolean = false

    protected open fun outputValidation(
        source: String,
        output: String,
        userPrompt: String,
        settings: Settings,
    ): GeneratedOutputValidation = GeneratedOutputValidation.Accepted

    /** Engine-specific, conservative output cleanup applied before validation and caching. */
    protected open fun normalizeGeneratedOutput(
        source: String,
        output: String,
        userPrompt: String,
        settings: Settings,
    ): String = output

    /** Returns a narrower one-shot recovery prompt, or null when this output must fail closed. */
    protected open fun outputRecoveryPrompt(
        source: String,
        rejectedUserPrompt: String,
        settings: Settings,
        rejection: GeneratedOutputValidation.Invalid,
    ): String? = null

    /** Per-sequence native line cap; zero keeps the engine's normal unlimited-line behavior. */
    protected open fun nativeBatchMaxOutputLines(
        source: String,
        userPrompt: String,
        settings: Settings,
    ): Int = 0

    /** Strict native limit markers are only safe for engines that reject them before publishing. */
    protected open val markNativeBatchLineLimitAsInvalid: Boolean = false

    internal val prewarmModelKind: LlmModelKind get() = modelKind

    internal fun isPrewarmModelInstalled(): Boolean = holder.isModelInstalled(modelKind)

    internal suspend fun isPrewarmModelInstalled(settings: Settings): Boolean =
        holder.isManagedModelInstalled(modelKind, settings)

    internal open suspend fun prewarm(settings: Settings) {
        val startedAt = SystemClock.elapsedRealtime()
        var modelReadyAt = startedAt
        var outputPieces = 0
        holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) { engine ->
            modelReadyAt = SystemClock.elapsedRealtime()
            engine.sendUserPrompt(
                managedRuntimePrompt(buildUserPrompt(PREWARM_SOURCE, settings), settings),
                PREWARM_PREDICT_LENGTH,
            ).collect { outputPieces++ }
        }
        val finishedAt = SystemClock.elapsedRealtime()
        holder.touch()
        Timber.tag(PERF_TAG).i(
            "prewarm completed kind=%s modelReadyMs=%d inferenceMs=%d totalMs=%d pieces=%d",
            modelKind.name,
            InferenceTiming.elapsedMs(startedAt, modelReadyAt),
            InferenceTiming.elapsedMs(modelReadyAt, finishedAt),
            InferenceTiming.elapsedMs(startedAt, finishedAt),
            outputPieces,
        )
    }

    override val prefersBatch: Boolean get() = BuildConfig.LOCAL_LLM_BATCH_SIZE > 1

    // Capture and gallery callers must not submit failed local outputs a second time.
    final override fun handlesTranslationFailureRetry(settings: Settings): Boolean = true

    override suspend fun translateBatch(
        sources: List<String>,
        settings: Settings,
    ): List<String?> = translateBatchIncremental(sources, settings) { }

    override suspend fun translateBatchIncremental(
        sources: List<String>,
        settings: Settings,
        onUpdate: (BatchTranslationUpdate) -> Unit,
    ): List<String?> {
        if (sources.isEmpty()) return emptyList()

        val results = MutableList<String?>(sources.size) { null }
        val emitted = BooleanArray(sources.size)
        fun publish(index: Int, text: String?, elapsedMs: Long) {
            if (index !in results.indices || emitted[index]) return
            emitted[index] = true
            onUpdate(
                BatchTranslationUpdate(
                    index = index,
                    text = text,
                    elapsedMs = elapsedMs.coerceAtLeast(0L),
                )
            )
        }
        val pendingByKey = linkedMapOf<String, BatchPending>()
        var cacheHits = 0
        sources.forEachIndexed { index, source ->
            if (source.isBlank()) {
                publish(index, null, 0L)
                return@forEachIndexed
            }
            val individualPrompt = managedRuntimePrompt(buildUserPrompt(source, settings), settings)
            val key = cacheKey(source, settings, individualPrompt)
            val cached = cache.get(key, settings)?.let { value ->
                validatedCachedOutput(
                    source = source,
                    userPrompt = individualPrompt,
                    cached = value,
                    cacheKey = key,
                    settings = settings,
                )
            }
            if (cached != null) {
                results[index] = cached
                cacheHits += 1
                publish(index, cached, 0L)
            } else {
                pendingByKey.getOrPut(key) {
                    BatchPending(
                        source = source,
                        individualPrompt = individualPrompt,
                        cacheKey = key,
                    )
                }.resultIndexes += index
            }
        }
        if (pendingByKey.isEmpty()) return results

        val modelReadyStartedAt = SystemClock.elapsedRealtime()
        holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) { engine ->
            val sessionReadyAt = SystemClock.elapsedRealtime()
            val modelReadyMs = InferenceTiming.elapsedMs(modelReadyStartedAt, sessionReadyAt)
            val queuedAt = sessionReadyAt
            val pending = pendingByKey.values.filter { item ->
                val cached = cache.get(item.cacheKey, settings)?.let { value ->
                    validatedCachedOutput(
                        source = item.source,
                        userPrompt = item.individualPrompt,
                        cached = value,
                        cacheKey = item.cacheKey,
                        settings = settings,
                    )
                }
                if (cached == null) {
                    true
                } else {
                    item.resultIndexes.forEach {
                        results[it] = cached
                        publish(it, cached, 0L)
                    }
                    cacheHits += item.resultIndexes.size
                    false
                }
            }
            if (pending.isEmpty()) return@withManagedEngineSession

            val engineContextTokens = LlamaPromptMetrics.contextSizeTokens()
            val nativePromptBatchTokens = LlamaPromptMetrics.batchSizeTokens()
            val nativeSequenceCapacity = LlamaPromptMetrics.sequenceCapacity()
            val systemPromptTokens = LlamaPromptMetrics.systemPromptTokens()
            val selectedBatchSize = LocalLlmNativeBatchPolicy.selectedBatchSize(
                requested = requestedBatchSize,
                nativeSequenceCapacity = nativeSequenceCapacity,
            )
            val plans = LocalLlmNativeBatchPolicy.plan(
                items = groupLocalPrompts(pending, selectedBatchSize) { it.source.length },
                requestedBatchSize = requestedBatchSize,
                configuredContextTokens = settings.localLlmContextSize,
                engineContextTokens = engineContextTokens,
                systemPromptTokens = systemPromptTokens,
                nativePromptBatchTokens = nativePromptBatchTokens,
                nativeSequenceCapacity = nativeSequenceCapacity,
                maxNewTokensPerItem = settings.localLlmMaxNewTokens,
                promptTokenCount = { item ->
                    LlamaPromptMetrics.countUserPromptTokens(item.individualPrompt)
                },
                effectivePromptTokenCount = { group ->
                    LlamaPromptMetrics.effectiveUserPromptBatchTokens(
                        group.map { item -> item.individualPrompt }.toTypedArray(),
                    )
                },
            )
            Timber.tag(PERF_TAG).i(
                "native batch plan kind=%s segments=%d configured=B%d selected=B%d unique=%d cacheHits=%d " +
                    "groups=%d nativeGroups=%d configuredContext=%d engineContext=%d " +
                    "systemTokens=%d promptBatchTokens=%d sequenceCapacity=%d",
                modelKind.name,
                sources.size,
                BuildConfig.LOCAL_LLM_BATCH_SIZE,
                selectedBatchSize,
                pending.size,
                cacheHits,
                plans.size,
                plans.count { it.nativeBatch },
                settings.localLlmContextSize,
                engineContextTokens,
                systemPromptTokens,
                nativePromptBatchTokens,
                nativeSequenceCapacity,
            )

            val outputRecoveries = mutableListOf<BatchOutputRecovery>()
            val truncatedItems = mutableListOf<Pair<BatchPending, String>>()
            var firstRequest = true
            plans.forEachIndexed { groupIndex, plan ->
                val requestQueuedAt = if (firstRequest) queuedAt else SystemClock.elapsedRealtime()
                val requestModelReadyMs = if (firstRequest) modelReadyMs else 0L
                firstRequest = false
                if (!plan.nativeBatch) {
                    val item = plan.items.single()
                    val itemStartedAt = SystemClock.elapsedRealtime()
                    val translated = generateLockedResult(
                        engine = engine,
                        settings = settings,
                        userPrompt = item.individualPrompt,
                        predictLength = settings.localLlmMaxNewTokens,
                        mode = "native-single",
                        sourceForLog = item.source,
                        modelReadyMs = requestModelReadyMs,
                        queuedAt = requestQueuedAt,
                    )
                    if (translated.hitTokenLimit) {
                        truncatedItems += item to translated.text.orEmpty()
                        return@forEachIndexed
                    }
                    acceptBatchResultOrQueueRecovery(
                        item = item,
                        translated = translated.text,
                        results = results,
                        settings = settings,
                        elapsedMs = InferenceTiming.elapsedMs(
                            itemStartedAt,
                            SystemClock.elapsedRealtime(),
                        ),
                        publish = ::publish,
                        recoveries = outputRecoveries,
                    )
                    return@forEachIndexed
                }

                val startedAt = SystemClock.elapsedRealtime()
                val lineCaps = plan.items.map { item ->
                    nativeBatchMaxOutputLines(
                        source = item.source,
                        userPrompt = item.individualPrompt,
                        settings = settings,
                    ).coerceAtLeast(0)
                }
                val delivery = SequenceDelivery(plan.items)
                fun accept(offset: Int, raw: String?) {
                    delivery.once(offset) { item ->
                        val text = raw?.trim()
                        val partial = limitedBatchText(text)
                        if (partial != null) {
                            truncatedItems += item to partial
                            return@once
                        }
                        acceptBatchResultOrQueueRecovery(
                            item = item,
                            translated = text?.ifBlank { null },
                            results = results,
                            settings = settings,
                            elapsedMs = InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
                            publish = ::publish,
                            recoveries = outputRecoveries,
                        )
                    }
                }
                val nativeResult = LlamaMultiSequence.generateWithMetrics(
                    prompts = plan.items.map { it.individualPrompt },
                    predictLengths = List(plan.items.size) { settings.localLlmMaxNewTokens },
                    maxOutputLines = lineCaps,
                    markLimitAsInvalid = markNativeBatchLineLimitAsInvalid || lineCaps.all { it == 0 },
                    onComplete = ::accept,
                )
                val outputs = nativeResult?.outputs
                val finishedAt = SystemClock.elapsedRealtime()
                nativeResult?.metrics?.let {
                    recordLocalUsage(settings, startedAt, systemPromptTokens + it.inputTokens, it.outputTokens)
                }
                if (outputs != null && performanceDiagnostics.isPerformanceOverlayEnabled()) {
                    nativeResult?.metrics?.let { metrics ->
                        performanceDiagnostics.recordLlmInferencePhases(
                            initMs = metrics.initMs,
                            prefillMs = metrics.prefillMs,
                            decodeMs = metrics.decodeMs,
                            totalMs = metrics.totalMs,
                            inputTokens = metrics.inputTokens,
                            outputTokens = metrics.outputTokens,
                        )
                    } ?: performanceDiagnostics.recordLlmInference(
                            firstTokenMs = null,
                            totalMs = InferenceTiming.elapsedMs(startedAt, finishedAt),
                            inputTokens = systemPromptTokens.toLong() + plan.decodedPromptTokens,
                            outputTokens = outputs.sumOf { output ->
                                LlamaPromptMetrics.countTextTokens(
                                    output.replace(LlamaMultiSequence.TOKEN_LIMIT_SENTINEL, "")
                                ).coerceAtLeast(0).toLong()
                            },
                            initMs = requestModelReadyMs.toDouble(),
                        )
                }
                Timber.tag(PERF_TAG).i(
                    "native batch result kind=%s group=%d/%d B=%d promptTokens=%d " +
                        "decodedPromptTokens=%d requiredKv=%d lineCaps=%s " +
                        "modelReadyMs=%d queueMs=%d totalMs=%d success=%s",
                    modelKind.name,
                    groupIndex + 1,
                    plans.size,
                    plan.items.size,
                    plan.promptTokens,
                    plan.decodedPromptTokens,
                    plan.requiredKvTokens,
                    lineCaps,
                    requestModelReadyMs,
                    InferenceTiming.elapsedMs(requestQueuedAt, startedAt),
                    InferenceTiming.elapsedMs(startedAt, finishedAt),
                    outputs != null,
                )
                // A late native failure must not overwrite or retry completed siblings.
                currentCoroutineContext().ensureActive()
                if (outputs != null) {
                    outputs.forEachIndexed(::accept)
                } else {
                    plan.items.indices.forEach { offset ->
                        delivery.once(offset) { item ->
                            applyBatchResult(item, null, results, settings,
                                InferenceTiming.elapsedMs(startedAt, finishedAt), ::publish)
                        }
                    }
                }
            }
            // No limit marker or incomplete answer may enter the normal cache path.
            for ((item, partial) in truncatedItems) {
                currentCoroutineContext().ensureActive()
                val budget = if (settings.retryFailedTranslation) GgufOutputLimitPolicy.extendedBudget(
                    settings.localLlmMaxNewTokens,
                    minOf(settings.localLlmContextSize, engineContextTokens),
                    systemPromptTokens + LlamaPromptMetrics.countUserPromptTokens(item.individualPrompt),
                ) else null
                val retry = budget?.let {
                    generateLockedResult(
                        engine = engine,
                        settings = settings,
                        userPrompt = item.individualPrompt,
                        predictLength = it,
                        mode = "output-limit-retry",
                        sourceForLog = item.source,
                        modelReadyMs = 0L,
                        queuedAt = SystemClock.elapsedRealtime(),
                    )
                }
                currentCoroutineContext().ensureActive()
                val elapsed = InferenceTiming.elapsedMs(queuedAt, SystemClock.elapsedRealtime())
                val candidate = retry?.text ?: partial
                if (retry?.text != null && !retry.hitTokenLimit) {
                    acceptBatchResultOrQueueRecovery(item, candidate, results, settings, elapsed, ::publish, outputRecoveries)
                } else {
                    val normalized = normalizeGeneratedOutputIfNeeded(item.source, candidate, item.individualPrompt, settings)
                    val valid = outputValidation(item.source, normalized, item.individualPrompt, settings) ==
                        GeneratedOutputValidation.Accepted
                    applyBatchResult(item, if (valid) GgufOutputLimitPolicy.partialText(normalized) else null,
                        results, settings, elapsed, ::publish, cacheable = false)
                }
            }
            outputRecoveries.forEach { recovery ->
                currentCoroutineContext().ensureActive()
                val recoveryStartedAt = SystemClock.elapsedRealtime()
                val translated = recoverRejectedOutputLocked(
                    engine = engine,
                    source = recovery.item.source,
                    rejectedUserPrompt = recovery.item.individualPrompt,
                    rejection = recovery.rejection,
                    settings = settings,
                )
                currentCoroutineContext().ensureActive()
                applyBatchResult(
                    item = recovery.item,
                    translated = translated.text,
                    results = results,
                    settings = settings,
                    elapsedMs = recovery.initialElapsedMs + InferenceTiming.elapsedMs(
                        recoveryStartedAt,
                        SystemClock.elapsedRealtime(),
                    ),
                    publish = ::publish,
                    cacheable = translated.cacheable,
                )
            }
            holder.touch()
        }
        return results
    }

    override suspend fun translate(source: String, settings: Settings): String? {
        if (source.isBlank()) return null
        val userPrompt = managedRuntimePrompt(buildUserPrompt(source, settings), settings)
        val cacheKey = cacheKey(source, settings, userPrompt)
        cache.get(cacheKey, settings)?.let { cached ->
            validatedCachedOutput(source, userPrompt, cached, cacheKey, settings)
        }?.let {
            Timber.tag(PERF_TAG).i("cache hit kind=%s mode=full inputChars=%d", modelKind.name, source.length)
            return it
        }
        val modelReadyStartedAt = SystemClock.elapsedRealtime()
        return holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) { engine ->
            val sessionReadyAt = SystemClock.elapsedRealtime()
            val modelReadyMs = InferenceTiming.elapsedMs(modelReadyStartedAt, sessionReadyAt)
            val queuedAt = sessionReadyAt
            val startedAt = SystemClock.elapsedRealtime()
            cache.get(cacheKey, settings)?.let { cached ->
                validatedCachedOutput(source, userPrompt, cached, cacheKey, settings)
            }?.let {
                Timber.tag(PERF_TAG).i(
                    "cache hit kind=%s mode=full afterQueueMs=%d inputChars=%d",
                    modelKind.name,
                    InferenceTiming.elapsedMs(queuedAt, startedAt),
                    source.length,
                )
                return@withManagedEngineSession it
            }
            val sb = StringBuilder()
            var firstOutputAt: Long? = null
            var outputPieces = 0
            engine.sendUserPrompt(userPrompt, settings.localLlmMaxNewTokens)
                .collect { token ->
                    if (firstOutputAt == null) firstOutputAt = SystemClock.elapsedRealtime()
                    outputPieces++
                    sb.append(token)
                }
            val finishedAt = SystemClock.elapsedRealtime()
            logGeneration(
                settings = settings,
                mode = "full",
                source = source,
                userPrompt = userPrompt,
                outputChars = sb.length,
                modelReadyMs = modelReadyMs,
                queuedAt = queuedAt,
                startedAt = startedAt,
                firstOutputAt = firstOutputAt,
                finishedAt = finishedAt,
                outputPieces = outputPieces,
                maxNewTokens = settings.localLlmMaxNewTokens,
            )
            holder.touch()
            val generated = sb.toString().trim().ifBlank { null }
            val resolved = validateAndRecoverOutputLocked(
                engine = engine,
                source = source,
                userPrompt = userPrompt,
                generated = generated,
                settings = settings,
            )
            resolved.text?.also { text ->
                if (resolved.cacheable) cache.put(cacheKey, text, settings)
            }
        }
    }

    override fun translateStream(source: String, settings: Settings): Flow<String> = flow {
        if (source.isBlank()) return@flow
        val userPrompt = managedRuntimePrompt(buildUserPrompt(source, settings), settings)
        val cacheKey = cacheKey(source, settings, userPrompt)
        cache.get(cacheKey, settings)?.let { cached ->
            validatedCachedOutput(source, userPrompt, cached, cacheKey, settings)
        }?.let { cached ->
            Timber.tag(PERF_TAG).i("cache hit kind=%s mode=stream inputChars=%d", modelKind.name, source.length)
            emit(cached)
            return@flow
        }
        val modelReadyStartedAt = SystemClock.elapsedRealtime()
        holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) { engine ->
            val sessionReadyAt = SystemClock.elapsedRealtime()
            val modelReadyMs = InferenceTiming.elapsedMs(modelReadyStartedAt, sessionReadyAt)
            val queuedAt = sessionReadyAt
            val startedAt = SystemClock.elapsedRealtime()
            cache.get(cacheKey, settings)?.let { cached ->
                validatedCachedOutput(source, userPrompt, cached, cacheKey, settings)
            }?.let { cached ->
                Timber.tag(PERF_TAG).i(
                    "cache hit kind=%s mode=stream afterQueueMs=%d inputChars=%d",
                    modelKind.name,
                    InferenceTiming.elapsedMs(queuedAt, startedAt),
                    source.length,
                )
                emit(cached)
                return@withManagedEngineSession
            }
            val sb = StringBuilder()
            var firstOutputAt: Long? = null
            var outputPieces = 0
            engine.sendUserPrompt(userPrompt, settings.localLlmMaxNewTokens)
                .collect { token ->
                    if (firstOutputAt == null) firstOutputAt = SystemClock.elapsedRealtime()
                    outputPieces++
                    sb.append(token)
                    if (!bufferGeneratedOutputUntilValidated) emit(sb.toString())
                }
            val finishedAt = SystemClock.elapsedRealtime()
            logGeneration(
                settings = settings,
                mode = "stream",
                source = source,
                userPrompt = userPrompt,
                outputChars = sb.length,
                modelReadyMs = modelReadyMs,
                queuedAt = queuedAt,
                startedAt = startedAt,
                firstOutputAt = firstOutputAt,
                finishedAt = finishedAt,
                outputPieces = outputPieces,
                maxNewTokens = settings.localLlmMaxNewTokens,
            )
            holder.touch()
            val generated = sb.toString().trim().ifBlank { null }
            val resolved = validateAndRecoverOutputLocked(
                engine = engine,
                source = source,
                userPrompt = userPrompt,
                generated = generated,
                settings = settings,
            )
            if (bufferGeneratedOutputUntilValidated) resolved.text?.let { emit(it) }
            resolved.text?.let { text ->
                if (resolved.cacheable) cache.put(cacheKey, text, settings)
            }
        }
    }

    protected data class GenerationResult(
        val text: String?,
        val outputPieces: Int,
        val hitTokenLimit: Boolean,
    )

    protected data class UncachedGenerationRequest(
        val userPrompt: String,
        val sourceForLog: String,
        val mode: String,
        val predictLength: Int,
        val maxOutputLines: Int = 0,
    )

    /**
     * Generates one or more independent requests in the same native decode loop. Strict limit
     * markers are only used by callers that already reject structurally truncated output.
     */
    protected suspend fun generateUncachedBatchResults(
        requests: List<UncachedGenerationRequest>,
        settings: Settings,
        markLimitAsInvalid: Boolean,
    ): List<GenerationResult>? {
        if (requests.isEmpty()) return emptyList()
        val modelReadyStartedAt = SystemClock.elapsedRealtime()
        return holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) {
            val sessionReadyAt = SystemClock.elapsedRealtime()
            val startedAt = SystemClock.elapsedRealtime()
            val prompts = requests.map { managedRuntimePrompt(it.userPrompt, settings) }
            val nativeResult = LlamaMultiSequence.generateWithMetrics(
                prompts = prompts,
                predictLengths = requests.map { it.predictLength.coerceAtLeast(1) },
                maxOutputLines = requests.map { it.maxOutputLines.coerceAtLeast(0) },
                markLimitAsInvalid = markLimitAsInvalid,
            ) ?: return@withManagedEngineSession null
            val outputs = nativeResult.outputs
            val finishedAt = SystemClock.elapsedRealtime()
            nativeResult.metrics?.let {
                recordLocalUsage(settings, startedAt, LlamaPromptMetrics.systemPromptTokens() + it.inputTokens, it.outputTokens)
            }
            if (performanceDiagnostics.isPerformanceOverlayEnabled()) {
                nativeResult.metrics?.let { metrics ->
                    performanceDiagnostics.recordLlmInferencePhases(
                        initMs = metrics.initMs,
                        prefillMs = metrics.prefillMs,
                        decodeMs = metrics.decodeMs,
                        totalMs = metrics.totalMs,
                        inputTokens = metrics.inputTokens,
                        outputTokens = metrics.outputTokens,
                    )
                } ?: performanceDiagnostics.recordLlmInference(
                        firstTokenMs = null,
                        totalMs = InferenceTiming.elapsedMs(startedAt, finishedAt),
                        inputTokens = LlamaPromptMetrics.systemPromptTokens().toLong() +
                            LlamaPromptMetrics.effectiveUserPromptBatchTokens(prompts.toTypedArray()),
                        outputTokens = outputs.sumOf { output ->
                            LlamaPromptMetrics.countTextTokens(
                                output.replace(LlamaMultiSequence.TOKEN_LIMIT_SENTINEL, "")
                            ).coerceAtLeast(0).toLong()
                        },
                        initMs = InferenceTiming.elapsedMs(modelReadyStartedAt, sessionReadyAt).toDouble(),
                    )
            }
            Timber.tag(PERF_TAG).i(
                "native strict batch kind=%s B=%d modelReadyMs=%d totalMs=%d lineCaps=%s",
                modelKind.name,
                requests.size,
                InferenceTiming.elapsedMs(modelReadyStartedAt, sessionReadyAt),
                InferenceTiming.elapsedMs(startedAt, finishedAt),
                requests.map(UncachedGenerationRequest::maxOutputLines),
            )
            holder.touch()
            outputs.mapIndexed { index, raw ->
                val request = requests[index]
                val hitTokenLimit = raw.contains(LlamaMultiSequence.TOKEN_LIMIT_SENTINEL)
                GenerationResult(
                    text = raw.trim().ifBlank { null },
                    outputPieces = if (hitTokenLimit) request.predictLength else 0,
                    hitTokenLimit = hitTokenLimit,
                )
            }
        }
    }

    private suspend fun generateLocked(
        engine: InferenceEngine,
        settings: Settings,
        userPrompt: String,
        predictLength: Int,
        mode: String,
        sourceForLog: String,
        modelReadyMs: Long,
        queuedAt: Long,
    ): String? = generateLockedResult(
        engine = engine,
        settings = settings,
        userPrompt = userPrompt,
        predictLength = predictLength,
        mode = mode,
        sourceForLog = sourceForLog,
        modelReadyMs = modelReadyMs,
        queuedAt = queuedAt,
    ).text

    private suspend fun generateLockedResult(
        engine: InferenceEngine,
        settings: Settings,
        userPrompt: String,
        predictLength: Int,
        mode: String,
        sourceForLog: String,
        modelReadyMs: Long,
        queuedAt: Long,
    ): GenerationResult {
        val startedAt = SystemClock.elapsedRealtime()
        val output = StringBuilder()
        var firstOutputAt: Long? = null
        var outputPieces = 0
        engine.sendUserPrompt(userPrompt, predictLength.coerceAtLeast(1)).collect { token ->
            if (firstOutputAt == null) firstOutputAt = SystemClock.elapsedRealtime()
            outputPieces += 1
            output.append(token)
        }
        val finishedAt = SystemClock.elapsedRealtime()
        logGeneration(
            settings = settings,
            mode = mode,
            source = sourceForLog,
            userPrompt = userPrompt,
            outputChars = output.length,
            modelReadyMs = modelReadyMs,
            queuedAt = queuedAt,
            startedAt = startedAt,
            firstOutputAt = firstOutputAt,
            finishedAt = finishedAt,
            outputPieces = outputPieces,
            maxNewTokens = predictLength,
        )
        return GenerationResult(
            text = output.toString().trim().ifBlank { null },
            outputPieces = outputPieces,
            hitTokenLimit = outputPieces >= predictLength,
        )
    }

    private fun validatedCachedOutput(
        source: String,
        userPrompt: String,
        cached: String,
        cacheKey: String,
        settings: Settings,
    ): String? {
        val normalizedCached = normalizeGeneratedOutputIfNeeded(source, cached, userPrompt, settings)
        return when (val validation = outputValidation(source, normalizedCached, userPrompt, settings)) {
            GeneratedOutputValidation.Accepted -> normalizedCached
            is GeneratedOutputValidation.Invalid -> {
                cache.remove(cacheKey)
                logOutputPolicyRejection(
                    phase = "cache",
                    source = source,
                    output = normalizedCached,
                    rejection = validation,
                )
                null
            }
        }
    }

    private suspend fun validateAndRecoverOutputLocked(
        engine: InferenceEngine,
        source: String,
        userPrompt: String,
        generated: String?,
        settings: Settings,
    ): ResolvedGeneratedOutput {
        val normalizedGenerated = generated?.let {
            normalizeGeneratedOutputIfNeeded(source, it, userPrompt, settings)
        }
        if (normalizedGenerated == null) {
            if (!settings.retryFailedTranslation) return ResolvedGeneratedOutput.FAILED
            return recoverRejectedOutputLocked(
                engine = engine,
                source = source,
                rejectedUserPrompt = userPrompt,
                rejection = GeneratedOutputValidation.Rejected(reason = "EMPTY"),
                settings = settings,
            )
        }
        return when (
            val validation = outputValidation(source, normalizedGenerated, userPrompt, settings)
        ) {
            GeneratedOutputValidation.Accepted -> ResolvedGeneratedOutput(normalizedGenerated, cacheable = true)
            is GeneratedOutputValidation.Retryable -> {
                logOutputPolicyRejection(
                    phase = "initial-retryable",
                    source = source,
                    output = normalizedGenerated,
                    rejection = validation,
                )
                if (settings.retryFailedTranslation) {
                    recoverRejectedOutputLocked(
                        engine = engine,
                        source = source,
                        rejectedUserPrompt = userPrompt,
                        rejection = validation,
                        settings = settings,
                    )
                } else {
                    logPreservedSource(validation, source, phase = "initial")
                    ResolvedGeneratedOutput(validation.fallbackText, cacheable = false)
                }
            }
            is GeneratedOutputValidation.Rejected -> {
                logOutputPolicyRejection(
                    phase = "initial",
                    source = source,
                    output = normalizedGenerated,
                    rejection = validation,
                )
                if (settings.retryFailedTranslation) {
                    recoverRejectedOutputLocked(
                        engine = engine,
                        source = source,
                        rejectedUserPrompt = userPrompt,
                        rejection = validation,
                        settings = settings,
                    )
                } else {
                    Timber.tag(PERF_TAG).i(
                        "output policy retry skipped kind=%s reason=%s inputChars=%d setting=disabled",
                        modelKind.name,
                        validation.reason,
                        source.length,
                    )
                    ResolvedGeneratedOutput.FAILED
                }
            }
        }
    }

    private fun acceptBatchResultOrQueueRecovery(
        item: BatchPending,
        translated: String?,
        results: MutableList<String?>,
        settings: Settings,
        elapsedMs: Long,
        publish: (Int, String?, Long) -> Unit,
        recoveries: MutableList<BatchOutputRecovery>,
    ) {
        val normalizedTranslated = translated?.let {
            normalizeGeneratedOutputIfNeeded(item.source, it, item.individualPrompt, settings)
        }
        if (normalizedTranslated == null) {
            if (settings.retryFailedTranslation) {
                recoveries += BatchOutputRecovery(
                    item = item,
                    rejection = GeneratedOutputValidation.Rejected(reason = "EMPTY"),
                    initialElapsedMs = elapsedMs,
                )
            } else {
                applyBatchResult(item, null, results, settings, elapsedMs, publish)
            }
            return
        }
        when (val validation = outputValidation(
            item.source,
            normalizedTranslated,
            item.individualPrompt,
            settings,
        )) {
            GeneratedOutputValidation.Accepted ->
                applyBatchResult(item, normalizedTranslated, results, settings, elapsedMs, publish)
            is GeneratedOutputValidation.Retryable -> {
                logOutputPolicyRejection(
                    phase = "batch-initial-retryable",
                    source = item.source,
                    output = normalizedTranslated,
                    rejection = validation,
                )
                if (settings.retryFailedTranslation) {
                    recoveries += BatchOutputRecovery(
                        item = item,
                        rejection = validation,
                        initialElapsedMs = elapsedMs,
                    )
                } else {
                    logPreservedSource(validation, item.source, phase = "batch-initial")
                    applyBatchResult(
                        item = item,
                        translated = validation.fallbackText,
                        results = results,
                        settings = settings,
                        elapsedMs = elapsedMs,
                        publish = publish,
                        cacheable = false,
                    )
                }
            }
            is GeneratedOutputValidation.Rejected -> {
                logOutputPolicyRejection(
                    phase = "batch-initial",
                    source = item.source,
                    output = normalizedTranslated,
                    rejection = validation,
                )
                if (settings.retryFailedTranslation) {
                    recoveries += BatchOutputRecovery(
                        item = item,
                        rejection = validation,
                        initialElapsedMs = elapsedMs,
                    )
                } else {
                    applyBatchResult(item, null, results, settings, elapsedMs, publish)
                }
            }
        }
    }

    private suspend fun recoverRejectedOutputLocked(
        engine: InferenceEngine,
        source: String,
        rejectedUserPrompt: String,
        rejection: GeneratedOutputValidation.Invalid,
        settings: Settings,
    ): ResolvedGeneratedOutput {
        val recoveryPrompt = outputRecoveryPrompt(
            source = source,
            rejectedUserPrompt = rejectedUserPrompt,
            settings = settings,
            rejection = rejection,
        )?.let { managedRuntimePrompt(it, settings) }
        if (recoveryPrompt == null) {
            Timber.tag(PERF_TAG).w(
                "output policy fail-closed kind=%s reason=%s inputChars=%d recovery=unavailable",
                modelKind.name,
                rejection.reason,
                source.length,
            )
            return terminalFallback(rejection, source, phase = "recovery-unavailable")
        }

        val rawRecovered = generateLocked(
            engine = engine,
            settings = settings,
            userPrompt = recoveryPrompt,
            predictLength = settings.localLlmMaxNewTokens,
            mode = "output-policy-retry",
            sourceForLog = source,
            modelReadyMs = 0L,
            queuedAt = SystemClock.elapsedRealtime(),
        ) ?: return terminalFallback(rejection, source, phase = "recovery-empty")
        val recovered = normalizeGeneratedOutputIfNeeded(
            source = source,
            output = rawRecovered,
            userPrompt = recoveryPrompt,
            settings = settings,
        )
        return when (val retryValidation = outputValidation(source, recovered, recoveryPrompt, settings)) {
            GeneratedOutputValidation.Accepted -> {
                Timber.tag(PERF_TAG).i(
                    "output policy recovered kind=%s reason=%s inputChars=%d outputChars=%d",
                    modelKind.name,
                    rejection.reason,
                    source.length,
                    recovered.length,
                )
                ResolvedGeneratedOutput(recovered, cacheable = true)
            }
            is GeneratedOutputValidation.Retryable -> {
                logOutputPolicyRejection(
                    phase = "retry-retryable",
                    source = source,
                    output = recovered,
                    rejection = retryValidation,
                )
                terminalFallback(retryValidation, source, phase = "retry")
            }
            is GeneratedOutputValidation.Rejected -> {
                logOutputPolicyRejection(
                    phase = "retry",
                    source = source,
                    output = recovered,
                    rejection = retryValidation,
                )
                ResolvedGeneratedOutput.FAILED
            }
        }
    }

    private fun terminalFallback(
        validation: GeneratedOutputValidation.Invalid,
        source: String,
        phase: String,
    ): ResolvedGeneratedOutput = when (validation) {
        is GeneratedOutputValidation.Retryable -> {
            logPreservedSource(validation, source, phase)
            ResolvedGeneratedOutput(validation.fallbackText, cacheable = false)
        }
        is GeneratedOutputValidation.Rejected -> ResolvedGeneratedOutput.FAILED
    }

    private fun logPreservedSource(
        validation: GeneratedOutputValidation.Retryable,
        source: String,
        phase: String,
    ) {
        Timber.tag(PERF_TAG).i(
            "output policy preserve source kind=%s phase=%s reason=%s inputChars=%d cacheable=false",
            modelKind.name,
            phase,
            validation.reason,
            source.length,
        )
    }

    private fun logOutputPolicyRejection(
        phase: String,
        source: String,
        output: String,
        rejection: GeneratedOutputValidation.Invalid,
    ) {
        Timber.tag(PERF_TAG).w(
            "output policy rejected kind=%s phase=%s reason=%s inputChars=%d outputChars=%d",
            modelKind.name,
            phase,
            rejection.reason,
            source.length,
            output.length,
        )
    }

    private fun normalizeGeneratedOutputIfNeeded(
        source: String,
        output: String,
        userPrompt: String,
        settings: Settings,
    ): String {
        val normalized = normalizeGeneratedOutput(source, output, userPrompt, settings)
        if (normalized != output) {
            Timber.tag(PERF_TAG).i(
                "output policy normalized kind=%s inputChars=%d rawOutputChars=%d outputChars=%d",
                modelKind.name,
                source.length,
                output.length,
                normalized.length,
            )
        }
        return normalized
    }

    private fun applyBatchResult(
        item: BatchPending,
        translated: String?,
        results: MutableList<String?>,
        settings: Settings,
        elapsedMs: Long,
        publish: (Int, String?, Long) -> Unit,
        cacheable: Boolean = true,
    ) {
        translated?.let { if (cacheable) cache.put(item.cacheKey, it, settings) }
        localLlmBatchResultUpdates(item.resultIndexes, translated, elapsedMs).forEach { update ->
            results[update.index] = update.text
            publish(update.index, update.text, update.elapsedMs ?: elapsedMs)
        }
    }

    /** One record per native call, including real retries but excluding cache hits and tuning. */
    protected fun recordLocalUsage(settings: Settings, startedAt: Long, inputTokens: Int, outputTokens: Int) {
        if (settings.runtimeLocalModelConfig?.isBenchmark == true || inputTokens <= 0 || outputTokens < 0) return
        tokenUsageRecorder.record(
            provider = TokenUsageProviders.LOCAL,
            model = settings.runtimeLocalModelName?.takeIf(String::isNotBlank) ?: runtimeModelKind(settings).displayName,
            usage = TokenUsage(inputTokens.toLong(), 0L, outputTokens.toLong()),
            startedAtMs = System.currentTimeMillis() - (SystemClock.elapsedRealtime() - startedAt),
        )
    }

    private fun logGeneration(
        settings: Settings,
        mode: String,
        source: String,
        userPrompt: String,
        outputChars: Int,
        modelReadyMs: Long,
        queuedAt: Long,
        startedAt: Long,
        firstOutputAt: Long?,
        finishedAt: Long,
        outputPieces: Int,
        maxNewTokens: Int,
    ) {
        val inputTokens = LlamaPromptMetrics.lastPromptTokens()
        val outputTokens = LlamaPromptMetrics.lastOutputTokens()
        recordLocalUsage(settings, startedAt, inputTokens, outputTokens)
        val timing = InferenceTiming.generation(
            queuedAtMs = queuedAt,
            startedAtMs = startedAt,
            firstOutputAtMs = firstOutputAt,
            finishedAtMs = finishedAt,
            outputPieces = outputPieces,
        )
        if (performanceDiagnostics.isPerformanceOverlayEnabled()) {
            performanceDiagnostics.recordLlmInference(
                firstTokenMs = timing.firstOutputMs,
                totalMs = timing.totalMs,
                inputTokens = inputTokens.toLong(),
                outputTokens = outputTokens.toLong(),
                initMs = modelReadyMs.toDouble(),
            )
        }
        Timber.tag(PERF_TAG).i(
            "generate kind=%s mode=%s modelReadyMs=%d queueMs=%d firstTokenMs=%d totalMs=%d " +
                "pieces=%d piecesPerSec=%s inputChars=%d outputChars=%d maxNewTokens=%d",
            modelKind.name,
            mode,
            modelReadyMs,
            timing.queueMs,
            timing.firstOutputMs ?: -1L,
            timing.totalMs,
            outputPieces,
            timing.outputPiecesPerSecond?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "n/a",
            source.length,
            outputChars,
            maxNewTokens,
        )
    }

    private fun cacheKey(source: String, settings: Settings, userPrompt: String): String =
        LocalLlamaTranslationCacheKey.build(
            cache = cache,
            source = source,
            modelKind = modelKind,
            sourceLang = settings.sourceLang,
            targetLang = settings.targetLang,
            maxNewTokens = settings.localLlmMaxNewTokens,
            systemPrompt = systemPrompt,
            userPrompt = ManagedLocalModelRequestPolicy.cacheFingerprint(modelKind, settings, userPrompt),
        )

    /** Keep model instructions outside background data and apply them once on every request path. */
    /**
     * General models take the stored prompt as-is. A translation-tuned model keeps its official
     * template; once unlocked, the stored text is only added before it as extra requirements.
     */
    protected fun runtimeModelKind(settings: Settings): LlmModelKind =
        LlmModelKind.fromBuiltInId(settings.localModelId)?.takeIf { modelKind.managedViaGeneric } ?: modelKind

    protected open fun managedRuntimePrompt(basePrompt: String, settings: Settings, source: String? = null): String =
        when {
            !runtimeModelKind(settings).specialized ->
                ManagedLocalModelRequestPolicy.withInstructions(runtimePrompt(basePrompt, settings), settings, source)
            settings.runtimeLocalModelConfig?.unlocked == true ->
                ManagedLocalModelRequestPolicy.withInstructions(runtimePrompt(basePrompt, settings), settings)
            else -> runtimePrompt(basePrompt, settings)
        }

    protected open fun runtimePrompt(basePrompt: String, settings: Settings): String =
        if (settings.runtimeTranslationContext.isBlank()) {
            basePrompt
        } else {
            settings.runtimeTranslationContext + "\n\n" + basePrompt
        }

    override suspend fun testConnection(settings: Settings): TestResult = runCatching {
        if (!holder.isDeviceCapable()) {
            return@runCatching TestResult(success = false, message = "Android 13+ required")
        }
        holder.withManagedEngineSession(modelKind, settings, systemPrompt, nativeContextSize(settings)) { }
        val modelName = settings.runtimeLocalModelName?.takeIf(String::isNotBlank) ?: modelKind.displayName
        TestResult(success = true, message = "Model loaded: $modelName")
    }.getOrElse { t ->
        TestResult(success = false, message = "${t.javaClass.simpleName}: ${t.message}")
    }

    private data class BatchPending(
        val source: String,
        val individualPrompt: String,
        val cacheKey: String,
        val resultIndexes: MutableList<Int> = mutableListOf(),
    )

    private data class BatchOutputRecovery(
        val item: BatchPending,
        val rejection: GeneratedOutputValidation.Invalid,
        val initialElapsedMs: Long,
    )

    companion object {
        private const val PERF_TAG = "LocalLlmPerf"
        private const val PREWARM_SOURCE = "こんにちは"
        private const val PREWARM_PREDICT_LENGTH = 1
        private const val CONTINUOUS_CONTEXT_HEADROOM_TOKENS = 64
    }
}

/** Request-local identity prevents imports or model-specific settings from sharing cached output. */
internal object ManagedLocalModelRequestPolicy {
    /** Same names as the remote LLM prompt: {source}/{source_lang}, {target}/{target_lang}, {text}. */
    private val instructionVariable = Regex("\\{(source|source_lang|target|target_lang|text)\\}")

    /**
     * A prompt containing {text} replaces the built-in instruction (terminology and background are
     * still prepended); any other prompt is added before it as extra requirements.
     */
    fun withInstructions(basePrompt: String, settings: Settings, source: String? = null): String {
        val template = settings.runtimeLocalModelConfig?.translationPrompt?.trim().orEmpty()
        if (template.isEmpty()) return basePrompt
        val replacesBase = source != null && template.contains("{text}")
        // Expand only the trusted configuration string. Markers in OCR text or background data
        // are literal content, and replacement values are not scanned a second time.
        val instructions = instructionVariable.replace(template) { match ->
            when (match.groupValues[1]) {
                "source", "source_lang" -> if (settings.sourceLang.isBlank() || settings.sourceLang.trim().equals("auto", true)) {
                    "automatically detected source language"
                } else IndexTranslatePromptPolicy.languageName(settings.sourceLang)
                "target", "target_lang" -> IndexTranslatePromptPolicy.languageName(settings.targetLang)
                else -> if (replacesBase) checkNotNull(source) else match.value
            }
        }
        if (replacesBase) return GenericLocalPromptPolicy.contextSection(checkNotNull(source), settings) + instructions
        return "Additional translation instructions:\n$instructions\n\n$basePrompt"
    }

    fun cacheFingerprint(kind: LlmModelKind, settings: Settings, userPrompt: String): String =
        buildString {
            append("managed-model-v2|id=")
            append(settings.localModelId?.takeIf(String::isNotBlank) ?: kind.name)
            append("|context=").append(settings.localLlmContextSize)
            append("|config=").append(settings.runtimeLocalModelConfig?.generationFingerprint().orEmpty())
            append("|user=").append(userPrompt)
        }
}
