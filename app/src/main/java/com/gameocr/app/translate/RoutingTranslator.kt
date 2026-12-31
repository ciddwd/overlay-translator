package com.gameocr.app.translate

import android.graphics.Bitmap
import android.os.SystemClock
import com.gameocr.app.data.Settings
import com.gameocr.app.data.TranslatorEngine
import com.gameocr.app.textprocessing.BuiltinEncoding
import com.gameocr.app.data.resolveOpenAiProvider
import com.gameocr.app.glossary.TranslationContextResolver
import com.gameocr.app.llm.LlamaEngineHolder
import com.gameocr.app.llm.LocalModelCatalog
import com.gameocr.app.llm.LlmModelKind
import com.gameocr.app.ocr.OcrPerfTrace
import com.gameocr.app.ocr.TextBlock
import com.gameocr.app.ocr.measure
import com.gameocr.app.textprocessing.ProcessingSnapshot
import com.gameocr.app.textprocessing.TextProcessor
import com.gameocr.app.util.RuntimePerformanceDiagnostics
import com.gameocr.app.util.RuntimePerformanceKeyPolicy
import com.gameocr.app.util.RuntimePerformanceStage
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import timber.log.Timber

/** 按 [Settings.translatorEngine] 路由到用户选择的翻译引擎。 */
@Singleton
class RoutingTranslator @Inject constructor(
    private val openAi: OpenAiTranslator,
    private val anthropic: AnthropicTranslator,
    private val deepl: DeepLTranslator,
    private val niuTrans: NiuTransTranslator,
    private val youdaoPicTrans: YoudaoPicTransTranslator,
    private val google: GoogleTranslator,
    private val googleMlKit: MlKitOnDeviceTranslator,
    private val volc: VolcTranslator,
    private val baiduFanyi: BaiduFanyiTranslator,
    private val tencent: TencentTranslator,
    private val sakura: SakuraGalTranslator,
    private val hyMt2: HyMt2Translator,
    private val indexTranslate: IndexTranslateTranslator,
    private val genericLocal: GenericLocalTranslator,
    private val llamaEngineHolder: LlamaEngineHolder,
    private val modelCatalog: LocalModelCatalog,
    private val translationContextResolver: TranslationContextResolver,
    private val translationMemory: TranslationMemoryService,
    private val performanceDiagnostics: RuntimePerformanceDiagnostics,
    private val recentSourceText: RecentSourceText,
    private val textProcessor: TextProcessor,
) : Translator {
    private suspend fun processingFor(settings: Settings): ProcessingSnapshot =
        settings.runtimeTextProcessingSnapshot ?: textProcessor.snapshot(
            allowEncoding = settings.translatorEngine == TranslatorEngine.OPENAI ||
                settings.translatorEngine == TranslatorEngine.ANTHROPIC,
        )

    internal suspend fun pinTextProcessing(settings: Settings): Settings =
        settings.copy(runtimeTextProcessingSnapshot = processingFor(settings))

    override suspend fun translate(source: String, settings: Settings): String? {
        recentSourceText.record(listOf(source))
        performanceDiagnostics.beginTranslation()
        translationMemory.recall(source, settings)?.let { memory ->
            return normalizePlain(memory.correctedTranslation, settings)
        }
        val processing = processingFor(settings)
        var normalizationSettings = settings
        return TranslationTextProcessingSteps.translateSingle(
            source = source,
            snapshot = processing,
            normalize = { raw ->
                normalizeText(text = raw, settings = normalizationSettings, stage = "translate") ?: raw
            },
            passthrough = { input ->
                shouldPassthroughNumericTranslation(input).also { passthrough ->
                    if (passthrough) logNumericPassthrough(stage = "translate", count = 1, total = 1)
                }
            },
        ) { input ->
            val enriched = translationContextResolver.enrich(input, localModelSnapshot(processing.requestSettings(settings).resolveOpenAiProvider()))
            normalizationSettings = enriched
            val startedAt = SystemClock.elapsedRealtime()
            val translated = engineFor(enriched).translate(input, enriched)
            performanceDiagnostics.observe(
                stage = RuntimePerformanceStage.TRANSLATION,
                operationKey = RuntimePerformanceKeyPolicy.text(
                    operation = "${enriched.translatorEngine.name}/${enriched.translationContextMode.name}/single",
                    itemCount = 1,
                    characterCount = input.length,
                ),
                elapsedMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L),
            )
            translated
        }
    }

    override fun translateStream(source: String, settings: Settings): Flow<String> =
        flow {
            val trace = coroutineContext[TranslationProcessingTrace]
            performanceDiagnostics.beginTranslation()
            translationMemory.recall(source, settings)?.let { memory ->
                emit(normalizePlain(memory.correctedTranslation, settings))
                return@flow
            }
            val processing = processingFor(settings)
            val input = processing.preProcess(source)
            trace?.recordSource(input)
            if (TranslationTextProcessingSteps.clearedByPreProcessing(source, input)) {
                emit("")
                return@flow
            }
            if (shouldPassthroughNumericTranslation(input)) {
                logNumericPassthrough(stage = "stream", count = 1, total = 1)
                val normalized = normalizePlain(input, settings)
                trace?.recordOutput(normalized)
                emit(processing.postProcess(normalized))
                return@flow
            }
            val enriched = translationContextResolver.enrich(input, localModelSnapshot(processing.requestSettings(settings).resolveOpenAiProvider()))
            val startedAt = SystemClock.elapsedRealtime()
            var completed = false
            try {
                // Each cumulative partial is normalized and then post-processed, so the text on
                // screen always matches what the finished translation will show.
                emitAll(
                    engineFor(enriched).translateStream(input, enriched)
                        .map { partial ->
                            val normalized = normalizePlain(partial, settings)
                            trace?.recordOutput(normalized)
                            processing.postProcess(normalized)
                        }
                )
                completed = true
            } finally {
                if (completed) {
                    performanceDiagnostics.observe(
                        stage = RuntimePerformanceStage.TRANSLATION,
                        operationKey = RuntimePerformanceKeyPolicy.text(
                            operation = "${enriched.translatorEngine.name}/${enriched.translationContextMode.name}/stream",
                            itemCount = 1,
                            characterCount = input.length,
                        ),
                        elapsedMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L),
                    )
                }
            }
        }

    /** RoutingTranslator 把 prefersBatch 直接转发到当前 settings 选中的引擎。 */
    override val prefersBatch: Boolean
        get() = false // 不能静态判断；调用方应该用 [prefersBatchFor]

    fun prefersBatchFor(settings: Settings): Boolean {
        val engine = engineFor(settings)
        return if (engine === niuTrans) niuTrans.prefersBatch(settings) else engine.prefersBatch
    }

    fun supportsStructuredContextBatchFor(settings: Settings): Boolean =
        engineFor(settings).supportsStructuredContextBatch

    override fun handlesTranslationFailureRetry(settings: Settings): Boolean =
        engineFor(settings).handlesTranslationFailureRetry(settings)

    suspend fun downloadMlKitLanguagePair(sourceLang: String, targetLang: String, timeoutSeconds: Int) {
        googleMlKit.ensureLanguagePairModelsDownloaded(sourceLang, targetLang, timeoutSeconds)
    }

    suspend fun areMlKitLanguagePairModelsDownloaded(
        sourceLang: String,
        targetLang: String,
    ): Boolean = googleMlKit.areLanguagePairModelsDownloaded(sourceLang, targetLang)

    suspend fun getMissingMlKitLanguageModels(
        sourceLang: String,
        targetLang: String,
    ): Set<String> = googleMlKit.getMissingLanguageModels(sourceLang, targetLang)

    suspend fun getDownloadedMlKitLanguageModels(): Set<String> =
        googleMlKit.getDownloadedLanguageModels()

    suspend fun deleteMlKitSourceLanguageModel(sourceLang: String, targetLang: String) =
        googleMlKit.deleteSourceLanguageModel(sourceLang, targetLang)

    internal suspend fun benchmarkLocalModel(
        settings: Settings, progress: (Int, Int) -> Unit, stage: (String) -> Unit,
    ): LocalBenchmarkResult {
        val snapshot = localModelSnapshot(settings).copy(
            developerOptionsEnabled = true, disableTranslationCache = true, translationMemoryEnabled = false,
        )
        // Never route benchmark samples through a network fallback.
        val local = engineFor(snapshot) as? LocalLlamaTranslator ?: error("Local model unavailable")
        check(local.isPrewarmModelInstalled(snapshot))
        val id = when (snapshot.translatorEngine) {
            TranslatorEngine.LOCAL_SAKURA -> LocalModelCatalog.builtInId(LlmModelKind.SAKURA_1_5B_Q4)
            TranslatorEngine.LOCAL_GGUF -> requireNotNull(snapshot.localModelId)
            else -> error("Unsupported setup model")
        }
        try {
            return runLocalBenchmark(id, snapshot, local, progress, stage).also {
                stage("restoring bestTG=${it.best.generationThreads} bestPP=${it.best.promptThreads} medianMs=${it.medianMs}")
            }
        } finally {
            // A cancelled test must not leave the last candidate active in a warm engine.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                llamaEngineHolder.applyManagedConfiguration(id)
            }
        }
    }

    internal suspend fun applyBenchmark(result: LocalBenchmarkResult) {
        // The next request reads the saved pair and updates the warm engine without reloading.
        modelCatalog.applyMeasuredThreads(result.id, result.original, result.best)
    }

    internal suspend fun prewarmLocalModel(settings: Settings): LocalLlmPrewarmResult {
        val snapshot = localModelSnapshot(settings)
        val local = engineFor(snapshot) as? LocalLlamaTranslator
        val installed = local?.isPrewarmModelInstalled(snapshot) == true
        val decision = LocalLlmPrewarmPolicy.decide(
            routedToLocalModel = local != null,
            modelInstalled = installed,
        )
        if (decision == LocalLlmPrewarmDecision.PREWARM) {
            checkNotNull(local).prewarm(snapshot)
        }
        return LocalLlmPrewarmResult(
            decision = decision,
            modelKind = local?.prewarmModelKind?.name,
        )
    }

    override suspend fun translateBatch(
        sources: List<String>,
        settings: Settings,
    ): List<String?> = translateBatchIncremental(sources, settings) { }

    override suspend fun translateBatchIncremental(
        sources: List<String>,
        settings: Settings,
        onUpdate: (BatchTranslationUpdate) -> Unit,
    ): List<String?> = translateBatchInternal(sources, settings, onUpdate)

    /** Gallery treats a blank engine response as missing, while a rule may intentionally clear it. */
    internal suspend fun translateGalleryBatch(sources: List<String>, settings: Settings): List<String?> =
        translateBatchInternal(sources, settings, {}, acceptBlankEngineText = false)

    private suspend fun translateBatchInternal(
        sources: List<String>,
        settings: Settings,
        onUpdate: (BatchTranslationUpdate) -> Unit,
        acceptBlankEngineText: Boolean = true,
    ): List<String?> {
        if (sources.isEmpty()) return emptyList()
        recentSourceText.record(sources)
        performanceDiagnostics.beginTranslation()
        val selectedEngine = engineFor(settings)
        val promptScope = selectedEngine.batchPromptScope(settings)
        Timber.tag("TranslationBatch").i(
            "route engine=%s contextMode=%s promptScope=%s sources=%d",
            settings.translatorEngine.name,
            settings.translationContextMode.name,
            promptScope.name,
            sources.size,
        )
        if (promptScope == BatchPromptScope.SHARED_PAGE) {
            return translateFullContextBatch(sources, settings, onUpdate, acceptBlankEngineText)
        }
        val memoryMatches = translationMemory.recallBatch(sources, settings)
        val mergedResults = MutableList<String?>(sources.size) { null }
        val pendingIndexes = mutableListOf<Int>()
        val pendingSources = mutableListOf<String>()
        sources.forEachIndexed { index, source ->
            val memory = memoryMatches.getOrNull(index)
            if (memory == null) {
                pendingIndexes += index
                pendingSources += source
            } else {
                val recalled = normalizePlain(memory.correctedTranslation, settings)
                mergedResults[index] = recalled
                onUpdate(BatchTranslationUpdate(index = index, text = recalled, elapsedMs = 0L))
            }
        }
        if (pendingSources.isEmpty()) return mergedResults

        val processing = processingFor(settings)
        val trace = coroutineContext[TranslationProcessingTrace]
        val processedPending = processing.preProcessAll(pendingSources)
        val engineIndexes = mutableListOf<Int>()
        val engineSources = mutableListOf<String>()
        processedPending.forEachIndexed { pendingIndex, input ->
            val originalIndex = pendingIndexes[pendingIndex]
            trace?.recordSource(input, originalIndex)
            if (TranslationTextProcessingSteps.clearedByPreProcessing(pendingSources[pendingIndex], input)) {
                mergedResults[originalIndex] = ""
                onUpdate(BatchTranslationUpdate(index = originalIndex, text = "", elapsedMs = 0L))
            } else {
                engineIndexes += originalIndex
                engineSources += input
            }
        }
        if (engineSources.isEmpty()) return mergedResults

        val passthroughPlan = planNumericTranslationPassthrough(engineSources)
        if (passthroughPlan.passthroughUpdates.isNotEmpty()) {
            logNumericPassthrough(
                stage = "batch",
                count = passthroughPlan.passthroughUpdates.size,
                total = sources.size,
            )
            passthroughPlan.passthroughUpdates.forEach { update ->
                val originalIndex = engineIndexes.getOrNull(update.index) ?: return@forEach
                update.text?.let { trace?.recordBatchOutput(originalIndex, it) }
                val text = update.text?.let { processing.postProcess(it) }
                mergedResults[originalIndex] = text
                onUpdate(update.copy(index = originalIndex, text = text))
            }
        }
        if (passthroughPlan.translatableSources.isEmpty()) {
            return mergedResults
        }

        val enriched = translationContextResolver.enrich(
            passthroughPlan.translatableSources.joinToString("\n"),
            localModelSnapshot(processing.requestSettings(settings).resolveOpenAiProvider()),
        )
        val processedResults = coroutineScope {
            val updates = PostProcessedBatchUpdates(this, processing, onUpdate)
            val rawResults = try {
                engineFor(enriched).translateBatchIncremental(
                    passthroughPlan.translatableSources,
                    enriched,
                ) { update ->
                    passthroughPlan.originalIndexFor(update.index)?.let { engineIndex ->
                        engineIndexes.getOrNull(engineIndex)?.let { originalIndex ->
                            updates.dispatch(
                                update.copy(
                                    index = originalIndex,
                                    text = update.text.engineText(acceptBlankEngineText)
                                        ?.let { normalizePlain(it, enriched) },
                                )
                            )
                        }
                    }
                }
            } finally {
                updates.close()
            }
            val normalized = normalizeBatch(
                texts = rawResults.map { it.engineText(acceptBlankEngineText) },
                settings = enriched,
                stage = "batch"
            )
            updates.finish(normalized.take(passthroughPlan.translatableIndexes.size)) { index ->
                engineIndexes[passthroughPlan.translatableIndexes[index]]
            }
        }
        passthroughPlan.translatableIndexes.forEachIndexed { index, engineIndex ->
            mergedResults[engineIndexes[engineIndex]] = processedResults.getOrNull(index)
        }
        return mergedResults
    }

    private suspend fun translateFullContextBatch(
        sources: List<String>,
        settings: Settings,
        onUpdate: (BatchTranslationUpdate) -> Unit,
        acceptBlankEngineText: Boolean,
    ): List<String?> {
        val perf = coroutineContext[OcrPerfTrace]
        val memoryMatches = perf.measure("translation.router.memoryRecall") {
            translationMemory.recallBatch(sources, settings)
        }
        val overrides = MutableList<String?>(sources.size) { null }
        memoryMatches.forEachIndexed { index, memory ->
            if (memory != null) {
                overrides[index] = normalizePlain(memory.correctedTranslation, settings)
            }
        }

        // The whole page goes to the engine, so every source is pre-processed; memory hits
        // still keep their corrected translation.
        val processing = perf.measure("translation.router.loadProcessing") { processingFor(settings) }
        val trace = coroutineContext[TranslationProcessingTrace]
        val inputs = perf.measure("translation.router.preProcess") { processing.preProcessAll(sources) }
        var passthroughCount = 0
        sources.forEachIndexed { index, source ->
            if (overrides[index] != null) return@forEachIndexed
            val input = inputs[index]
            trace?.recordSource(input, index)
            if (TranslationTextProcessingSteps.clearedByPreProcessing(source, input)) {
                overrides[index] = ""
            } else if (shouldPassthroughNumericTranslation(input)) {
                trace?.recordBatchOutput(index, input)
                overrides[index] = processing.postProcess(input)
                passthroughCount += 1
            }
        }
        if (passthroughCount > 0) {
            logNumericPassthrough(
                stage = "full-context-batch",
                count = passthroughCount,
                total = sources.size,
            )
        }

        val results = MutableList<String?>(sources.size) { null }
        val progress = BatchTranslationProgressState(sources.size)
        overrides.forEachIndexed { index, text ->
            if (text != null && progress.accept(index)) {
                results[index] = text
                onUpdate(BatchTranslationUpdate(index = index, text = text, elapsedMs = 0L))
            }
        }
        if (overrides.all { it != null }) return results

        val enriched = perf.measure("translation.router.enrichContext") {
            translationContextResolver.enrich(inputs.joinToString("\n"), localModelSnapshot(processing.requestSettings(settings).resolveOpenAiProvider()))
        }
        val processedResults = coroutineScope {
            val updates = PostProcessedBatchUpdates(this, processing, onUpdate)
            val rawResults = try {
                perf?.mark("translation.router.engineStart")
                engineFor(enriched).translateBatchIncremental(
                    sources = inputs,
                    settings = enriched,
                ) { update ->
                    val index = update.index
                    if (index !in sources.indices) return@translateBatchIncremental
                    if (update.provisional) {
                        // Display-only preview: it never takes the item's slot, so the validated
                        // final update for the same index is still accepted afterwards.
                        if (progress.isEmitted(index)) return@translateBatchIncremental
                        val previewText = update.text.engineText(acceptBlankEngineText)
                            ?.let { normalizePlain(it, enriched) }
                            ?.takeIf(String::isNotBlank)
                            ?: return@translateBatchIncremental
                        updates.dispatch(update.copy(text = previewText))
                        return@translateBatchIncremental
                    }
                    if (!progress.accept(index)) return@translateBatchIncremental
                    val normalizedUpdate = perf.measure("translation.router[$index].normalize") {
                        update.copy(text = update.text.engineText(acceptBlankEngineText)
                            ?.let { normalizePlain(it, enriched) })
                    }
                    updates.dispatch(normalizedUpdate)
                }
            } finally {
                updates.close()
            }
            val normalized = normalizeBatch(
                texts = sources.indices.map { index ->
                    if (overrides[index] != null) null else rawResults.getOrNull(index).engineText(acceptBlankEngineText)
                },
                settings = enriched,
                stage = "full-context-batch",
            )
            updates.finish(normalized)
        }
        sources.indices.forEach { index ->
            val text = overrides[index] ?: processedResults.getOrNull(index)
            results[index] = text
            if (progress.accept(index)) {
                onUpdate(BatchTranslationUpdate(index = index, text = text))
            }
        }
        return results
    }

    private fun String?.engineText(acceptBlank: Boolean): String? =
        if (acceptBlank) this else this?.takeIf(String::isNotBlank)

    override suspend fun testConnection(settings: Settings): TestResult {
        val snapshot = localModelSnapshot(settings.resolveOpenAiProvider())
        return engineFor(snapshot).testConnection(snapshot)
    }

    /** A null result means the configured translation engine has no model catalog. */
    internal suspend fun fetchModelIds(settings: Settings): List<String>? =
        when (settings.translatorEngine) {
            TranslatorEngine.OPENAI -> openAi.fetchModelIds(settings.resolveOpenAiProvider())
            TranslatorEngine.ANTHROPIC -> anthropic.fetchModelIds(settings)
            else -> null
        }

    override val isEndToEnd: Boolean get() = false
    /** RoutingTranslator 的 isEndToEnd 不能静态判，调用方应用 [isEndToEndFor]。 */
    fun isEndToEndFor(settings: Settings): Boolean = engineFor(settings).isEndToEnd

    override suspend fun ocrAndTranslate(
        bitmap: Bitmap,
        settings: Settings
    ): List<Pair<TextBlock, String>> =
        ocrAndTranslateInternal(bitmap, settings, acceptBlankEngineText = true)
            .map { (block, text) -> block to text.orEmpty() }

    internal suspend fun ocrAndTranslateGallery(
        bitmap: Bitmap,
        settings: Settings,
    ): List<Pair<TextBlock, String?>> =
        ocrAndTranslateInternal(bitmap, settings, acceptBlankEngineText = false)

    private suspend fun ocrAndTranslateInternal(
        bitmap: Bitmap,
        settings: Settings,
        acceptBlankEngineText: Boolean,
    ): List<Pair<TextBlock, String?>> {
        performanceDiagnostics.beginTranslation()
        val normalizedRaw = normalizeOcrTranslations(
            results = engineFor(settings).ocrAndTranslate(bitmap, settings),
            settings = settings
        )
        // The engine reads text from the image itself, so only post-processing applies here.
        val processing = processingFor(settings)
        val memoryMatches = translationMemory.recallBatch(
            sources = normalizedRaw.map { it.first.text },
            settings = settings,
        )
        return normalizedRaw.mapIndexed { index, (block, text) ->
            val memory = memoryMatches.getOrNull(index)
            block to if (memory == null) {
                text.engineText(acceptBlankEngineText)?.let { processing.postProcess(it) }
            } else {
                normalizePlain(memory.correctedTranslation, settings)
            }
        }
    }

    override suspend fun translateWord(source: String, settings: Settings): WordResult? {
        performanceDiagnostics.beginTranslation()
        val enriched = translationContextResolver.enrich(source, localModelSnapshot(settings.resolveOpenAiProvider()))
        return engineFor(enriched).translateWord(source, enriched)
            ?.let { normalizeWordResult(it, enriched) }
    }

    override suspend fun translateWordCompact(source: String, settings: Settings): WordResult? {
        performanceDiagnostics.beginTranslation()
        val enriched = translationContextResolver.enrich(source, localModelSnapshot(settings.resolveOpenAiProvider()))
        return engineFor(enriched).translateWordCompact(source, enriched)
            ?.let { normalizeWordResult(it, enriched) }
    }

    private suspend fun localModelSnapshot(settings: Settings): Settings {
        val kind = when (settings.translatorEngine) {
            TranslatorEngine.LOCAL_SAKURA -> LlmModelKind.SAKURA_1_5B_Q4
            TranslatorEngine.LOCAL_HY_MT2 -> LlmModelKind.HY_MT2_1_8B_Q4_K_M
            TranslatorEngine.LOCAL_INDEX_TRANSLATE -> LlmModelKind.INDEX_TRANSLATE_2B_Q4_K_M
            TranslatorEngine.LOCAL_GGUF -> LlmModelKind.QWEN3_0_6B_Q8_0
            else -> return settings
        }
        val id = if (kind == LlmModelKind.QWEN3_0_6B_Q8_0) settings.localModelId else null
        val managed = id?.let { llamaEngineHolder.managedEntry(it) }
        val config = modelCatalog.config(id ?: LocalModelCatalog.builtInId(kind)).normalized()
        return settings.copy(
            localModelId = id,
            localLlmContextSize = config.contextTokens,
            localLlmMaxNewTokens = config.maxNewTokens,
            // A llama.cpp request gets one attempt. Preserve the setting for online fallback.
            retryFailedTranslation = settings.retryFailedTranslation && engineFor(settings) !is LocalLlamaTranslator,
            runtimeLocalModelConfig = config,
            runtimeLocalModelName = managed?.name ?: kind.displayName,
        )
    }

    private fun normalizeText(text: String?, settings: Settings, stage: String): String? {
        val raw = text ?: return null
        val normalized = normalizePlain(raw, settings)
        if (normalized != raw) {
            logNormalization(stage, settings.targetLang, 1, 1, raw, normalized)
        }
        return normalized
    }

    private fun normalizeBatch(
        texts: List<String?>,
        settings: Settings,
        stage: String,
    ): List<String?> {
        var changed = 0
        var firstBefore: String? = null
        var firstAfter: String? = null
        val normalized = texts.map { raw ->
            if (raw == null) {
                null
            } else {
                val next = normalizePlain(raw, settings)
                if (next != raw) {
                    changed += 1
                    if (firstBefore == null) {
                        firstBefore = raw
                        firstAfter = next
                    }
                }
                next
            }
        }
        if (changed > 0) {
            logNormalization(stage, settings.targetLang, changed, texts.size, firstBefore.orEmpty(), firstAfter.orEmpty())
        }
        return normalized
    }

    private fun normalizeOcrTranslations(
        results: List<Pair<TextBlock, String>>,
        settings: Settings,
    ): List<Pair<TextBlock, String>> {
        var changed = 0
        var firstBefore: String? = null
        var firstAfter: String? = null
        val normalized = results.map { (block, raw) ->
            val next = normalizePlain(raw, settings)
            if (next != raw) {
                changed += 1
                if (firstBefore == null) {
                    firstBefore = raw
                    firstAfter = next
                }
            }
            block to next
        }
        if (changed > 0) {
            logNormalization("ocrAndTranslate", settings.targetLang, changed, results.size, firstBefore.orEmpty(), firstAfter.orEmpty())
        }
        return normalized
    }

    private fun normalizeWordResult(result: WordResult, settings: Settings): WordResult {
        val normalized = result.copy(
            pos = result.pos.map { normalizePlain(it, settings) },
            definitions = result.definitions.map { normalizePlain(it, settings) },
            senses = result.senses.map { sense ->
                sense.copy(
                    definitions = sense.definitions.map { normalizePlain(it, settings) },
                    formNote = normalizePlain(sense.formNote, settings),
                )
            },
            difficultyNotes = result.difficultyNotes.map { normalizePlain(it, settings) },
            examples = result.examples.map { example ->
                example.copy(dst = normalizePlain(example.dst, settings))
            },
            fallbackTranslation = result.fallbackTranslation?.let { normalizePlain(it, settings) }
        )
        if (normalized != result) {
            val before = result.fallbackTranslation ?: result.effectiveDefinitions().firstOrNull().orEmpty()
            val after = normalized.fallbackTranslation ?: normalized.effectiveDefinitions().firstOrNull().orEmpty()
            logNormalization("word", settings.targetLang, 1, 1, before, after)
        }
        return normalized
    }

    private fun normalizePlain(text: String, settings: Settings): String =
        ChineseScriptNormalizer.normalizeForTarget(text, settings.targetLang)

    private fun logNormalization(
        stage: String,
        targetLang: String,
        changed: Int,
        total: Int,
        before: String,
        after: String,
    ) {
        Timber.tag("ZhScript").i(
            "[%s] target=%s script=%s changed=%d/%d before=%s after=%s",
            stage,
            targetLang,
            ChineseScriptNormalizer.targetScriptFor(targetLang),
            changed,
            total,
            preview(before),
            preview(after)
        )
    }

    private fun logNumericPassthrough(stage: String, count: Int, total: Int) {
        Timber.tag("TranslationPolicy").i(
            "numeric passthrough stage=%s count=%d total=%d",
            stage,
            count,
            total,
        )
    }

    private fun preview(text: String): String =
        text.replace('\n', ' ').replace('\r', ' ').take(80)

    private fun engineFor(settings: Settings): Translator = when (settings.translatorEngine) {
        TranslatorEngine.OPENAI -> openAi
        TranslatorEngine.ANTHROPIC -> anthropic
        TranslatorEngine.DEEPL -> deepl
        TranslatorEngine.NIUTRANS -> niuTrans
        TranslatorEngine.YOUDAO_PICTRANS -> youdaoPicTrans
        TranslatorEngine.GOOGLE -> google
        TranslatorEngine.GOOGLE_ML_KIT -> googleMlKit
        TranslatorEngine.VOLC -> volc
        TranslatorEngine.BAIDU_FANYI -> baiduFanyi
        TranslatorEngine.TENCENT -> tencent
        // Sakura is fixed to Japanese -> Simplified Chinese; unsupported pairs fall back to OpenAI-compatible LLM.
        // HY-MT 已从枚举移除（PR 未合主线），软回退目标改为 openAi。
        TranslatorEngine.LOCAL_SAKURA ->
            if (shouldUseLocalSakura(settings.sourceLang, settings.targetLang, llamaEngineHolder.isDeviceCapable())) {
                sakura
            } else {
                openAi
            }
        TranslatorEngine.LOCAL_INDEX_TRANSLATE ->
            if (llamaEngineHolder.isDeviceCapable()) indexTranslate else openAi
        TranslatorEngine.LOCAL_GGUF ->
            if (llamaEngineHolder.isDeviceCapable()) genericLocal else openAi
        TranslatorEngine.LOCAL_HY_MT2 ->
            if (shouldUseLocalHyMt2(llamaEngineHolder.isDeviceCapable())) {
                hyMt2
            } else {
                openAi
            }
    }

    internal companion object {
        fun shouldUseLocalSakura(
            sourceLang: String,
            targetLang: String,
            deviceCapable: Boolean,
        ): Boolean {
            return deviceCapable && supportsSakuraSource(sourceLang) && supportsSakuraTarget(targetLang)
        }

        fun supportsSakuraSource(sourceLang: String): Boolean {
            val normalized = sourceLang.trim().lowercase()
            return normalized == "ja" || normalized.startsWith("ja-")
        }

        fun supportsSakuraTarget(targetLang: String): Boolean {
            return targetLang.trim().equals("zh-CN", ignoreCase = true)
        }

        fun shouldUseLocalHyMt2(deviceCapable: Boolean): Boolean = deviceCapable
    }
}

internal fun ProcessingSnapshot.requestSettings(settings: Settings): Settings {
    val format = when (encoding) {
        BuiltinEncoding.BASE64 -> StructuredSourceEncoding.BASE64_UTF8
        BuiltinEncoding.UNICODE -> StructuredSourceEncoding.UNICODE_ESCAPES
        null -> StructuredSourceEncoding.PLAIN
    }
    val options = settings.openAiRequestOptions
    if (encoding == null && !options.encodeUserTextBase64 && !options.encodeUserTextUnicode) return settings
    val wire = options.withSourceEncoding(format).copy(runtimeSourceTransform = null)
    return settings.copy(openAiRequestOptions = if (encoding == null) wire else wire.copy(
        runtimeSourceTransform = { source ->
            transformSource(source) { OpenAiRequestPolicy.encodeUserText(it, wire) }
        },
    ))
}
