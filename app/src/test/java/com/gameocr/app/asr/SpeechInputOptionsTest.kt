package com.gameocr.app.asr

import com.gameocr.app.data.*
import com.gameocr.app.service.SpeechModePolicy
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class SpeechInputOptionsTest {
    @Test fun oldSettingsKeepPlaybackAndTranslationAndNewOptionsRoundTrip() {
        val defaults = SettingsFieldPolicy.decodePortable(JsonObject(emptyMap())).settings
        assertEquals(AsrAudioSource.SYSTEM_AUDIO, defaults.asrAudioSource)
        assertFalse(defaults.asrTranscriptionOnly)
        for (source in AsrAudioSource.entries) for (only in listOf(false, true)) {
            val original = defaults.copy(asrAudioSource = source, asrTranscriptionOnly = only)
            val imported = SettingsFieldPolicy.decodePortable(SettingsFieldPolicy.encodePortable(original)).settings
            val applied = SettingsFieldPolicy.applyPortable(defaults, imported)
            assertEquals(source, applied.asrAudioSource)
            assertEquals(only, applied.asrTranscriptionOnly)
        }
    }

    @Test fun microphoneAlwaysUsesVisiblePermissionHostAndNeverRequestsProjection() {
        for (granted in listOf(false, true)) for (projection in listOf(false, true)) {
            assertEquals(SpeechCaptureConsent(true, false),
                SpeechCapturePolicy.consent(AsrAudioSource.MICROPHONE, granted, projection))
            assertEquals(SpeechCaptureConsent(!granted || !projection, !projection),
                SpeechCapturePolicy.consent(AsrAudioSource.SYSTEM_AUDIO, granted, projection))
        }
    }

    @Test fun speechTranslationModelsRemainUnchangedAndNeverEnableTranscriptionOnly() {
        val base = Settings(asrEngine = AsrEngineKind.PARAFORMER_CLOUD, asrTranscriptionOnly = true)
        for (model in AsrCloudModel.entries) {
            val settings = base.copy(asrCloudProvider = AsrCloudProvider.ALIYUN, asrCloudModel = model)
            assertEquals(!model.translatesSpeech, AsrTranscriptionPolicy.enabled(settings))
            assertEquals(model, settings.asrCloudModel)
        }
        for (model in TencentAsrModel.entries) {
            val settings = base.copy(asrCloudProvider = AsrCloudProvider.TENCENT,
                asrCloudConnections = AsrCloudConnections(tencentModel = model))
            assertEquals(!model.translatesSpeech, AsrTranscriptionPolicy.enabled(settings))
            assertEquals(model, settings.asrCloudConnections.tencentModel)
        }
        for (engine in AsrEngineKind.entries.filterNot { it.isCloud }) {
            assertTrue(AsrTranscriptionPolicy.enabled(base.copy(asrEngine = engine,
                asrCloudModel = AsrCloudModel.QWEN_LIVE_TRANSLATE_38)))
        }
        for (provider in listOf(AsrCloudProvider.OPENAI_COMPATIBLE, AsrCloudProvider.VOLCENGINE)) {
            assertTrue(AsrTranscriptionPolicy.enabled(base.copy(asrCloudProvider = provider)))
        }
    }

    @Test fun changingSourceOrTranslationModeInvalidatesRunningSession() {
        val base = Settings()
        assertNotEquals(SpeechModePolicy.sessionKey(base),
            SpeechModePolicy.sessionKey(base.copy(asrAudioSource = AsrAudioSource.MICROPHONE)))
        assertNotEquals(SpeechModePolicy.sessionKey(base),
            SpeechModePolicy.sessionKey(base.copy(asrTranscriptionOnly = true)))
        val native = base.copy(asrEngine = AsrEngineKind.PARAFORMER_CLOUD,
            asrCloudModel = AsrCloudModel.QWEN_LIVE_TRANSLATE_38)
        assertEquals(SpeechModePolicy.sessionKey(native),
            SpeechModePolicy.sessionKey(native.copy(asrTranscriptionOnly = true)))
    }
}
