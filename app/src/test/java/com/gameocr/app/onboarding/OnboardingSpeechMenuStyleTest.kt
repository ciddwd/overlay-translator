package com.gameocr.app.onboarding

import com.gameocr.app.asr.AsrModelId
import com.gameocr.app.data.AsrAudioSource
import com.gameocr.app.data.AsrCloudProvider
import com.gameocr.app.data.AsrEngineKind
import com.gameocr.app.data.AsrLanguage
import com.gameocr.app.data.AsrWhisperVariant
import com.gameocr.app.data.Settings
import com.gameocr.app.overlay.FloatingQuickPanelPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingSpeechMenuStyleTest {

    @Test fun newDraftKeepsTodaysDefaults() {
        val draft = OnboardingDraft()
        assertEquals(OnboardingSpeechChoice.ON_DEVICE, draft.speechChoice)
        assertEquals(AsrAudioSource.SYSTEM_AUDIO, draft.speechAudioSource)
        assertNull("first-run setup leaves the menu style unselected", draft.menuStyle)
        assertEquals(OnboardingMenuStyle.ARC_MENU, draft.effectiveMenuStyle)

        val applied = OnboardingPolicy.apply(Settings(), draft)
        assertEquals(AsrEngineKind.SENSE_VOICE, applied.asrEngine)
        assertEquals(AsrAudioSource.SYSTEM_AUDIO, applied.asrAudioSource)
        assertFalse(applied.quickPanelEnabled)
    }

    @Test fun speechChoicesMapToSettings_tableDriven() {
        data class Case(
            val name: String,
            val current: Settings,
            val choice: OnboardingSpeechChoice,
            val source: AsrAudioSource,
            val expectedEngine: AsrEngineKind,
        )
        val cloud = Settings(asrEngine = AsrEngineKind.PARAFORMER_CLOUD, asrCloudProvider = AsrCloudProvider.DEEPSEEK)
        listOf(
            Case("default on-device", Settings(), OnboardingSpeechChoice.ON_DEVICE, AsrAudioSource.SYSTEM_AUDIO, AsrEngineKind.SENSE_VOICE),
            Case("recommends for the source even when a different model is saved",
                Settings(sourceLang = "ja", asrEngine = AsrEngineKind.ZIPFORMER),
                OnboardingSpeechChoice.ON_DEVICE, AsrAudioSource.MICROPHONE, AsrEngineKind.SENSE_VOICE),
            Case("leaving cloud returns to SenseVoice", cloud, OnboardingSpeechChoice.ON_DEVICE,
                AsrAudioSource.SYSTEM_AUDIO, AsrEngineKind.SENSE_VOICE),
            Case("online from on-device", Settings(), OnboardingSpeechChoice.ONLINE, AsrAudioSource.MICROPHONE,
                AsrEngineKind.PARAFORMER_CLOUD),
        ).forEach { case ->
            val applied = OnboardingPolicy.apply(case.current,
                OnboardingPolicy.fromSettings(case.current).copy(
                    speechChoice = case.choice,
                    speechAudioSource = case.source,
                ))
            assertEquals(case.name, case.expectedEngine, applied.asrEngine)
            assertEquals(case.name, case.source, applied.asrAudioSource)
            assertEquals("provider is kept: ${case.name}", case.current.asrCloudProvider, applied.asrCloudProvider)
        }
    }

    @Test fun offlineRecommendationDownloadsTheModelThatWillBeApplied() {
        for (source in listOf("zh-CN", "zh-TW", "en-US", "ja", "ko", "yue")) {
            assertEquals(source, AsrModelId.SENSE_VOICE, OnboardingPolicy.recommendedSpeechModel(source))
        }
        val draft = OnboardingDraft(sourceLang = "pt-BR")
        val applied = OnboardingPolicy.apply(Settings(asrWhisperVariant = AsrWhisperVariant.BASE), draft)
        assertEquals(AsrEngineKind.WHISPER, applied.asrEngine)
        assertEquals(AsrWhisperVariant.TINY, applied.asrWhisperVariant)
        assertEquals(AsrLanguage.PT, applied.asrLanguage)
        assertEquals(AsrModelId.WHISPER_TINY, OnboardingPolicy.recommendedSpeechModel(draft.sourceLang))
        assertEquals(OnboardingPolicy.recommendedSpeechModel(draft.sourceLang),
            AsrModelId.forSettings(applied.asrEngine, applied.asrWhisperVariant))
    }

    @Test fun onlineSetupPersistsSelectedProviderAndKeepsInactiveCloudDraftOutOfSettings() {
        val settings = Settings(deepSeekToolsApiKey = "existing")
        val cloud = settings.copy(asrCloudProvider = AsrCloudProvider.DEEPSEEK, deepSeekToolsApiKey = "edited")
        val draft = OnboardingDraft(speechChoice = OnboardingSpeechChoice.ONLINE, speechCloud = cloud)
        val online = OnboardingPolicy.apply(settings, draft)
        assertEquals(AsrCloudProvider.DEEPSEEK, online.asrCloudProvider)
        assertEquals("edited", online.deepSeekToolsApiKey)
        assertEquals("existing", OnboardingPolicy.apply(
            settings, draft.copy(speechChoice = OnboardingSpeechChoice.ON_DEVICE),
        ).deepSeekToolsApiKey)
    }

    @Test fun skippingSpeechSetupPreservesExistingSpeechSettings() {
        val current = Settings(
            asrEngine = AsrEngineKind.PARAFORMER_CLOUD,
            asrCloudProvider = AsrCloudProvider.DEEPSEEK,
            asrAudioSource = AsrAudioSource.MICROPHONE,
            deepSeekToolsApiKey = "existing",
        )
        val draft = OnboardingDraft(
            speechChoice = OnboardingSpeechChoice.SKIP,
            speechCloud = Settings(deepSeekToolsApiKey = "discarded"),
        )
        assertEquals(current, OnboardingPolicy.speechSettings(current, draft))
    }

    @Test fun menuStyleRestoresSavedSelectionAndAppliesChanges() {
        data class Case(val saved: Boolean, val choice: OnboardingMenuStyle?, val expected: Boolean)
        listOf(
            Case(saved = false, choice = null, expected = false),
            Case(saved = true, choice = null, expected = true),
            Case(saved = false, choice = OnboardingMenuStyle.QUICK_PANEL, expected = true),
            Case(saved = true, choice = OnboardingMenuStyle.ARC_MENU, expected = false),
        ).forEach { case ->
            val settings = Settings(quickPanelEnabled = case.saved)
            val reopened = OnboardingPolicy.fromSettings(settings)
            val savedStyle = if (case.saved) OnboardingMenuStyle.QUICK_PANEL else OnboardingMenuStyle.ARC_MENU
            assertEquals(case.toString(), savedStyle, reopened.menuStyle)

            val draft = reopened.copy(menuStyle = case.choice ?: reopened.menuStyle)
            val applied = OnboardingPolicy.apply(settings, draft)
            val expectedStyle = if (case.expected) OnboardingMenuStyle.QUICK_PANEL else OnboardingMenuStyle.ARC_MENU
            assertEquals(case.toString(), case.expected, applied.quickPanelEnabled)
            assertEquals(case.toString(), expectedStyle, draft.effectiveMenuStyle)
            assertEquals(case.toString(), expectedStyle, OnboardingPolicy.fromSettings(applied).menuStyle)
        }
    }

    @Test fun reopenedSetupReadsCurrentSpeechSettings() {
        val draft = OnboardingPolicy.fromSettings(Settings(asrEngine = AsrEngineKind.PARAFORMER_CLOUD,
            asrAudioSource = AsrAudioSource.MICROPHONE))
        assertEquals(OnboardingSpeechChoice.ONLINE, draft.speechChoice)
        assertEquals(AsrAudioSource.MICROPHONE, draft.speechAudioSource)
    }

    @Test fun tourTeachesArcMenuThenQuickPanelTakesOver() {
        assertFalse("tour always shows the arc menu", FloatingQuickPanelPolicy.usePanel(enabled = true, tourActive = true))
        assertTrue("panel after the tour", FloatingQuickPanelPolicy.usePanel(enabled = true, tourActive = false))
        assertFalse(FloatingQuickPanelPolicy.usePanel(enabled = false, tourActive = false))
    }
}
