package com.gameocr.app.ui

import com.gameocr.app.R
import com.gameocr.app.data.SettingsFieldPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLazyLayoutTest {

    @Test
    fun searchIndex_coversAllSearchableFieldsAndHasRegisteredTargets() {
        val indexed = settingsSearchEntryIds()
        assertEquals(settingsSearchEntryCount(), indexed.size)
        assertEquals(emptySet<String>(), SettingsFieldPolicy.searchEntryIds - indexed)
        assertEquals(emptySet<Int>(), settingsSearchTargetResIds() - SETTINGS_SEARCH_TARGET_RES_IDS)
        assertFalse(R.string.pricing_title in settingsSearchItemLabelResIds())
        assertFalse(R.string.log_tab_billing in settingsSearchItemLabelResIds())
        assertTrue(settingsSearchSectionKeys().all { settingsSectionIndex(it) != null })
    }

    @Test
    fun searchResults_matchBilingualAliasesAndRouteConditionalSettings() {
        fun targets(query: String, panel: Boolean = true, deepSeekTts: Boolean = false) =
            settingsSearchResults(query, emptyMap(), panel, deepSeekTts) { id ->
                when (id) {
                    R.string.settings_quick_panel_hidden_modes -> "未显示的模式"
                    R.string.text_processing_rule_case -> "区分大小写"
                    R.string.settings_tts_deepseek_voice_stella -> "stella"
                    else -> ""
                }
            }.map { it.targetId }

        listOf(
            "原文切换" to R.string.settings_translation_switch_button,
            "tap to zoom" to R.string.settings_bubble_zoom,
            "DeepSeek API Key" to R.string.settings_search_item_deepseek_tools,
            "stella" to R.string.settings_search_item_tts_provider,
            "Baberu OCR" to R.string.settings_search_item_ocr_switch,
            "Hy-MT3" to R.string.settings_search_item_local_llm_model,
            "手动锁定文本方向" to R.string.settings_search_item_manual_orientation,
            "纵向堆叠" to R.string.settings_search_item_manual_orientation,
            "translation order" to R.string.settings_translation_output_direction_label,
            "复制面板" to R.string.settings_search_item_translation_block_interaction,
            "自动适配画面" to R.string.settings_overlay_style_adaptive,
            "vertical offset" to R.string.settings_search_item_offset,
            "自定义 Lua" to R.string.settings_text_processing,
            "区分大小写" to R.string.settings_text_processing,
            "麦克风声音" to R.string.settings_asr_audio_source,
            "Adreno OpenCL" to R.string.model_init_gpu_backend,
        ).forEach { (query, target) -> assertTrue(query, target in targets(query)) }
        assertEquals(listOf(R.string.settings_quick_panel_title), targets("未显示的模式"))
        assertEquals(listOf(R.string.settings_quick_panel_enabled), targets("未显示的模式", panel = false))
        assertTrue(R.string.settings_search_item_tts_provider in targets("DeepSeek API Key", deepSeekTts = true))
    }

    @Test
    fun llmRequestOptions_areSearchableByEveryVisibleControl_tableDriven() {
        data class Case(val name: String, val query: String)

        listOf(
            Case("section title", "LLM 请求参数"),
            Case("user message template", "用户消息模板"),
            Case("Base64", "base64"),
            Case("Unicode", "unicode"),
            Case("system suffix", "系统提示词后缀"),
            Case("temperature", "temperature"),
            Case("top p", "top_p"),
            Case("max tokens", "max_tokens"),
        ).forEach { case ->
            val score = settingsSearchScore(
                query = case.query,
                itemLabel = "LLM 请求参数",
                sectionLabel = "翻译",
                keywords = SETTINGS_SEARCH_LLM_REQUEST_OPTION_KEYWORDS,
            )
            assertTrue(case.name, score != null)
        }
    }

    @Test
    fun sectionIndex_usesStableLazyListOrder() {
        data class Case(val key: String, val expectedIndex: Int)

        listOf(
            Case("general", 0),
            Case("presets", 1),
            Case("translate", 2),
            Case("tts", 3),
            Case("ocr", 4),
            Case("asr", 5),
            Case("overlay", 6),
            Case("word_select", 7),
            Case("capture_region", 8),
            Case("input_translation", 9),
            Case("trigger", 10),
            Case("gestures", 11),
            Case("floating", 12),
            Case("arc_menu", 12),
            Case("developer", 13),
            Case("network", 14),
        ).forEach { case ->
            assertEquals(case.key, case.expectedIndex, settingsSectionIndex(case.key))
        }

        assertNull("unknown search sections must not jump to the first setting", settingsSectionIndex("missing"))
        assertNull("preprocess is nested inside OCR", settingsSectionIndex("preprocess"))
        assertNull("text orientation is nested inside OCR", settingsSectionIndex("text_orientation"))
        assertNull("application language is nested inside general", settingsSectionIndex("app_lang"))
        assertNull("theme mode is nested inside general", settingsSectionIndex("theme_mode"))
        assertEquals(
            "section keys must stay unique",
            SETTINGS_SECTION_KEYS_IN_ORDER.size,
            SETTINGS_SECTION_KEYS_IN_ORDER.toSet().size,
        )
    }

    @Test
    fun overlayRenderingPage_movesOnlyAppearanceControlsAndRoutesSearch_tableDriven() {
        val source = sourceFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt")
            .readText()
            .replace("\r\n", "\n")
        val renderingPage = source
            .substringAfter("val overlayRenderingContent: @Composable () -> Unit = {")
            .substringBefore("\n\n    Scaffold(")
        val mainOverlayCard = source
            .substringAfter("item(key = SectionKeys.OVERLAY)")
            .substringBefore("item(key = SectionKeys.WORD_SELECT)")

        data class MarkerCase(
            val name: String,
            val scope: String,
            val marker: String,
            val expected: Boolean,
        )
        listOf(
            MarkerCase("secondary page owns preview", renderingPage, "OverlayPreviewCard(", true),
            MarkerCase("secondary page does not own display mode", renderingPage, "*SEARCH_TARGET_OVERLAY_MODE", false),
            MarkerCase("secondary page owns theme", renderingPage, "*SEARCH_TARGET_OVERLAY_THEME", true),
            MarkerCase("secondary page owns typography", renderingPage, "*SEARCH_TARGET_OVERLAY_TEXT", true),
            MarkerCase("main card links to secondary page", mainOverlayCard, "R.string.settings_overlay_rendering_title", true),
            MarkerCase("main card owns display mode and floating content", mainOverlayCard, "*SEARCH_TARGET_OVERLAY_MODE", true),
            MarkerCase("main card keeps behavior controls", mainOverlayCard, "SEARCH_TARGET_OVERLAY_DISPLAY + SEARCH_TARGET_OVERLAY_WINDOW + SEARCH_TARGET_OVERLAY_LAYOUT", true),
            MarkerCase("main card no longer renders preview", mainOverlayCard, "OverlayPreviewCard(", false),
            MarkerCase("main card no longer owns theme", mainOverlayCard, "*SEARCH_TARGET_OVERLAY_THEME", false),
            MarkerCase("main card no longer owns typography", mainOverlayCard, "*SEARCH_TARGET_OVERLAY_TEXT", false),
            MarkerCase("search opens secondary page", source, "overlayRenderingOpen = true\n                                            return@clickable", true),
            MarkerCase("search preserves precise target", source, "pendingOverlayRenderingSearchTarget = entry.targetId", true),
        ).forEach { case ->
            assertEquals(case.name, case.expected, case.scope.contains(case.marker))
        }

        data class TargetCase(val name: String, val targetId: Int, val expectedMoved: Boolean)
        listOf(
            TargetCase("render mode stays on main page", R.string.settings_search_item_render_mode, false),
            TargetCase("floating content stays on main page", R.string.settings_search_item_floating_window_content, false),
            TargetCase("theme", R.string.settings_search_item_overlay_theme, true),
            TargetCase("border style", R.string.settings_search_item_border_style, true),
            TargetCase("text size", R.string.settings_search_item_text_size, true),
            TargetCase("text style", R.string.settings_search_item_text_style, true),
            TargetCase("font", R.string.settings_search_item_overlay_font, true),
            TargetCase("alpha", R.string.settings_search_item_alpha, true),
            TargetCase("placement stays on main page", R.string.settings_search_item_placement, false),
            TargetCase("floating lock stays on main page", R.string.settings_search_item_floating_window_locked, false),
            TargetCase("collision stays on main page", R.string.settings_search_item_avoid_collision, false),
        ).forEach { case ->
            assertEquals(
                case.name,
                case.expectedMoved,
                case.targetId in OVERLAY_RENDERING_SEARCH_TARGET_RES_IDS,
            )
        }
    }

    @Test
    fun searchRanking_prefersLabelsThenCurrentValuesThenOptionsAndKeywords() {
        val label = settingsSearchScore(
            query = "translation layout",
            itemLabel = "Translation layout",
            sectionLabel = "Text orientation",
        )
        val current = settingsSearchScore(
            query = "vertical",
            itemLabel = "Translation layout",
            sectionLabel = "Text orientation",
            currentValue = "Vertical",
        )
        val option = settingsSearchScore(
            query = "right to left",
            itemLabel = "Translation layout",
            sectionLabel = "Text orientation",
            optionLabels = listOf("Left to right", "Right to left"),
        )
        val keyword = settingsSearchScore(
            query = "writing mode",
            itemLabel = "Translation layout",
            sectionLabel = "Text orientation",
            keywords = listOf("writing mode"),
        )

        assertEquals(1_000, label)
        assertEquals(700, current)
        assertEquals(550, option)
        assertEquals(400, keyword)
        assertNull(
            settingsSearchScore(
                query = "missing term",
                itemLabel = "Translation layout",
                sectionLabel = "Text orientation",
            )
        )
    }

    @Test
    fun settingsUsesLazySectionsAndRouteOwnedScrollState() {
        val settings = sourceFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt")
            .readText()
            .replace("\r\n", "\n")
        val main = sourceFile("src/main/java/com/gameocr/app/ui/MainActivity.kt")
            .readText()
            .replace("\r\n", "\n")
        data class Case(val name: String, val source: String, val marker: String)

        val cases = mutableListOf(
            Case("lazy settings list", settings, "LazyColumn(\n                state = listState"),
            Case("search index jump", settings, "settingsSectionIndex(entry.sectionKey)"),
            Case("child target registry", settings, "SettingsSearchTargetRegistry"),
            Case("child bring into view", settings, "requester.bringIntoView()"),
            Case("two phase section jump", settings, "listState.scrollToItem(index)"),
            Case("route owns settings list state", main, "val settingsListState = rememberLazyListState()"),
            Case("route passes settings list state", main, "listState = settingsListState"),
            Case("crash log route remains available", main, "Route.Logs -> LogScreen"),
        )
        SETTINGS_SECTION_KEYS_IN_ORDER.forEach { key ->
            val constant = when (key) {
                "general" -> "GENERAL"
                "presets" -> "PRESETS"
                "translate" -> "TRANSLATE"
                "tts" -> "TTS"
                "ocr" -> "OCR"
                "capture_region" -> "CAPTURE_REGION"
                "input_translation" -> "INPUT_TRANSLATION"
                "overlay" -> "OVERLAY"
                "floating" -> "FLOATING"
                "arc_menu" -> "ARC_MENU"
                "asr" -> "ASR"
                "word_select" -> "WORD_SELECT"
                "trigger" -> "TRIGGER"
                "gestures" -> "GESTURES"
                "developer" -> "DEVELOPER"
                "network" -> "NETWORK"
                else -> error("Unhandled settings section key: $key")
            }
            cases += Case("lazy item for $key", settings, "item(key = SectionKeys.$constant)")
        }

        cases.forEach { case -> assertTrue(case.name, case.source.contains(case.marker)) }
        assertFalse("the main settings page must not eagerly compose a vertical Column", settings.contains("verticalScroll(scrollState)"))
    }

    @Test
    fun preprocessControls_areNestedAndSearchableInsideOcrSection() {
        val source = sourceFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt")
            .readText()
            .replace("\r\n", "\n")
        val ocrSection = source
            .substringAfter("item(key = SectionKeys.OCR)")
            .substringBefore("item(key = SectionKeys.OVERLAY)")
        val ocrSearchTargets = source
            .substringAfter("private val SEARCH_TARGET_OCR_ENGINE")
            .substringBefore("private val SEARCH_TARGET_ORIENTATION_DETECTION")

        data class Case(
            val name: String,
            val settingRes: String,
            val searchRes: String,
        )
        listOf(
            Case(
                "upscale",
                "R.string.settings_preprocess_upscale",
                "R.string.settings_search_item_upscale",
            ),
            Case(
                "invert",
                "R.string.settings_preprocess_invert",
                "R.string.settings_search_item_invert",
            ),
            Case(
                "binarize",
                "R.string.settings_preprocess_binarize",
                "R.string.settings_search_item_binarize",
            ),
        ).forEach { case ->
            assertTrue("${case.name} control is not inside OCR", ocrSection.contains(case.settingRes))
            assertTrue(
                "${case.name} is missing from the OCR child search target",
                ocrSearchTargets.contains(case.searchRes),
            )
            assertTrue(
                "${case.name} search entry must route to OCR",
                source.contains(
                    "SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, " +
                        "${case.searchRes},"
                ),
            )
        }

        data class Marker(val name: String, val value: String)
        listOf(
            Marker(
                "collapsed state",
                "var preprocessExpanded by remember { mutableStateOf(false) }",
            ),
            Marker(
                "expand action",
                ".clickable { preprocessExpanded = !preprocessExpanded }",
            ),
            Marker("expanded content", "if (preprocessExpanded)"),
            Marker(
                "cloud upscale warning",
                "cloudOcrUpscaleWarningVisible(ocrEngine, preUpscale)",
            ),
        ).forEach { marker ->
            assertTrue(marker.name, source.contains(marker.value))
        }

        listOf(
            "const val PREPROCESS",
            "item(key = SectionKeys.PREPROCESS)",
            "SEARCH_TARGET_PREPROCESS",
            "SearchEntry(SectionKeys.PREPROCESS",
        ).forEach { removed ->
            assertFalse("legacy preprocess section remains: $removed", source.contains(removed))
        }
    }

    @Test
    fun textOrientationControls_areCollapsedAfterPreprocessInsideOcr_tableDriven() {
        val source = sourceFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt")
            .readText()
            .replace("\r\n", "\n")
        val ocrSection = source
            .substringAfter("item(key = SectionKeys.OCR)")
            .substringBefore("item(key = SectionKeys.OVERLAY)")
        val preprocessHeader = ocrSection.indexOf("R.string.settings_section_preprocess")
        val orientationHeader = ocrSection.indexOf("R.string.settings_text_orientation_section_title")
        assertTrue(
            "orientation fold must follow preprocessing",
            preprocessHeader >= 0 && orientationHeader > preprocessHeader,
        )

        data class MarkerCase(val name: String, val marker: String, val expected: Boolean = true)
        listOf(
            MarkerCase("collapsed state defaults closed", "var textOrientationExpanded by remember { mutableStateOf(false) }"),
            MarkerCase("header toggles expansion", ".clickable { textOrientationExpanded = !textOrientationExpanded }"),
            MarkerCase("content is conditionally composed", "if (textOrientationExpanded)"),
            MarkerCase("orientation content is inside OCR", "textOrientationContent()"),
            MarkerCase("standalone orientation item is removed", "item(key = SectionKeys.TEXT_ORIENTATION)", false),
            MarkerCase("legacy orientation key is removed", "const val TEXT_ORIENTATION", false),
        ).forEach { case ->
            assertEquals(case.name, case.expected, source.contains(case.marker))
        }

        data class SearchCase(val name: String, val target: String)
        listOf(
            SearchCase("auto detection", "R.string.settings_orient_auto_detect_title"),
            SearchCase("manual orientation", "R.string.settings_search_item_manual_orientation"),
            SearchCase("translation follow", "R.string.settings_translation_output_follow_title"),
            SearchCase("translation layout", "R.string.settings_translation_output_layout_label"),
        ).forEach { case ->
            assertTrue(
                "${case.name} search must route to OCR",
                Regex(
                    """SearchEntry\(\s*SectionKeys\.OCR,\s*R\.string\.settings_section_ocr,\s*${Regex.escape(case.target)},"""
                ).containsMatchIn(source),
            )
        }
        assertTrue(
            "orientation search expands the collapsed group",
            source.contains("if (entry.targetId in ORIENTATION_SEARCH_TARGET_RES_IDS)") &&
                source.contains("textOrientationExpanded = true"),
        )
    }

    @Test
    fun modelDownloadProgress_isGlobalAndNotOwnedByPresetSection() {
        val source = sourceFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt")
            .readText()
            .replace("\r\n", "\n")
        val topBarStart = source.indexOf("topBar = {")
        val topBarEnd = source.indexOf("floatingActionButton = {", topBarStart)
        val presetStart = source.indexOf("private fun TranslationPresetSection(")
        val presetEnd = source.indexOf("private fun ModelDownloadProgressCard(", presetStart)
        assertTrue("settings top bar block", topBarStart >= 0 && topBarEnd > topBarStart)
        assertTrue("translation preset block", presetStart >= 0 && presetEnd > presetStart)

        val topBar = source.substring(topBarStart, topBarEnd)
        // The top bar renders a shared feedback block that is defined once before the scaffold.
        val feedback = source.substringAfter("val modelDownloadFeedback: @Composable (Boolean) -> Unit = {")
            .substringBefore("topBar = {")
        val presetSection = source.substring(presetStart, presetEnd)
        data class Case(val name: String, val source: String, val marker: String, val expected: Boolean)
        listOf(
            Case("top bar renders the global download feedback", topBar, "modelDownloadFeedback(false)", true),
            Case("global area observes every active or failed download state", feedback, "if (activeModelDownloads.isNotEmpty() || unresolvedModelDownloadFailure != null)", true),
            Case("global area renders every active download", feedback, "activeModelDownloads.forEach { download ->", true),
            Case("global area renders download progress", feedback, "ModelDownloadProgressCard(", true),
            Case("global area retains terminal failure", feedback, "ModelDownloadFailureCard(", true),
            Case("terminal failure exposes retry", feedback, "viewModel.downloadModelsIndependently(", true),
            Case("each active download exposes its own cancellation", feedback, "viewModel.cancelModelDownload(download.id)", true),
            Case("preset section does not render global progress", presetSection, "ModelDownloadProgressCard(", false),
            Case("preset section does not own progress status", presetSection, "activeDownloadStatus", false),
        ).forEach { case ->
            assertEquals(case.name, case.expected, case.source.contains(case.marker))
        }
    }

    private fun sourceFile(path: String): File = listOf(File(path), File("app", path))
        .firstOrNull(File::isFile)
        ?: error("Source file not found: $path")
}
