package com.gameocr.app.deepseek

import com.gameocr.app.asr.AsrRecognitionHints
import com.gameocr.app.asr.DeepSeekAsrAdapter
import com.gameocr.app.asr.DeepSeekAsrProtocol
import com.gameocr.app.data.AsrCloudProvider
import com.gameocr.app.data.AsrEngineKind
import com.gameocr.app.data.AsrHintPolicy
import com.gameocr.app.data.AsrLanguage
import com.gameocr.app.data.AsrLanguagePolicy
import com.gameocr.app.data.DeepSeekTools
import com.gameocr.app.data.DeepSeekTtsVoice
import com.gameocr.app.data.PresetCredentialPolicy
import com.gameocr.app.data.Settings
import com.gameocr.app.data.SettingsBundleTransfer
import com.gameocr.app.data.SettingsDiagnostic
import com.gameocr.app.data.SettingsFieldPolicy
import com.gameocr.app.data.SettingsPortability
import com.gameocr.app.data.TranslationPreset
import com.gameocr.app.data.TranslationPresetCatalog
import com.gameocr.app.data.TtsProvider
import com.gameocr.app.tts.buildDeepSeekTtsPayload
import com.gameocr.app.tts.deepSeekTtsBilledChars
import com.gameocr.app.tts.finalizeDeepSeekWav
import com.gameocr.app.ui.deepSeekToolsKeyConfigured
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MultipartBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepSeekToolsTest {

    // ---- ASR ----

    @Test fun asrRequestHasOnlyTheFileFieldAndBearerKey() {
        val pcm = ByteArray(16_000 * 2) // 1 s
        val request = DeepSeekAsrAdapter(" sk-test ").request(pcm, AsrRecognitionHints())
        assertEquals(DeepSeekTools.ASR_URL, request.url.toString())
        assertEquals("Bearer sk-test", request.header("Authorization"))
        val body = request.body as MultipartBody
        assertEquals(1, body.parts.size)
        val disposition = body.parts.single().headers!!["Content-Disposition"]!!
        assertTrue(disposition, disposition.contains("name=\"file\""))
        val wav = Buffer().also { body.parts.single().body.writeTo(it) }.readByteArray()
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(16_000, ByteBuffer.wrap(wav, 24, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        assertEquals(44 + pcm.size, wav.size)
    }

    @Test fun asrRejectsSegmentsOverTheServiceLimits() {
        DeepSeekAsrProtocol.wav(ByteArray(120 * 32_000))
        assertThrows(IllegalArgumentException::class.java) { DeepSeekAsrProtocol.wav(ByteArray(120 * 32_000 + 2)) }
    }

    @Test fun asrTranscriptReadsText() {
        val body = """{"request_id":"0b8c","text":" Please turn on screen translation. ","duration_ms":2400}"""
        assertEquals("Please turn on screen translation.", DeepSeekAsrAdapter("k").transcript(body))
    }

    @Test fun asrShowsAutoLanguageOnlyAndNoHints() {
        val settings = Settings(asrEngine = AsrEngineKind.PARAFORMER_CLOUD, asrCloudProvider = AsrCloudProvider.DEEPSEEK,
            asrLanguage = AsrLanguage.JA)
        assertEquals(listOf(AsrLanguage.AUTO),
            AsrLanguagePolicy.options(settings.asrEngine, provider = AsrCloudProvider.DEEPSEEK))
        assertFalse(AsrHintPolicy.capabilities(settings).available)
    }

    // ---- TTS ----

    @Test fun ttsBilledCharactersCountHanAsTwo() {
        data class Case(val text: String, val expected: Int)
        listOf(
            Case("Hello", 5),
            Case("你好", 4),
            Case("你好, ok", 8),
            Case("こんにちは", 5),
            Case("𠀀", 2),
        ).forEach { assertEquals(it.text, it.expected, deepSeekTtsBilledChars(it.text)) }
    }

    @Test fun ttsPayloadUsesVoiceIdAndWavFormat() {
        for (voice in DeepSeekTtsVoice.entries) {
            val json = Json.parseToJsonElement(buildDeepSeekTtsPayload("Hi \"there\"", voice)).jsonObject
            assertEquals(setOf("text", "voice_id", "format"), json.keys)
            assertEquals("Hi \"there\"", json.getValue("text").jsonPrimitive.content)
            assertEquals(voice.apiId, json.getValue("voice_id").jsonPrimitive.content)
            assertEquals("wav", json.getValue("format").jsonPrimitive.content)
        }
        assertEquals(listOf("stella", "tide"), DeepSeekTtsVoice.entries.map { it.apiId })
        assertEquals(DeepSeekTtsVoice.STELLA, Settings().ttsDeepSeekVoice)
    }

    @Test fun ttsWavFinalizesStreamingSizesAndRejectsTruncatedStreams() {
        fun wav(declared: Long, actual: Int, extraChunk: Boolean = false): ByteArray {
            val extra = if (extraChunk) 8 + 4 else 0
            return ByteBuffer.allocate(12 + 24 + extra + 8 + actual).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(0); put("WAVE".toByteArray())
                put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(24000); putInt(48000); putShort(2); putShort(16)
                if (extraChunk) { put("LIST".toByteArray()); putInt(4); put("INFO".toByteArray()) }
                put("data".toByteArray()); putInt(declared.toInt()); put(ByteArray(actual))
            }.array()
        }
        data class Case(val name: String, val bytes: ByteArray, val complete: Boolean)
        listOf(
            Case("declared size satisfied", wav(100, 100), true),
            Case("declared size short", wav(100, 60), false),
            Case("streaming unknown size", wav(0xFFFFFFFFL, 60), true),
            Case("streaming zero size", wav(0, 60), true),
            Case("header only", wav(0, 0), false),
            Case("extra chunk before data", wav(10, 10, extraChunk = true), true),
            Case("not wav", "{\"error\":1}".toByteArray(), false),
            Case("cut inside header", wav(100, 100).copyOf(20), false),
        ).forEach { case ->
            val wav = finalizeDeepSeekWav(case.bytes)
            assertEquals(case.name, case.complete, wav != null)
            if (wav != null) {
                val header = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
                val data = "data".toByteArray()
                val dataOffset = (12..wav.size - 8).first { offset ->
                    data.indices.all { wav[offset + it] == data[it] }
                }
                assertEquals(case.name, wav.size - 8, header.getInt(4))
                assertEquals(case.name, wav.size - dataOffset - 8, header.getInt(dataOffset + 4))
            }
        }
    }

    // ---- Shared key ----

    @Test fun sharedKeyIsDeviceLocalCredentialMaskedInDiagnostics() {
        val rule = SettingsFieldPolicy.rules.single { it.name == "deepSeekToolsApiKey" }
        assertEquals(SettingsPortability.CREDENTIAL, rule.portability)
        assertTrue(rule.diagnostic == SettingsDiagnostic.MASKED || rule.diagnostic == SettingsDiagnostic.OMITTED)
        val portable = SettingsBundleTransfer.portableSettings(Settings(deepSeekToolsApiKey = "sk-secret"))
        assertEquals("", portable.deepSeekToolsApiKey)
    }

    @Test fun sharedKeySurvivesPresetSwitchesForAsrAndTts() {
        val current = Settings(
            deepSeekToolsApiKey = "sk-shared",
            ttsEnabled = true,
            ttsProvider = TtsProvider.DEEPSEEK,
            asrEngine = AsrEngineKind.PARAFORMER_CLOUD,
            asrCloudProvider = AsrCloudProvider.DEEPSEEK,
        )
        val preset = TranslationPresetCatalog.fromSettings("p", "P", "P", current.copy(deepSeekToolsApiKey = ""))
        val applied = preset.applyTo(current)
        val restored = PresetCredentialPolicy.apply("p", applied, record = null)
        assertEquals("sk-shared", restored.deepSeekToolsApiKey)
        assertFalse("deepSeekToolsApiKey" in PresetCredentialPolicy.credentialFields)
        assertTrue(TranslationPreset::class.java.declaredFields.none { it.name == "deepSeekToolsApiKey" })
    }

    @Test fun configuredStatusReflectsOnlyTheSavedKey() {
        data class Case(val draft: String, val saved: String, val expected: Boolean)
        listOf(
            Case("", "", false),
            Case("sk-a", "", false),
            Case("sk-a", "sk-a", true),
            Case(" sk-a ", "sk-a", true),
            Case("sk-b", "sk-a", false),
        ).forEach { assertEquals(it.toString(), it.expected, deepSeekToolsKeyConfigured(it.draft, it.saved)) }
    }
}
