package com.gameocr.app.onboarding

import com.gameocr.app.data.Settings
import com.gameocr.app.data.TranslationPresetCatalog
import org.junit.Assert.*
import org.junit.Test

class SetupSummaryTest {
    private val manga = OnboardingDraft(usage = OnboardingUsage.MANGA)

    @Test fun testOnlyForRecommendedLocalModels() {
        assertTrue(OnboardingPolicy.offersPerformanceTest(manga, true))
        assertTrue(OnboardingPolicy.offersPerformanceTest(manga.copy(sourceLang = "en"), true))
        assertFalse(OnboardingPolicy.offersPerformanceTest(manga, false))
        assertFalse(OnboardingPolicy.offersPerformanceTest(OnboardingDraft(), true))
        assertFalse(OnboardingPolicy.offersPerformanceTest(
            manga.copy(translationMethod = OnboardingTranslationMethod.CLOUD_LLM), true))
    }

    @Test fun initialPresetSurvivesRenameAndLanguageSwitch() {
        val settings = OnboardingPolicy.apply(Settings(), manga)
        val first = setupPreset(settings, null, "初始预设", "Built-in")
        assertEquals("初始预设", first.name)
        assertTrue(TranslationPresetCatalog.matchesSettings(first, settings))
        val later = settings.copy(translationPresets = listOf(first.copy(name = "Custom")))
        for (name in listOf(null, " custom ", " ", "Built-in")) {
            assertThrows(SetupNameRequired::class.java) {
                setupPreset(later, name, "Initial Preset", "Built-in")
            }
        }
        val second = setupPreset(later, " New ", "Initial Preset", "Built-in")
        assertNotEquals(first.id, second.id)
        assertEquals("New", second.name)
    }

    @Test fun existingUnrelatedPresetDoesNotBlockAutomaticSaveUnlessNameCollides() {
        val custom = setupPreset(Settings(), "Other", "Initial Preset", "Built-in")
        val settings = Settings(translationPresets = listOf(custom))
        assertEquals("Initial Preset", setupPreset(settings, null, "Initial Preset", "Built-in").name)
        assertThrows(SetupNameRequired::class.java) { setupPreset(settings, null, "other", "Built-in") }
    }
}
