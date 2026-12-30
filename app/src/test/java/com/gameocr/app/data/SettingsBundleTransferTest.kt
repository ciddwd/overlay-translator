package com.gameocr.app.data

import com.gameocr.app.glossary.GlossaryTermCategory
import com.gameocr.app.glossary.GlossaryTermEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBundleTransferTest {

    @Test
    fun retiredBatchTimingSettingIsIgnoredWhenReadingOlderPortableSettings() {
        val retiredField = "batchCumulativeCompletionTimeEnabled"
        for (oldValue in listOf(true, false)) {
            val imported = SettingsFieldPolicy.decodePortable(
                JsonObject(
                    mapOf(
                        retiredField to JsonPrimitive(oldValue),
                        "developerOptionsEnabled" to JsonPrimitive(true),
                    )
                )
            )
            assertTrue(imported.settings.developerOptionsEnabled)
            assertTrue(imported.skippedFields.isEmpty())
            assertFalse(retiredField in SettingsFieldPolicy.encodePortable(imported.settings))
        }
    }

    @Test
    fun quickPanelSlotsRoundTripAndOlderBundlesKeepTheLocalLayout() {
        val defaults = QuickPanelModes.defaults
        val custom = listOf(null, defaults[2], null, defaults[5], null, null,
            defaults[1], null, defaults[0], defaults[3], null, defaults[4])
        val current = Settings(quickPanelModeSlots = custom.reversed())
        val invalidLayouts = listOf(
            List(QuickPanelModes.VISIBLE_SLOT_COUNT) { null } + defaults,
            QuickPanelModes.defaultSlots.toMutableList().apply { this[1] = this[0] },
        )
        val cases = listOf(custom to custom, null to QuickPanelModes.defaultSlots) +
            invalidLayouts.map { it to QuickPanelModes.defaultSlots }
        for ((input, expected) in cases) {
            val output = ByteArrayOutputStream()
            SettingsBundleTransfer.write(output, Settings(quickPanelModeSlots = input), resolveFontFile = { null })
            val imported = SettingsBundleTransfer.readPreview(ByteArrayInputStream(output.toByteArray())).settings!!
            assertEquals(expected, imported.quickPanelModeSlots)
            assertEquals(expected, SettingsBundleTransfer.mergeImportedSettings(current, imported, emptyList())
                .settings.quickPanelModeSlots)
        }
        val oldExport = SettingsFieldPolicy.encodePortable(Settings())
        assertFalse("quickPanelModeSlots" in oldExport)
        val oldImport = SettingsFieldPolicy.decodePortable(oldExport).settings
        assertEquals(current.quickPanelModeSlots, SettingsBundleTransfer.mergeImportedSettings(current, oldImport, emptyList())
            .settings.quickPanelModeSlots)
    }

    @Test
    fun floatingButtonAlpha_roundTripsBundleWithoutChangingTranslationOpacity() {
        for (alpha in listOf(0.1f, 0.5f, 1f)) {
            val output = ByteArrayOutputStream()
            SettingsBundleTransfer.write(
                output = output,
                settings = Settings(floatingButtonAlpha = alpha, overlayAlpha = 0.85f),
                resolveFontFile = { null },
            )
            val restored = SettingsBundleTransfer.readPreview(ByteArrayInputStream(output.toByteArray())).settings!!
            assertEquals(alpha, restored.floatingButtonAlpha, 0f)
            assertEquals(0.85f, restored.overlayAlpha, 0f)
        }
    }

    @Test
    fun portableSettings_excludesCredentialsPrivateConnectionsAndDeviceState() {
        val original = sampleSettings()
        val portable = SettingsBundleTransfer.portableSettings(original)

        data class SecretCase(val name: String, val value: (Settings) -> String)
        val secretCases = listOf(
            SecretCase("OpenAI API key", Settings::apiKey),
            SecretCase("Baidu OCR API key", Settings::baiduOcrApiKey),
            SecretCase("Baidu OCR secret", Settings::baiduOcrSecretKey),
            SecretCase("Paddle token", Settings::paddleAiStudioToken),
            SecretCase("Tencent secret id", Settings::tencentSecretId),
            SecretCase("Tencent secret key", Settings::tencentSecretKey),
            SecretCase("DeepSeek tools key", Settings::deepSeekToolsApiKey),
            SecretCase("DeepL API key", Settings::deeplApiKey),
            SecretCase("DeepL custom token", Settings::deeplCustomToken),
            SecretCase("Youdao app key", Settings::youdaoAppKey),
            SecretCase("Youdao app secret", Settings::youdaoAppSecret),
            SecretCase("Volc access key", Settings::volcAccessKeyId),
            SecretCase("Volc secret key", Settings::volcSecretAccessKey),
            SecretCase("Baidu Fanyi app id", Settings::baiduFanyiAppId),
            SecretCase("Baidu Fanyi secret", Settings::baiduFanyiSecretKey),
        )
        secretCases.forEach { case ->
            assertTrue(case.name, case.value(original).isNotBlank())
            assertEquals(case.name, "", case.value(portable))
        }

        data class PortableCase(val name: String, val expected: Any?, val actual: Any?)
        val portableCases = listOf(
            PortableCase("prompt", original.promptTemplate, portable.promptTemplate),
            PortableCase(
                "remote thinking request options",
                original.openAiRequestOptions,
                portable.openAiRequestOptions,
            ),
            PortableCase("loop interval", original.captureLoopIntervalMs, portable.captureLoopIntervalMs),
            PortableCase("loop trigger mode", original.loopTriggerMode, portable.loopTriggerMode),
            PortableCase("text stability wait", original.loopTextStableDurationMs, portable.loopTextStableDurationMs),
            PortableCase("dialogue region mode", original.loopTextRegionMode, portable.loopTextRegionMode),
            PortableCase("translate region only", original.loopTranslateRegionOnly, portable.loopTranslateRegionOnly),
            PortableCase("failed translation retry", original.retryFailedTranslation, portable.retryFailedTranslation),
            PortableCase("merge adjacent text", original.mergeAdjacentBlocks, portable.mergeAdjacentBlocks),
            PortableCase("floating merge-all strength", original.mergeStrength, portable.mergeStrength),
            PortableCase("translation output follows recognition", original.translationOutputFollowRecognition, portable.translationOutputFollowRecognition),
            PortableCase("translation output layout", original.translationOutputLayout, portable.translationOutputLayout),
            PortableCase("translation output direction", original.translationOutputDirection, portable.translationOutputDirection),
            PortableCase("glossary enabled", original.translationGlossaryEnabled, portable.translationGlossaryEnabled),
            PortableCase("foreground application detection", original.foregroundAppDetectionMode, portable.foregroundAppDetectionMode),
            PortableCase("send application name", original.sendAppNameToTranslator, portable.sendAppNameToTranslator),
            PortableCase("developer mode", original.developerOptionsEnabled, portable.developerOptionsEnabled),
            PortableCase("OCR red boxes", original.ocrRedBoxModeEnabled, portable.ocrRedBoxModeEnabled),
            PortableCase("OCR debug source", original.ocrRedBoxShowSourceText, portable.ocrRedBoxShowSourceText),
            PortableCase("OCR debug translation", original.ocrRedBoxShowTranslation, portable.ocrRedBoxShowTranslation),
            PortableCase("overlay style", original.overlayTextStyle, portable.overlayTextStyle),
            PortableCase("floating button opacity", original.floatingButtonAlpha, portable.floatingButtonAlpha),
            PortableCase("pinned languages", original.pinnedLanguages, portable.pinnedLanguages),
            PortableCase("menu order", original.floatingMenuItemOrder, portable.floatingMenuItemOrder),
            PortableCase("gesture bindings", original.gestureBindings, portable.gestureBindings),
            PortableCase("edge wake enabled", original.gestureEdgeEnabled, portable.gestureEdgeEnabled),
            PortableCase("edge wake side", original.gestureEdgeRight, portable.gestureEdgeRight),
            PortableCase("edge wake height", original.gestureEdgeHeightPercent, portable.gestureEdgeHeightPercent),
            PortableCase("twist enabled", original.gestureTwistEnabled, portable.gestureTwistEnabled),
            PortableCase("twist sensitivity", original.gestureTwistSensitivity, portable.gestureTwistSensitivity),
            PortableCase("twist action", original.gestureTwistAction, portable.gestureTwistAction),
            PortableCase("tilt enabled", original.gestureTiltEnabled, portable.gestureTiltEnabled),
            PortableCase("tilt sensitivity", original.gestureTiltSensitivity, portable.gestureTiltSensitivity),
            PortableCase("tilt action", original.gestureTiltAction, portable.gestureTiltAction),
            PortableCase("LLM context size", original.localLlmContextSize, portable.localLlmContextSize),
            PortableCase("font list", original.overlayFonts, portable.overlayFonts),
            PortableCase("preset count", original.translationPresets.size, portable.translationPresets.size),
            PortableCase("active preset", original.activeTranslationPresetId, portable.activeTranslationPresetId),
            PortableCase("retired Manga OCR bubble gap", 0, portable.bubbleClusterGap),
            PortableCase("retired Manga OCR crop padding", 0, portable.mangaOcrCropPaddingPx),
        )
        portableCases.forEach { case -> assertEquals(case.name, case.expected, case.actual) }

        assertEquals("private base URL", Settings().baseUrl, portable.baseUrl)
        assertEquals("private cleartext hosts", emptyList<String>(), portable.cleartextAllowedHosts)
        assertEquals("private LLM mirror URL", "", portable.localLlmMirrorUrl)
        assertEquals("device floating geometry", Settings().floatingWindowWidthDp, portable.floatingWindowWidthDp)
        assertEquals("preset private base URL", Settings().baseUrl, portable.translationPresets.single().baseUrl)
        assertEquals("preset portable model", original.model, portable.translationPresets.single().model)
    }

    @Test
    fun settingsBundle_roundTripsSettingsPresetsAndFontBytes() {
        val original = sampleSettings()
        val fontBytes = "portable-font-fixture".toByteArray()
        val fontFile = File.createTempFile("settings-bundle-font", ".ttf").apply {
            writeBytes(fontBytes)
            deleteOnExit()
        }
        val fontName = storedName(fontBytes)
        val settings = original.copy(
            overlayFontFileName = fontName,
            overlayFontDisplayName = "Portable.ttf",
            overlayFonts = listOf(OverlayFontEntry(fontName, "Portable.ttf")),
        )
        val output = ByteArrayOutputStream()

        val exported = SettingsBundleTransfer.write(output, settings) { requested ->
            fontFile.takeIf { requested == fontName }
        }
        val importedFontBytes = mutableMapOf<String, ByteArray>()
        val decoded = SettingsBundleTransfer.read(ByteArrayInputStream(output.toByteArray())) { font, input ->
            importedFontBytes[font.fileName] = input.readBytes()
        }

        assertEquals(1, exported.presetCount)
        assertEquals(1, exported.fontCount)
        assertFalse(decoded.legacyPresetOnly)
        assertEquals(SettingsBundleTransfer.portableSettings(settings), decoded.settings)
        assertTrue(fontBytes.contentEquals(importedFontBytes.getValue(fontName)))
    }

    @Test
    fun v2Manifest_containsOnlyAllowlistedPortableValues() {
        val settings = sampleSettings().copy(
            overlayFontFileName = "",
            overlayFontDisplayName = "",
            overlayFonts = emptyList(),
            baseUrl = "https://private.example/v1/?token=query-secret",
            umiOcrBaseUrl = "http://192.168.1.20:1224/api/ocr",
            cleartextAllowedHosts = listOf("192.168.1.20"),
            localLlmMirrorUrl = "https://private-cdn.example/models/",
        )
        val output = ByteArrayOutputStream()

        SettingsBundleTransfer.write(output, settings, resolveFontFile = { null })
        val manifest = ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
            assertEquals("manifest.json", zip.nextEntry.name)
            zip.readBytes().toString(Charsets.UTF_8)
        }

        assertTrue(manifest.contains("\"version\":2"))
        assertTrue(manifest.contains("\"values\""))
        listOf(
            "private.example",
            "query-secret",
            "192.168.1.20",
            "private-cdn.example",
            "openai-secret",
            "deepl-key",
        ).forEach { protectedValue ->
            assertFalse("protected value leaked: $protectedValue", manifest.contains(protectedValue))
        }
    }

    @Test
    fun settingsBundle_roundTripsPortableGlossaryTerms() {
        data class GlossaryCase(val name: String, val term: GlossaryTermEntity)
        val cases = listOf(
            GlossaryCase(
                name = "global person",
                term = GlossaryTermEntity(
                    id = 91,
                    sourceLang = "ja",
                    targetLang = "zh-CN",
                    sourceTerm = "アリス",
                    targetTerm = "爱丽丝",
                    category = GlossaryTermCategory.PERSON,
                ),
            ),
            GlossaryCase(
                name = "application term",
                term = GlossaryTermEntity(
                    id = 92,
                    scopePackage = "com.example.game",
                    appLabel = "Example Game",
                    sourceLang = "en",
                    targetLang = "zh-CN",
                    sourceTerm = "Mana",
                    targetTerm = "法力",
                    category = GlossaryTermCategory.TERM,
                    caseSensitive = true,
                ),
            ),
        )
        val output = ByteArrayOutputStream()

        val result = SettingsBundleTransfer.write(
            output = output,
            settings = sampleSettings().copy(
                overlayFontFileName = "",
                overlayFontDisplayName = "",
                overlayFonts = emptyList(),
            ),
            resolveFontFile = { null },
            glossaryTerms = cases.map(GlossaryCase::term),
        )
        val preview = SettingsBundleTransfer.readPreview(ByteArrayInputStream(output.toByteArray()))

        assertEquals(cases.size, result.glossaryTermCount)
        assertEquals(cases.size, preview.glossaryTerms.size)
        cases.zip(preview.glossaryTerms).forEach { (case, actual) ->
            assertEquals(case.name, 0L, actual.id)
            assertEquals(case.name, case.term.scopePackage, actual.scopePackage)
            assertEquals(case.name, case.term.sourceTerm, actual.sourceTerm)
            assertEquals(case.name, case.term.targetTerm, actual.targetTerm)
            assertEquals(case.name, case.term.category, actual.category)
            assertEquals(case.name, case.term.caseSensitive, actual.caseSensitive)
        }
    }

    @Test
    fun mergeImportedSettings_keepsLocalCredentialsAndAppliesPortableSettings() {
        val current = Settings(
            baseUrl = "https://local-device.example/v1/",
            apiKey = "local-openai-key",
            deeplApiKey = "local-deepl-key",
            paddleAiStudioToken = "local-paddle-token",
            umiOcrBaseUrl = "http://192.168.1.10:1224/api/ocr",
            cleartextAllowedHosts = listOf("192.168.1.10"),
            floatingWindowWidthDp = 777,
            overlayFonts = listOf(OverlayFontEntry(storedName("old".toByteArray()), "Old.ttf")),
        )
        val imported = sampleSettings()
        val result = SettingsBundleTransfer.mergeImportedSettings(
            current = current,
            imported = imported,
            availableFonts = imported.overlayFonts + current.overlayFonts,
        )

        assertEquals("local-openai-key", result.settings.apiKey)
        assertEquals("local-deepl-key", result.settings.deeplApiKey)
        assertEquals("local-paddle-token", result.settings.paddleAiStudioToken)
        assertEquals(current.baseUrl, result.settings.baseUrl)
        assertEquals(current.umiOcrBaseUrl, result.settings.umiOcrBaseUrl)
        assertEquals(current.cleartextAllowedHosts, result.settings.cleartextAllowedHosts)
        assertEquals(current.floatingWindowWidthDp, result.settings.floatingWindowWidthDp)
        assertEquals(imported.captureLoopIntervalMs, result.settings.captureLoopIntervalMs)
        assertEquals(imported.loopTriggerMode, result.settings.loopTriggerMode)
        assertEquals(imported.loopTextStableDurationMs, result.settings.loopTextStableDurationMs)
        assertEquals(imported.loopSkipSimilarFrames, result.settings.loopSkipSimilarFrames)
        assertEquals(imported.loopFrameSimilarityThreshold, result.settings.loopFrameSimilarityThreshold)
        assertEquals(imported.loopTextRegionMode, result.settings.loopTextRegionMode)
        assertEquals(imported.loopTranslateRegionOnly, result.settings.loopTranslateRegionOnly)
        assertEquals(imported.retryFailedTranslation, result.settings.retryFailedTranslation)
        assertEquals(imported.developerOptionsEnabled, result.settings.developerOptionsEnabled)
        assertEquals(imported.ocrRedBoxModeEnabled, result.settings.ocrRedBoxModeEnabled)
        assertEquals(imported.ocrRedBoxShowSourceText, result.settings.ocrRedBoxShowSourceText)
        assertEquals(imported.ocrRedBoxShowTranslation, result.settings.ocrRedBoxShowTranslation)
        assertEquals(imported.floatingMenuItemOrder, result.settings.floatingMenuItemOrder)
        assertEquals(imported.overlayFontFileName, result.settings.overlayFontFileName)
        assertTrue(result.settings.overlayFonts.containsAll(current.overlayFonts))
        assertEquals(1, result.presetResult.importedCount)
    }

    @Test
    fun settingsBundleReader_acceptsLegacyPresetExports() {
        val legacyPreset = sampleSettings().translationPresets.single()
        val encoded = TranslationPresetTransfer.encodeEncrypted(listOf(legacyPreset))

        val preview = SettingsBundleTransfer.readPreview(
            ByteArrayInputStream(encoded.toByteArray(Charsets.UTF_8)),
        )

        assertTrue(preview.legacyPresetOnly)
        assertEquals(null, preview.settings)
        assertEquals(listOf(legacyPreset), preview.presets)
        assertTrue(preview.fonts.isEmpty())
        assertTrue(preview.glossaryTerms.isEmpty())
    }

    @Test
    fun settingsBundleReader_migratesLegacyV1SettingsAndProtectsLocalConnections() {
        val legacySettings = sampleSettings().copy(
            overlayFontFileName = "",
            overlayFontDisplayName = "",
            overlayFonts = emptyList(),
            baseUrl = "https://legacy-private.example/v1/",
            cleartextAllowedHosts = listOf("legacy-private.example"),
            targetLang = "zh-TW",
        )
        val manifest = """{"format":"overlay-translator.settings","version":1,"settings":${Json.encodeToString(legacySettings)},"fonts":[]}"""
        val bytes = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }.toByteArray()

        val preview = SettingsBundleTransfer.readPreview(ByteArrayInputStream(bytes))

        assertEquals(1, preview.formatVersion)
        assertEquals(Settings().baseUrl, preview.settings?.baseUrl)
        assertEquals(emptyList<String>(), preview.settings?.cleartextAllowedHosts)
        assertEquals("zh-TW", preview.settings?.targetLang)
        assertEquals(0, preview.settings?.bubbleClusterGap)
        assertEquals(0, preview.settings?.mangaOcrCropPaddingPx)
        assertTrue(preview.skippedSettingFields.isEmpty())
    }

    private fun sampleSettings(): Settings {
        val fontName = storedName("portable".toByteArray())
        val base = Settings(
            baseUrl = "https://portable.example/v1/",
            apiKey = "openai-secret",
            model = "portable-model",
            sourceLang = "ja",
            targetLang = "zh-TW",
            promptTemplate = "portable prompt",
            openAiRequestOptions = OpenAiRequestOptions(
                sendScreenImage = true,
                imageDetail = RemoteImageDetail.CUSTOM,
                customImageDetail = "original",
                thinkingModeEnabled = true,
                reasoningEffort = RemoteReasoningEffort.CUSTOM,
                thinkingParameterFormat = RemoteThinkingParameterFormat.CUSTOM_JSON,
                customReasoningEffort = "fast_plus",
                customThinkingEnabledJson = """{"thinking_level":"{effort}"}""",
                customThinkingDisabledJson = """{"thinking_level":"off"}""",
            ),
            captureLoopIntervalMs = 3456L,
            loopTriggerMode = LoopTriggerMode.FIXED_INTERVAL,
            loopTextStableDurationMs = 1400L,
            loopSkipSimilarFrames = false,
            loopFrameSimilarityThreshold = 0.87f,
            loopTextRegionMode = LoopTextRegionMode.LOWER_SCREEN_FIRST,
            loopTranslateRegionOnly = false,
            retryFailedTranslation = true,
            mergeAdjacentBlocks = true,
            mergeStrength = MergeStrength.ALL,
            translationOutputFollowRecognition = false,
            translationOutputLayout = TranslationOutputLayout.VERTICAL,
            translationOutputDirection = TranslationOutputDirection.LEFT_TO_RIGHT,
            translationGlossaryEnabled = false,
            foregroundAppDetectionMode = ForegroundAppDetectionMode.USAGE_ACCESS,
            sendAppNameToTranslator = true,
            developerOptionsEnabled = true,
            ocrRedBoxModeEnabled = true,
            ocrRedBoxShowSourceText = false,
            ocrRedBoxShowTranslation = true,
            overlayTextSizeSp = 21,
            overlayTextStyle = OverlayTextStyle(bold = true, italic = true, underline = true),
            overlayAlpha = 0.61f,
            overlayFontFileName = fontName,
            overlayFontDisplayName = "Portable.ttf",
            overlayFonts = listOf(OverlayFontEntry(fontName, "Portable.ttf")),
            baiduOcrApiKey = "baidu-key",
            baiduOcrSecretKey = "baidu-secret",
            paddleAiStudioToken = "paddle-token",
            tencentSecretId = "tencent-id",
            tencentSecretKey = "tencent-secret",
            deepSeekToolsApiKey = "deepseek-tools-secret",
            deeplApiKey = "deepl-key",
            deeplCustomToken = "deepl-token",
            youdaoAppKey = "youdao-key",
            youdaoAppSecret = "youdao-secret",
            volcAccessKeyId = "volc-id",
            volcSecretAccessKey = "volc-secret",
            baiduFanyiAppId = "baidu-app-id",
            baiduFanyiSecretKey = "baidu-secret-key",
            floatingButtonSizeDp = 52,
            floatingButtonAlpha = 0.6f,
            floatingWindowWidthDp = 444,
            floatingWindowHeightDp = 222,
            pinnedLanguages = listOf("ja", "zh-TW"),
            cleartextAllowedHosts = listOf("192.168.0.2"),
            floatingMenuItemOrder = FloatingMenu.DEFAULT_ORDER.reversed(),
            arcMenuPageSize = 5,
            floatingButtonSkill = FloatingSkill.GESTURE,
            gestureEdgeEnabled = true,
            gestureEdgeRight = true,
            gestureEdgeHeightPercent = 32,
            gestureTwistEnabled = true, gestureTwistSensitivity = 5, gestureTwistAction = GestureAction.TRANSLATE_SCREEN,
            gestureTiltEnabled = true, gestureTiltSensitivity = 1, gestureTiltAction = GestureAction.LANGUAGE_PAIR,
            gestureBindings = GestureBindings.defaults +
                (PresetGesture.UP to GestureAction.SELECT_WORD) +
                (PresetGesture.S to GestureAction.NONE),
            inputTranslationDoubleAction = InputTranslationDoubleAction.WORD_SELECT,
            dictionaryLookupMode = DictionaryLookupMode.ONLINE,
            dictionaryTapLookupEnabled = false,
            dictionaryPrompt = "portable dictionary prompt",
            localLlmContextSize = 3072,
            localLlmMaxNewTokens = 384,
            localLlmMirror = LlmMirrorChoice.CUSTOM,
            localLlmMirrorUrl = "https://portable.example/models/",
            dbnetProbThresh = 0.31f,
            bubbleClusterGap = 41,
            mangaOcrCropPaddingPx = 17,
        )
        val preset = TranslationPresetCatalog.fromSettings(
            id = "custom_portable",
            name = "Portable",
            shortName = "Port",
            settings = base,
        )
        return base.copy(
            translationPresets = listOf(preset),
            activeTranslationPresetId = preset.id,
        )
    }

    private fun storedName(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return OverlayFontPolicy.storedFileNameForSha256(hex)
    }
}
