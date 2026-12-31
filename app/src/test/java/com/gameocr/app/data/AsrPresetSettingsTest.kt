package com.gameocr.app.data

import com.gameocr.app.asr.asrPresetSummaryLabel
import com.gameocr.app.R
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AsrPresetSettingsTest {
    private val json = Json { encodeDefaults = true }
    private fun preset(settings: Settings, includeAsr: Boolean = true) =
        TranslationPresetCatalog.fromSettings("speech", "Speech", "Speech", settings, includeAsr)

    @Test fun everyEngineAndCloudProviderRoundTripsAndAppliesSpeechPreferences() {
        val choices = listOf(
            Settings(), Settings(asrEngine = AsrEngineKind.ZIPFORMER),
            Settings(asrEngine = AsrEngineKind.WHISPER, asrWhisperVariant = AsrWhisperVariant.BASE),
        ) + AsrCloudProvider.entries.map {
            Settings(asrEngine = AsrEngineKind.PARAFORMER_CLOUD, asrCloudProvider = it)
        }
        choices.forEach { choice ->
            val source = choice.copy(
                asrAudioSource = AsrAudioSource.MICROPHONE, asrTranscriptionOnly = true,
                asrLanguage = AsrLanguage.JA, asrMaxDisplayedRecords = 23,
                asrCloudModel = AsrCloudModel.QWEN_LIVE_TRANSLATE_35,
                asrCloudConnections = AsrCloudConnections(openAiModel = "speech-model",
                    openAiTransport = OpenAiAsrTransport.REALTIME_TRANSCRIPTION,
                    tencentModel = TencentAsrModel.TRANSLATE_STANDARD,
                    volcResource = VolcAsrResource.V2_CONCURRENT),
                asrHints = AsrHintSettings("Course", "Alice\nBob", true, AsrHintMode.KEYWORDS),
                asrSegmentation = AsrSegmentationSettings(http = AsrSegmentDurations(550, 7000)),
            )
            val restored = json.decodeFromString<TranslationPreset>(json.encodeToString(preset(source)))
            val applied = restored.applyTo(Settings())
            assertEquals(AsrPresetSettings.fromSettings(source), AsrPresetSettings.fromSettings(applied))
            assertTrue(TranslationPresetCatalog.matchesSettings(restored, applied))
        }
    }

    @Test fun legacyAndBuiltInPresetsPreserveCurrentSpeechAcrossImportAndNormalization() {
        val legacy = json.decodeFromString<TranslationPreset>("""{"id":"old","name":"Old"}""")
        val cases = listOf(legacy, legacy.copy(bubbleClusterGap = 7),
            legacy.copy(ocrEngine = OcrEngineKind.MANGA_OCR_JA, paddleModelVersion = PaddleModelVersion.V5_MOBILE))
        val current = Settings(asrEngine = AsrEngineKind.WHISPER, asrWhisperVariant = AsrWhisperVariant.BASE,
            asrAudioSource = AsrAudioSource.MICROPHONE, asrTranscriptionOnly = true)
        cases.forEach { source ->
            val normalized = MangaOcrModelPolicy.normalize(MangaOcrAdvancedSettingsPolicy.normalize(source))
            val imported = TranslationPresetTransfer.decodeEncrypted(
                TranslationPresetTransfer.encodeEncrypted(listOf(normalized))).single()
            assertNull(imported.asr)
            assertEquals(AsrPresetSettings.fromSettings(current), AsrPresetSettings.fromSettings(imported.applyTo(current)))
        }
        TranslationPresetCatalog.builtIns().forEach {
            assertNull(it.asr)
            assertEquals(AsrPresetSettings.fromSettings(current), AsrPresetSettings.fromSettings(it.applyTo(current)))
        }
    }

    @Test fun asrChangesAffectNewPresetMatchingButNotLegacyMatching() {
        val current = Settings()
        val saved = preset(current)
        val old = preset(current, includeAsr = false)
        val changes = listOf(
            current.copy(asrEngine = AsrEngineKind.WHISPER),
            current.copy(asrWhisperVariant = AsrWhisperVariant.BASE),
            current.copy(asrAudioSource = AsrAudioSource.MICROPHONE),
            current.copy(asrTranscriptionOnly = true),
            current.copy(asrLanguage = AsrLanguage.EN),
            current.copy(asrHints = AsrHintSettings(prompt = "Names")),
            current.copy(asrSegmentation = AsrSegmentationSettings(http = AsrSegmentDurations(600, 7000))),
            current.copy(asrCloudConnections = AsrCloudConnections(openAiModel = "new-model")),
        )
        changes.forEach { changed ->
            assertFalse(TranslationPresetCatalog.matchesSettings(saved, changed))
            assertTrue(TranslationPresetCatalog.matchesSettings(old, changed))
            assertTrue(TranslationPresetCatalog.matchesHash(old,
                TranslationPresetCatalog.hashForSettings(changed),
                TranslationPresetCatalog.hashForSettings(changed, includeAsr = false)))
        }
        // A cached hash cannot conceal an edited model inside a copied preset.
        assertFalse(TranslationPresetCatalog.matchesSettings(saved.copy(asr = saved.asr!!.copy(engine = AsrEngineKind.WHISPER)), current))
    }

    @Test fun speechCredentialsAndEndpointsStayLocalAndAreNeverReplacedByPresetApplication() {
        val source = Settings(asrEngine = AsrEngineKind.PARAFORMER_CLOUD,
            asrCloudProvider = AsrCloudProvider.OPENAI_COMPATIBLE,
            asrDashScopeApiKey = "aliyun-secret", tencentSecretId = "tencent-id", tencentSecretKey = "tencent-secret",
            asrCloudConnections = AsrCloudConnections(openAiBaseUrl = "https://private.test/v1",
                openAiApiKey = "openai-secret", volcApiKey = "volc-secret", tencentAppId = "app-secret",
                glmApiKey = "legacy-secret", openAiModel = "speech-model"))
        val saved = preset(source)
        val destination = source.copy(asrDashScopeApiKey = "other-key",
            asrCloudConnections = source.asrCloudConnections.copy(openAiBaseUrl = "https://other.test/v1", openAiApiKey = "other-secret"))
        val applied = saved.applyTo(destination)
        assertEquals(destination.asrCloudConnections, applied.asrCloudConnections)
        assertEquals(destination.asrDashScopeApiKey, applied.asrDashScopeApiKey)
        assertEquals(destination.tencentSecretKey, applied.tencentSecretKey)
        val restored = TranslationPresetTransfer.decodeEncrypted(TranslationPresetTransfer.encodeEncrypted(listOf(saved))).single()
        val portable = SettingsBundleTransfer.portableSettings(source.copy(translationPresets = listOf(saved)))
        for (exported in listOf(json.encodeToString(restored), json.encodeToString(portable))) {
            listOf("aliyun-secret", "tencent-id", "tencent-secret", "openai-secret", "volc-secret", "app-secret", "legacy-secret", "private.test").forEach {
                assertFalse(it, exported.contains(it))
            }
        }
        assertEquals(saved.asr, restored.asr)
        assertTrue(TranslationPresetCatalog.matchesSettings(saved, destination))
    }

    @Test fun summaryIsSharedAcrossEnginesAndFallsBackForLegacyOrEmptyModels() {
        val base = AsrPresetSettings()
        val cases = listOf(
            base to "SenseVoice",
            base.copy(engine = AsrEngineKind.ZIPFORMER) to "Zipformer",
            base.copy(engine = AsrEngineKind.WHISPER) to "Whisper tiny",
            base.copy(engine = AsrEngineKind.WHISPER, whisperVariant = AsrWhisperVariant.BASE) to "Whisper base",
        )
        cases.forEach { (speech, expected) -> assertEquals(expected, asrPresetSummaryLabel(speech) { error("No label needed") }) }
        val cloud = base.copy(engine = AsrEngineKind.PARAFORMER_CLOUD)
        assertEquals(AsrCloudModel.PARAFORMER.modelId, asrPresetSummaryLabel(cloud) { error("No label needed") })
        assertEquals(TencentAsrModel.GENERAL.modelId, asrPresetSummaryLabel(cloud.copy(cloudProvider = AsrCloudProvider.TENCENT)) { error("No label needed") })
        assertEquals("Volcengine", asrPresetSummaryLabel(cloud.copy(cloudProvider = AsrCloudProvider.VOLCENGINE)) { assertEquals(R.string.settings_engine_volc, it); "Volcengine" })
        val openAi = cloud.copy(cloudProvider = AsrCloudProvider.OPENAI_COMPATIBLE)
        assertEquals("OpenAI-compatible", asrPresetSummaryLabel(openAi) { assertEquals(R.string.settings_asr_openai, it); "OpenAI-compatible" })
        assertEquals("model", asrPresetSummaryLabel(openAi.copy(openAiModel = " model ")) { error("No label needed") })
    }

    @Test fun normalizationClampsLimitsAndMakesVocabularyOrderIrrelevant() {
        val raw = AsrPresetSettings(maxDisplayedRecords = -1,
            segmentation = AsrSegmentationSettings(http = AsrSegmentDurations(0, 100_000)))
        val applied = raw.applyTo(Settings())
        assertEquals(AsrDisplayPolicy.MIN_RECORDS, applied.asrMaxDisplayedRecords)
        assertEquals(AsrSegmentDurations(200, 15000), applied.asrSegmentation.http)
        val a = Settings(asrHints = AsrHintSettings(vocabularyIds = linkedMapOf("b" to "2", "a" to "1")))
        val b = a.copy(asrHints = a.asrHints.copy(vocabularyIds = linkedMapOf("a" to "1", "b" to "2")))
        assertEquals(TranslationPresetCatalog.hashForSettings(a), TranslationPresetCatalog.hashForSettings(b))
    }
}
