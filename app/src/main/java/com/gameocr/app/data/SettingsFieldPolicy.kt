package com.gameocr.app.data

import androidx.annotation.StringRes
import com.gameocr.app.R
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

enum class SettingsPersistence {
    DATA_STORE,
    RUNTIME_ONLY,
}

enum class SettingsPortability {
    PORTABLE,
    DEVICE_LOCAL,
    CREDENTIAL,
    PRIVATE_CONNECTION,
    RUNTIME_ONLY,
}

enum class SettingsDiagnostic {
    VALUE,
    SUMMARY,
    MASKED,
    OMITTED,
}

data class SettingsFieldRule(
    val name: String,
    val persistence: SettingsPersistence = SettingsPersistence.DATA_STORE,
    val portability: SettingsPortability = SettingsPortability.PORTABLE,
    val diagnostic: SettingsDiagnostic = SettingsDiagnostic.VALUE,
    val searchEntryId: String? = null,
)

data class SettingsFieldDecodeResult(
    val settings: Settings,
    val skippedFields: List<String>,
)

internal fun settingsSearchEntryId(@StringRes itemLabelRes: Int): String = "res:$itemLabelRes"

/**
 * Single classification table for every [Settings] constructor property.
 *
 * Export, import preservation, crash diagnostics, and search coverage consume this table so a new
 * setting cannot silently fall through a blacklist or one of several unrelated audit lists.
 */
object SettingsFieldPolicy {
    private fun portable(
        name: String,
        @StringRes searchLabel: Int? = null,
        diagnostic: SettingsDiagnostic = SettingsDiagnostic.VALUE,
    ) = SettingsFieldRule(
        name = name,
        diagnostic = diagnostic,
        searchEntryId = searchLabel?.let(::settingsSearchEntryId),
    )

    private fun deviceLocal(
        name: String,
        @StringRes searchLabel: Int? = null,
        diagnostic: SettingsDiagnostic = SettingsDiagnostic.VALUE,
    ) = SettingsFieldRule(
        name = name,
        portability = SettingsPortability.DEVICE_LOCAL,
        diagnostic = diagnostic,
        searchEntryId = searchLabel?.let(::settingsSearchEntryId),
    )

    private fun credential(name: String, @StringRes searchLabel: Int? = null) = SettingsFieldRule(
        name = name,
        portability = SettingsPortability.CREDENTIAL,
        diagnostic = SettingsDiagnostic.MASKED,
        searchEntryId = searchLabel?.let(::settingsSearchEntryId),
    )

    private fun privateConnection(name: String, @StringRes searchLabel: Int? = null) = SettingsFieldRule(
        name = name,
        portability = SettingsPortability.PRIVATE_CONNECTION,
        diagnostic = SettingsDiagnostic.SUMMARY,
        searchEntryId = searchLabel?.let(::settingsSearchEntryId),
    )

    val rules: List<SettingsFieldRule> = listOf(
        privateConnection("baseUrl", R.string.settings_search_item_base_url),
        credential("apiKey", R.string.settings_search_item_api_key),
        portable("model", R.string.settings_search_item_model_name),
        privateConnection("anthropicBaseUrl", R.string.settings_search_item_anthropic_base_url),
        credential("anthropicApiKey", R.string.settings_search_item_anthropic_api_key),
        portable("anthropicModel", R.string.settings_search_item_anthropic_model),
        portable("sourceLang", R.string.settings_search_item_source_lang),
        portable("targetLang", R.string.settings_search_item_target_lang),
        portable("promptTemplate", R.string.settings_search_item_prompt, SettingsDiagnostic.SUMMARY),
        portable(
            "openAiRequestOptions",
            R.string.settings_openai_request_options_title,
            SettingsDiagnostic.SUMMARY,
        ),
        portable("ocrEngine", R.string.settings_search_item_ocr_switch),
        deviceLocal("autoOcr", R.string.settings_search_item_ocr_switch),
        portable("captureLoopIntervalMs", R.string.settings_search_item_loop_interval),
        portable("loopTriggerMode", R.string.settings_search_item_loop_trigger_mode),
        portable("loopTextStableDurationMs", R.string.settings_search_item_loop_trigger_mode),
        portable("loopCaptureVibrationEnabled", R.string.settings_loop_capture_vibration),
        portable("loopSkipSimilarFrames", R.string.settings_search_item_loop_similarity),
        portable("loopFrameSimilarityThreshold", R.string.settings_search_item_loop_similarity),
        portable("loopTextRegionMode", R.string.settings_search_item_loop_region),
        portable("loopTranslateRegionOnly", R.string.settings_search_item_loop_region),
        portable("developerOptionsEnabled", R.string.settings_search_item_developer_ocr),
        portable("performanceOverlayEnabled", R.string.settings_performance_overlay_label),
        portable("ocrScreenshotSavingEnabled", R.string.settings_search_item_developer_ocr),
        portable("disableTranslationCache", R.string.settings_search_item_developer_ocr),
        portable("hideOcrNoTextHint", R.string.settings_hide_ocr_no_text_hint_label),
        portable("shareEntireScreen", R.string.settings_share_entire_screen),
        portable("translationContextMode", R.string.settings_translation_mode),
        portable("ocrRedBoxModeEnabled", R.string.settings_search_item_developer_ocr),
        portable("ocrRedBoxShowSourceText", R.string.settings_search_item_developer_ocr),
        portable("ocrRedBoxShowTranslation", R.string.settings_search_item_developer_ocr),
        deviceLocal("captureRegion", diagnostic = SettingsDiagnostic.SUMMARY),
        deviceLocal("captureRegionSavedScreenW"),
        deviceLocal("captureRegionSavedScreenH"),
        portable("captureRegionBorderEnabled", R.string.settings_capture_region_border_enabled),
        portable("captureRegionHideOnCapture", R.string.settings_capture_region_hide_on_capture),
        portable("captureRegionBorderColor", R.string.settings_capture_region_border_color),
        portable("captureRegionBorderWidthDp", R.string.settings_capture_region_border_width_format),
        portable("captureRegionBorderStyle", R.string.settings_floating_window_border_style_label),
        portable("captureRegionAdjustmentEnabled", R.string.settings_capture_region_move_enabled),
        portable("overlayStyleMode", R.string.settings_search_item_overlay_theme),
        portable("overlayTextSizeSp", R.string.settings_search_item_text_size),
        portable("overlayTextStyle", R.string.settings_search_item_text_style),
        portable("overlayAlpha", R.string.settings_search_item_alpha),
        portable("overlayFontFileName", R.string.settings_search_item_overlay_font, SettingsDiagnostic.SUMMARY),
        portable("overlayFontDisplayName", R.string.settings_search_item_overlay_font, SettingsDiagnostic.SUMMARY),
        portable("overlayFonts", R.string.settings_search_item_overlay_font, SettingsDiagnostic.SUMMARY),
        portable("streamingTranslate", R.string.settings_search_item_streaming),
        portable("retryFailedTranslation", R.string.settings_search_item_failed_translation_retry),
        portable("ttsEnabled", R.string.settings_search_item_tts_enable),
        portable("ttsProvider", R.string.settings_search_item_tts_provider),
        portable("ttsVoice", R.string.settings_search_item_tts_provider),
        portable("ttsEmotion", R.string.settings_search_item_tts_provider),
        portable("ttsSpeed", R.string.settings_search_item_tts_provider),
        portable("ttsPitch", R.string.settings_search_item_tts_provider),
        portable("ttsGainDb", R.string.settings_search_item_tts_provider),
        privateConnection("ttsHttpBaseUrl", R.string.settings_search_item_tts_http),
        credential("ttsHttpBearerToken", R.string.settings_search_item_tts_http),
        portable("ttsHttpResponseMode", R.string.settings_search_item_tts_http),
        portable("ttsVolcengineResource", R.string.settings_search_item_tts_provider),
        privateConnection("ttsVolcengineBaseUrl", R.string.settings_search_item_tts_provider),
        credential("ttsVolcengineApiKey", R.string.settings_search_item_tts_provider),
        portable("ttsVolcengineSpeaker", R.string.settings_search_item_tts_provider),
        portable("ttsVolcengineModel", R.string.settings_search_item_tts_provider),
        portable(
            "ttsVolcengineContext",
            R.string.settings_search_item_tts_provider,
            SettingsDiagnostic.SUMMARY,
        ),
        portable("ttsVolcenginePitch", R.string.settings_search_item_tts_provider),
        portable("ttsVolcengineToneFidelity", R.string.settings_search_item_tts_provider),
        portable("ttsMiniMaxModel", R.string.settings_search_item_tts_provider),
        privateConnection("ttsMiniMaxBaseUrl", R.string.settings_search_item_tts_provider),
        credential("ttsMiniMaxApiKey", R.string.settings_search_item_tts_provider),
        portable("ttsMiniMaxVoice", R.string.settings_search_item_tts_provider),
        portable("ttsMiniMaxEmotion", R.string.settings_search_item_tts_provider),
        portable("ttsMiniMaxSpeed", R.string.settings_search_item_tts_provider),
        portable("ttsMiniMaxPitch", R.string.settings_search_item_tts_provider),
        portable("ttsMimoModel", R.string.settings_search_item_tts_provider),
        privateConnection("ttsMimoBaseUrl", R.string.settings_search_item_tts_provider),
        credential("ttsMimoApiKey", R.string.settings_search_item_tts_provider),
        portable("ttsMimoVoice", R.string.settings_search_item_tts_provider),
        portable(
            "ttsMimoInstruction",
            R.string.settings_search_item_tts_provider,
            SettingsDiagnostic.SUMMARY,
        ),
        portable(
            "ttsMimoVoiceDesignPrompt",
            R.string.settings_search_item_tts_provider,
            SettingsDiagnostic.SUMMARY,
        ),
        portable(
            "ttsMimoVoiceCloneInstruction",
            R.string.settings_search_item_tts_provider,
            SettingsDiagnostic.SUMMARY,
        ),
        deviceLocal(
            "ttsMimoVoiceSampleUri",
            R.string.settings_search_item_tts_provider,
            SettingsDiagnostic.OMITTED,
        ),
        portable("ttsDeepSeekVoice", R.string.settings_search_item_tts_provider),
        portable("renderMode", R.string.settings_search_item_render_mode),
        portable("translationBlockInteractionMode", R.string.settings_search_item_translation_block_interaction),
        portable("translationSwitchButtonEnabled", R.string.settings_translation_switch_button),
        portable("bubbleZoomEnabled", R.string.settings_bubble_zoom),
        portable("overlayPlacement", R.string.settings_search_item_placement),
        portable("overlayTheme", R.string.settings_search_item_overlay_theme),
        portable("customBgColor", R.string.settings_search_item_custom_theme),
        portable("customFgColor", R.string.settings_search_item_custom_theme),
        portable("customBorderColor", R.string.settings_search_item_custom_theme),
        portable("customBorderWidth", R.string.settings_search_item_custom_theme),
        portable("overlayOffsetX", R.string.settings_search_item_offset),
        portable("overlayOffsetY", R.string.settings_search_item_offset),
        portable("preprocess", R.string.settings_search_item_upscale),
        portable("textOrientationAutoDetect", R.string.settings_orient_auto_detect_title),
        portable("captureContentOrientation", R.string.settings_capture_content_orientation_label),
        portable("manualTextOrientation", R.string.settings_search_item_manual_orientation),
        portable("translationOutputFollowRecognition", R.string.settings_translation_output_follow_title),
        portable("translationOutputLayout", R.string.settings_translation_output_layout_label),
        portable("translationOutputDirection", R.string.settings_translation_output_layout_label),
        credential("baiduOcrApiKey", R.string.settings_search_item_baidu_api_key),
        credential("baiduOcrSecretKey", R.string.settings_search_item_baidu_api_key),
        portable("baiduOcrEndpoint", R.string.settings_search_item_baidu_endpoint),
        portable("baiduOcrLanguage", R.string.settings_search_item_baidu_lang),
        privateConnection("umiOcrBaseUrl", R.string.settings_search_item_umi_ocr),
        privateConnection("lunaOcrBaseUrl", R.string.settings_search_item_luna_ocr),
        credential("paddleAiStudioToken", R.string.settings_search_item_paddle_ai_studio),
        credential("tencentSecretId", R.string.settings_search_item_tencent_secret),
        credential("tencentSecretKey", R.string.settings_search_item_tencent_secret),
        credential("deepSeekToolsApiKey", R.string.settings_search_item_deepseek_tools),
        portable("tencentRegion", R.string.settings_search_item_tencent_region),
        portable("tencentOcrEndpoint", R.string.settings_search_item_tencent_endpoint),
        portable("tencentOcrLanguage", R.string.settings_search_item_tencent_lang),
        portable("paddleModelVersion", R.string.settings_search_item_paddle_download),
        portable("paddleDetectionProfile", R.string.settings_search_item_dbnet_advanced),
        privateConnection("paddleModelMirrorUrl", R.string.settings_search_item_paddle_download),
        privateConnection("mangaOcrModelMirrorUrl", R.string.settings_search_item_manga_ocr_download),
        // Keep the hidden optional package mirror in storage/import/export, but do not expose a
        // search destination while its user-facing management UI is disabled.
        privateConnection("orientationModelMirrorUrl"),
        portable("a11yVolumeTrigger", R.string.settings_search_item_a11y_volume),
        portable("translatorEngine", R.string.settings_search_item_translator_engine),
        portable("openAiProvider", R.string.settings_search_item_translator_engine),
        portable("translationGlossaryEnabled", R.string.settings_glossary_enabled),
        portable("sourcePreservationEnabled"),
        portable("skipFreeTextTranslation", R.string.settings_skip_free_text_title),
        portable("translationMemoryEnabled"),
        portable("foregroundAppDetectionMode", R.string.settings_foreground_app_detection),
        portable("sendAppNameToTranslator", R.string.settings_send_app_name),
        credential("deeplApiKey", R.string.settings_search_item_deepl_api_key),
        portable("deeplPro", R.string.settings_search_item_deepl_pro),
        portable("deeplProtocol", R.string.settings_search_item_deepl_advanced),
        privateConnection("deeplBaseUrl", R.string.settings_search_item_deepl_advanced),
        portable("deeplBearerAuth", R.string.settings_search_item_deepl_advanced),
        credential("deeplCustomToken", R.string.settings_search_item_deepl_advanced),
        portable("niuTransMode", R.string.settings_search_item_niutrans),
        credential("niuTransApiKey", R.string.settings_search_item_niutrans),
        credential("niuTransAppId", R.string.settings_search_item_niutrans),
        portable("niuTransTermLibraryId", R.string.settings_search_item_niutrans),
        portable("niuTransMemoryLibraryId", R.string.settings_search_item_niutrans),
        credential("youdaoAppKey", R.string.settings_search_item_youdao_pictrans),
        credential("youdaoAppSecret", R.string.settings_search_item_youdao_pictrans),
        credential("volcAccessKeyId", R.string.settings_search_item_volc),
        credential("volcSecretAccessKey", R.string.settings_search_item_volc),
        portable("volcRegion", R.string.settings_search_item_volc),
        credential("baiduFanyiAppId", R.string.settings_search_item_baidu_fanyi),
        credential("baiduFanyiSecretKey", R.string.settings_search_item_baidu_fanyi),
        portable("floatingButtonSizeDp", R.string.settings_search_item_floating_size),
        portable("floatingButtonAlpha", R.string.settings_search_item_floating_alpha),
        deviceLocal("floatingButtonAccessibilityOverlay", R.string.settings_floating_button_compatibility),
        deviceLocal("floatingButtonX"),
        deviceLocal("floatingButtonY"),
        portable("floatingButtonSnapToEdge", R.string.settings_search_item_floating_snap),
        portable("floatingButtonAutoDock", R.string.settings_search_item_floating_auto_dock),
        portable("floatingButtonDockInsetDp", R.string.settings_search_item_floating_dock_inset),
        deviceLocal("floatingWindowX", R.string.settings_search_item_floating_window_reset),
        deviceLocal("floatingWindowY", R.string.settings_search_item_floating_window_reset),
        deviceLocal("floatingWindowWidthDp", R.string.settings_search_item_floating_window_reset),
        deviceLocal("floatingWindowHeightDp", R.string.settings_search_item_floating_window_reset),
        portable("floatingWindowContentMode", R.string.settings_search_item_floating_window_content),
        portable("floatingWindowLocked", R.string.settings_search_item_floating_window_locked),
        portable("floatingWindowAutoCloseSeconds", R.string.settings_floating_window_auto_close_seconds),
        portable(
            "floatingWindowAutoHideWhenObstructing",
            R.string.settings_search_item_floating_window_auto_hide,
        ),
        portable("customBorderStyle", R.string.settings_search_item_border_style),
        portable("overlayAllowWrap", R.string.settings_search_item_allow_wrap),
        portable("overlayAvoidCollision", R.string.settings_search_item_avoid_collision),
        portable("apiTimeoutSeconds", R.string.settings_search_item_api_timeout),
        portable("mergeAdjacentBlocks", R.string.settings_search_item_merge_adjacent),
        portable("mergeStrength", R.string.settings_search_item_merge_strength),
        portable("pinnedLanguages", R.string.settings_search_item_source_lang, SettingsDiagnostic.SUMMARY),
        deviceLocal(
            "mlKitRecentSourceLanguages",
            R.string.settings_search_item_source_lang,
            SettingsDiagnostic.SUMMARY,
        ),
        privateConnection("cleartextAllowedHosts", R.string.settings_search_item_cleartext_hosts),
        portable("floatingMenuItemOrder", R.string.settings_search_item_arc_menu_order, SettingsDiagnostic.SUMMARY),
        portable("arcMenuPageSize", R.string.settings_search_item_arc_menu_order),
        portable("quickPanelEnabled", R.string.settings_quick_panel_enabled),
        portable("quickPanelModeSlots", R.string.settings_quick_panel_title),
        portable("floatingButtonSkill", R.string.settings_search_item_arc_menu_order),
        portable("asrAudioSource", R.string.settings_asr_audio_source),
        portable("asrTranscriptionOnly", R.string.settings_asr_transcription_only),
        portable("asrEngine", R.string.settings_asr_title),
        portable("asrWhisperVariant", R.string.settings_asr_whisper_variant),
        portable("asrCloudModel", R.string.settings_asr_cloud_model),
        portable("asrCloudProvider", R.string.settings_asr_group_cloud),
        credential("asrCloudConnections", R.string.settings_asr_group_cloud),
        portable("asrLanguage", R.string.settings_asr_language),
        portable("asrSegmentation", R.string.settings_asr_title, SettingsDiagnostic.SUMMARY),
        portable("asrHints", R.string.settings_asr_title, SettingsDiagnostic.SUMMARY),
        portable("asrMaxDisplayedRecords", R.string.settings_asr_max_records),
        credential("asrDashScopeApiKey", R.string.settings_asr_group_cloud),
        portable("gestureBindings", R.string.gesture_mode),
        portable("gestureGlobalEnabled", R.string.gesture_global_enabled),
        portable("gestureEdgeEnabled", R.string.gesture_mode),
        portable("gestureEdgeRight", R.string.gesture_mode),
        portable("gestureEdgeHeightPercent", R.string.gesture_mode),
        portable("gestureTwistEnabled", R.string.gesture_mode),
        portable("gestureTwistSensitivity", R.string.gesture_mode),
        portable("gestureTwistAction", R.string.gesture_mode),
        portable("gestureTiltEnabled", R.string.gesture_mode),
        portable("gestureTiltSensitivity", R.string.gesture_mode),
        portable("gestureTiltAction", R.string.gesture_mode),
        portable(
            "inputTranslationDoubleAction",
            R.string.settings_search_item_input_translation,
        ),
        portable("wordSelectPreciseAdjust"),
        portable("wordSelectCardMode"),
        portable("wordSelectExtractOnly", R.string.settings_word_select_extract_only),
        portable("wordSelectRememberRegion"),
        deviceLocal("wordSelectLastRegion"),
        deviceLocal("wordSelectLastRegionSavedScreenW"),
        deviceLocal("wordSelectLastRegionSavedScreenH"),
        portable("dictionaryLookupMode", R.string.settings_manage_dictionary_library),
        portable("dictionaryTapLookupEnabled", R.string.settings_manage_dictionary_library),
        portable("dictionaryPrompt", diagnostic = SettingsDiagnostic.SUMMARY),
        portable("localLlmContextSize", R.string.settings_search_item_local_llm_model),
        portable("localLlmMaxNewTokens", R.string.settings_search_item_local_llm_model),
        // The imported model file exists only on this device; never export or import its ID.
        deviceLocal("localModelId"),
        SettingsFieldRule(
            name = "runtimeLocalModelConfig",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        SettingsFieldRule(
            name = "runtimeLocalModelName",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        portable("dbnetProbThresh", R.string.settings_search_item_dbnet_advanced),
        portable("dbnetBoxScoreThresh", R.string.settings_search_item_dbnet_advanced),
        portable("dbnetUnclipRatio", R.string.settings_search_item_dbnet_advanced),
        portable("mangaOcrDbnetUnclipRatio", R.string.settings_search_item_dbnet_advanced),
        portable("bubbleClusterGap"),
        portable("mangaOcrCropPaddingPx"),
        portable("localLlmMirror", R.string.settings_search_item_llm_mirror),
        privateConnection("localLlmMirrorUrl", R.string.settings_search_item_llm_mirror),
        portable("translationPresets", R.string.settings_section_translation_presets, SettingsDiagnostic.SUMMARY),
        portable("activeTranslationPresetId", R.string.settings_section_translation_presets, SettingsDiagnostic.SUMMARY),
        deviceLocal("builtInMangaPresetDeleted"),
        SettingsFieldRule(
            name = "runtimeTranslationContext",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        SettingsFieldRule(
            name = "runtimeTextProcessingSnapshot",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        SettingsFieldRule(
            name = "runtimeTranslationPromptContext",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        SettingsFieldRule(
            name = "runtimeTranslationVisualContext",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        SettingsFieldRule(
            name = "runtimeTranslationScopePackage",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
        SettingsFieldRule(
            name = "runtimeTranslationScopeLabel",
            persistence = SettingsPersistence.RUNTIME_ONLY,
            portability = SettingsPortability.RUNTIME_ONLY,
            diagnostic = SettingsDiagnostic.OMITTED,
        ),
    )

    init {
        require(rules.map(SettingsFieldRule::name).distinct().size == rules.size) {
            "Settings field policy contains duplicate names."
        }
    }

    val portableFieldNames: Set<String> = rules
        .filter { it.portability == SettingsPortability.PORTABLE }
        .mapTo(linkedSetOf(), SettingsFieldRule::name)

    val protectedFieldNames: Set<String> = rules
        .filterNot { it.portability == SettingsPortability.PORTABLE }
        .mapTo(linkedSetOf(), SettingsFieldRule::name)

    val searchEntryIds: Set<String> = rules.mapNotNullTo(linkedSetOf(), SettingsFieldRule::searchEntryId)

    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
        ignoreUnknownKeys = true
    }

    fun encodePortable(settings: Settings): JsonObject {
        val encoded = json.encodeToJsonElement(
            MangaOcrSettingsPolicy.normalize(settings)
        ).asObject()
        return JsonObject(encoded.filterKeys(portableFieldNames::contains))
    }

    fun decodePortable(values: JsonObject): SettingsFieldDecodeResult {
        val defaults = json.encodeToJsonElement(Settings()).asObject().toMutableMap()
        val skipped = mutableListOf<String>()
        migratePortableAliases(values).forEach { (name, value) ->
            if (name !in portableFieldNames) return@forEach
            val candidate = JsonObject(defaults + (name to value))
            if (runCatching { json.decodeFromJsonElement<Settings>(candidate) }.isSuccess) {
                defaults[name] = value
            } else {
                skipped += name
            }
        }
        return SettingsFieldDecodeResult(
            settings = MangaOcrSettingsPolicy.normalize(
                json.decodeFromJsonElement<Settings>(JsonObject(defaults)).withoutConflictingBubbleZoom()
            ),
            skippedFields = skipped.sorted(),
        )
    }

    private fun migratePortableAliases(values: JsonObject): JsonObject {
        if ("retryFailedTranslation" in values || "retryEmptyTranslation" !in values) return values
        return JsonObject(
            values.toMutableMap().apply {
                this["retryFailedTranslation"] = remove("retryEmptyTranslation")!!
            }
        )
    }

    fun applyPortable(current: Settings, imported: Settings): Settings {
        val currentValues = json.encodeToJsonElement(current).asObject()
        val importedValues = json.encodeToJsonElement(imported).asObject()
        val merged = currentValues.toMutableMap()
        portableFieldNames.forEach { name -> importedValues[name]?.let { merged[name] = it } }
        return MangaOcrSettingsPolicy.normalize(
            json.decodeFromJsonElement<Settings>(JsonObject(merged)).copy(
                runtimeTranslationContext = current.runtimeTranslationContext,
                runtimeTextProcessingSnapshot = current.runtimeTextProcessingSnapshot,
                runtimeTranslationPromptContext = current.runtimeTranslationPromptContext,
                runtimeTranslationVisualContext = current.runtimeTranslationVisualContext,
                runtimeTranslationScopePackage = current.runtimeTranslationScopePackage,
                runtimeTranslationScopeLabel = current.runtimeTranslationScopeLabel,
                localModelId = current.localModelId,
                runtimeLocalModelConfig = current.runtimeLocalModelConfig,
                runtimeLocalModelName = current.runtimeLocalModelName,
            ).withoutConflictingBubbleZoom()
        )
    }

    fun formatDiagnostics(settings: Settings): String {
        val encoded = json.encodeToJsonElement(
            MangaOcrSettingsPolicy.normalize(settings)
        ).asObject()
        return buildString {
            rules.forEach { rule ->
                append("  ").append(rule.name).append(": ")
                append(diagnosticValue(rule, encoded[rule.name]))
                append('\n')
            }
        }
    }

    private fun diagnosticValue(rule: SettingsFieldRule, value: JsonElement?): String = when (rule.diagnostic) {
        SettingsDiagnostic.OMITTED -> "<omitted>"
        SettingsDiagnostic.MASKED -> if (value.isBlankValue()) "<empty>" else "<set>"
        SettingsDiagnostic.SUMMARY -> when (value) {
            null, JsonNull -> "<empty>"
            is JsonArray -> "${value.size} item(s)"
            is JsonObject -> if (value.isEmpty()) "<empty>" else "<set>"
            is JsonPrimitive -> when {
                value.isString -> if (value.content.isBlank()) "<empty>" else "<configured; ${value.content.length} chars>"
                value.booleanOrNull != null -> value.content
                else -> value.content
            }
        }
        SettingsDiagnostic.VALUE -> when (value) {
            null, JsonNull -> "<none>"
            is JsonArray -> "${value.size} item(s)"
            is JsonObject -> if (value.isEmpty()) "<empty>" else value.toString().take(200)
            is JsonPrimitive -> value.contentOrNull ?: value.toString()
        }
    }

    private fun JsonElement?.isBlankValue(): Boolean = when (this) {
        null, JsonNull -> true
        is JsonPrimitive -> isString && content.isBlank()
        is JsonArray -> isEmpty()
        is JsonObject -> isEmpty()
    }

    private fun JsonElement.asObject(): JsonObject = this as? JsonObject
        ?: error("Serialized settings must be a JSON object.")
}
