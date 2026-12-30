package com.gameocr.app.ui

import com.gameocr.app.data.APP_LANGUAGE_OPTIONS
import com.gameocr.app.data.Settings
import com.gameocr.app.data.resolveTranslationPrompt
import com.gameocr.app.data.normalizeAppLanguageTag
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SettingsScreenLoadPolicyTest {
    @Test fun appLocaleVariantsMatchSupportedOptions_tableDriven() {
        val cases = mapOf(
            "zh-TW" to "zh-Hant", "zh-HK" to "zh-Hant", "zh-MO" to "zh-Hant",
            "ZH_hant_CN" to "zh-Hant", "zh-CN" to "zh-CN",
            "zh-Hant-TW" to "zh-Hant", "zh-Hant-CN" to "zh-Hant",
            "zh-Hans-TW" to "zh-CN", "zh" to "zh-CN",
            "es-MX" to "es", "ru-RU" to "ru", "en-US" to "en", "ar-EG" to "ar",
            "" to "", "fr-FR" to "",
        )
        for ((input, expected) in cases) {
            assertEquals(input, expected, normalizeAppLanguageTag(input))
        }
        val limited = listOf("", "zh-CN", "en", "ar")
        assertEquals("zh-CN", normalizeAppLanguageTag("zh-TW", limited))
        assertEquals("", normalizeAppLanguageTag("ru-RU", limited))
        assertEquals(
            setOf("zh-CN", "zh-Hant", "en", "ar", "ru", "es"),
            APP_LANGUAGE_OPTIONS.map { it.tag }.filter(String::isNotEmpty).toSet(),
        )
    }

    @Test fun onlyExactBuiltInPromptsFollowTheAppLanguage() {
        val defaults = listOf("en-default", "zh-default", "ar-default")
        val cases = listOf(
            Settings.DEFAULT_PROMPT to "en-default",
            "en-default" to "en-default",
            "zh-default" to "en-default",
            "ar-default" to "en-default",
            "zh-default with an edit" to "zh-default with an edit",
            "en-default\n" to "en-default\n",
            "" to "",
        )
        cases.forEach { (stored, expected) ->
            assertEquals(expected, resolveTranslationPrompt(stored, "en-default") { defaults })
        }
    }

    @Test fun settingsMappingRunsOffCollectorAndUiLoadsOneSnapshot() {
        val repository = File("src/main/java/com/gameocr/app/data/SettingsRepository.kt").readText()
        val flow = repository.substringAfter("val settings: Flow<Settings>").substringBefore("suspend fun get()")
        assertTrue(flow.indexOf("prefs.toSettings()") < flow.indexOf(".flowOn(Dispatchers.IO)"))
        val screen = File("src/main/java/com/gameocr/app/ui/SettingsScreen.kt").readText()
        assertEquals(1, Regex("viewModel.loadForScreen\\(\\)").findAll(screen).count())
        assertFalse(screen.contains("migrateDefaultPromptIfStale"))
        assertFalse(screen.contains("viewModel.load()"))
        assertTrue(screen.contains("context.translationPrompt(storedPrompt, defaultPrompt)"))
    }
}
