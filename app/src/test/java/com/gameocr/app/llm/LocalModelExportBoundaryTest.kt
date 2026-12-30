package com.gameocr.app.llm

import com.gameocr.app.data.Settings
import com.gameocr.app.data.SettingsFieldPolicy
import com.gameocr.app.data.TranslationPreset
import com.gameocr.app.data.TranslatorEngine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalModelExportBoundaryTest {
    @Test
    fun ggufEngineAcceptsOldAndNewNamesInSettingsAndPresets() {
        for (name in listOf("LOCAL_QWEN3", "LOCAL_GGUF")) {
            assertEquals(name, TranslatorEngine.LOCAL_GGUF, TranslatorEngine.fromStoredName(name))
            val settings = Json.decodeFromString<Settings>("""{"translatorEngine":"$name"}""")
            val preset = Json.decodeFromString<TranslationPreset>(
                """{"id":"gguf","name":"GGUF","translatorEngine":"$name"}""",
            )
            assertEquals(name, TranslatorEngine.LOCAL_GGUF, settings.translatorEngine)
            assertEquals(name, TranslatorEngine.LOCAL_GGUF, preset.translatorEngine)
            assertEquals("\"LOCAL_GGUF\"", Json.encodeToString(preset.translatorEngine))
        }
        assertNull(TranslatorEngine.fromStoredName(null))
        assertNull(TranslatorEngine.fromStoredName("unknown"))
    }

    @Test
    fun localModelIdentityAndRuntimeConfigurationNeverExport_tableDriven() {
        for (id in listOf(null, "imported:device-private-weight")) {
            val settings = Settings(
                translatorEngine = TranslatorEngine.LOCAL_GGUF,
                localModelId = id,
                runtimeLocalModelName = "Device private name",
                runtimeLocalModelConfig = LocalModelConfig(translationPrompt = "Private instructions"),
            )
            val encoded = Json.encodeToString(settings)
            for (excluded in listOf("localModelId", "runtimeLocalModelName", "runtimeLocalModelConfig",
                "device-private-weight", "Device private name", "Private instructions")) {
                assertFalse(excluded, encoded.contains(excluded))
            }
            val decoded = Json.decodeFromString<Settings>(encoded)
            assertNull(decoded.localModelId)
            assertNull(decoded.runtimeLocalModelConfig)
            val merged = SettingsFieldPolicy.applyPortable(settings, Settings())
            assertEquals(settings.localModelId, merged.localModelId)
            assertEquals(settings.runtimeLocalModelConfig, merged.runtimeLocalModelConfig)
        }
    }
}
