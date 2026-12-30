package com.gameocr.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.gameocr.app.R
import com.gameocr.app.capture.CaptureRegion
import com.gameocr.app.capture.CaptureRegionBorderStyle
import com.gameocr.app.capture.normalizedCaptureRegionBorderWidthDp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore("game_ocr_settings")

private fun normalizeLoopFrameSimilarity(value: Float): Float =
    if (value.isFinite()) value.coerceIn(0.50f, 0.99f) else 0.95f

private fun normalizeLoopTextStableDuration(value: Long): Long = value.coerceIn(100L, 2000L)

@Singleton
class SettingsRepository internal constructor(
    private val context: Context,
    secretCipher: SettingsSecretCipher,
    private val settingsStore: DataStore<Preferences>,
) {
    @Inject
    constructor(@ApplicationContext context: Context, secretCipher: SettingsSecretCipher) :
        this(context, secretCipher, context.dataStore)

    private object Keys {
        val BaseUrl = stringPreferencesKey("base_url")
        val ApiKey = stringPreferencesKey("api_key")
        val PresetCredentialsMigrated = booleanPreferencesKey("local_preset_credentials_migrated_v1")
        val Model = stringPreferencesKey("model")
        val AnthropicBaseUrl = stringPreferencesKey("anthropic_base_url")
        val AnthropicApiKey = stringPreferencesKey("anthropic_api_key")
        val AnthropicModel = stringPreferencesKey("anthropic_model")
        val SourceLang = stringPreferencesKey("source_lang")
        val TargetLang = stringPreferencesKey("target_lang")
        val Prompt = stringPreferencesKey("prompt")
        val OpenAiRequestOptions = stringPreferencesKey("openai_request_options_json")
        val OcrEngine = stringPreferencesKey("ocr_engine")
        val AutoOcr = stringPreferencesKey("auto_ocr")
        val LoopInterval = longPreferencesKey("loop_interval_ms")
        val LoopTriggerMode = stringPreferencesKey("loop_trigger_mode")
        val LoopTextStableDuration = longPreferencesKey("loop_text_stable_duration_ms")
        val LoopCaptureVibrationEnabled = booleanPreferencesKey("loop_capture_vibration_enabled")
        val LoopSkipSimilarFrames = booleanPreferencesKey("loop_skip_similar_frames")
        val LoopFrameSimilarityThreshold = floatPreferencesKey("loop_frame_similarity_threshold")
        val LoopTextRegionMode = stringPreferencesKey("loop_text_region_mode")
        val LoopTranslateRegionOnly = booleanPreferencesKey("loop_translate_region_only")
        val DeveloperOptionsEnabled = booleanPreferencesKey("developer_options_enabled")
        val ShareEntireScreen = booleanPreferencesKey("share_entire_screen")
        val PerformanceOverlayEnabled = booleanPreferencesKey("performance_overlay_enabled")
        val OcrScreenshotSavingEnabled = booleanPreferencesKey("ocr_screenshot_saving_enabled")
        val DisableTranslationCache = booleanPreferencesKey("disable_translation_cache")
        val HideOcrNoTextHint = booleanPreferencesKey("hide_ocr_no_text_hint")
        val TranslationContextMode = stringPreferencesKey("translation_context_mode")
        val OcrRedBoxModeEnabled = booleanPreferencesKey("ocr_red_box_mode_enabled")
        val OcrRedBoxShowSourceText = booleanPreferencesKey("ocr_red_box_show_source_text")
        val OcrRedBoxShowTranslation = booleanPreferencesKey("ocr_red_box_show_translation")
        val OverlayStyleMode = stringPreferencesKey("overlay_style_mode")
        val TextSize = intPreferencesKey("overlay_text_size")
        val OverlayTextStyle = stringPreferencesKey("overlay_text_style_json")
        val Alpha = floatPreferencesKey("overlay_alpha")
        val OverlayFontFileName = stringPreferencesKey("overlay_font_file_name")
        val OverlayFontDisplayName = stringPreferencesKey("overlay_font_display_name")
        val OverlayFonts = stringPreferencesKey("overlay_fonts_json")
        val Region = stringPreferencesKey("capture_region_json")
        val RegionSavedW = intPreferencesKey("capture_region_saved_screen_w")
        val RegionSavedH = intPreferencesKey("capture_region_saved_screen_h")
        val RegionBorderEnabled = booleanPreferencesKey("capture_region_border_enabled")
        val RegionHideOnCapture = booleanPreferencesKey("capture_region_hide_on_capture")
        val RegionBorderColor = intPreferencesKey("capture_region_border_color")
        val RegionBorderWidth = intPreferencesKey("capture_region_border_width_dp")
        val RegionBorderStyle = stringPreferencesKey("capture_region_border_style")
        val RegionAdjustmentEnabled = booleanPreferencesKey("capture_region_adjustment_enabled")
        val Streaming = booleanPreferencesKey("streaming_translate")
        val RetryFailedTranslation = booleanPreferencesKey("retry_failed_translation")
        val LegacyRetryEmptyTranslation = booleanPreferencesKey("retry_empty_translation")
        val TtsEnabled = booleanPreferencesKey("tts_enabled")
        val TtsProvider = stringPreferencesKey("tts_provider")
        val TtsVoice = stringPreferencesKey("tts_voice")
        val TtsEmotion = stringPreferencesKey("tts_emotion")
        val TtsSpeed = floatPreferencesKey("tts_speed")
        val TtsPitch = floatPreferencesKey("tts_pitch")
        val TtsGainDb = intPreferencesKey("tts_gain_db")
        val TtsHttpBaseUrl = stringPreferencesKey("tts_http_base_url")
        val TtsHttpBearerToken = stringPreferencesKey("tts_http_bearer_token")
        val TtsHttpResponseMode = stringPreferencesKey("tts_http_response_mode")
        val TtsVolcengineResource = stringPreferencesKey("tts_volcengine_resource")
        val TtsVolcengineBaseUrl = stringPreferencesKey("tts_volcengine_base_url")
        val TtsVolcengineApiKey = stringPreferencesKey("tts_volcengine_api_key")
        val TtsVolcengineSpeaker = stringPreferencesKey("tts_volcengine_speaker")
        val TtsVolcengineModel = stringPreferencesKey("tts_volcengine_model")
        val TtsVolcengineContext = stringPreferencesKey("tts_volcengine_context")
        val TtsVolcenginePitch = intPreferencesKey("tts_volcengine_pitch")
        val TtsVolcengineToneFidelity = booleanPreferencesKey("tts_volcengine_tone_fidelity")
        val TtsMiniMaxModel = stringPreferencesKey("tts_minimax_model")
        val TtsMiniMaxBaseUrl = stringPreferencesKey("tts_minimax_base_url")
        val TtsMiniMaxApiKey = stringPreferencesKey("tts_minimax_api_key")
        val TtsMiniMaxVoice = stringPreferencesKey("tts_minimax_voice")
        val TtsMiniMaxEmotion = stringPreferencesKey("tts_minimax_emotion")
        val TtsMiniMaxSpeed = floatPreferencesKey("tts_minimax_speed")
        val TtsMiniMaxPitch = intPreferencesKey("tts_minimax_pitch")
        val TtsMimoModel = stringPreferencesKey("tts_mimo_model")
        val TtsMimoBaseUrl = stringPreferencesKey("tts_mimo_base_url")
        val TtsMimoApiKey = stringPreferencesKey("tts_mimo_api_key")
        val TtsDeepSeekVoice = stringPreferencesKey("tts_deepseek_voice")
        val DeepSeekToolsApiKey = stringPreferencesKey("deepseek_tools_api_key")
        val TtsMimoVoice = stringPreferencesKey("tts_mimo_voice")
        // Legacy single field, read only for migration.
        val TtsMimoInstruction = stringPreferencesKey("tts_mimo_instruction")
        val TtsMimoPresetInstruction = stringPreferencesKey("tts_mimo_preset_instruction")
        val TtsMimoVoiceDesignPrompt = stringPreferencesKey("tts_mimo_voice_design_prompt")
        val TtsMimoVoiceCloneInstruction = stringPreferencesKey("tts_mimo_voice_clone_instruction")
        val TtsMimoVoiceSampleUri = stringPreferencesKey("tts_mimo_voice_sample_uri")
        val RenderModeKey = stringPreferencesKey("render_mode")
        val TranslationBlockInteractionMode = stringPreferencesKey("translation_block_interaction_mode")
        val TranslationSwitchButtonEnabled = booleanPreferencesKey("translation_switch_button_enabled")
        val BubbleZoomEnabled = booleanPreferencesKey("bubble_zoom_enabled")
        val Upscale = booleanPreferencesKey("pre_upscale")
        val Invert = booleanPreferencesKey("pre_invert")
        val Binarize = booleanPreferencesKey("pre_binarize")
        val BaiduKey = stringPreferencesKey("baidu_api_key")
        val BaiduSecret = stringPreferencesKey("baidu_secret_key")
        val A11yVolume = booleanPreferencesKey("a11y_volume_trigger")
        val TencentId = stringPreferencesKey("tencent_secret_id")
        val TencentKey = stringPreferencesKey("tencent_secret_key")
        val TencentRegion = stringPreferencesKey("tencent_region")
        val Placement = stringPreferencesKey("overlay_placement")
        val PaddleVersion = stringPreferencesKey("paddle_model_version")
        val PaddleDetectionProfile = stringPreferencesKey("paddle_detection_profile")
        val PaddleMirror = stringPreferencesKey("paddle_mirror_url")
        val MangaOcrMirror = stringPreferencesKey("manga_ocr_mirror_url")
        val OrientationModelMirror = stringPreferencesKey("orientation_model_mirror_url")
        val OffsetX = intPreferencesKey("overlay_offset_x")
        val OffsetY = intPreferencesKey("overlay_offset_y")
        val ThemeKey = stringPreferencesKey("overlay_theme")
        val CustomBg = intPreferencesKey("overlay_custom_bg")
        val CustomFg = intPreferencesKey("overlay_custom_fg")
        val CustomBorder = intPreferencesKey("overlay_custom_border")
        val CustomBorderW = intPreferencesKey("overlay_custom_border_w")
        val TranslatorEng = stringPreferencesKey("translator_engine")
        val OpenAiProvider = stringPreferencesKey("openai_provider")
        val DeeplKey = stringPreferencesKey("deepl_key")
        val DeeplPro = booleanPreferencesKey("deepl_pro")
        val DeeplProtocol = stringPreferencesKey("deepl_protocol")
        val DeeplBaseUrl = stringPreferencesKey("deepl_base_url")
        val DeeplBearerAuth = booleanPreferencesKey("deepl_bearer_auth")
        val DeeplCustomToken = stringPreferencesKey("deepl_custom_token")
        val NiuTransMode = stringPreferencesKey("niutrans_mode")
        val NiuTransApiKey = stringPreferencesKey("niutrans_api_key")
        val NiuTransAppId = stringPreferencesKey("niutrans_app_id")
        val NiuTransTermLibraryId = stringPreferencesKey("niutrans_term_library_id")
        val NiuTransMemoryLibraryId = stringPreferencesKey("niutrans_memory_library_id")
        val FloatingSize = intPreferencesKey("floating_button_size_dp")
        val FloatingAlpha = floatPreferencesKey("floating_button_alpha")
        val FloatingAccessibilityOverlay = booleanPreferencesKey("floating_button_accessibility_overlay")
        val FloatingX = intPreferencesKey("floating_button_x")
        val FloatingY = intPreferencesKey("floating_button_y")
        val FloatingSnapEdge = booleanPreferencesKey("floating_button_snap_edge")
        val FloatingAutoDock = booleanPreferencesKey("floating_button_auto_dock")
        val FloatingDockInset = intPreferencesKey("floating_button_dock_inset_dp")
        val FloatingWindowX = intPreferencesKey("floating_window_x")
        val FloatingWindowY = intPreferencesKey("floating_window_y")
        val FloatingWindowW = intPreferencesKey("floating_window_width_dp")
        val FloatingWindowH = intPreferencesKey("floating_window_height_dp")
        val FloatingWindowContentMode = stringPreferencesKey("floating_window_content_mode")
        val FloatingWindowLocked = booleanPreferencesKey("floating_window_locked")
        val FloatingWindowAutoCloseSeconds = intPreferencesKey("floating_window_auto_close_seconds")
        val FloatingWindowAutoHideWhenObstructing =
            booleanPreferencesKey("floating_window_auto_hide_when_obstructing")
        val CustomBorderStyle = stringPreferencesKey("custom_border_style")
        /** 0.3.x 旧 key，silent migrate 到 CustomBorderStyle。 */
        val LegacyFloatingWindowBorderStyle = stringPreferencesKey("floating_window_border_style")
        // 收藏的语言代码列表，逗号分隔（"ja,zh-CN,en"）。逗号不可能出现在 BCP-47 tag 里，分隔安全。
        val PinnedLangs = stringPreferencesKey("pinned_languages")
        val MlKitRecentSourceLanguages = stringPreferencesKey("mlkit_recent_source_languages")
        val OverlayWrap = booleanPreferencesKey("overlay_allow_wrap")
        val OverlayCollision = booleanPreferencesKey("overlay_avoid_collision")
        val BaiduEndpoint = stringPreferencesKey("baidu_ocr_endpoint")
        val BaiduLanguage = stringPreferencesKey("baidu_ocr_language")
        val UmiOcrBaseUrl = stringPreferencesKey("umi_ocr_base_url")
        val LunaOcrBaseUrl = stringPreferencesKey("luna_ocr_base_url")
        val PaddleAiStudioToken = stringPreferencesKey("paddle_ai_studio_token")
        val TencentEndpoint = stringPreferencesKey("tencent_ocr_endpoint")
        val TencentLanguage = stringPreferencesKey("tencent_ocr_language")
        val ApiTimeoutSec = intPreferencesKey("api_timeout_seconds")
        val MergeAdjacent = booleanPreferencesKey("ocr_merge_adjacent")
        val MergeStrengthKey = stringPreferencesKey("ocr_merge_strength")
        val TextOrientAutoDetect = booleanPreferencesKey("text_orient_auto_detect")
        val TextOrientAutoDefaultOnMigrated = booleanPreferencesKey("text_orient_auto_default_on_migrated")
        val CaptureContentOrientation = stringPreferencesKey("capture_content_orientation")
        val ManualTextOrient = stringPreferencesKey("manual_text_orient")
        val TranslationOutputFollowRecognition =
            booleanPreferencesKey("translation_output_follow_recognition")
        val TranslationOutputLayout = stringPreferencesKey("translation_output_layout")
        val TranslationOutputDirection = stringPreferencesKey("translation_output_direction")
        val TranslationGlossaryEnabled = booleanPreferencesKey("translation_glossary_enabled")
        val SourcePreservationEnabled = booleanPreferencesKey("source_preservation_enabled")
        val SkipFreeTextTranslation = booleanPreferencesKey("skip_free_text_translation")
        val TranslationMemoryEnabled = booleanPreferencesKey("translation_memory_enabled")
        val ForegroundAppDetectionMode = stringPreferencesKey("foreground_app_detection_mode")
        val SendAppNameToTranslator = booleanPreferencesKey("send_app_name_to_translator")
        val YoudaoAppKey = stringPreferencesKey("youdao_app_key")
        val YoudaoAppSecret = stringPreferencesKey("youdao_app_secret")
        val VolcAccessKeyId = stringPreferencesKey("volc_access_key_id")
        val VolcSecretAccessKey = stringPreferencesKey("volc_secret_access_key")
        val VolcRegion = stringPreferencesKey("volc_region")
        val BaiduFanyiAppId = stringPreferencesKey("baidu_fanyi_app_id")
        val BaiduFanyiSecretKey = stringPreferencesKey("baidu_fanyi_secret_key")
        // 明文 HTTP 白名单 host，以 \n 分隔保存（hostname 不含 \n，分隔安全）
        val CleartextHosts = stringPreferencesKey("cleartext_allowed_hosts")
        // 弧菜单按钮顺序：逗号分隔 MenuItemId.name 列表。MenuItemId.name 不含逗号，分隔安全。
        val FloatingMenuOrder = stringPreferencesKey("floating_menu_item_order")
        val ArcMenuPageSize = intPreferencesKey("arc_menu_page_size")
        val QuickPanelEnabled = booleanPreferencesKey("quick_panel_enabled")
        val QuickPanelModeSlots = stringPreferencesKey("quick_panel_mode_slots")
        val TranslationPresets = stringPreferencesKey("translation_presets_json")
        val ActiveTranslationPresetId = stringPreferencesKey("active_translation_preset_id")
        val BuiltInMangaPresetDeleted = booleanPreferencesKey("built_in_manga_preset_deleted")
        // 主球当前技能（FULL_SCREEN / WORD_SELECT）
        val FloatingSkillKey = stringPreferencesKey("floating_button_skill")
        val AsrAudioSource = stringPreferencesKey("asr_audio_source")
        val AsrTranscriptionOnly = booleanPreferencesKey("asr_transcription_only")
        val AsrEngine = stringPreferencesKey("asr_engine")
        val AsrWhisperVariant = stringPreferencesKey("asr_whisper_variant")
        val AsrCloudModel = stringPreferencesKey("asr_cloud_model")
        val AsrCloudProvider = stringPreferencesKey("asr_cloud_provider")
        val AsrCloudConnections = stringPreferencesKey("asr_cloud_connections")
        val AsrEmptyConnectionDefaultsMigrated = booleanPreferencesKey("asr_empty_connection_defaults_migrated")
        val AsrLanguage = stringPreferencesKey("asr_language")
        val AsrSegmentation = stringPreferencesKey("asr_segmentation")
        val AsrHints = stringPreferencesKey("asr_hints")
        val AsrMaxDisplayedRecords = intPreferencesKey("asr_max_displayed_records")
        val AsrDashScopeApiKey = stringPreferencesKey("asr_dashscope_api_key")
        val GestureBindingsKey = stringPreferencesKey("gesture_bindings")
        val GestureGlobalEnabled = booleanPreferencesKey("gesture_global_enabled")
        val GestureEdgeEnabled = booleanPreferencesKey("gesture_edge_enabled")
        val GestureEdgeRight = booleanPreferencesKey("gesture_edge_right")
        val GestureEdgeHeight = intPreferencesKey("gesture_edge_height")
        val GestureTwistEnabled = booleanPreferencesKey("gesture_twist_enabled")
        val GestureTwistSensitivity = intPreferencesKey("gesture_twist_sensitivity")
        val GestureTiltEnabled = booleanPreferencesKey("gesture_tilt_enabled")
        val GestureTiltSensitivity = intPreferencesKey("gesture_tilt_sensitivity")
        val GestureTwistAction = stringPreferencesKey("gesture_twist_action")
        val GestureTiltAction = stringPreferencesKey("gesture_tilt_action")
        val InputTranslationDoubleAction =
            stringPreferencesKey("input_translation_double_action")
        // 划词翻译行为开关
        val WordSelectPreciseAdjust = booleanPreferencesKey("word_select_precise_adjust")
        val WordSelectCardMode = booleanPreferencesKey("word_select_card_mode")
        val WordSelectExtractOnly = booleanPreferencesKey("word_select_extract_only")
        val WordSelectRememberRegion = booleanPreferencesKey("word_select_remember_region")
        val WordSelectLastRegion = stringPreferencesKey("word_select_last_region_json")
        val WordSelectLastRegionSavedW = intPreferencesKey("word_select_last_region_saved_screen_w")
        val WordSelectLastRegionSavedH = intPreferencesKey("word_select_last_region_saved_screen_h")
        val DictionaryLookupMode = stringPreferencesKey("dictionary_lookup_mode")
        val DictionaryTapLookupEnabled = booleanPreferencesKey("dictionary_tap_lookup_enabled")
        // 划词翻译词典 prompt
        val DictionaryPrompt = stringPreferencesKey("dictionary_prompt")
        // 端侧 LLM 推理参数
        val LocalLlmCtxSize = intPreferencesKey("local_llm_ctx_size")
        val LocalLlmMaxNewTokens = intPreferencesKey("local_llm_max_new_tokens")
        val LocalModelId = stringPreferencesKey("local_model_id")
        val LocalLlmMirrorChoice = stringPreferencesKey("local_llm_mirror_choice")
        val LocalLlmMirror = stringPreferencesKey("local_llm_mirror_url")
        // DBNet 检测阈值：prob/score/gap 共用；unclip 按 Paddle/MangaOCR 分开。
        val DbnetProbThresh = floatPreferencesKey("dbnet_prob_thresh")
        val DbnetBoxScoreThresh = floatPreferencesKey("dbnet_box_score_thresh")
        val DbnetUnclipRatio = floatPreferencesKey("dbnet_unclip_ratio")
        val DbnetModelDefaultsMigrated = booleanPreferencesKey("dbnet_model_defaults_migrated")
        val MangaOcrDbnetUnclipRatio = floatPreferencesKey("manga_ocr_dbnet_unclip_ratio")
        val BubbleClusterGap = intPreferencesKey("bubble_cluster_gap")
        val MangaOcrCropPaddingPx = intPreferencesKey("manga_ocr_crop_padding_px")
        val SharePromptMainEntryCount = intPreferencesKey("share_prompt_main_entry_count")
        val SharePromptShown = booleanPreferencesKey("share_prompt_shown")
        val MainStatusPresetSeen = booleanPreferencesKey("main_status_preset_seen")
        val MainPresetCarouselSeen = booleanPreferencesKey("main_preset_carousel_seen")
        val MainCaptureGallerySeen = booleanPreferencesKey("main_capture_gallery_seen")
    }

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val secretCodec = SettingsSecretCodec(secretCipher)
    private val credentialStringKeys = setOf(
        Keys.ApiKey, Keys.AnthropicApiKey, Keys.BaiduKey, Keys.BaiduSecret,
        Keys.TencentId, Keys.TencentKey, Keys.DeeplKey, Keys.DeeplCustomToken,
        Keys.NiuTransApiKey, Keys.NiuTransAppId, Keys.YoudaoAppKey, Keys.YoudaoAppSecret,
        Keys.PaddleAiStudioToken, Keys.VolcAccessKeyId, Keys.VolcSecretAccessKey,
        Keys.BaiduFanyiAppId, Keys.BaiduFanyiSecretKey, Keys.TtsHttpBearerToken,
        Keys.TtsVolcengineApiKey, Keys.TtsMiniMaxApiKey, Keys.TtsMimoApiKey, Keys.AsrDashScopeApiKey, Keys.AsrCloudConnections,
        Keys.DeepSeekToolsApiKey,
    )
    private var defaultPromptProvider: () -> String = { context.appString(R.string.default_prompt) }
    private var defaultDictionaryPromptProvider: () -> String = {
        context.appString(R.string.default_dictionary_prompt)
    }
    private val secureStringKeys = listOf(
        Keys.BaseUrl,
        Keys.ApiKey,
        Keys.AnthropicBaseUrl,
        Keys.AnthropicApiKey,
        Keys.Prompt,
        Keys.OpenAiRequestOptions,
        Keys.BaiduKey,
        Keys.BaiduSecret,
        Keys.TencentId,
        Keys.TencentKey,
        Keys.PaddleMirror,
        Keys.MangaOcrMirror,
        Keys.OrientationModelMirror,
        Keys.DeeplKey,
        Keys.DeeplBaseUrl,
        Keys.DeeplCustomToken,
        Keys.NiuTransApiKey,
        Keys.NiuTransAppId,
        Keys.YoudaoAppKey,
        Keys.YoudaoAppSecret,
        Keys.PaddleAiStudioToken,
        Keys.VolcAccessKeyId,
        Keys.VolcSecretAccessKey,
        Keys.BaiduFanyiAppId,
        Keys.BaiduFanyiSecretKey,
        Keys.UmiOcrBaseUrl,
        Keys.LunaOcrBaseUrl,
        Keys.TtsHttpBaseUrl,
        Keys.TtsHttpBearerToken,
        Keys.TtsVolcengineBaseUrl,
        Keys.TtsVolcengineApiKey,
        Keys.TtsMiniMaxBaseUrl,
        Keys.TtsMiniMaxApiKey,
        Keys.TtsMimoBaseUrl,
        Keys.TtsMimoApiKey,
        Keys.DeepSeekToolsApiKey,
        Keys.AsrDashScopeApiKey,
        Keys.AsrCloudConnections,
        Keys.CleartextHosts,
        Keys.DictionaryPrompt,
        Keys.LocalLlmMirror,
        Keys.TranslationPresets
    )

    private val settingsDecodeLock = Mutex()
    private var decodedSettings: Pair<Preferences, Settings>? = null

    val settings: Flow<Settings> = settingsStore.data
        .map { prefs ->
            settingsDecodeLock.withLock {
                // Always read the current DataStore value. Reuse its decoded settings across readers.
                val cached = decodedSettings
                if (cached != null && cached.first == prefs) {
                    cached.second
                } else {
                    prefs.toSettings().also { decodedSettings = prefs to it }
                }
            }
        }
        .retryWhen { error, _ ->
            if (error !is SettingsSecretStorageException) false
            else { delay(1_000); true }
        }
        .flowOn(Dispatchers.IO)

    suspend fun get(): Settings = settings.first()

    suspend fun recordMainScreenEntryForSharePrompt(): Boolean {
        var eligibleToShow = false
        settingsStore.edit { prefs ->
            val decision = SharePromptPolicy.onMainScreenEntry(
                storedEntryCount = prefs[Keys.SharePromptMainEntryCount] ?: 0,
                promptAlreadyShown = prefs[Keys.SharePromptShown] ?: false,
            )
            prefs[Keys.SharePromptMainEntryCount] = decision.nextEntryCount
            eligibleToShow = decision.eligibleToShow
        }
        return eligibleToShow
    }

    suspend fun markSharePromptShown() {
        settingsStore.edit { prefs ->
            prefs[Keys.SharePromptShown] = true
        }
    }

    suspend fun hasSeenMainStatusPreset(): Boolean =
        settingsStore.data.first()[Keys.MainStatusPresetSeen] ?: false

    suspend fun markMainStatusPresetSeen() {
        settingsStore.edit { prefs ->
            prefs[Keys.MainStatusPresetSeen] = true
        }
    }

    suspend fun hasSeenMainPresetCarousel(): Boolean =
        settingsStore.data.first()[Keys.MainPresetCarouselSeen] ?: false

    suspend fun markMainPresetCarouselSeen() {
        settingsStore.edit { prefs ->
            prefs[Keys.MainPresetCarouselSeen] = true
        }
    }

    suspend fun hasSeenMainCaptureGallery(): Boolean =
        settingsStore.data.first()[Keys.MainCaptureGallerySeen] ?: false

    suspend fun markMainCaptureGallerySeen() {
        settingsStore.edit { prefs ->
            prefs[Keys.MainCaptureGallerySeen] = true
        }
    }

    internal fun setDefaultPromptProvidersForTest(
        prompt: () -> String,
        dictionaryPrompt: () -> String,
    ) {
        defaultPromptProvider = prompt
        defaultDictionaryPromptProvider = dictionaryPrompt
    }

    suspend fun migratePlaintextSecretsIfNeeded(): Int {
        var migrated = 0
        settingsStore.edit { prefs ->
            prefs.requireReadableSecrets()
            secureStringKeys.forEach { key ->
                val raw = prefs[key]
                if (secretCodec.needsMigration(raw)) {
                    prefs.putSecure(key, raw.orEmpty())
                    migrated++
                }
            }
            prefs.migrateLegacyPresetCredentials(prefs.toSettings())
        }
        return migrated
    }

    suspend fun migrateTextOrientationAutoDetectDefaultOnIfNeeded(): Boolean {
        var changed = false
        settingsStore.edit { prefs ->
            if (prefs[Keys.TextOrientAutoDefaultOnMigrated] == true) return@edit
            if (prefs[Keys.TextOrientAutoDetect] == false) {
                prefs[Keys.TextOrientAutoDetect] = true
                changed = true
            }
            prefs[Keys.TextOrientAutoDefaultOnMigrated] = true
        }
        return changed
    }

    suspend fun migrateRetiredMangaOcrAdvancedSettingsIfNeeded(): Boolean {
        var changed = false
        settingsStore.edit { prefs ->
            if (prefs[Keys.BubbleClusterGap]?.let {
                    MangaOcrAdvancedSettingsPolicy.effectiveBubbleClusterGap(it)
                } != prefs[Keys.BubbleClusterGap]
            ) {
                prefs[Keys.BubbleClusterGap] = MangaOcrAdvancedSettingsPolicy.BUBBLE_CLUSTER_GAP
                changed = true
            }
            if (prefs[Keys.MangaOcrCropPaddingPx]?.let {
                    MangaOcrAdvancedSettingsPolicy.effectiveCropPaddingPx(it)
                } != prefs[Keys.MangaOcrCropPaddingPx]
            ) {
                prefs[Keys.MangaOcrCropPaddingPx] = MangaOcrAdvancedSettingsPolicy.CROP_PADDING_PX
                changed = true
            }

            val storedPresets = prefs[Keys.TranslationPresets]
                ?.let(secretCodec::decodeStored)
                ?.takeIf(String::isNotBlank)
                ?.let { raw ->
                    runCatching { json.decodeFromString<List<TranslationPreset>>(raw) }
                        .getOrNull()
                }
            val normalizedPresets = storedPresets?.map(MangaOcrAdvancedSettingsPolicy::normalize)
            if (storedPresets != null && normalizedPresets != storedPresets) {
                prefs.putSecure(Keys.TranslationPresets, json.encodeToString(normalizedPresets))
                changed = true
            }
        }
        return changed
    }

    /**
     * One-shot: stored legacy app defaults (0.25 / 0.5 / 1.55) become "model default" so each
     * detector runs with its official inference.yml thresholds. Explicit user values are kept.
     */
    suspend fun migrateDetectionThresholdsToModelDefaultsIfNeeded(): Boolean {
        var changed = false
        settingsStore.edit { prefs ->
            if (prefs[Keys.DbnetModelDefaultsMigrated] == true) return@edit
            listOf(
                Keys.DbnetProbThresh to PaddleDetectionThresholdMigration::probThresh,
                Keys.DbnetBoxScoreThresh to PaddleDetectionThresholdMigration::boxScoreThresh,
                Keys.DbnetUnclipRatio to PaddleDetectionThresholdMigration::unclipRatio,
            ).forEach { (key, migrate) ->
                val stored = prefs[key] ?: return@forEach
                if (migrate(stored) == null) {
                    prefs.remove(key)
                    changed = true
                }
            }
            val storedPresets = prefs[Keys.TranslationPresets]
                ?.let(secretCodec::decodeStored)
                ?.takeIf(String::isNotBlank)
                ?.let { raw ->
                    runCatching { json.decodeFromString<List<TranslationPreset>>(raw) }
                        .getOrNull()
                }
            val normalizedPresets = storedPresets?.map(PaddleDetectionThresholdMigration::normalize)
            if (storedPresets != null && normalizedPresets != storedPresets) {
                prefs.putSecure(Keys.TranslationPresets, json.encodeToString(normalizedPresets))
                changed = true
            }
            prefs[Keys.DbnetModelDefaultsMigrated] = true
        }
        return changed
    }

    suspend fun migrateMangaOcrDetectorToV6SmallIfNeeded(): Boolean {
        var changed = false
        settingsStore.edit { prefs ->
            val engine = runCatching {
                OcrEngineKind.valueOf(prefs[Keys.OcrEngine].orEmpty())
            }.getOrDefault(Settings().ocrEngine)
            val storedVersion = runCatching {
                PaddleModelVersion.valueOf(prefs[Keys.PaddleVersion].orEmpty())
            }.getOrDefault(Settings().paddleModelVersion)
            val migratedVersion = MangaOcrModelPolicy.effectiveDetectorVersion(
                ocrEngine = engine,
                requestedVersion = storedVersion,
            )
            if (migratedVersion != storedVersion) {
                prefs[Keys.PaddleVersion] = migratedVersion.name
                changed = true
            }

            val storedPresets = prefs[Keys.TranslationPresets]
                ?.let(secretCodec::decodeStored)
                ?.takeIf(String::isNotBlank)
                ?.let { raw ->
                    runCatching { json.decodeFromString<List<TranslationPreset>>(raw) }
                        .getOrNull()
                }
            val normalizedPresets = storedPresets?.map(MangaOcrSettingsPolicy::normalize)
            if (storedPresets != null && normalizedPresets != storedPresets) {
                prefs.putSecure(Keys.TranslationPresets, json.encodeToString(normalizedPresets))
                changed = true
            }
        }
        return changed
    }

    /**
     * 任何用到 [Settings.captureRegion] 的入口都应该先调一次：把上次保存时屏幕尺寸跟当前
     * 屏幕尺寸比较，不同就按比例 rescale region 写回，更新 saved 字段。这样旋转屏幕时
     * 无论 Service 在没在跑、Activity 重建多少次，region 都保持「相对位置」语义一致。
     *
     * - 历史数据（saved=0）：当前作为新的 savedScreen 写回，region 不动（用户原来在哪屏幕方向
     *   保存的不知道，保守当成「当前方向就是原方向」）。
     * - savedScreen == currentScreen：不动。
     * - 不同：按 currentW/savedW、currentH/savedH 线性 rescale。
     *
     * 返回 rescale 后的 region（已经写回 DataStore）。
     */
    suspend fun rescaleCaptureRegionIfNeeded(currentW: Int, currentH: Int): CaptureRegion? =
        withContext(Dispatchers.IO) {
            if (currentW <= 0 || currentH <= 0) return@withContext null
            var result: CaptureRegion? = null
            settingsStore.edit { prefs ->
                val region = prefs[Keys.Region]?.takeIf(String::isNotBlank)?.let {
                    runCatching { json.decodeFromString<CaptureRegion>(it) }.getOrNull()
                } ?: return@edit
                val savedW = prefs[Keys.RegionSavedW] ?: 0
                val savedH = prefs[Keys.RegionSavedH] ?: 0
                result = if (savedW <= 0 || savedH <= 0 || (savedW == currentW && savedH == currentH)) {
                    region
                } else {
                    val scaleX = currentW.toFloat() / savedW
                    val scaleY = currentH.toFloat() / savedH
                    CaptureRegion(
                        (region.left * scaleX).toInt().coerceIn(0, currentW),
                        (region.top * scaleY).toInt().coerceIn(0, currentH),
                        (region.right * scaleX).toInt().coerceIn(0, currentW),
                        (region.bottom * scaleY).toInt().coerceIn(0, currentH),
                    )
                }
                prefs.writeCaptureRegion(result, currentW, currentH)
            }
            result
        }

    /** Region gestures must not decrypt/re-encrypt every credential and preset in Settings. */
    suspend fun setCaptureRegion(region: CaptureRegion?, screenWidth: Int, screenHeight: Int) =
        withContext(Dispatchers.IO) {
            require(screenWidth > 0 && screenHeight > 0)
            settingsStore.edit { prefs -> prefs.writeCaptureRegion(region, screenWidth, screenHeight) }
            Unit
        }

    private fun MutablePreferences.writeCaptureRegion(region: CaptureRegion?, width: Int, height: Int) {
        this[Keys.Region] = region?.let { json.encodeToString(it) }.orEmpty()
        this[Keys.RegionSavedW] = width
        this[Keys.RegionSavedH] = height
    }

    suspend fun rescaleWordSelectLastRegionIfNeeded(currentW: Int, currentH: Int) {
        if (currentW <= 0 || currentH <= 0) return
        val s = get()
        val region = s.wordSelectLastRegion ?: return
        val savedW = s.wordSelectLastRegionSavedScreenW
        val savedH = s.wordSelectLastRegionSavedScreenH
        if (savedW <= 0 || savedH <= 0) {
            update { it.copy(wordSelectLastRegionSavedScreenW = currentW, wordSelectLastRegionSavedScreenH = currentH) }
            return
        }
        if (savedW == currentW && savedH == currentH) return
        val scaleX = currentW.toFloat() / savedW
        val scaleY = currentH.toFloat() / savedH
        update { it.copy(
            wordSelectLastRegion = CaptureRegion(
                left = (region.left * scaleX).toInt().coerceIn(0, currentW),
                top = (region.top * scaleY).toInt().coerceIn(0, currentH),
                right = (region.right * scaleX).toInt().coerceIn(0, currentW),
                bottom = (region.bottom * scaleY).toInt().coerceIn(0, currentH),
            ),
            wordSelectLastRegionSavedScreenW = currentW,
            wordSelectLastRegionSavedScreenH = currentH,
        ) }
    }

    private fun MutablePreferences.putOrRemove(key: Preferences.Key<Float>, value: Float?) {
        if (value == null) remove(key) else this[key] = value
    }

    private fun MutablePreferences.putSecure(key: Preferences.Key<String>, value: String) {
        val raw = this[key]
        if (raw != null && secretCodec.isEncrypted(raw) && secretCodec.decodeForWrite(raw) == value) return
        this[key] = if (key in credentialStringKeys) secretCodec.encryptCredential(value)
            else secretCodec.encryptPlainText(value)
    }

    // Kept outside both Settings and TranslationPreset: no export/diagnostic serializer sees these records.
    private fun presetCredentialKey(id: String) = stringPreferencesKey("local_preset_credentials_v1_$id")

    private fun Preferences.requireReadableSecrets() {
        asMap().forEach { (key, value) ->
            if ((key in secureStringKeys || key.name.startsWith("local_preset_credentials_v1_")) &&
                value is String && secretCodec.isEncrypted(value)
            ) secretCodec.decodeForWrite(value)
        }
    }

    private fun Preferences.presetCredentials(id: String): PresetCredentialRecord? {
        val stored = this[presetCredentialKey(id)]?.takeIf(String::isNotEmpty) ?: return null
        if (!secretCodec.isEncrypted(stored)) throw SettingsSecretStorageException()
        val raw = secretCodec.decodeForWrite(stored)
        return runCatching { json.decodeFromString<PresetCredentialRecord>(raw) }.getOrNull()
            ?.takeIf { it.ownerId == id } ?: throw SettingsSecretStorageException()
    }

    private fun MutablePreferences.migrateLegacyPresetCredentials(current: Settings) {
        if (this[Keys.PresetCredentialsMigrated] == true) return
        val candidates = current.translationPresets.mapNotNull { preset ->
            if (!this[presetCredentialKey(preset.id)].isNullOrEmpty()) return@mapNotNull null
            val target = preset.applyTo(current)
            val record = PresetCredentialPolicy.legacyRecord(preset.id, current, target)
                ?: return@mapNotNull null
            preset to record
        }
        val selected = if (current.activeTranslationPresetId.isNotBlank()) {
            candidates.firstOrNull { it.first.id == current.activeTranslationPresetId }
        } else candidates.singleOrNull()
        selected?.let { (preset, record) ->
            this[presetCredentialKey(preset.id)] = secretCodec.encryptCredential(json.encodeToString(record))
        }
        this[Keys.PresetCredentialsMigrated] = true
    }

    /** Process-local rollback only. Never part of a settings/preset export. */
    internal class ImportSnapshot internal constructor(
        val settings: Settings,
    ) {
        internal var mutation: Pair<Preferences, Preferences>? = null
        override fun toString(): String = "ImportSnapshot(<redacted>)"
    }

    internal suspend fun snapshotForImport(): ImportSnapshot = withContext(Dispatchers.IO) {
        val prefs = settingsStore.data.first()
        prefs.requireReadableSecrets()
        ImportSnapshot(prefs.toSettings())
    }

    internal suspend fun restoreImportSnapshot(snapshot: ImportSnapshot) = withContext(Dispatchers.IO) {
        val (before, after) = snapshot.mutation ?: return@withContext
        val oldValues = before.asMap()
        val importedValues = after.asMap()
        settingsStore.edit { prefs ->
            val currentValues = prefs.asMap()
            (oldValues.keys + importedValues.keys).forEach { key ->
                if (oldValues[key] != importedValues[key] && currentValues[key] == importedValues[key]) {
                    @Suppress("UNCHECKED_CAST")
                    val typedKey = key as Preferences.Key<Any>
                    val old = oldValues[key]
                    if (old == null) prefs.remove(typedKey) else prefs[typedKey] = old
                }
            }
        }
        Unit
    }

    private fun MutablePreferences.rememberCredentials(id: String, source: Settings) {
        this[presetCredentialKey(id)] = secretCodec.encryptCredential(
            json.encodeToString(PresetCredentialPolicy.capture(id, source)),
        )
    }

    /** Commit the wizard choices and their credential-bound preset in the same DataStore edit. */
    internal suspend fun saveSetupPreset(
        transform: (Settings) -> Settings,
        create: (Settings) -> TranslationPreset,
    ) {
        updateWithPreferences { current, prefs ->
            val next = transform(current)
            val preset = create(next)
            require(TranslationPresetCatalog.find(current, preset.id) == null)
            prefs.rememberCredentials(preset.id, next)
            next.copy(
                translationPresets = TranslationPresetCatalog.upsertCustom(next.translationPresets, preset),
                activeTranslationPresetId = preset.id,
            )
        }
    }

    suspend fun saveTranslationPreset(
        preset: TranslationPreset,
        source: Settings? = null,
    ): TranslationPreset {
        require(!TranslationPresetCatalog.isBuiltIn(preset.id))
        updateWithPreferences { current, prefs ->
            prefs.rememberCredentials(preset.id, source ?: current)
            val next = preset.applyTo(current).copy(
                translationPresets = TranslationPresetCatalog.upsertCustom(current.translationPresets, preset),
                activeTranslationPresetId = preset.id,
            )
            PresetCredentialPolicy.apply(preset.id, next, prefs.presetCredentials(preset.id))
        }
        return preset
    }

    suspend fun duplicateTranslationPreset(id: String, name: String, shortName: String): TranslationPreset? {
        var duplicated: TranslationPreset? = null
        updateWithPreferences { current, prefs ->
            val source = TranslationPresetCatalog.find(current, id)
                ?: return@updateWithPreferences current
            val copy = source.copy(
                id = "custom_${java.util.UUID.randomUUID()}", name = name, shortName = shortName,
            )
            val credentials = prefs.presetCredentials(id)?.copy(ownerId = copy.id)
            prefs[presetCredentialKey(copy.id)] = credentials?.let {
                secretCodec.encryptCredential(json.encodeToString(it))
            }.orEmpty()
            duplicated = copy
            current.copy(translationPresets = TranslationPresetCatalog.upsertCustom(current.translationPresets, copy))
        }
        return duplicated
    }

    suspend fun applyTranslationPreset(id: String, presetToSave: TranslationPreset? = null): Settings? {
        var found = false
        val committed = updateWithPreferences(readBack = true) { current, prefs ->
            if (TranslationPresetCatalog.find(current, id) == null) {
                return@updateWithPreferences current
            }
            val prepared = if (presetToSave != null && !TranslationPresetCatalog.isBuiltIn(presetToSave.id)) {
                prefs.rememberCredentials(presetToSave.id, current)
                current.copy(translationPresets = TranslationPresetCatalog.upsertCustom(
                    current.translationPresets, presetToSave,
                ))
            } else current
            val preset = requireNotNull(TranslationPresetCatalog.find(prepared, id))
            found = true
            PresetCredentialPolicy.apply(
                id, preset.applyTo(prepared).copy(activeTranslationPresetId = id), prefs.presetCredentials(id),
            )
        }
        return committed.takeIf { found }
    }

    suspend fun updateAfterPresetImport(importedNames: Set<String>, transform: (Settings) -> Settings): Settings =
        updateAfterPresetImport(importedNames, null, transform)

    internal suspend fun updateAfterPresetImport(
        importedNames: Set<String>, rollbackSnapshot: ImportSnapshot?, transform: (Settings) -> Settings,
    ): Settings =
        updateWithPreferences(readBack = true, rollbackSnapshot = rollbackSnapshot) { current, prefs ->
            val next = transform(current)
            val normalizedNames = importedNames.mapTo(mutableSetOf()) { it.trim().lowercase(java.util.Locale.ROOT) }
            val importedIds = next.translationPresets.filter {
                it.name.trim().lowercase(java.util.Locale.ROOT) in normalizedNames
            }.mapTo(mutableSetOf()) { it.id }
            importedIds.forEach { id ->
                val imported = next.translationPresets.first { it.id == id }
                val original = current.translationPresets.firstOrNull {
                    it.id == id && it.name.trim().equals(imported.name.trim(), ignoreCase = true)
                }
                val retained = original?.let { prefs.presetCredentials(id) }
                    ?.let { PresetCredentialPolicy.retainMatchingGroups(it, imported.applyTo(next)) }
                    ?.takeIf { it.groups.isNotEmpty() }
                if (retained == null) prefs.remove(presetCredentialKey(id))
                else prefs[presetCredentialKey(id)] = secretCodec.encryptCredential(json.encodeToString(retained))
            }
            if (next.activeTranslationPresetId in importedIds) {
                PresetCredentialPolicy.apply(
                    next.activeTranslationPresetId, next, prefs.presetCredentials(next.activeTranslationPresetId),
                )
            } else next
        }

    suspend fun rememberSnapshotCredentials(snapshot: TranslationPreset, source: Settings) = withContext(Dispatchers.IO) {
        settingsStore.edit { it.rememberCredentials(snapshot.id, source) }
        Unit
    }

    suspend fun forgetSnapshotCredentials(id: String) = withContext(Dispatchers.IO) {
        settingsStore.edit { it.remove(presetCredentialKey(id)) }
        Unit
    }

    suspend fun settingsForSnapshot(snapshot: TranslationPreset): Settings = withContext(Dispatchers.IO) {
        val prefs = settingsStore.data.first()
        PresetCredentialPolicy.apply(snapshot.id, snapshot.applyTo(prefs.toSettings()), prefs.presetCredentials(snapshot.id))
    }

    suspend fun matchingCredentialPresetIds(source: Settings): Set<String> = withContext(Dispatchers.IO) {
        val prefs = settingsStore.data.first()
        val settings = try { prefs.toSettings() }
        catch (_: SettingsSecretStorageException) { return@withContext emptySet() }
        TranslationPresetCatalog.all(settings).filter {
            val record = try { prefs.presetCredentials(it.id) }
            catch (_: SettingsSecretStorageException) { return@filter false }
            PresetCredentialPolicy.matches(it.id, source, record)
        }.mapTo(mutableSetOf()) { it.id }
    }

    private fun Preferences.secureString(
        key: Preferences.Key<String>,
        defaultValue: String
    ): String = this[key]?.let { secretCodec.decodeForWrite(it) } ?: defaultValue

    suspend fun update(transform: (Settings) -> Settings) {
        updateWithPreferences { current, _ -> transform(current) }
    }

    internal suspend fun selectBubbleZoom(enabled: Boolean): Settings =
        updateWithPreferences { current, _ ->
            current.copy(
                bubbleZoomEnabled = enabled,
                translationBlockInteractionMode = if (enabled) {
                    TranslationBlockInteractionMode.COPY_BUTTON
                } else {
                    current.translationBlockInteractionMode
                },
            )
        }

    internal suspend fun selectTranslationBlockInteraction(mode: TranslationBlockInteractionMode): Settings =
        updateWithPreferences { current, _ ->
            current.copy(translationBlockInteractionMode = mode)
        }

    /** Best-effort background persistence; callers must check success before confirming a save. */
    internal suspend fun tryUpdate(transform: (Settings) -> Settings): Boolean = try {
        update(transform)
        true
    } catch (_: SettingsSecretStorageException) {
        timber.log.Timber.w("Settings write rejected; previous stored data retained")
        false
    }

    private suspend fun updateWithPreferences(
        readBack: Boolean = false,
        rollbackSnapshot: ImportSnapshot? = null,
        transform: (Settings, MutablePreferences) -> Settings,
    ): Settings = withContext(Dispatchers.IO) {
        var committed: Settings? = null
        var beforeCommit: Preferences? = null
        val afterCommit = settingsStore.edit { prefs ->
            if (rollbackSnapshot != null) beforeCommit = prefs.toPreferences()
            prefs.requireReadableSecrets()
            val current = prefs.toSettings()
            prefs.migrateLegacyPresetCredentials(current)
            val requested = transform(current, prefs)
            val languageSafe = if (
                translationLanguageCodesConflict(requested.sourceLang, requested.targetLang)
            ) {
                requested.copy(
                    sourceLang = current.sourceLang,
                    targetLang = current.targetLang,
                )
            } else {
                requested
            }
            val next = MangaOcrSettingsPolicy.normalize(languageSafe.withoutConflictingBubbleZoom()).let { normalized ->
                if (normalized.builtInMangaPresetDeleted &&
                    normalized.activeTranslationPresetId == TranslationPresetCatalog.BUILTIN_MANGA_JA_ZH
                ) normalized.copy(activeTranslationPresetId = "") else normalized
            }
            val remainingPresetIds = next.translationPresets.mapTo(mutableSetOf()) { it.id }
            current.translationPresets.filterNot { it.id in remainingPresetIds }
                .forEach { prefs.remove(presetCredentialKey(it.id)) }
            prefs.putSecure(Keys.BaseUrl, next.baseUrl)
            prefs.putSecure(Keys.ApiKey, next.apiKey)
            prefs[Keys.Model] = next.model
            prefs.putSecure(Keys.AnthropicBaseUrl, next.anthropicBaseUrl)
            prefs.putSecure(Keys.AnthropicApiKey, next.anthropicApiKey)
            prefs[Keys.AnthropicModel] = next.anthropicModel
            prefs[Keys.SourceLang] = next.sourceLang
            prefs[Keys.TargetLang] = next.targetLang
            prefs.putSecure(Keys.Prompt, next.promptTemplate)
            prefs.putSecure(
                Keys.OpenAiRequestOptions,
                json.encodeToString(next.openAiRequestOptions.normalized()),
            )
            prefs[Keys.OcrEngine] = next.ocrEngine.name
            prefs[Keys.AutoOcr] = json.encodeToString(AutoOcrSettings.serializer(), next.autoOcr.normalized())
            prefs[Keys.LoopInterval] = next.captureLoopIntervalMs
            prefs[Keys.LoopTriggerMode] = next.loopTriggerMode.name
            prefs[Keys.LoopTextStableDuration] =
                normalizeLoopTextStableDuration(next.loopTextStableDurationMs)
            prefs[Keys.LoopSkipSimilarFrames] = next.loopSkipSimilarFrames
            prefs[Keys.LoopCaptureVibrationEnabled] = next.loopCaptureVibrationEnabled
            prefs[Keys.LoopFrameSimilarityThreshold] =
                normalizeLoopFrameSimilarity(next.loopFrameSimilarityThreshold)
            prefs[Keys.LoopTextRegionMode] = next.loopTextRegionMode.name
            prefs[Keys.LoopTranslateRegionOnly] = next.loopTranslateRegionOnly
            prefs[Keys.DeveloperOptionsEnabled] = next.developerOptionsEnabled
            prefs[Keys.ShareEntireScreen] = next.shareEntireScreen
            prefs[Keys.PerformanceOverlayEnabled] = next.performanceOverlayEnabled
            prefs[Keys.OcrScreenshotSavingEnabled] = next.ocrScreenshotSavingEnabled
            prefs[Keys.DisableTranslationCache] = next.disableTranslationCache
            prefs[Keys.HideOcrNoTextHint] = next.hideOcrNoTextHint
            prefs[Keys.TranslationContextMode] = next.translationContextMode.name
            prefs[Keys.OcrRedBoxModeEnabled] = next.ocrRedBoxModeEnabled
            prefs[Keys.OcrRedBoxShowSourceText] = next.ocrRedBoxShowSourceText
            prefs[Keys.OcrRedBoxShowTranslation] = next.ocrRedBoxShowTranslation
            prefs[Keys.OverlayStyleMode] = next.overlayStyleMode.name
            prefs[Keys.TextSize] = next.overlayTextSizeSp
            prefs[Keys.OverlayTextStyle] = json.encodeToString(next.overlayTextStyle.normalized())
            prefs[Keys.Alpha] = next.overlayAlpha
            prefs[Keys.OverlayFontFileName] = next.overlayFontFileName
            prefs[Keys.OverlayFontDisplayName] = next.overlayFontDisplayName
            prefs[Keys.OverlayFonts] = json.encodeToString(
                OverlayFontPolicy.normalizeImportedFonts(next.overlayFonts)
            )
            prefs[Keys.Region] = next.captureRegion?.let { json.encodeToString(it) } ?: ""
            prefs[Keys.RegionSavedW] = next.captureRegionSavedScreenW
            prefs[Keys.RegionSavedH] = next.captureRegionSavedScreenH
            prefs[Keys.RegionBorderEnabled] = next.captureRegionBorderEnabled
            prefs[Keys.RegionHideOnCapture] = next.captureRegionHideOnCapture
            prefs[Keys.RegionBorderColor] = next.captureRegionBorderColor
            prefs[Keys.RegionBorderWidth] =
                normalizedCaptureRegionBorderWidthDp(next.captureRegionBorderWidthDp)
            prefs[Keys.RegionBorderStyle] = next.captureRegionBorderStyle.name
            prefs[Keys.RegionAdjustmentEnabled] = next.captureRegionAdjustmentEnabled
            prefs[Keys.Streaming] = next.streamingTranslate
            prefs[Keys.RetryFailedTranslation] = next.retryFailedTranslation
            prefs.remove(Keys.LegacyRetryEmptyTranslation)
            prefs[Keys.TtsEnabled] = next.ttsEnabled
            prefs[Keys.TtsProvider] = next.ttsProvider.name
            prefs[Keys.TtsVoice] = next.ttsVoice
            prefs[Keys.TtsEmotion] = next.ttsEmotion
            prefs[Keys.TtsSpeed] = next.ttsSpeed.coerceIn(0.25f, 4.0f)
            prefs[Keys.TtsPitch] = next.ttsPitch.coerceIn(0.25f, 4.0f)
            prefs[Keys.TtsGainDb] = next.ttsGainDb.coerceIn(
                MIN_TTS_PLAYBACK_GAIN_DB,
                MAX_TTS_PLAYBACK_GAIN_DB,
            )
            prefs.putSecure(Keys.TtsHttpBaseUrl, next.ttsHttpBaseUrl)
            prefs.putSecure(Keys.TtsHttpBearerToken, next.ttsHttpBearerToken)
            prefs[Keys.TtsHttpResponseMode] = next.ttsHttpResponseMode.name
            prefs[Keys.TtsVolcengineResource] = next.ttsVolcengineResource.name
            prefs.putSecure(Keys.TtsVolcengineBaseUrl, next.ttsVolcengineBaseUrl)
            prefs.putSecure(Keys.TtsVolcengineApiKey, next.ttsVolcengineApiKey)
            prefs[Keys.TtsVolcengineSpeaker] = next.ttsVolcengineSpeaker
            prefs[Keys.TtsVolcengineModel] = next.ttsVolcengineModel
            prefs[Keys.TtsVolcengineContext] = next.ttsVolcengineContext
            prefs[Keys.TtsVolcenginePitch] = next.ttsVolcenginePitch.coerceIn(-12, 12)
            prefs[Keys.TtsVolcengineToneFidelity] = next.ttsVolcengineToneFidelity
            prefs[Keys.TtsMiniMaxModel] = next.ttsMiniMaxModel.name
            prefs.putSecure(Keys.TtsMiniMaxBaseUrl, next.ttsMiniMaxBaseUrl)
            prefs.putSecure(Keys.TtsMiniMaxApiKey, next.ttsMiniMaxApiKey)
            prefs[Keys.TtsMiniMaxVoice] = next.ttsMiniMaxVoice
            prefs[Keys.TtsMiniMaxEmotion] = next.ttsMiniMaxEmotion
            prefs[Keys.TtsMiniMaxSpeed] = next.ttsMiniMaxSpeed.coerceIn(0.5f, 2.0f)
            prefs[Keys.TtsMiniMaxPitch] = next.ttsMiniMaxPitch.coerceIn(-12, 12)
            prefs[Keys.TtsMimoModel] = next.ttsMimoModel.name
            prefs.putSecure(Keys.TtsMimoBaseUrl, next.ttsMimoBaseUrl)
            prefs.putSecure(Keys.TtsMimoApiKey, next.ttsMimoApiKey)
            prefs[Keys.TtsDeepSeekVoice] = next.ttsDeepSeekVoice.name
            prefs[Keys.TtsMimoVoice] = next.ttsMimoVoice
            prefs[Keys.TtsMimoPresetInstruction] = next.ttsMimoInstruction
            prefs[Keys.TtsMimoVoiceDesignPrompt] = next.ttsMimoVoiceDesignPrompt
            prefs[Keys.TtsMimoVoiceCloneInstruction] = next.ttsMimoVoiceCloneInstruction
            prefs.remove(Keys.TtsMimoInstruction)
            prefs[Keys.TtsMimoVoiceSampleUri] = next.ttsMimoVoiceSampleUri
            prefs[Keys.RenderModeKey] = next.renderMode.name
            prefs[Keys.TranslationBlockInteractionMode] = next.translationBlockInteractionMode.name
            prefs[Keys.TranslationSwitchButtonEnabled] = next.translationSwitchButtonEnabled
            prefs[Keys.BubbleZoomEnabled] = next.bubbleZoomEnabled
            prefs[Keys.Upscale] = next.preprocess.upscale2x
            prefs[Keys.Invert] = next.preprocess.invert
            prefs[Keys.Binarize] = next.preprocess.binarize
            prefs.putSecure(Keys.BaiduKey, next.baiduOcrApiKey)
            prefs.putSecure(Keys.BaiduSecret, next.baiduOcrSecretKey)
            prefs[Keys.A11yVolume] = next.a11yVolumeTrigger
            prefs.putSecure(Keys.TencentId, next.tencentSecretId)
            prefs.putSecure(Keys.TencentKey, next.tencentSecretKey)
            prefs.putSecure(Keys.DeepSeekToolsApiKey, next.deepSeekToolsApiKey)
            prefs[Keys.TencentRegion] = next.tencentRegion
            prefs[Keys.Placement] = next.overlayPlacement.name
            prefs[Keys.PaddleVersion] = next.paddleModelVersion.name
            prefs[Keys.PaddleDetectionProfile] = next.paddleDetectionProfile.name
            prefs.putSecure(Keys.PaddleMirror, next.paddleModelMirrorUrl)
            prefs.putSecure(Keys.MangaOcrMirror, next.mangaOcrModelMirrorUrl)
            prefs.putSecure(Keys.OrientationModelMirror, next.orientationModelMirrorUrl)
            prefs[Keys.OffsetX] = next.overlayOffsetX
            prefs[Keys.OffsetY] = next.overlayOffsetY
            prefs[Keys.ThemeKey] = next.overlayTheme.name
            prefs[Keys.CustomBg] = next.customBgColor
            prefs[Keys.CustomFg] = next.customFgColor
            prefs[Keys.CustomBorder] = next.customBorderColor
            prefs[Keys.CustomBorderW] = next.customBorderWidth
            prefs[Keys.TranslatorEng] = next.translatorEngine.name
            prefs[Keys.OpenAiProvider] = next.openAiProvider.name
            prefs[Keys.TranslationGlossaryEnabled] = next.translationGlossaryEnabled
            prefs[Keys.SourcePreservationEnabled] = next.sourcePreservationEnabled
            prefs[Keys.SkipFreeTextTranslation] = next.skipFreeTextTranslation
            prefs[Keys.TranslationMemoryEnabled] = next.translationMemoryEnabled
            prefs[Keys.ForegroundAppDetectionMode] = next.foregroundAppDetectionMode.name
            prefs[Keys.SendAppNameToTranslator] = next.sendAppNameToTranslator
            prefs.putSecure(Keys.DeeplKey, next.deeplApiKey)
            prefs[Keys.DeeplPro] = next.deeplPro
            prefs[Keys.DeeplProtocol] = next.deeplProtocol.name
            prefs.putSecure(Keys.DeeplBaseUrl, next.deeplBaseUrl)
            prefs[Keys.DeeplBearerAuth] = next.deeplBearerAuth
            prefs.putSecure(Keys.DeeplCustomToken, next.deeplCustomToken)
            prefs[Keys.NiuTransMode] = next.niuTransMode.name
            prefs.putSecure(Keys.NiuTransApiKey, next.niuTransApiKey)
            prefs.putSecure(Keys.NiuTransAppId, next.niuTransAppId)
            prefs[Keys.NiuTransTermLibraryId] = next.niuTransTermLibraryId
            prefs[Keys.NiuTransMemoryLibraryId] = next.niuTransMemoryLibraryId
            prefs[Keys.FloatingSize] = next.floatingButtonSizeDp
            prefs[Keys.FloatingAlpha] = normalizedFloatingButtonAlpha(next.floatingButtonAlpha)
            prefs[Keys.FloatingAccessibilityOverlay] = next.floatingButtonAccessibilityOverlay
            prefs[Keys.FloatingX] = next.floatingButtonX
            prefs[Keys.FloatingY] = next.floatingButtonY
            prefs[Keys.FloatingSnapEdge] = next.floatingButtonSnapToEdge
            prefs[Keys.FloatingAutoDock] = next.floatingButtonAutoDock
            prefs[Keys.FloatingDockInset] = next.floatingButtonDockInsetDp
            prefs[Keys.FloatingWindowX] = next.floatingWindowX
            prefs[Keys.FloatingWindowY] = next.floatingWindowY
            prefs[Keys.FloatingWindowW] = next.floatingWindowWidthDp
            prefs[Keys.FloatingWindowH] = next.floatingWindowHeightDp
            prefs[Keys.FloatingWindowContentMode] = next.floatingWindowContentMode.name
            prefs[Keys.FloatingWindowLocked] = next.floatingWindowLocked
            prefs[Keys.FloatingWindowAutoCloseSeconds] = next.floatingWindowAutoCloseSeconds.coerceAtLeast(0)
            prefs[Keys.FloatingWindowAutoHideWhenObstructing] =
                next.floatingWindowAutoHideWhenObstructing
            prefs[Keys.CustomBorderStyle] = next.customBorderStyle.name
            prefs[Keys.PinnedLangs] = next.pinnedLanguages.joinToString(",")
            prefs[Keys.MlKitRecentSourceLanguages] = next.mlKitRecentSourceLanguages.joinToString(",")
            prefs[Keys.OverlayWrap] = next.overlayAllowWrap
            prefs[Keys.OverlayCollision] = next.overlayAvoidCollision
            prefs[Keys.BaiduEndpoint] = next.baiduOcrEndpoint.name
            prefs[Keys.BaiduLanguage] = next.baiduOcrLanguage.name
            prefs.putSecure(Keys.UmiOcrBaseUrl, next.umiOcrBaseUrl)
            prefs.putSecure(Keys.LunaOcrBaseUrl, next.lunaOcrBaseUrl)
            prefs.putSecure(Keys.PaddleAiStudioToken, next.paddleAiStudioToken)
            prefs[Keys.TencentEndpoint] = next.tencentOcrEndpoint.name
            prefs[Keys.TencentLanguage] = next.tencentOcrLanguage.name
            prefs[Keys.ApiTimeoutSec] = next.apiTimeoutSeconds
            prefs[Keys.MergeAdjacent] = next.mergeAdjacentBlocks
            prefs[Keys.MergeStrengthKey] = next.mergeStrength.name
            prefs[Keys.TextOrientAutoDetect] = next.textOrientationAutoDetect
            prefs[Keys.CaptureContentOrientation] = next.captureContentOrientation.name
            // null 用 remove 而非写空串：toSettings 用 runCatching valueOf 解析，空串会 fallback 到 null
            // 但显式 remove 让 DataStore 文件更干净，未来 grep 无歧义
            next.manualTextOrientation?.let { prefs[Keys.ManualTextOrient] = it.name }
                ?: prefs.remove(Keys.ManualTextOrient)
            val translationOutput = resolveTranslationOutputSettings(
                next.translationOutputFollowRecognition,
                next.translationOutputLayout,
                next.translationOutputDirection,
            )
            prefs[Keys.TranslationOutputFollowRecognition] = translationOutput.followRecognition
            prefs[Keys.TranslationOutputLayout] = translationOutput.layout.name
            prefs[Keys.TranslationOutputDirection] = translationOutput.direction.name
            prefs.putSecure(Keys.YoudaoAppKey, next.youdaoAppKey)
            prefs.putSecure(Keys.YoudaoAppSecret, next.youdaoAppSecret)
            prefs.putSecure(Keys.VolcAccessKeyId, next.volcAccessKeyId)
            prefs.putSecure(Keys.VolcSecretAccessKey, next.volcSecretAccessKey)
            prefs[Keys.VolcRegion] = next.volcRegion
            prefs.putSecure(Keys.BaiduFanyiAppId, next.baiduFanyiAppId)
            prefs.putSecure(Keys.BaiduFanyiSecretKey, next.baiduFanyiSecretKey)
            prefs.putSecure(
                Keys.CleartextHosts,
                CleartextHostPolicy.normalize(next.cleartextAllowedHosts).joinToString("\n")
            )
            prefs[Keys.FloatingMenuOrder] = next.floatingMenuItemOrder.joinToString(",") { it.name }
            prefs[Keys.ArcMenuPageSize] = FloatingMenu.coercePageSize(next.arcMenuPageSize)
            prefs[Keys.QuickPanelEnabled] = next.quickPanelEnabled
            val quickPanelModeSlots = next.quickPanelModeSlots
            if (quickPanelModeSlots == null) {
                prefs.remove(Keys.QuickPanelModeSlots)
            } else {
                prefs[Keys.QuickPanelModeSlots] = json.encodeToString(QuickPanelModes.normalize(quickPanelModeSlots))
            }
            prefs.putSecure(
                Keys.TranslationPresets,
                json.encodeToString(
                    next.translationPresets
                        .map(MangaOcrAdvancedSettingsPolicy::normalize)
                        .filterNot { TranslationPresetCatalog.isBuiltIn(it.id) }
                )
            )
            prefs[Keys.ActiveTranslationPresetId] = next.activeTranslationPresetId
            prefs[Keys.BuiltInMangaPresetDeleted] = next.builtInMangaPresetDeleted
            prefs[Keys.FloatingSkillKey] = next.floatingButtonSkill.name
            prefs[Keys.AsrAudioSource] = next.asrAudioSource.name
            prefs[Keys.AsrTranscriptionOnly] = next.asrTranscriptionOnly
            prefs[Keys.AsrEngine] = next.asrEngine.name
            prefs[Keys.AsrWhisperVariant] = next.asrWhisperVariant.name
            prefs[Keys.AsrCloudModel] = next.asrCloudModel.name
            prefs[Keys.AsrCloudProvider] = next.asrCloudProvider.name
            prefs.putSecure(Keys.AsrCloudConnections, json.encodeToString(next.asrCloudConnections))
            prefs[Keys.AsrEmptyConnectionDefaultsMigrated] = true
            prefs[Keys.AsrLanguage] = next.asrLanguage.name
            prefs[Keys.AsrSegmentation] = json.encodeToString(next.asrSegmentation.normalized())
            prefs[Keys.AsrHints] = json.encodeToString(next.asrHints)
            prefs[Keys.AsrMaxDisplayedRecords] = AsrDisplayPolicy.clampRecords(next.asrMaxDisplayedRecords)
            prefs.putSecure(Keys.AsrDashScopeApiKey, next.asrDashScopeApiKey)
            prefs[Keys.GestureBindingsKey] = json.encodeToString(
                GestureBindings.normalize(next.gestureBindings).entries.associate { it.key.name to it.value.name }
            )
            prefs[Keys.GestureGlobalEnabled] = next.gestureGlobalEnabled
            prefs[Keys.GestureEdgeEnabled] = next.gestureEdgeEnabled
            prefs[Keys.GestureEdgeRight] = next.gestureEdgeRight
            prefs[Keys.GestureEdgeHeight] = next.gestureEdgeHeightPercent.coerceIn(10, 40)
            prefs[Keys.GestureTwistEnabled] = next.gestureTwistEnabled
            prefs[Keys.GestureTwistSensitivity] = next.gestureTwistSensitivity.coerceIn(1, 5)
            prefs[Keys.GestureTiltEnabled] = next.gestureTiltEnabled
            prefs[Keys.GestureTiltSensitivity] = next.gestureTiltSensitivity.coerceIn(1, 5)
            prefs[Keys.GestureTwistAction] = next.gestureTwistAction?.name ?: "DRAW"
            prefs[Keys.GestureTiltAction] = next.gestureTiltAction?.name ?: "DRAW"
            prefs[Keys.InputTranslationDoubleAction] = next.inputTranslationDoubleAction.name
            prefs[Keys.WordSelectPreciseAdjust] = next.wordSelectPreciseAdjust
            prefs[Keys.WordSelectCardMode] = next.wordSelectCardMode
            prefs[Keys.WordSelectExtractOnly] = next.wordSelectExtractOnly
            prefs[Keys.WordSelectRememberRegion] = next.wordSelectRememberRegion
            prefs[Keys.WordSelectLastRegion] = next.wordSelectLastRegion?.let { json.encodeToString(it) } ?: ""
            prefs[Keys.WordSelectLastRegionSavedW] = next.wordSelectLastRegionSavedScreenW
            prefs[Keys.WordSelectLastRegionSavedH] = next.wordSelectLastRegionSavedScreenH
            prefs[Keys.DictionaryLookupMode] = next.dictionaryLookupMode.name
            prefs[Keys.DictionaryTapLookupEnabled] = next.dictionaryTapLookupEnabled
            prefs.putSecure(Keys.DictionaryPrompt, next.dictionaryPrompt)
            prefs[Keys.LocalLlmCtxSize] = next.localLlmContextSize
            prefs[Keys.LocalLlmMaxNewTokens] = next.localLlmMaxNewTokens
            if (next.localModelId == null) prefs.remove(Keys.LocalModelId)
            else prefs[Keys.LocalModelId] = next.localModelId
            prefs[Keys.LocalLlmMirrorChoice] = next.localLlmMirror.name
            prefs.putSecure(Keys.LocalLlmMirror, next.localLlmMirrorUrl)
            // Absent key = the selected detector's official value.
            prefs.putOrRemove(Keys.DbnetProbThresh, next.dbnetProbThresh)
            prefs.putOrRemove(Keys.DbnetBoxScoreThresh, next.dbnetBoxScoreThresh)
            prefs.putOrRemove(Keys.DbnetUnclipRatio, next.dbnetUnclipRatio)
            prefs[Keys.MangaOcrDbnetUnclipRatio] = next.mangaOcrDbnetUnclipRatio
            prefs[Keys.BubbleClusterGap] = MangaOcrAdvancedSettingsPolicy.BUBBLE_CLUSTER_GAP
            prefs[Keys.MangaOcrCropPaddingPx] = MangaOcrAdvancedSettingsPolicy.CROP_PADDING_PX
            committed = if (readBack) prefs.toSettings() else next
        }
        if (rollbackSnapshot != null) rollbackSnapshot.mutation = requireNotNull(beforeCommit) to afterCommit
        requireNotNull(committed)
    }

    private fun Preferences.toSettings(): Settings {
        val default = Settings()
        val asrConnectionsJson = secureString(Keys.AsrCloudConnections, "")
        val sharedTencent = SharedTencentCredentials.resolve(
            secureString(Keys.TencentId, default.tencentSecretId),
            secureString(Keys.TencentKey, default.tencentSecretKey),
            asrConnectionsJson,
        )
        val storedTranslationOutputLayout = runCatching {
            TranslationOutputLayout.valueOf(this[Keys.TranslationOutputLayout] ?: "")
        }.getOrDefault(default.translationOutputLayout)
        val storedTranslationOutputDirection = runCatching {
            TranslationOutputDirection.valueOf(this[Keys.TranslationOutputDirection] ?: "")
        }.getOrDefault(default.translationOutputDirection)
        val translationOutput = resolveTranslationOutputSettings(
            storedFollowRecognition = this[Keys.TranslationOutputFollowRecognition],
            layout = storedTranslationOutputLayout,
            direction = storedTranslationOutputDirection,
        )
        val storedMimoModel = runCatching {
            MimoTtsModel.valueOf(this[Keys.TtsMimoModel] ?: "")
        }.getOrDefault(default.ttsMimoModel)
        val mimoInstructions = resolveMimoInstructionValues(
            model = storedMimoModel,
            legacy = this[Keys.TtsMimoInstruction],
            preset = this[Keys.TtsMimoPresetInstruction],
            voiceDesign = this[Keys.TtsMimoVoiceDesignPrompt],
            voiceClone = this[Keys.TtsMimoVoiceCloneInstruction],
        )
        return MangaOcrSettingsPolicy.normalize(Settings(
            baseUrl = secureString(Keys.BaseUrl, default.baseUrl),
            apiKey = secureString(Keys.ApiKey, default.apiKey),
            model = this[Keys.Model] ?: default.model,
            anthropicBaseUrl = secureString(Keys.AnthropicBaseUrl, default.anthropicBaseUrl),
            anthropicApiKey = secureString(Keys.AnthropicApiKey, default.anthropicApiKey),
            anthropicModel = this[Keys.AnthropicModel] ?: default.anthropicModel,
            // 兼容 0.1.x 旧用户：那时 sourceLang 用 enum.name（"AUTO"/"JA"/...）保存。
            // 新版改为 BCP-47 tag（"auto"/"ja"/...）。读出时若是旧大写值，按 mapping 转回。
            sourceLang = (this[Keys.SourceLang] ?: default.sourceLang).let { raw ->
                when (raw) {
                    "AUTO" -> "auto"; "JA" -> "ja"; "ZH" -> "zh-CN"
                    "EN" -> "en"; "KO" -> "ko"
                    else -> raw
                }
            },
            targetLang = this[Keys.TargetLang] ?: default.targetLang,
            // 首次启动（Keys.Prompt 不存在）使用资源里的本地化默认 prompt（中文系统给中文，英文给英文）。
            // 用户保存过自己的 prompt 后这里读到自己的，不会被覆盖。
            promptTemplate = secureString(Keys.Prompt, defaultPromptProvider()),
            openAiRequestOptions = secureString(Keys.OpenAiRequestOptions, "")
                .takeIf(String::isNotBlank)
                ?.let { raw ->
                    runCatching { json.decodeFromString<OpenAiRequestOptions>(raw).normalized() }
                        .getOrNull()
                }
                ?: default.openAiRequestOptions,
            ocrEngine = runCatching { OcrEngineKind.valueOf(this[Keys.OcrEngine] ?: "") }
                .getOrDefault(default.ocrEngine),
            autoOcr = runCatching {
                json.decodeFromString<AutoOcrSettings>(this[Keys.AutoOcr] ?: "{}").normalized()
            }.getOrDefault(default.autoOcr),
            captureLoopIntervalMs = this[Keys.LoopInterval] ?: default.captureLoopIntervalMs,
            loopTriggerMode = this[Keys.LoopTriggerMode]
                ?.let { runCatching { LoopTriggerMode.valueOf(it) }.getOrNull() }
                ?: default.loopTriggerMode,
            loopTextStableDurationMs = normalizeLoopTextStableDuration(
                this[Keys.LoopTextStableDuration] ?: default.loopTextStableDurationMs
            ),
            loopSkipSimilarFrames = this[Keys.LoopSkipSimilarFrames] ?: default.loopSkipSimilarFrames,
            loopCaptureVibrationEnabled = this[Keys.LoopCaptureVibrationEnabled] ?: default.loopCaptureVibrationEnabled,
            loopFrameSimilarityThreshold = normalizeLoopFrameSimilarity(
                this[Keys.LoopFrameSimilarityThreshold] ?: default.loopFrameSimilarityThreshold
            ),
            loopTextRegionMode = this[Keys.LoopTextRegionMode]
                ?.let { runCatching { LoopTextRegionMode.valueOf(it) }.getOrNull() }
                ?: default.loopTextRegionMode,
            loopTranslateRegionOnly = this[Keys.LoopTranslateRegionOnly]
                ?: default.loopTranslateRegionOnly,
            developerOptionsEnabled = this[Keys.DeveloperOptionsEnabled]
                ?: default.developerOptionsEnabled,
            performanceOverlayEnabled = this[Keys.PerformanceOverlayEnabled]
                ?: default.performanceOverlayEnabled,
            ocrScreenshotSavingEnabled = this[Keys.OcrScreenshotSavingEnabled]
                ?: default.ocrScreenshotSavingEnabled,
            disableTranslationCache = this[Keys.DisableTranslationCache]
                ?: default.disableTranslationCache,
            hideOcrNoTextHint = this[Keys.HideOcrNoTextHint]
                ?: default.hideOcrNoTextHint,
            shareEntireScreen = this[Keys.ShareEntireScreen] ?: default.shareEntireScreen,
            translationContextMode = runCatching {
                TranslationContextMode.valueOf(this[Keys.TranslationContextMode].orEmpty())
            }.getOrDefault(default.translationContextMode),
            ocrRedBoxModeEnabled = this[Keys.OcrRedBoxModeEnabled]
                ?: default.ocrRedBoxModeEnabled,
            ocrRedBoxShowSourceText = this[Keys.OcrRedBoxShowSourceText]
                ?: default.ocrRedBoxShowSourceText,
            ocrRedBoxShowTranslation = this[Keys.OcrRedBoxShowTranslation]
                ?: default.ocrRedBoxShowTranslation,
            overlayStyleMode = runCatching {
                OverlayStyleMode.valueOf(this[Keys.OverlayStyleMode] ?: "")
            }.getOrDefault(default.overlayStyleMode),
            overlayTextSizeSp = this[Keys.TextSize] ?: default.overlayTextSizeSp,
            overlayTextStyle = this[Keys.OverlayTextStyle]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString<OverlayTextStyle>(raw).normalized() }.getOrNull()
                }
                ?: default.overlayTextStyle,
            overlayAlpha = this[Keys.Alpha] ?: default.overlayAlpha,
            overlayFontFileName = this[Keys.OverlayFontFileName] ?: default.overlayFontFileName,
            overlayFontDisplayName = this[Keys.OverlayFontDisplayName] ?: default.overlayFontDisplayName,
            overlayFonts = this[Keys.OverlayFonts]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching {
                        OverlayFontPolicy.normalizeImportedFonts(
                            json.decodeFromString<List<OverlayFontEntry>>(raw)
                        )
                    }.getOrNull()
                }
                ?: default.overlayFonts,
            captureRegion = this[Keys.Region]?.takeIf { it.isNotBlank() }?.let {
                runCatching { json.decodeFromString<CaptureRegion>(it) }.getOrNull()
            },
            captureRegionSavedScreenW = this[Keys.RegionSavedW] ?: default.captureRegionSavedScreenW,
            captureRegionSavedScreenH = this[Keys.RegionSavedH] ?: default.captureRegionSavedScreenH,
            captureRegionBorderEnabled = this[Keys.RegionBorderEnabled]
                ?: default.captureRegionBorderEnabled,
            captureRegionHideOnCapture = this[Keys.RegionHideOnCapture]
                ?: default.captureRegionHideOnCapture,
            captureRegionBorderColor = this[Keys.RegionBorderColor]
                ?: default.captureRegionBorderColor,
            captureRegionBorderWidthDp = normalizedCaptureRegionBorderWidthDp(
                this[Keys.RegionBorderWidth] ?: default.captureRegionBorderWidthDp,
            ),
            captureRegionBorderStyle = runCatching {
                CaptureRegionBorderStyle.valueOf(this[Keys.RegionBorderStyle] ?: "")
            }.getOrDefault(default.captureRegionBorderStyle),
            captureRegionAdjustmentEnabled = this[Keys.RegionAdjustmentEnabled]
                ?: default.captureRegionAdjustmentEnabled,
            streamingTranslate = this[Keys.Streaming] ?: default.streamingTranslate,
            retryFailedTranslation = this[Keys.RetryFailedTranslation]
                ?: this[Keys.LegacyRetryEmptyTranslation]
                ?: default.retryFailedTranslation,
            ttsEnabled = this[Keys.TtsEnabled] ?: default.ttsEnabled,
            ttsProvider = parseTtsProvider(this[Keys.TtsProvider].orEmpty(), default.ttsProvider),
            ttsVoice = this[Keys.TtsVoice] ?: default.ttsVoice,
            ttsEmotion = this[Keys.TtsEmotion] ?: default.ttsEmotion,
            ttsSpeed = (this[Keys.TtsSpeed] ?: default.ttsSpeed).coerceIn(0.25f, 4.0f),
            ttsPitch = (this[Keys.TtsPitch] ?: default.ttsPitch).coerceIn(0.25f, 4.0f),
            ttsGainDb = (this[Keys.TtsGainDb] ?: default.ttsGainDb).coerceIn(
                MIN_TTS_PLAYBACK_GAIN_DB,
                MAX_TTS_PLAYBACK_GAIN_DB,
            ),
            ttsHttpBaseUrl = secureString(Keys.TtsHttpBaseUrl, default.ttsHttpBaseUrl),
            ttsHttpBearerToken = secureString(Keys.TtsHttpBearerToken, default.ttsHttpBearerToken),
            ttsHttpResponseMode = runCatching {
                TtsHttpResponseMode.valueOf(this[Keys.TtsHttpResponseMode] ?: "")
            }.getOrDefault(default.ttsHttpResponseMode),
            ttsVolcengineResource = runCatching {
                VolcengineTtsResource.valueOf(this[Keys.TtsVolcengineResource] ?: "")
            }.getOrDefault(default.ttsVolcengineResource),
            ttsVolcengineBaseUrl = secureString(
                Keys.TtsVolcengineBaseUrl,
                default.ttsVolcengineBaseUrl,
            ),
            ttsVolcengineApiKey = secureString(
                Keys.TtsVolcengineApiKey,
                default.ttsVolcengineApiKey,
            ),
            ttsVolcengineSpeaker = this[Keys.TtsVolcengineSpeaker]
                ?: default.ttsVolcengineSpeaker,
            ttsVolcengineModel = this[Keys.TtsVolcengineModel] ?: default.ttsVolcengineModel,
            ttsVolcengineContext = this[Keys.TtsVolcengineContext]
                ?: default.ttsVolcengineContext,
            ttsVolcenginePitch = (this[Keys.TtsVolcenginePitch]
                ?: default.ttsVolcenginePitch).coerceIn(-12, 12),
            ttsVolcengineToneFidelity = this[Keys.TtsVolcengineToneFidelity]
                ?: default.ttsVolcengineToneFidelity,
            ttsMiniMaxModel = runCatching {
                MiniMaxTtsModel.valueOf(this[Keys.TtsMiniMaxModel] ?: "")
            }.getOrDefault(default.ttsMiniMaxModel),
            ttsMiniMaxBaseUrl = secureString(
                Keys.TtsMiniMaxBaseUrl,
                default.ttsMiniMaxBaseUrl,
            ),
            ttsMiniMaxApiKey = secureString(Keys.TtsMiniMaxApiKey, default.ttsMiniMaxApiKey),
            ttsMiniMaxVoice = this[Keys.TtsMiniMaxVoice] ?: default.ttsMiniMaxVoice,
            ttsMiniMaxEmotion = this[Keys.TtsMiniMaxEmotion] ?: default.ttsMiniMaxEmotion,
            ttsMiniMaxSpeed = (this[Keys.TtsMiniMaxSpeed] ?: default.ttsMiniMaxSpeed)
                .coerceIn(0.5f, 2.0f),
            ttsMiniMaxPitch = (this[Keys.TtsMiniMaxPitch] ?: default.ttsMiniMaxPitch)
                .coerceIn(-12, 12),
            ttsMimoModel = storedMimoModel,
            ttsMimoBaseUrl = secureString(Keys.TtsMimoBaseUrl, default.ttsMimoBaseUrl),
            ttsMimoApiKey = secureString(Keys.TtsMimoApiKey, default.ttsMimoApiKey),
            ttsDeepSeekVoice = runCatching { DeepSeekTtsVoice.valueOf(this[Keys.TtsDeepSeekVoice] ?: "") }
                .getOrDefault(default.ttsDeepSeekVoice),
            deepSeekToolsApiKey = secureString(Keys.DeepSeekToolsApiKey, default.deepSeekToolsApiKey),
            ttsMimoVoice = this[Keys.TtsMimoVoice] ?: default.ttsMimoVoice,
            ttsMimoInstruction = mimoInstructions.preset,
            ttsMimoVoiceDesignPrompt = mimoInstructions.voiceDesign,
            ttsMimoVoiceCloneInstruction = mimoInstructions.voiceClone,
            ttsMimoVoiceSampleUri = this[Keys.TtsMimoVoiceSampleUri]
                ?: default.ttsMimoVoiceSampleUri,
            // 0.3.x 之前 RenderMode 叫 BANNER，0.4 改名为 FLOATING_WINDOW。silent migrate 老值。
            renderMode = (this[Keys.RenderModeKey] ?: "").let { raw ->
                runCatching { RenderMode.valueOf(raw) }.getOrElse {
                    if (raw == "BANNER") RenderMode.FLOATING_WINDOW else default.renderMode
                }
            },
            translationBlockInteractionMode = runCatching {
                TranslationBlockInteractionMode.valueOf(this[Keys.TranslationBlockInteractionMode] ?: "")
            }.getOrDefault(default.translationBlockInteractionMode),
            translationSwitchButtonEnabled = this[Keys.TranslationSwitchButtonEnabled]
                ?: default.translationSwitchButtonEnabled,
            bubbleZoomEnabled = this[Keys.BubbleZoomEnabled] ?: default.bubbleZoomEnabled,
            preprocess = PreprocessOptions(
                upscale2x = this[Keys.Upscale] ?: default.preprocess.upscale2x,
                invert = this[Keys.Invert] ?: default.preprocess.invert,
                binarize = this[Keys.Binarize] ?: default.preprocess.binarize
            ),
            baiduOcrApiKey = secureString(Keys.BaiduKey, default.baiduOcrApiKey),
            baiduOcrSecretKey = secureString(Keys.BaiduSecret, default.baiduOcrSecretKey),
            a11yVolumeTrigger = this[Keys.A11yVolume] ?: default.a11yVolumeTrigger,
            tencentSecretId = sharedTencent.first,
            tencentSecretKey = sharedTencent.second,
            tencentRegion = this[Keys.TencentRegion] ?: default.tencentRegion,
            overlayPlacement = runCatching { OverlayPlacement.valueOf(this[Keys.Placement] ?: "") }
                .getOrDefault(default.overlayPlacement),
            paddleModelVersion = runCatching { PaddleModelVersion.valueOf(this[Keys.PaddleVersion] ?: "") }
                .getOrDefault(default.paddleModelVersion),
            paddleDetectionProfile = runCatching {
                PaddleDetectionProfile.valueOf(this[Keys.PaddleDetectionProfile] ?: "")
            }.getOrDefault(default.paddleDetectionProfile),
            paddleModelMirrorUrl = secureString(Keys.PaddleMirror, default.paddleModelMirrorUrl),
            mangaOcrModelMirrorUrl = secureString(Keys.MangaOcrMirror, default.mangaOcrModelMirrorUrl),
            orientationModelMirrorUrl = secureString(
                Keys.OrientationModelMirror,
                default.orientationModelMirrorUrl
            ),
            overlayOffsetX = this[Keys.OffsetX] ?: default.overlayOffsetX,
            overlayOffsetY = this[Keys.OffsetY] ?: default.overlayOffsetY,
            overlayTheme = runCatching { OverlayTheme.valueOf(this[Keys.ThemeKey] ?: "") }
                .getOrDefault(default.overlayTheme),
            customBgColor = this[Keys.CustomBg] ?: default.customBgColor,
            customFgColor = this[Keys.CustomFg] ?: default.customFgColor,
            customBorderColor = this[Keys.CustomBorder] ?: default.customBorderColor,
            customBorderWidth = this[Keys.CustomBorderW] ?: default.customBorderWidth,
            translatorEngine = TranslatorEngine.fromStoredName(this[Keys.TranslatorEng])
                ?: default.translatorEngine,
            openAiProvider = runCatching { OpenAiProvider.valueOf(this[Keys.OpenAiProvider] ?: "") }
                .getOrDefault(default.openAiProvider),
            translationGlossaryEnabled = this[Keys.TranslationGlossaryEnabled]
                ?: default.translationGlossaryEnabled,
            sourcePreservationEnabled = this[Keys.SourcePreservationEnabled]
                ?: default.sourcePreservationEnabled,
            skipFreeTextTranslation = this[Keys.SkipFreeTextTranslation]
                ?: default.skipFreeTextTranslation,
            translationMemoryEnabled = this[Keys.TranslationMemoryEnabled]
                ?: default.translationMemoryEnabled,
            foregroundAppDetectionMode = runCatching {
                ForegroundAppDetectionMode.valueOf(this[Keys.ForegroundAppDetectionMode] ?: "")
            }.getOrDefault(default.foregroundAppDetectionMode),
            sendAppNameToTranslator = this[Keys.SendAppNameToTranslator]
                ?: default.sendAppNameToTranslator,
            deeplApiKey = secureString(Keys.DeeplKey, default.deeplApiKey),
            deeplPro = this[Keys.DeeplPro] ?: default.deeplPro,
            deeplProtocol = runCatching { DeeplProtocol.valueOf(this[Keys.DeeplProtocol] ?: "") }
                .getOrDefault(default.deeplProtocol),
            deeplBaseUrl = secureString(Keys.DeeplBaseUrl, default.deeplBaseUrl),
            deeplBearerAuth = this[Keys.DeeplBearerAuth] ?: default.deeplBearerAuth,
            deeplCustomToken = secureString(Keys.DeeplCustomToken, default.deeplCustomToken),
            niuTransMode = runCatching { NiuTransMode.valueOf(this[Keys.NiuTransMode] ?: "") }
                .getOrDefault(default.niuTransMode),
            niuTransApiKey = secureString(Keys.NiuTransApiKey, default.niuTransApiKey),
            niuTransAppId = secureString(Keys.NiuTransAppId, default.niuTransAppId),
            niuTransTermLibraryId = this[Keys.NiuTransTermLibraryId]
                ?: default.niuTransTermLibraryId,
            niuTransMemoryLibraryId = this[Keys.NiuTransMemoryLibraryId]
                ?: default.niuTransMemoryLibraryId,
            floatingButtonSizeDp = this[Keys.FloatingSize] ?: default.floatingButtonSizeDp,
            floatingButtonAlpha = normalizedFloatingButtonAlpha(this[Keys.FloatingAlpha] ?: default.floatingButtonAlpha),
            floatingButtonAccessibilityOverlay = this[Keys.FloatingAccessibilityOverlay] ?: default.floatingButtonAccessibilityOverlay,
            floatingButtonX = this[Keys.FloatingX] ?: default.floatingButtonX,
            floatingButtonY = this[Keys.FloatingY] ?: default.floatingButtonY,
            floatingButtonSnapToEdge = this[Keys.FloatingSnapEdge] ?: default.floatingButtonSnapToEdge,
            floatingButtonAutoDock = this[Keys.FloatingAutoDock] ?: default.floatingButtonAutoDock,
            floatingButtonDockInsetDp = this[Keys.FloatingDockInset] ?: default.floatingButtonDockInsetDp,
            floatingWindowX = this[Keys.FloatingWindowX] ?: default.floatingWindowX,
            floatingWindowY = this[Keys.FloatingWindowY] ?: default.floatingWindowY,
            floatingWindowWidthDp = this[Keys.FloatingWindowW] ?: default.floatingWindowWidthDp,
            floatingWindowHeightDp = this[Keys.FloatingWindowH] ?: default.floatingWindowHeightDp,
            floatingWindowContentMode = runCatching {
                FloatingWindowContentMode.valueOf(this[Keys.FloatingWindowContentMode] ?: "")
            }.getOrDefault(default.floatingWindowContentMode),
            floatingWindowLocked = this[Keys.FloatingWindowLocked] ?: default.floatingWindowLocked,
            floatingWindowAutoCloseSeconds = (this[Keys.FloatingWindowAutoCloseSeconds]
                ?: default.floatingWindowAutoCloseSeconds).coerceAtLeast(0),
            floatingWindowAutoHideWhenObstructing =
                this[Keys.FloatingWindowAutoHideWhenObstructing]
                    ?: default.floatingWindowAutoHideWhenObstructing,
            customBorderStyle = runCatching {
                BorderStyle.valueOf(this[Keys.CustomBorderStyle] ?: this[Keys.LegacyFloatingWindowBorderStyle] ?: "")
            }.getOrDefault(default.customBorderStyle),
            pinnedLanguages = this[Keys.PinnedLangs]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: default.pinnedLanguages,
            mlKitRecentSourceLanguages = this[Keys.MlKitRecentSourceLanguages]
                ?.split(',')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: default.mlKitRecentSourceLanguages,
            overlayAllowWrap = this[Keys.OverlayWrap] ?: default.overlayAllowWrap,
            overlayAvoidCollision = this[Keys.OverlayCollision] ?: default.overlayAvoidCollision,
            baiduOcrEndpoint = runCatching { BaiduOcrEndpoint.valueOf(this[Keys.BaiduEndpoint] ?: "") }
                .getOrDefault(default.baiduOcrEndpoint),
            baiduOcrLanguage = runCatching { BaiduOcrLanguage.valueOf(this[Keys.BaiduLanguage] ?: "") }
                .getOrDefault(default.baiduOcrLanguage),
            umiOcrBaseUrl = secureString(Keys.UmiOcrBaseUrl, default.umiOcrBaseUrl),
            lunaOcrBaseUrl = secureString(Keys.LunaOcrBaseUrl, default.lunaOcrBaseUrl),
            paddleAiStudioToken = secureString(Keys.PaddleAiStudioToken, default.paddleAiStudioToken),
            tencentOcrEndpoint = runCatching { TencentOcrEndpoint.valueOf(this[Keys.TencentEndpoint] ?: "") }
                .getOrDefault(default.tencentOcrEndpoint),
            tencentOcrLanguage = runCatching { TencentOcrLanguage.valueOf(this[Keys.TencentLanguage] ?: "") }
                .getOrDefault(default.tencentOcrLanguage),
            apiTimeoutSeconds = this[Keys.ApiTimeoutSec] ?: default.apiTimeoutSeconds,
            mergeAdjacentBlocks = this[Keys.MergeAdjacent] ?: default.mergeAdjacentBlocks,
            mergeStrength = runCatching { MergeStrength.valueOf(this[Keys.MergeStrengthKey] ?: "") }
                .getOrDefault(default.mergeStrength),
            textOrientationAutoDetect = this[Keys.TextOrientAutoDetect] ?: default.textOrientationAutoDetect,
            captureContentOrientation = runCatching {
                CaptureContentOrientation.valueOf(this[Keys.CaptureContentOrientation] ?: "")
            }.getOrDefault(default.captureContentOrientation),
            manualTextOrientation = this[Keys.ManualTextOrient]
                ?.let { raw ->
                    runCatching { com.gameocr.app.ocr.TextOrientation.valueOf(raw) }.getOrNull()
                },
            translationOutputFollowRecognition = translationOutput.followRecognition,
            translationOutputLayout = translationOutput.layout,
            translationOutputDirection = translationOutput.direction,
            youdaoAppKey = secureString(Keys.YoudaoAppKey, default.youdaoAppKey),
            youdaoAppSecret = secureString(Keys.YoudaoAppSecret, default.youdaoAppSecret),
            volcAccessKeyId = secureString(Keys.VolcAccessKeyId, default.volcAccessKeyId),
            volcSecretAccessKey = secureString(Keys.VolcSecretAccessKey, default.volcSecretAccessKey),
            volcRegion = this[Keys.VolcRegion] ?: default.volcRegion,
            baiduFanyiAppId = secureString(Keys.BaiduFanyiAppId, default.baiduFanyiAppId),
            baiduFanyiSecretKey = secureString(Keys.BaiduFanyiSecretKey, default.baiduFanyiSecretKey),
            cleartextAllowedHosts = secureString(
                Keys.CleartextHosts,
                default.cleartextAllowedHosts.joinToString("\n")
            )
                .split('\n')
                .let(CleartextHostPolicy::normalize),
            // 弧菜单按钮顺序：脏数据 / 未知 id silently 丢弃；丢失的已知 id 自动补齐到末尾，
            // 保证 ALL_ORDER 里所有 id 都出现一次。这样后续新版本加新菜单项，老用户也能看到。
            floatingMenuItemOrder = run {
                val raw = this[Keys.FloatingMenuOrder]
                if (raw.isNullOrBlank()) return@run default.floatingMenuItemOrder
                val parsed = raw.split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .mapNotNull { tok -> runCatching { MenuItemId.valueOf(tok) }.getOrNull() }
                    .distinct()
                if (parsed.isEmpty()) return@run default.floatingMenuItemOrder
                FloatingMenu.normalizeOrder(parsed)
            },
            arcMenuPageSize = FloatingMenu.coercePageSize(
                this[Keys.ArcMenuPageSize] ?: default.arcMenuPageSize
            ),
            quickPanelEnabled = this[Keys.QuickPanelEnabled] ?: default.quickPanelEnabled,
            quickPanelModeSlots = this[Keys.QuickPanelModeSlots]?.let { raw ->
                QuickPanelModes.normalize(runCatching { json.decodeFromString<List<FloatingSkill?>>(raw) }.getOrNull())
            },
            translationPresets = secureString(Keys.TranslationPresets, "")
                .takeIf { it.isNotBlank() }
                ?.let { raw ->
                    runCatching { json.decodeFromString<List<TranslationPreset>>(raw) }
                        .getOrDefault(emptyList())
                        .filterNot { TranslationPresetCatalog.isBuiltIn(it.id) }
                }
                ?: default.translationPresets,
            activeTranslationPresetId = this[Keys.ActiveTranslationPresetId]
                ?: default.activeTranslationPresetId,
            builtInMangaPresetDeleted = this[Keys.BuiltInMangaPresetDeleted] ?: default.builtInMangaPresetDeleted,
            floatingButtonSkill = runCatching { FloatingSkill.valueOf(this[Keys.FloatingSkillKey] ?: "") }
                .getOrDefault(default.floatingButtonSkill),
            asrAudioSource = AsrAudioSource.entries.firstOrNull { it.name == this[Keys.AsrAudioSource] }
                ?: default.asrAudioSource,
            asrTranscriptionOnly = this[Keys.AsrTranscriptionOnly] ?: default.asrTranscriptionOnly,
            asrEngine = AsrEngineKind.entries.firstOrNull { it.name == this[Keys.AsrEngine] }
                ?: default.asrEngine,
            asrWhisperVariant = AsrWhisperVariant.entries.firstOrNull { it.name == this[Keys.AsrWhisperVariant] }
                ?: default.asrWhisperVariant,
            asrCloudModel = AsrCloudModel.entries.firstOrNull { it.name == this[Keys.AsrCloudModel] }
                ?: default.asrCloudModel,
            asrCloudProvider = if (this[Keys.AsrCloudProvider] == "GLM") AsrCloudProvider.OPENAI_COMPATIBLE
                else AsrCloudProvider.entries.firstOrNull { it.name == this[Keys.AsrCloudProvider] } ?: default.asrCloudProvider,
            asrCloudConnections = runCatching {
                json.decodeFromString<AsrCloudConnections>(asrConnectionsJson)
            }.getOrDefault(default.asrCloudConnections).let { connection ->
                if (this[Keys.AsrEmptyConnectionDefaultsMigrated] == true) connection
                else AsrConnectionDefaultsPolicy.clearUnconfiguredLegacyDefaults(connection)
            },
            asrLanguage = AsrLanguage.entries.firstOrNull { it.name == this[Keys.AsrLanguage] }
                ?: default.asrLanguage,
            asrSegmentation = runCatching {
                json.decodeFromString<AsrSegmentationSettings>(this[Keys.AsrSegmentation] ?: "{}").normalized()
            }.getOrDefault(default.asrSegmentation),
            asrHints = runCatching { json.decodeFromString<AsrHintSettings>(this[Keys.AsrHints] ?: "{}") }
                .getOrDefault(default.asrHints),
            asrMaxDisplayedRecords = AsrDisplayPolicy.clampRecords(
                this[Keys.AsrMaxDisplayedRecords] ?: default.asrMaxDisplayedRecords,
            ),
            asrDashScopeApiKey = secureString(Keys.AsrDashScopeApiKey, default.asrDashScopeApiKey),
            gestureBindings = runCatching {
                GestureBindings.fromNames(
                    json.decodeFromString<Map<String, String>>(this[Keys.GestureBindingsKey] ?: "{}")
                )
            }.getOrDefault(default.gestureBindings),
            gestureGlobalEnabled = this[Keys.GestureGlobalEnabled] ?: false,
            gestureEdgeEnabled = this[Keys.GestureEdgeEnabled] ?: false,
            gestureEdgeRight = this[Keys.GestureEdgeRight] ?: false,
            gestureEdgeHeightPercent = (this[Keys.GestureEdgeHeight] ?: 22).coerceIn(10, 40),
            gestureTwistEnabled = this[Keys.GestureTwistEnabled] ?: false,
            gestureTwistSensitivity = (this[Keys.GestureTwistSensitivity] ?: 3).coerceIn(1, 5),
            gestureTiltEnabled = this[Keys.GestureTiltEnabled] ?: false,
            gestureTiltSensitivity = (this[Keys.GestureTiltSensitivity] ?: 3).coerceIn(1, 5),
            gestureTwistAction = runCatching { GestureAction.valueOf(this[Keys.GestureTwistAction].orEmpty()) }
                .getOrNull()?.let { if (it.targetSkill == null) it else GestureAction.NONE },
            gestureTiltAction = runCatching { GestureAction.valueOf(this[Keys.GestureTiltAction].orEmpty()) }
                .getOrNull()?.let { if (it.targetSkill == null) it else GestureAction.NONE },
            inputTranslationDoubleAction = runCatching {
                InputTranslationDoubleAction.valueOf(
                    this[Keys.InputTranslationDoubleAction].orEmpty()
                )
            }.getOrDefault(default.inputTranslationDoubleAction),
            wordSelectPreciseAdjust = this[Keys.WordSelectPreciseAdjust] ?: default.wordSelectPreciseAdjust,
            wordSelectCardMode = this[Keys.WordSelectCardMode] ?: default.wordSelectCardMode,
            wordSelectExtractOnly = this[Keys.WordSelectExtractOnly] ?: default.wordSelectExtractOnly,
            wordSelectRememberRegion = this[Keys.WordSelectRememberRegion] ?: default.wordSelectRememberRegion,
            wordSelectLastRegion = this[Keys.WordSelectLastRegion]?.takeIf { it.isNotBlank() }?.let {
                runCatching { json.decodeFromString<CaptureRegion>(it) }.getOrNull()
            },
            wordSelectLastRegionSavedScreenW = this[Keys.WordSelectLastRegionSavedW] ?: default.wordSelectLastRegionSavedScreenW,
            wordSelectLastRegionSavedScreenH = this[Keys.WordSelectLastRegionSavedH] ?: default.wordSelectLastRegionSavedScreenH,
            dictionaryLookupMode = runCatching {
                DictionaryLookupMode.valueOf(this[Keys.DictionaryLookupMode].orEmpty())
            }.getOrDefault(default.dictionaryLookupMode),
            dictionaryTapLookupEnabled = this[Keys.DictionaryTapLookupEnabled]
                ?: default.dictionaryTapLookupEnabled,
            dictionaryPrompt = secureString(
                Keys.DictionaryPrompt,
                defaultDictionaryPromptProvider()
            ),
            localLlmContextSize = this[Keys.LocalLlmCtxSize] ?: default.localLlmContextSize,
            localLlmMaxNewTokens = this[Keys.LocalLlmMaxNewTokens] ?: default.localLlmMaxNewTokens,
            localModelId = this[Keys.LocalModelId]?.takeIf(String::isNotBlank),
            localLlmMirror = runCatching { LlmMirrorChoice.valueOf(this[Keys.LocalLlmMirrorChoice] ?: "") }
                .getOrDefault(default.localLlmMirror),
            localLlmMirrorUrl = secureString(Keys.LocalLlmMirror, default.localLlmMirrorUrl),
            dbnetProbThresh = this[Keys.DbnetProbThresh],
            dbnetBoxScoreThresh = this[Keys.DbnetBoxScoreThresh],
            dbnetUnclipRatio = this[Keys.DbnetUnclipRatio],
            mangaOcrDbnetUnclipRatio = this[Keys.MangaOcrDbnetUnclipRatio]
                ?: default.mangaOcrDbnetUnclipRatio,
            bubbleClusterGap = MangaOcrAdvancedSettingsPolicy.BUBBLE_CLUSTER_GAP,
            mangaOcrCropPaddingPx = MangaOcrAdvancedSettingsPolicy.CROP_PADDING_PX
            // runtimeTranslationContext, runtimeTranslationPromptContext,
            // runtimeTranslationVisualContext,
            // runtimeTranslationScopePackage, and runtimeTranslationScopeLabel are request-scoped
            // and deliberately never persisted.
        )).withoutConflictingBubbleZoom()
    }
}

internal data class MimoInstructionValues(
    val preset: String,
    val voiceDesign: String,
    val voiceClone: String,
)

internal fun resolveMimoInstructionValues(
    model: MimoTtsModel,
    legacy: String?,
    preset: String?,
    voiceDesign: String?,
    voiceClone: String?,
): MimoInstructionValues {
    if (preset != null || voiceDesign != null || voiceClone != null) {
        return MimoInstructionValues(
            preset = preset.orEmpty(),
            voiceDesign = voiceDesign.orEmpty(),
            voiceClone = voiceClone.orEmpty(),
        )
    }
    val oldValue = legacy.orEmpty()
    return MimoInstructionValues(
        preset = oldValue.takeIf { model == MimoTtsModel.PRESET }.orEmpty(),
        voiceDesign = oldValue.takeIf { model == MimoTtsModel.VOICE_DESIGN }.orEmpty(),
        voiceClone = oldValue.takeIf { model == MimoTtsModel.VOICE_CLONE }.orEmpty(),
    )
}
