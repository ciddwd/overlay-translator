package com.gameocr.app.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.work.WorkInfo
import com.gameocr.app.asr.AsrModelId
import com.gameocr.app.asr.OpenAiAsrModelTester
import com.gameocr.app.data.PaddleModelVersion
import com.gameocr.app.data.BenchmarkDiagnostics
import com.gameocr.app.llm.LocalModelCatalog
import com.gameocr.app.data.Settings
import com.gameocr.app.data.SettingsRepository
import com.gameocr.app.data.TranslationPresetCatalog
import com.gameocr.app.ui.translationPresetNameExists
import com.gameocr.app.ui.translationPresetShortNameFor
import com.gameocr.app.download.ModelDownloadManager
import com.gameocr.app.download.ModelReadiness
import com.gameocr.app.download.ModelReadinessChecker
import com.gameocr.app.download.ModelDownloadSpec
import com.gameocr.app.llm.LlmModelKind
import com.gameocr.app.translate.RoutingTranslator
import com.gameocr.app.translate.TestResult
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class SetupNameRequired(val existing: List<String>) : Exception()

internal fun setupPreset(settings: Settings, name: String?, initialName: String, builtInName: String): com.gameocr.app.data.TranslationPreset {
    val initialId = "custom_onboarding_initial"
    val presets = TranslationPresetCatalog.all(settings)
    val existing = presets.map { if (TranslationPresetCatalog.isBuiltIn(it.id)) builtInName else it.name }
    val chosen = name?.trim() ?: initialName
    if ((name == null && presets.any { it.id == initialId }) ||
        chosen.isBlank() || translationPresetNameExists(chosen, existing)
    ) throw SetupNameRequired(existing)
    return TranslationPresetCatalog.fromSettings(
        id = if (name == null) initialId else "custom_${java.util.UUID.randomUUID()}",
        name = chosen,
        shortName = translationPresetShortNameFor(chosen),
        settings = settings,
    )
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val routingTranslator: RoutingTranslator,
    private val modelCatalog: LocalModelCatalog,
    private val mangaOcr: dagger.Lazy<com.gameocr.app.ocr.MangaOcrEngine>,
    private val connectionTester: com.gameocr.app.translate.TranslatorConnectionTester,
    private val openAiAsrModelTester: OpenAiAsrModelTester,
    private val modelReadinessChecker: ModelReadinessChecker,
    private val modelDownloadManager: ModelDownloadManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    suspend fun loadDraft(firstRun: Boolean): OnboardingDraft =
        if (firstRun) OnboardingDraft()
        else OnboardingPolicy.fromSettings(
            settingsRepository.get(),
            usageHint = OnboardingPrefs.usage(context),
        )

    suspend fun testCloudConnection(draft: OnboardingDraft): com.gameocr.app.translate.TestResult =
        connectionTester.test(OnboardingPolicy.apply(settingsRepository.get(), draft))

    suspend fun fetchAsrModels(settings: Settings): TestResult =
        openAiAsrModelTester.fetch(settings.asrCloudConnections, settingsRepository.get().apiTimeoutSeconds)

    internal suspend fun save(draft: OnboardingDraft, name: String?, initialName: String, builtInName: String) {
        settingsRepository.saveSetupPreset(
            transform = { current ->
                OnboardingPolicy.apply(
                    settings = current,
                    draft = draft,
                    localLlmSupported = modelReadinessChecker.isLocalLlmSupported(),
                )
            },
            create = { setupPreset(it, name, initialName, builtInName) },
        )
        OnboardingPrefs.rememberUsage(context, draft.usage)
    }

    private val diagnostics = BenchmarkDiagnostics(context)

    private fun benchmarkModel(draft: OnboardingDraft) =
        if (OnboardingPolicy.usesSakuraMangaTranslation(draft)) LlmModelKind.SAKURA_1_5B_Q4
        else OnboardingPolicy.mangaTranslationModel

    internal suspend fun shouldSuggestBenchmark(draft: OnboardingDraft): Boolean = withContext(Dispatchers.IO) {
        if (diagnostics.dismissed()) return@withContext false
        try {
            val config = modelCatalog.config(LocalModelCatalog.builtInId(benchmarkModel(draft)))
            BenchmarkDiagnostics.shouldSuggest(diagnostics.dismissed(), config)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            timber.log.Timber.w("Cannot read benchmark settings: %s", e.javaClass.simpleName)
            false
        }
    }

    internal fun skipBenchmark() = diagnostics.skip()

    internal suspend fun benchmark(draft: OnboardingDraft, progress: (Int, Int) -> Unit) =
        withContext(Dispatchers.IO) {
            val model = benchmarkModel(draft).name
            var phase = "preparing"
            fun record(detail: String) {
                phase = detail
                diagnostics.record("$model $detail")
            }
            try {
                record(phase)
                check(OnboardingPolicy.offersPerformanceTest(draft, isLocalLlmSupported()))
                val settings = OnboardingPolicy.apply(settingsRepository.get(), draft)
                val testManga = OnboardingPolicy.usesJapaneseMangaOcr(draft) && modelReadinessChecker.mangaOcr().ready
                if (testManga) {
                    try {
                        mangaOcr.get().benchmarkThreads { done, total -> progress(done, total * 2) }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // OCR calibration is optional. Keep the previous settings and still tune the LLM.
                        timber.log.Timber.tag("MangaOcrPerf").w("benchmark failed: %s", e.javaClass.simpleName)
                    }
                }
                val result = routingTranslator.benchmarkLocalModel(settings, { done, total ->
                    if (testManga) progress(total + done, total * 2) else progress(done, total)
                }, ::record)
                val pair = "TG=${result.best.generationThreads} PP=${result.best.promptThreads} medianMs=${result.medianMs}"
                record("applying $pair")
                routingTranslator.applyBenchmark(result)
                diagnostics.record("$model applied $pair", applied = true)
                timber.log.Timber.tag("LocalLlmPerf").i("benchmark applied %s %s", model, pair)
            } catch (e: kotlinx.coroutines.CancellationException) {
                record("cancelled during $phase")
                throw e
            } catch (e: Exception) {
                val frame = e.stackTrace.firstOrNull { it.className.startsWith("com.gameocr.") }
                record("failed during $phase ${e.javaClass.simpleName} at $frame")
                timber.log.Timber.tag("LocalLlmPerf").w("benchmark %s %s", model, phase)
                throw e
            }
        }

    suspend fun downloadMlKitLanguagePair(sourceLang: String, targetLang: String) {
        routingTranslator.downloadMlKitLanguagePair(
            sourceLang, targetLang, settingsRepository.get().apiTimeoutSeconds,
        )
    }

    suspend fun isSpeechModelInstalled(model: AsrModelId): Boolean = withContext(Dispatchers.IO) {
        modelReadinessChecker.asr(model).ready
    }

    suspend fun downloadSpeechModel(
        model: AsrModelId,
        onWorkInfo: (WorkInfo) -> Unit,
    ) {
        modelDownloadManager.enqueueAndAwait(
            listOf(ModelDownloadSpec.asr(model)),
            onProgress = {},
            onWorkInfo = onWorkInfo,
        )
    }

    fun recommendedModelsReadiness(draft: OnboardingDraft): RecommendedModelsReadiness {
        val paddleVersion = OnboardingPolicy.recommendedPaddleModelVersion(draft)
            ?.takeIf { OnboardingPolicy.shouldRecommendPaddleOcr(draft) }
        val includeHyMt3 = modelReadinessChecker.isLocalLlmSupported() &&
            OnboardingPolicy.usesHyMt3MangaTranslation(draft)
        return RecommendedModelsReadiness(
            paddleVersion = paddleVersion,
            paddle = paddleVersion?.let(modelReadinessChecker::paddle),
            hyMt3 = if (includeHyMt3) {
                modelReadinessChecker.llm(OnboardingPolicy.mangaTranslationModel)
            } else {
                null
            },
        )
    }

    suspend fun downloadMissingRecommendedModels(
        draft: OnboardingDraft,
        onWorkInfo: (androidx.work.WorkInfo) -> Unit = {},
        onProgress: (String) -> Unit,
    ) {
        val specs = recommendedModelsDownloadSpecs(recommendedModelsReadiness(draft))
        if (specs.isNotEmpty()) {
            modelDownloadManager.enqueueIndependentlyAndAwait(specs, onProgress, onWorkInfo = onWorkInfo)
        }
    }

    suspend fun missingMlKitLanguageModels(
        sourceLang: String,
        targetLang: String,
    ): Set<String> = routingTranslator.getMissingMlKitLanguageModels(sourceLang, targetLang)

    fun mangaOfflineModelReadiness(includeSakura: Boolean): MangaOfflineModelReadiness =
        MangaOfflineModelReadiness(
            paddle = modelReadinessChecker.paddle(PaddleModelVersion.V6_SMALL),
            mangaOcr = modelReadinessChecker.mangaOcr(),
            sakura = if (includeSakura) {
                modelReadinessChecker.llm(LlmModelKind.SAKURA_1_5B_Q4)
            } else {
                null
            },
        )

    fun isLocalLlmSupported(): Boolean = modelReadinessChecker.isLocalLlmSupported()

    suspend fun downloadMissingMangaOfflineModels(
        includeSakura: Boolean,
        onWorkInfo: (androidx.work.WorkInfo) -> Unit = {},
        onProgress: (String) -> Unit,
    ) {
        val specs = mangaOfflineDownloadSpecs(mangaOfflineModelReadiness(includeSakura))
        if (specs.isNotEmpty()) {
            modelDownloadManager.enqueueIndependentlyAndAwait(specs, onProgress, onWorkInfo = onWorkInfo)
        }
    }

}

data class RecommendedModelsReadiness(
    val paddleVersion: PaddleModelVersion?,
    val paddle: ModelReadiness?,
    val hyMt3: ModelReadiness?,
) {
    val paddleReady: Boolean
        get() = paddle?.ready != false

    val includeHyMt3: Boolean
        get() = hyMt3 != null

    val hyMt3Ready: Boolean
        get() = hyMt3?.ready != false

    val hyMt3Supported: Boolean
        get() = hyMt3?.supported != false

    val allReady: Boolean
        get() = paddleReady && hyMt3Ready

    val hasDownloadableModels: Boolean
        get() = listOfNotNull(paddle, hyMt3).any(ModelReadiness::downloadable)

    /** Hy-MT3 is required when recommended. A standalone OCR download may be skipped. */
    val requiredModelsReady: Boolean
        get() = !includeHyMt3 || hyMt3Ready
}

data class MangaOfflineModelReadiness(
    val paddle: ModelReadiness,
    val mangaOcr: ModelReadiness,
    val sakura: ModelReadiness?,
) {
    val paddleReady: Boolean
        get() = paddle.ready

    val mangaOcrReady: Boolean
        get() = mangaOcr.ready

    val includeSakura: Boolean
        get() = sakura != null

    val sakuraReady: Boolean
        get() = sakura?.ready != false

    val sakuraSupported: Boolean
        get() = sakura?.supported != false

    val ocrReady: Boolean
        get() = paddleReady && mangaOcrReady

    val allReady: Boolean
        get() = ocrReady && (!includeSakura || sakuraReady)

    val hasDownloadableModels: Boolean
        get() = listOfNotNull(paddle, mangaOcr, sakura).any(ModelReadiness::downloadable)
}

internal fun mangaOfflineDownloadSpecs(
    readiness: MangaOfflineModelReadiness,
): List<ModelDownloadSpec> = buildList {
    if (readiness.paddle.downloadable) {
        add(readiness.paddle.spec)
    }
    if (readiness.mangaOcr.downloadable) {
        add(readiness.mangaOcr.spec)
    }
    if (readiness.sakura?.downloadable == true) {
        add(readiness.sakura.spec)
    }
}

internal fun recommendedModelsDownloadSpecs(
    readiness: RecommendedModelsReadiness,
): List<ModelDownloadSpec> = buildList {
    if (readiness.paddle?.downloadable == true) {
        add(readiness.paddle.spec)
    }
    if (readiness.hyMt3?.downloadable == true) {
        add(readiness.hyMt3.spec)
    }
}
