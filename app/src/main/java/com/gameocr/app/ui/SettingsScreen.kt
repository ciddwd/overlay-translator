package com.gameocr.app.ui

import android.content.Intent
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.text.format.Formatter
import android.util.TypedValue
import android.widget.Toast
import timber.log.Timber
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.HelpOutline
import com.gameocr.app.data.APP_LANGUAGE_OPTIONS
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.DisposableEffect
import com.gameocr.app.overlay.EdgeInsetPreviewOverlay
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.WorkInfo
import com.gameocr.app.R
import com.gameocr.app.capture.CaptureRegionBorderStyle
import com.gameocr.app.capture.DEFAULT_CAPTURE_REGION_BORDER_COLOR
import com.gameocr.app.capture.DEFAULT_CAPTURE_REGION_BORDER_WIDTH_DP
import com.gameocr.app.capture.MAX_CAPTURE_REGION_BORDER_WIDTH_DP
import com.gameocr.app.capture.MIN_CAPTURE_REGION_BORDER_WIDTH_DP
import com.gameocr.app.capture.LoopFrameChangePolicy
import com.gameocr.app.capture.LoopFrameStabilityPolicy
import com.gameocr.app.appcontext.isUsageAccessGranted
import com.gameocr.app.data.FloatingMenu
import com.gameocr.app.data.FloatingSkill
import com.gameocr.app.data.InputTranslationDoubleAction
import com.gameocr.app.data.CleartextHostIssueKind
import com.gameocr.app.data.CleartextHostPolicy
import com.gameocr.app.data.CaptureContentOrientation
import com.gameocr.app.data.Languages
import com.gameocr.app.data.OpenAiProvider
import com.gameocr.app.translate.MlKitLanguagePolicy
import com.gameocr.app.data.LoopTriggerMode
import com.gameocr.app.data.LoopTextRegionMode
import com.gameocr.app.data.MangaOcrAdvancedSettingsPolicy
import com.gameocr.app.data.MenuItemId
import com.gameocr.app.data.OcrEngineKind
import com.gameocr.app.data.OcrEngineCatalog
import com.gameocr.app.data.OcrEngineGroup
import com.gameocr.app.data.OpenAiRequestOptions
import com.gameocr.app.data.OverlayFontImportError
import com.gameocr.app.data.OverlayFontImportResult
import com.gameocr.app.data.OverlayFontPolicy
import com.gameocr.app.data.OverlayFontEntry
import com.gameocr.app.data.OverlayPlacement
import com.gameocr.app.data.OverlayStyleMode
import com.gameocr.app.data.OverlayTheme
import com.gameocr.app.data.OverlayTextAlignment
import com.gameocr.app.data.OverlayTextStyle
import com.gameocr.app.data.PaddleModelVersion
import com.gameocr.app.download.ModelDownloadSpec
import com.gameocr.app.download.ModelDownloadTerminalRecord
import com.gameocr.app.download.ModelDownloadType
import com.gameocr.app.download.ModelDownloadWorkPolicy
import com.gameocr.app.download.latestUnresolvedModelDownloadFailure
import com.gameocr.app.data.PreprocessOptions
import com.gameocr.app.data.RenderMode
import com.gameocr.app.data.RemoteImageDetail
import com.gameocr.app.data.RemoteReasoningEffort
import com.gameocr.app.data.RemoteThinkingParameterFormat
import com.gameocr.app.data.Settings
import com.gameocr.app.data.translationPrompt
import com.gameocr.app.data.officialDetectionThresholds
import com.gameocr.app.data.normalizedFloatingButtonAlpha
import com.gameocr.app.data.SettingsBundlePreview
import com.gameocr.app.data.SettingsBundleTransfer
import com.gameocr.app.data.TranslationPreset
import com.gameocr.app.data.TranslationContextMode
import com.gameocr.app.data.TranslationPresetCatalog
import com.gameocr.app.data.TranslationPresetImportPlan
import com.gameocr.app.data.TranslationBlockInteractionMode
import com.gameocr.app.data.TranslationPresetTransfer
import com.gameocr.app.data.TranslatorEngine
import com.gameocr.app.data.TtsHttpResponseMode
import com.gameocr.app.data.TtsProvider
import com.gameocr.app.data.VolcengineTtsResource
import com.gameocr.app.data.translationLanguageCodesConflict
import com.gameocr.app.data.swappedTranslationLanguagePair
import com.gameocr.app.data.MiniMaxTtsModel
import com.gameocr.app.data.MimoTtsModel
import com.gameocr.app.data.DEFAULT_MIMO_TTS_BASE_URL
import com.gameocr.app.data.DEFAULT_MINIMAX_TTS_BASE_URL
import com.gameocr.app.data.DEFAULT_VOLCENGINE_TTS_BASE_URL
import com.gameocr.app.data.MAX_TTS_PLAYBACK_GAIN_DB
import com.gameocr.app.data.MIN_TTS_PLAYBACK_GAIN_DB
import com.gameocr.app.tts.SystemTtsVoiceOption
import com.gameocr.app.tts.shouldLoadSystemTtsVoices
import com.gameocr.app.tts.MINIMAX_CN_LOW_LATENCY_BASE_URL
import com.gameocr.app.tts.MINIMAX_GLOBAL_BASE_URL
import com.gameocr.app.tts.MINIMAX_GLOBAL_LOW_LATENCY_BASE_URL
import com.gameocr.app.tts.MIMO_TOKEN_PLAN_CN_BASE_URL
import com.gameocr.app.tts.MIMO_TOKEN_PLAN_EU_BASE_URL
import com.gameocr.app.tts.MIMO_TOKEN_PLAN_SGP_BASE_URL
import com.gameocr.app.tts.MIMO_BUILTIN_VOICE_REFERENCE_1
import com.gameocr.app.tts.MIMO_BUILTIN_VOICE_REFERENCE_2
import com.gameocr.app.tts.MiniMaxManagedVoice
import com.gameocr.app.tts.MiniMaxVoiceCloneRequest
import com.gameocr.app.tts.MiniMaxVoiceCreationResult
import com.gameocr.app.tts.MiniMaxVoiceDesignRequest
import com.gameocr.app.tts.isMimoTokenPlanBaseUrl
import com.gameocr.app.tts.miniMaxTtsEndpointUrlOrNull
import com.gameocr.app.tts.mimoTtsEndpointUrlOrNull
import com.gameocr.app.tts.canGenerateVoiceDesignPrompt
import com.gameocr.app.tts.canPolishMimoStyleInstruction
import com.gameocr.app.tts.normalizedTtsPlaybackGainDb
import com.gameocr.app.tts.shouldResetTtsTestFeedback
import com.gameocr.app.tts.supportsTtsPlaybackGain
import com.gameocr.app.tts.volcengineTtsEndpointUrlOrNull
import com.gameocr.app.tts.ttsPresetSummaryLabelRes
import com.gameocr.app.tts.ttsTestMayIncurCharges
import com.gameocr.app.tts.ttsFailureMessage
import com.gameocr.app.tts.TtsProviderGroup
import com.gameocr.app.tts.ttsProviderGroup
import com.gameocr.app.data.resolveTranslationOutputSettings
import com.gameocr.app.data.manualOverlayLayoutControlsEnabled
import com.gameocr.app.data.settingsSearchEntryId
import com.gameocr.app.glossary.supportsTranslationPromptContext
import com.gameocr.app.llm.LlmModelKind
import com.gameocr.app.download.ModelDownloadNetworkFailureKind
import com.gameocr.app.download.ModelDownloadNetworkProbeResult
import com.gameocr.app.download.ModelDownloadNetworkTarget
import com.gameocr.app.overlay.StyledTranslationTextView
import com.gameocr.app.overlay.MenuItemRegistry
import com.gameocr.app.overlay.applyOverlayTextStyle
import com.gameocr.app.overlay.styledFloatingWindowText
import com.gameocr.app.trigger.AccessibilityServiceStatus
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.height
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import com.gameocr.app.translate.MlKitDownloadPhase
import com.gameocr.app.translate.MlKitModelDownloadState
import com.gameocr.app.translate.MlKitSourceModelPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val PADDLE_AI_STUDIO_PAGE_URL = "https://aistudio.baidu.com/paddleocr"

internal fun shouldShowPaddleAiStudioHelp(ocrEngine: OcrEngineKind): Boolean =
    ocrEngine == OcrEngineKind.PADDLE_AI_STUDIO

private enum class LanguageSwapRequestOrigin {
    SOURCE_PICKER,
    TARGET_PICKER,
}

@OptIn(ExperimentalFoundationApi::class)
internal class SettingsSearchTargetRegistry {
    private val requesters = mutableMapOf<Int, LinkedHashSet<BringIntoViewRequester>>()

    fun register(targetIds: Set<Int>, requester: BringIntoViewRequester) {
        targetIds.forEach { targetId ->
            requesters.getOrPut(targetId) { linkedSetOf() }.add(requester)
        }
    }

    fun unregister(targetIds: Set<Int>, requester: BringIntoViewRequester) {
        targetIds.forEach { targetId ->
            requesters[targetId]?.let { registered ->
                registered.remove(requester)
                if (registered.isEmpty()) requesters.remove(targetId)
            }
        }
    }

    fun latest(targetId: Int): BringIntoViewRequester? = requesters[targetId]?.lastOrNull()
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun SettingsSearchTarget(
    registry: SettingsSearchTargetRegistry,
    vararg targetIds: Int,
    content: @Composable () -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    val registeredIds = targetIds.toSet()
    DisposableEffect(registry, registeredIds) {
        registry.register(registeredIds, requester)
        onDispose { registry.unregister(registeredIds, requester) }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
    }
}

internal fun adjacentBoxMergeAvailableIn(renderMode: RenderMode): Boolean = when (renderMode) {
    RenderMode.BLOCKS,
    RenderMode.FLOATING_WINDOW -> true
}

internal fun mergeStrengthOptionsFor(renderMode: RenderMode): List<com.gameocr.app.data.MergeStrength> =
    buildList {
        add(com.gameocr.app.data.MergeStrength.CONSERVATIVE)
        add(com.gameocr.app.data.MergeStrength.STANDARD)
        add(com.gameocr.app.data.MergeStrength.AGGRESSIVE)
        if (renderMode == RenderMode.FLOATING_WINDOW) {
            add(com.gameocr.app.data.MergeStrength.ALL)
        }
    }

internal fun displayedMergeStrength(
    renderMode: RenderMode,
    stored: com.gameocr.app.data.MergeStrength,
): com.gameocr.app.data.MergeStrength =
    if (renderMode == RenderMode.BLOCKS && stored == com.gameocr.app.data.MergeStrength.ALL) {
        com.gameocr.app.data.MergeStrength.STANDARD
    } else {
        stored
    }

internal fun openExternalBrowser(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.onFailure { error ->
        Timber.w(error, "Could not open external browser url=%s", url)
        Toast.makeText(context, R.string.settings_external_browser_unavailable, Toast.LENGTH_SHORT).show()
    }
}

// Capture one state holder in the settings lambdas to stay within the DEX register limit.
@Stable
private class MimoTtsSettingsDraft {
    var model by mutableStateOf(MimoTtsModel.PRESET)
    var baseUrl by mutableStateOf(DEFAULT_MIMO_TTS_BASE_URL)
    var apiKey by mutableStateOf("")
    var voice by mutableStateOf("mimo_default")
    var instruction by mutableStateOf("")
    var voiceDesignPrompt by mutableStateOf("")
    var voiceCloneInstruction by mutableStateOf("")
    var voiceSampleUri by mutableStateOf(MIMO_BUILTIN_VOICE_REFERENCE_1)
    var presetStyleGenerating by mutableStateOf(false)
    var presetStyleMessage by mutableStateOf<String?>(null)
    var cloneStyleGenerating by mutableStateOf(false)
    var cloneStyleMessage by mutableStateOf<String?>(null)
    var voiceDesignGenerating by mutableStateOf(false)
    var voiceDesignMessage by mutableStateOf<String?>(null)
}

// Keep these initializers out of SettingsScreen's large Compose method. In the
// debug DEX its boxed zero for dockInset reused the ViewModel argument register.
private class FloatingButtonDraft {
    val size = mutableStateOf(56f)
    val alpha = mutableStateOf(Settings().floatingButtonAlpha)
    val snapEdge = mutableStateOf(true)
    val compatibility = mutableStateOf(false)
    val autoDock = mutableStateOf(false)
    var quickPanelEnabled by mutableStateOf(false)
    val dockInset = mutableStateOf(0f)
}

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class,
)
@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onOpenGlossary: () -> Unit,
    onOpenTextProcessing: () -> Unit,
    onOpenDictionaryLibrary: () -> Unit,
    listState: LazyListState,
    /** Section to scroll to once on entry, e.g. from the home presets card. */
    initialSectionKey: String? = null,
    onInitialSectionHandled: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    LaunchedEffect(initialSectionKey) {
        val key = initialSectionKey ?: return@LaunchedEffect
        settingsSectionIndex(key)?.let { listState.scrollToItem(it) }
        onInitialSectionHandled()
    }
    val context = LocalContext.current
    val accessibilityServiceEnabled = rememberAccessibilityServiceEnabled(context)
    val defaultTtsTestText = stringResource(R.string.settings_tts_test_text_default)
    val scope = rememberCoroutineScope()
    val themeController = com.gameocr.app.ui.theme.LocalThemeMode.current
    var themeMode by remember(themeController.mode) { mutableIntStateOf(themeController.mode) }
    val snackbarHostState = remember { SnackbarHostState() }
    fun launchSettingsWrite(write: suspend () -> Unit) = scope.launch {
        runSettingsWrite(
            onFailure = { snackbarHostState.showSnackbar(context.getString(R.string.settings_storage_save_failed)) },
            write = write,
        )
    }
    val modelDownloadWorkInfos by viewModel.modelDownloadWorkInfos.collectAsState(initial = emptyList())
    val unfinishedModelDownloads = modelDownloadWorkInfos.filterNot { it.state.isFinished }
    val activeModelDownloads = unfinishedModelDownloads
        .sortedByDescending { it.state == WorkInfo.State.RUNNING }
        .map { info ->
            ActiveModelDownloadUi(
                id = info.id,
                active = info.state == WorkInfo.State.RUNNING && info.progress.getBoolean(
                    com.gameocr.app.download.ModelDownloadWorker.KEY_ACTIVE, true,
                ),
                spec = ModelDownloadSpec.decode(
                    info.progress.getString(
                        com.gameocr.app.download.ModelDownloadWorker.KEY_CURRENT_SPEC
                    ).orEmpty()
                ),
                specs = ModelDownloadSpec.decodeAll(
                    info.progress.getStringArray(
                        com.gameocr.app.download.ModelDownloadWorker.KEY_SPECS
                    ).orEmpty()
                ).orEmpty(),
                status = info.progress.getString(
                    com.gameocr.app.download.ModelDownloadWorker.KEY_STATUS
                ).orEmpty(),
                downloaded = info.progress.getLong(
                    com.gameocr.app.download.ModelDownloadWorker.KEY_DOWNLOADED,
                    0L,
                ),
                total = info.progress.getLong(
                    com.gameocr.app.download.ModelDownloadWorker.KEY_TOTAL,
                    -1L,
                ),
                bytesPerSecond = info.progress.getLong(
                    com.gameocr.app.download.ModelDownloadWorker.KEY_SPEED,
                    0L,
                ),
                ownerPresetId = ModelDownloadWorkPolicy.ownerPresetId(info.tags),
            )
        }
    val backgroundModelDownloadActive = activeModelDownloads.isNotEmpty()
    val activeModelDownloadBySpec = activeModelDownloads
        .flatMap { item -> item.specs.ifEmpty { listOfNotNull(item.spec) }.map { it to item } }
        .toMap()
    val backgroundModelDownloadOwnerPresetId = activeModelDownloads
        .mapNotNull { it.ownerPresetId }
        .distinct()
        .singleOrNull()
    val activeModelDownloadRequestKeys = activeModelDownloads
        .flatMap { it.specs.ifEmpty { listOfNotNull(it.spec) } }
        .map { ModelDownloadWorkPolicy.requestKey(listOf(it)) }
        .toSet()
    val terminalModelDownloads = modelDownloadWorkInfos.mapNotNull { info ->
        val succeeded = when (info.state) {
            WorkInfo.State.SUCCEEDED -> true
            WorkInfo.State.FAILED -> false
            else -> return@mapNotNull null
        }
        val specs = ModelDownloadSpec.decodeAll(
            info.outputData.getStringArray(
                com.gameocr.app.download.ModelDownloadWorker.KEY_SPECS
            ).orEmpty()
        ) ?: return@mapNotNull null
        ModelDownloadTerminalRecord(
            specs = specs,
            succeeded = succeeded,
            status = info.outputData.getString(
                com.gameocr.app.download.ModelDownloadWorker.KEY_STATUS
            ).orEmpty(),
            error = info.outputData.getString(
                com.gameocr.app.download.ModelDownloadWorker.KEY_ERROR
            ).orEmpty(),
            file = info.outputData.getString(
                com.gameocr.app.download.ModelDownloadWorker.KEY_FILE
            ).orEmpty(),
            downloaded = info.outputData.getLong(
                com.gameocr.app.download.ModelDownloadWorker.KEY_DOWNLOADED,
                0L,
            ),
            total = info.outputData.getLong(
                com.gameocr.app.download.ModelDownloadWorker.KEY_TOTAL,
                -1L,
            ),
            finishedAt = info.outputData.getLong(
                com.gameocr.app.download.ModelDownloadWorker.KEY_FINISHED_AT,
                0L,
            ),
            ownerPresetId = ModelDownloadWorkPolicy.ownerPresetId(info.tags),
        )
    }
    val unresolvedModelDownloadFailure =
        latestUnresolvedModelDownloadFailure(
            records = terminalModelDownloads,
            activeRequestKeys = activeModelDownloadRequestKeys,
        )
    fun statusDuringBackgroundDownload(spec: ModelDownloadSpec, fallback: String): String =
        activeModelDownloadBySpec[spec]?.status?.takeIf { it.isNotBlank() } ?: fallback
    val usageAccessGranted = rememberUsageAccessGranted(context)

    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var asrChoices by remember { mutableStateOf<AsrChoiceDraft?>(null) }
    var asrCredentialDraft by remember { mutableStateOf<com.gameocr.app.data.AsrCredentialDraft?>(null) }
    var model by remember { mutableStateOf("") }
    var anthropicBaseUrl by remember { mutableStateOf("") }
    var anthropicApiKey by remember { mutableStateOf("") }
    var anthropicModel by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var openAiRequestOptions by remember { mutableStateOf(OpenAiRequestOptions()) }
    var promptAdvancedExpanded by remember { mutableStateOf(false) }
    var asrAdvancedExpanded by rememberSaveable { mutableStateOf(false) }
    var targetLang by remember { mutableStateOf("zh-CN") }
    var sourceLang by remember { mutableStateOf("auto") }
    var translatorEngine by remember { mutableStateOf(TranslatorEngine.OPENAI) }
    var openAiProvider by remember { mutableStateOf(OpenAiProvider.CUSTOM) }
    val bilibiliSelected = translatorEngine == TranslatorEngine.OPENAI &&
        openAiProvider == OpenAiProvider.BILIBILI
    // 端侧 LLM 翻译：状态文本（"已就绪 XX MB" / "未下载" / "下载中 …"）。仅在 LOCAL_* 引擎时显示。
    var llmModelStatus by remember { mutableStateOf("") }
    var llmDownloading by remember { mutableStateOf(false) }
    var llmModelReady by remember { mutableStateOf(false) }
    // 镜像选择：radio（HF / hf-mirror / 自定义）；仅 CUSTOM 时 llmMirror 才作为 base URL。
    var llmMirrorChoice by remember { mutableStateOf(com.gameocr.app.data.LlmMirrorChoice.HF_MIRROR) }
    var llmMirror by remember { mutableStateOf("") }
    var deeplKey by remember { mutableStateOf("") }
    var deeplPro by remember { mutableStateOf(false) }
    var deeplBaseUrl by remember { mutableStateOf("") }
    var deeplBearerAuth by remember { mutableStateOf(false) }
    var deeplCustomToken by remember { mutableStateOf("") }
    var deeplProtocol by remember { mutableStateOf(com.gameocr.app.data.DeeplProtocol.OFFICIAL) }
    var deeplAdvancedExpanded by remember { mutableStateOf(false) }
    var niuTransMode by remember { mutableStateOf(com.gameocr.app.data.NiuTransMode.FLASH) }
    var niuTransApiKey by remember { mutableStateOf("") }
    var niuTransAppId by remember { mutableStateOf("") }
    var niuTransTermLibraryId by remember { mutableStateOf("") }
    var niuTransMemoryLibraryId by remember { mutableStateOf("") }
    var niuTransAdvancedExpanded by remember { mutableStateOf(false) }
    // 有道智云一套 key（OCR + 图片翻译共用）
    var youdaoAppKey by remember { mutableStateOf("") }
    var youdaoAppSecret by remember { mutableStateOf("") }
    // 火山引擎机器翻译 AK/SK + region（SignV4）
    var volcAk by remember { mutableStateOf("") }
    var volcSk by remember { mutableStateOf("") }
    var volcRegion by remember { mutableStateOf("cn-north-1") }
    // 百度翻译开放平台 APPID + 密钥（与百度智能云 OCR 完全不是一回事）
    var baiduFanyiAppId by remember { mutableStateOf("") }
    var baiduFanyiSecret by remember { mutableStateOf("") }
    var modelNetworkTestRunning by remember { mutableStateOf(false) }
    var modelNetworkTestResults by remember {
        mutableStateOf<List<ModelDownloadNetworkProbeResult>>(emptyList())
    }
    var mlKitModelStatePair by remember { mutableStateOf<Pair<String, String>?>(null) }
    var mlKitModelsReady by remember { mutableStateOf<Boolean?>(null) }
    var mlKitDownloadedLanguageModels by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mlKitModelDeleteRunning by remember { mutableStateOf(false) }
    var mlKitModelRefreshVersion by remember { mutableStateOf(0) }
    var showMlKitMoreLanguages by remember { mutableStateOf(false) }
    var mlKitMissingModelsPrompt by remember { mutableStateOf<MlKitMissingModelsPrompt?>(null) }
    var mlKitModelPromptDismissedPair by remember {
        mutableStateOf<Pair<String, String>?>(null)
    }
    var fetchedModels by remember(translatorEngine, baseUrl, apiKey, anthropicBaseUrl, anthropicApiKey) {
        mutableStateOf<List<String>>(emptyList())
    }
    var textSize by remember { mutableStateOf(14f) }
    var overlayTextStyle by remember { mutableStateOf(OverlayTextStyle()) }
    var alpha by remember { mutableStateOf(0.85f) }
    var overlayFontFileName by remember { mutableStateOf("") }
    var overlayFontDisplayName by remember { mutableStateOf("") }
    var overlayFontEntries by remember { mutableStateOf<List<OverlayFontEntry>>(emptyList()) }
    var overlayFontTypeface by remember { mutableStateOf<android.graphics.Typeface?>(null) }
    var overlayFontMessage by remember { mutableStateOf<String?>(null) }
    var overlayFontMessageIsError by remember { mutableStateOf(false) }
    var pendingOverlayFontDelete by remember { mutableStateOf<OverlayFontEntry?>(null) }
    var showOverlayFontDeleteTip by remember { mutableStateOf(false) }
    var overlayFontDeleteTipCountdown by remember { mutableStateOf(0) }
    var loopInterval by remember { mutableStateOf("1000") }
    var loopTriggerMode by remember { mutableStateOf(LoopTriggerMode.SETTLED_PAGE) }
    var loopTextStableDurationMs by remember {
        mutableStateOf(LoopFrameStabilityPolicy.DEFAULT_STABLE_DURATION_MS)
    }
    var loopCaptureVibrationEnabled by remember { mutableStateOf(Settings().loopCaptureVibrationEnabled) }
    var loopSkipSimilarFrames by remember { mutableStateOf(true) }
    var loopFrameSimilarityThreshold by remember {
        mutableStateOf(LoopFrameChangePolicy.DEFAULT_SIMILARITY_THRESHOLD)
    }
    var loopTextRegionMode by remember { mutableStateOf(LoopTextRegionMode.AUTO) }
    var loopTranslateRegionOnly by remember { mutableStateOf(true) }
    var developerOptionsEnabled by remember { mutableStateOf(false) }
    var performanceOverlayEnabled by remember { mutableStateOf(false) }
    var ocrScreenshotSavingEnabled by remember { mutableStateOf(false) }
    var disableTranslationCache by remember { mutableStateOf(false) }
    var hideOcrNoTextHint by remember { mutableStateOf(false) }
    var shareEntireScreen by remember { mutableStateOf(false) }
    var ocrRedBoxModeEnabled by remember { mutableStateOf(false) }
    var ocrRedBoxShowSourceText by remember { mutableStateOf(true) }
    var ocrRedBoxShowTranslation by remember { mutableStateOf(false) }
    var streaming by remember { mutableStateOf(true) }
    var retryFailedTranslation by remember { mutableStateOf(false) }
    var ttsEnabled by remember { mutableStateOf(false) }
    var ttsProvider by remember { mutableStateOf(TtsProvider.SYSTEM) }
    var ttsVoice by remember { mutableStateOf("") }
    var systemTtsVoices by remember { mutableStateOf<List<SystemTtsVoiceOption>>(emptyList()) }
    var systemTtsVoicesLoading by remember { mutableStateOf(false) }
    var systemTtsVoicesError by remember { mutableStateOf<String?>(null) }
    var systemTtsVoiceRefreshRequest by remember { mutableStateOf(0) }
    var ttsTestText by remember(defaultTtsTestText) { mutableStateOf(defaultTtsTestText) }
    var ttsTestRunning by remember { mutableStateOf(false) }
    var ttsTestMessage by remember { mutableStateOf<String?>(null) }
    var ttsTestSuccess by remember { mutableStateOf(false) }
    var ttsTestGeneration by remember { mutableStateOf(0L) }
    var ttsEmotion by remember { mutableStateOf("") }
    var ttsSpeed by remember { mutableStateOf(1.0f) }
    var ttsPitch by remember { mutableStateOf(1.0f) }
    var ttsGainDb by remember { mutableStateOf(0) }
    var ttsHttpBaseUrl by remember { mutableStateOf("") }
    var ttsHttpBearerToken by remember { mutableStateOf("") }
    var ttsHttpResponseMode by remember { mutableStateOf(TtsHttpResponseMode.BINARY_AUDIO) }
    var ttsVolcengineResource by remember {
        mutableStateOf(VolcengineTtsResource.PRESET_VOICE_2_0)
    }
    var ttsVolcengineBaseUrl by remember { mutableStateOf(DEFAULT_VOLCENGINE_TTS_BASE_URL) }
    var ttsVolcengineApiKey by remember { mutableStateOf("") }
    var ttsVolcengineSpeaker by remember { mutableStateOf("zh_female_vv_uranus_bigtts") }
    var ttsVolcengineModel by remember { mutableStateOf("seed-tts-2.0-standard") }
    var ttsVolcengineContext by remember { mutableStateOf("") }
    var ttsVolcenginePitch by remember { mutableStateOf(0) }
    var ttsVolcengineToneFidelity by remember { mutableStateOf(false) }
    var ttsMiniMaxModel by remember { mutableStateOf(MiniMaxTtsModel.SPEECH_2_8_HD) }
    var ttsMiniMaxBaseUrl by remember { mutableStateOf(DEFAULT_MINIMAX_TTS_BASE_URL) }
    var ttsMiniMaxApiKey by remember { mutableStateOf("") }
    var ttsMiniMaxVoice by remember { mutableStateOf("male-qn-qingse") }
    var ttsMiniMaxEmotion by remember { mutableStateOf("") }
    var ttsMiniMaxSpeed by remember { mutableStateOf(1.0f) }
    var ttsMiniMaxPitch by remember { mutableStateOf(0) }
    val mimoDraft = remember { MimoTtsSettingsDraft() }
    var ttsDeepSeekVoice by remember { mutableStateOf(com.gameocr.app.data.DeepSeekTtsVoice.STELLA) }
    var renderMode by remember { mutableStateOf(RenderMode.BLOCKS) }
    var floatingWindowContentMode by remember {
        mutableStateOf(com.gameocr.app.data.FloatingWindowContentMode.SRC_AND_DST)
    }
    var floatingWindowLocked by remember { mutableStateOf(false) }
    var floatingWindowAutoCloseSeconds by remember { mutableIntStateOf(0) }
    var customBorderStyle by remember {
        mutableStateOf(com.gameocr.app.data.BorderStyle.SOLID)
    }
    var placement by remember { mutableStateOf(OverlayPlacement.BELOW) }
    var overlayStyleMode by remember { mutableStateOf(OverlayStyleMode.FIXED) }
    var overlayTheme by remember { mutableStateOf(OverlayTheme.CLASSIC_DARK) }
    var customBg by remember { mutableStateOf(0xE6000000.toInt()) }
    var customFg by remember { mutableStateOf(0xFFFFFFFF.toInt()) }
    var customBorder by remember { mutableStateOf(0) }
    var customBorderW by remember { mutableStateOf(0f) }
    val selectionDraft = remember { SelectionSettingsDraft() }
    var captureRegionBorderColor by remember {
        mutableStateOf(DEFAULT_CAPTURE_REGION_BORDER_COLOR)
    }
    var captureRegionBorderWidth by remember {
        mutableStateOf(DEFAULT_CAPTURE_REGION_BORDER_WIDTH_DP.toFloat())
    }
    var captureRegionBorderStyle by remember {
        mutableStateOf(CaptureRegionBorderStyle.SOLID)
    }
    var captureRegionStyleExpanded by remember { mutableStateOf(false) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var ocrEngine by remember { mutableStateOf(OcrEngineKind.ML_KIT_AUTO) }
    var autoOcr by remember { mutableStateOf(com.gameocr.app.data.AutoOcrSettings()) }
    var showAutoOcrSettings by rememberSaveable { mutableStateOf(false) }
    var showModelManagement by rememberSaveable { mutableStateOf(false) }
    var openModelInitialization by rememberSaveable { mutableStateOf(false) }
    // Non-null opens the manager directly on that model's settings page.
    var modelManagementDetailsId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedLocalModel by remember { mutableStateOf<com.gameocr.app.llm.LocalModelEntry?>(null) }
    var localModelId by remember { mutableStateOf<String?>(null) }
    var quickLocalModels by remember { mutableStateOf<List<com.gameocr.app.llm.LocalModelEntry>>(emptyList()) }
    var quickLocalModelsRevision by remember { mutableIntStateOf(0) }
    var autoOcrDownloadPending by remember { mutableStateOf(false) }
    var autoOcrDownloadComplete by remember { mutableStateOf(false) }
    var autoOcrModelRefresh by remember { mutableIntStateOf(0) }
    var autoOcrSaveRevision by remember { mutableIntStateOf(0) }
    var autoOcrSavedRevision by remember { mutableIntStateOf(0) }
    var baiduKey by remember { mutableStateOf("") }
    var baiduSecret by remember { mutableStateOf("") }
    var baiduEndpoint by remember { mutableStateOf(com.gameocr.app.data.BaiduOcrEndpoint.GENERAL) }
    var baiduLanguage by remember { mutableStateOf(com.gameocr.app.data.BaiduOcrLanguage.CHN_ENG) }
    var umiOcrBaseUrl by remember { mutableStateOf("") }
    var lunaOcrBaseUrl by remember { mutableStateOf("") }
    var paddleAiStudioToken by remember { mutableStateOf("") }
    var tencentId by remember { mutableStateOf("") }
    var tencentKey by remember { mutableStateOf("") }
    // One app-level key shared by DeepSeek speech recognition and TTS.
    var deepSeekToolsKey by remember { mutableStateOf("") }
    // Region 同时被 OCR (ocr.tencentcloudapi.com) 和 TMT (tmt.tencentcloudapi.com) 使用；
    // OCR 端点不分 region（X-TC-Region 仅占位），TMT 端点对 region 敏感（默认 ap-guangzhou 通用）。
    var tencentRegion by remember { mutableStateOf("ap-guangzhou") }
    var tencentEndpoint by remember { mutableStateOf(com.gameocr.app.data.TencentOcrEndpoint.GENERAL_BASIC) }
    var tencentLanguage by remember { mutableStateOf(com.gameocr.app.data.TencentOcrLanguage.AUTO) }
    var paddleModelVersion by remember { mutableStateOf(com.gameocr.app.data.PaddleModelVersion.V5_MOBILE) }
    var paddleStatus by remember { mutableStateOf("") }
    var paddleDownloading by remember { mutableStateOf(false) }
    var paddleModelReady by remember { mutableStateOf(false) }
    var mangaOcrStatus by remember { mutableStateOf("") }
    var mangaOcrDownloading by remember { mutableStateOf(false) }
    var mangaOcrModelReady by remember { mutableStateOf(false) }
    var mangaOcrUpgradeAvailable by remember { mutableStateOf(false) }
    var orientationModelStatus by remember { mutableStateOf("") }
    var orientationModelDownloading by remember { mutableStateOf(false) }
    var orientationModelReady by remember { mutableStateOf(false) }
    var preUpscale by remember { mutableStateOf(false) }
    var preInvert by remember { mutableStateOf(false) }
    var preBinarize by remember { mutableStateOf(false) }
    var a11yVolume by remember { mutableStateOf(false) }
    val floatingDraft = remember { FloatingButtonDraft() }
    var floatingSize by floatingDraft.size
    var floatingAlpha by floatingDraft.alpha
    var floatingSnapEdge by floatingDraft.snapEdge
    var floatingCompatibilityEnabled by floatingDraft.compatibility
    var floatingAutoDock by floatingDraft.autoDock
    var floatingDockInset by floatingDraft.dockInset
    // 弧菜单按钮顺序：拖动后即时通过 vm 的 saveArcMenuOrder 单字段落盘，**不**走主 save 的
    // dirty 流程（用户期望立刻生效，无需点保存）。
    var menuOrder by remember { mutableStateOf<List<MenuItemId>>(emptyList()) }
    var arcMenuPageSize by remember { mutableStateOf(FloatingMenu.DEFAULT_PAGE_SIZE.toFloat()) }
    // 当前主球技能。技能槽（FULL_SCREEN_SKILL）那一行的文案要跟着它动态显示「切到对方」：
    // 当前 FULL_SCREEN → 显示「— 划词翻译」；当前 WORD_SELECT → 显示「— 全屏翻译」
    var currentSkill by remember { mutableStateOf(com.gameocr.app.data.FloatingSkill.FULL_SCREEN) }
    val gestureUi = remember { GestureSettingsUiState() }
    var floatingSettingsPage by rememberSaveable { mutableStateOf<FloatingSettingsPage?>(null) }
    var pendingFloatingSearchTarget by rememberSaveable { mutableStateOf<Int?>(null) }
    var inputTranslationDoubleAction by remember {
        mutableStateOf(InputTranslationDoubleAction.FULL_SCREEN)
    }
    var floatingWindowAutoHideWhenObstructing by remember { mutableStateOf(false) }
    var dictionaryPrompt by remember { mutableStateOf("") }
    // 悬浮按钮"贴边距离" slider 的实时预览：屏幕两侧画 inset 宽度的半透粉条。
    // 默认 false——进设置就显示条带太突兀；用户在 slider 旁手动开启「预览」后才覆盖到屏幕上。
    var insetPreviewActive by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val insetPreview = remember { EdgeInsetPreviewOverlay(context) }
    LaunchedEffect(insetPreviewActive, floatingDockInset, floatingSnapEdge) {
        if (insetPreviewActive && floatingSnapEdge) {
            val px = with(density) { floatingDockInset.dp.roundToPx() }
            insetPreview.update(px)
        } else {
            insetPreview.hide()
        }
    }
    DisposableEffect(Unit) {
        onDispose { insetPreview.hide() }
    }
    var allowWrap by remember { mutableStateOf(true) }
    var avoidCollision by remember { mutableStateOf(true) }
    var apiTimeoutSec by remember { mutableStateOf(30f) }
    val mlKitOcrDownload = rememberMlKitOcrDownloadSession(viewModel::downloadMlKitOcrModule)
    val mlKitOcrDownloadState by mlKitOcrDownload.state.collectAsState()
    val mlKitOcrDownloading = mlKitOcrDownloadState.phase == MlKitDownloadPhase.DOWNLOADING
    var availableOcrModules by remember { mutableStateOf<Set<OcrEngineKind>?>(null) }
    var ocrModuleRefresh by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { ocrModuleRefresh++ }
    LaunchedEffect(mlKitOcrDownloadState, ocrModuleRefresh) {
        availableOcrModules = null
        availableOcrModules = viewModel.availableMlKitOcrModules()
    }
    val mlKitDownload = rememberMlKitModelDownloadSession { pair ->
        val timeoutSeconds = apiTimeoutSec.toInt()
        viewModel.downloadMlKitLanguagePair(pair.first, pair.second, timeoutSeconds)
    }
    val mlKitModelDownloadState by mlKitDownload.state.collectAsState()
    val mlKitModelDownloadRunning = mlKitModelDownloadState.phase == MlKitDownloadPhase.DOWNLOADING
    var mergeAdjacent by remember { mutableStateOf(Settings().mergeAdjacentBlocks) }
    var mergeStrength by remember { mutableStateOf(com.gameocr.app.data.MergeStrength.STANDARD) }
    var translationContextMode by remember {
        mutableStateOf(TranslationContextMode.FAST_PER_SEGMENT)
    }
    var textOrientAutoDetect by remember { mutableStateOf(false) }
    var captureContentOrientation by remember {
        mutableStateOf(CaptureContentOrientation.AUTO)
    }
    // DBNet / 气泡聚类阈值。Slider 切换即时落盘（saveDbnetThresholds），下次截屏立即生效。
    // null = 所选检测模型 inference.yml 的官方值。
    var dbnetProb by remember { mutableStateOf<Float?>(null) }
    var dbnetScore by remember { mutableStateOf<Float?>(null) }
    var dbnetUnclip by remember { mutableStateOf<Float?>(null) }
    var mangaOcrDbnetUnclip by remember { mutableStateOf(1.65f) }
    var paddleDetectionProfile by remember {
        mutableStateOf(com.gameocr.app.data.PaddleDetectionProfile.FAST)
    }
    var dbnetAdvancedExpanded by remember { mutableStateOf(false) }
    var preprocessExpanded by remember { mutableStateOf(false) }
    var textOrientationExpanded by remember { mutableStateOf(false) }
    var showDbnetResetConfirm by remember { mutableStateOf(false) }
    var manualTextOrient by remember { mutableStateOf<com.gameocr.app.ocr.TextOrientation?>(null) }
    var translationOutputFollowRecognition by remember { mutableStateOf(true) }
    var translationOutputLayout by remember {
        mutableStateOf(com.gameocr.app.data.TranslationOutputLayout.HORIZONTAL)
    }
    var translationOutputDirection by remember {
        mutableStateOf(com.gameocr.app.data.TranslationOutputDirection.LEFT_TO_RIGHT)
    }
    var translationGlossaryEnabled by remember { mutableStateOf(true) }
    var foregroundAppDetectionMode by remember {
        mutableStateOf(com.gameocr.app.data.ForegroundAppDetectionMode.AUTO)
    }
    var sendAppNameToTranslator by remember { mutableStateOf(false) }
    var translationPresets by remember { mutableStateOf<List<TranslationPreset>>(emptyList()) }
    var activeTranslationPresetId by remember { mutableStateOf("") }
    var credentialMatchSnapshot by remember {
        mutableStateOf<com.gameocr.app.data.PresetCredentialRecord?>(null)
    }
    var credentialMatchedPresetIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var presetMessage by remember { mutableStateOf<String?>(null) }
    var pendingPresetImportPlan by remember { mutableStateOf<TranslationPresetImportPlan?>(null) }
    var pendingSettingsImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingSettingsImportPreview by remember { mutableStateOf<SettingsBundlePreview?>(null) }
    var pendingSettingsExport by remember { mutableStateOf<Settings?>(null) }
    var presetLlmModelReady by remember { mutableStateOf<Map<LlmModelKind, Boolean>>(emptyMap()) }
    var presetPaddleModelReady by remember { mutableStateOf<Map<PaddleModelVersion, Boolean>>(emptyMap()) }
    var presetMangaOcrModelReady by remember { mutableStateOf(false) }
    var presetOrientationModelReady by remember { mutableStateOf(false) }
    var downloadingPresetId by remember { mutableStateOf<String?>(null) }
    // 明文 HTTP 白名单：用户每行一个 host，UI 上用 String，保存时 split("\n")
    var cleartextHostsText by remember { mutableStateOf("") }
    val cleartextHostsValidation by remember {
        derivedStateOf { CleartextHostPolicy.validateMultiline(cleartextHostsText) }
    }
    // 星标语言：本地镜像。togglePinLanguage 立即落盘，下次 ON_RESUME / load() 拉回最新；
    // 这里也乐观更新一份本地状态，UI 立刻反映。
    var pinnedLanguages by remember { mutableStateOf<List<String>>(emptyList()) }
    var mlKitRecentSources by remember {
        mutableStateOf(DEFAULT_ML_KIT_RECENT_SOURCE_LANGUAGES)
    }

    // dirty 检测：load 时 capture 一份初始 Settings，之后跟 buildSnapshot() 比 equals。
    // 旧版手写两份 List<Any?>，每加 Settings 字段都要在两个 list 同步加，反复犯"忘改一边"的 bug。
    // 现在用 data class equals 自动覆盖所有字段——加字段只改 buildSnapshot() 一处。
    var initialSettings by remember { mutableStateOf<Settings?>(null) }

    fun availableTranslationPresets(customPresets: List<TranslationPreset> = translationPresets) =
        TranslationPresetCatalog.all(customPresets, initialSettings?.builtInMangaPresetDeleted == true)
    fun autoSaveFloatingButtonSettings() {
        if (initialSettings == null) return
        val save = viewModel.saveFloatingButtonSettings(
            FloatingButtonSettings(
                sizeDp = floatingSize.toInt(),
                alpha = floatingAlpha,
                dockInsetDp = floatingDockInset.toInt(),
            )
        )
        scope.launch {
            try {
                val saved = save.await()
                // Update only the saved fields in the dirty-check baseline, not other drafts.
                initialSettings = initialSettings?.let(saved::applyTo)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Failed to auto-save floating button settings")
                snackbarHostState.showSnackbar(settingsWriteErrorMessage(context, error))
            }
        }
    }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showSakuraFallbackDialog by remember { mutableStateOf(false) }
    var showUnsupportedPresetDownloadDialog by remember { mutableStateOf(false) }
    var pendingLanguageSwapOrigin by remember {
        mutableStateOf<LanguageSwapRequestOrigin?>(null)
    }
    var pendingModelDownload by remember { mutableStateOf<PendingModelDownload?>(null) }
    val continueModelDownloadAfterNotificationPermission =
        rememberModelDownloadNotificationPermissionGate()

    fun requestModelDownload(modelLabel: String, onConfirmed: () -> Unit) {
        val warning = modelDownloadNetworkWarningFor(currentModelDownloadNetworkKind(context))
        if (warning == null) {
            continueModelDownloadAfterNotificationPermission(onConfirmed)
        } else {
            pendingModelDownload = PendingModelDownload(modelLabel, warning) {
                continueModelDownloadAfterNotificationPermission(onConfirmed)
            }
        }
    }

    val localLlmDeviceCapable = remember { viewModel.llmDeviceCapable() }
    suspend fun refreshLlmModelState(kind: LlmModelKind) {
        val state = withContext(Dispatchers.IO) { viewModel.llmModelUiState(kind) }
        llmModelStatus = state.status
        llmModelReady = state.ready
        presetLlmModelReady = presetLlmModelReady + (kind to state.ready)
    }
    suspend fun refreshPaddleModelState(version: com.gameocr.app.data.PaddleModelVersion) {
        val state = withContext(Dispatchers.IO) { viewModel.paddleModelUiState(version) }
        paddleStatus = state.status
        paddleModelReady = state.ready
        presetPaddleModelReady = presetPaddleModelReady + (version to state.ready)
    }
    suspend fun refreshMangaOcrModelState() {
        val state = withContext(Dispatchers.IO) { viewModel.mangaOcrModelUiState() }
        mangaOcrStatus = state.status
        mangaOcrModelReady = state.ready
        mangaOcrUpgradeAvailable = state.upgradeAvailable
        presetMangaOcrModelReady = state.ready
    }
    suspend fun refreshOrientationModelState() {
        val state = withContext(Dispatchers.IO) { viewModel.orientationModelUiState() }
        orientationModelStatus = state.status
        orientationModelReady = state.ready
        presetOrientationModelReady = state.ready
    }
    suspend fun refreshPresetModelReadiness(customPresets: List<TranslationPreset> = translationPresets) {
        val presets = availableTranslationPresets(customPresets)
        val llmKinds = presets.mapNotNull { localLlmModelKindFor(it.translatorEngine) }.toSet()
        val paddleVersions = presets
            .filter { it.ocrEngine == OcrEngineKind.PADDLE_ONNX || it.ocrEngine == OcrEngineKind.MANGA_OCR_JA }
            .map { it.paddleModelVersion }
            .toSet()
        val needsMangaOcr = presets.any { it.ocrEngine == OcrEngineKind.MANGA_OCR_JA }
        val needsOrientation = presets.any { it.textOrientationAutoDetect }
        val nextLlmReady = withContext(Dispatchers.IO) {
            llmKinds.associateWith { kind -> viewModel.llmModelReady(kind) }
        }
        val nextPaddleReady = withContext(Dispatchers.IO) {
            paddleVersions.associateWith { version -> viewModel.isPaddleInstalled(version) }
        }
        val nextMangaReady = if (needsMangaOcr) {
            withContext(Dispatchers.IO) { viewModel.mangaOcrModelReady() }
        } else {
            false
        }
        val nextOrientationReady = if (needsOrientation) {
            withContext(Dispatchers.IO) { viewModel.orientationModelReady() }
        } else {
            false
        }
        presetLlmModelReady = nextLlmReady
        presetPaddleModelReady = nextPaddleReady
        presetMangaOcrModelReady = nextMangaReady
        presetOrientationModelReady = nextOrientationReady
    }
    fun effectiveTranslatorEngine(): TranslatorEngine =
        if (isLocalLlmEngine(translatorEngine) && !localLlmDeviceCapable) {
            TranslatorEngine.OPENAI
        } else {
            translatorEngine
    }
    fun selectTranslatorEngine(engine: TranslatorEngine) {
        translatorEngine = engine
        openAiProvider = OpenAiProvider.CUSTOM
        if (engine == TranslatorEngine.LOCAL_SAKURA && !supportsSakuraLanguagePair(sourceLang, targetLang)) {
            showSakuraFallbackDialog = true
        }
    }

    fun selectMlKitSourceLanguage(languageTag: String) {
        if (translationLanguageCodesConflict(languageTag, targetLang)) return
        timber.log.Timber.tag("MlKitTrans").i(
            "[select-on-device-source] %s -> %s", sourceLang, languageTag
        )
        sourceLang = languageTag
        mlKitRecentSources = mlKitRecentSourceLanguages(mlKitRecentSources, languageTag)
        viewModel.rememberMlKitSourceLanguage(languageTag)
        mlKitDownload.reset()
        selectTranslatorEngine(TranslatorEngine.GOOGLE_ML_KIT)
    }

    fun swapSelectedLanguages() {
        val swapped = swappedTranslationLanguagePair(sourceLang, targetLang) ?: return
        timber.log.Timber.tag("TranslationLanguage").i(
            "[swap] %s -> %s becomes %s -> %s",
            sourceLang,
            targetLang,
            swapped.first,
            swapped.second,
        )
        sourceLang = swapped.first
        targetLang = swapped.second
        mlKitDownload.reset()
        if (translatorEngine == TranslatorEngine.GOOGLE_ML_KIT) {
            mlKitRecentSources = mlKitRecentSourceLanguages(
                stored = mlKitRecentSources,
                selected = swapped.first,
            )
            viewModel.rememberMlKitSourceLanguage(swapped.first)
        }
        if (
            translatorEngine == TranslatorEngine.LOCAL_SAKURA &&
            !supportsSakuraLanguagePair(swapped.first, swapped.second)
        ) {
            translatorEngine = translationEngineAfterLanguageChange(
                translatorEngine,
                swapped.first,
                swapped.second,
            )
        }
    }

    fun startMlKitModelDownload(pair: Pair<String, String>) {
        if (mlKitModelDeleteRunning) return
        mlKitMissingModelsPrompt = null
        mlKitModelPromptDismissedPair = pair
        val required = MlKitLanguagePolicy.requiredDownloadLanguages(
            MlKitLanguagePolicy.resolveConfiguredSource(pair.first),
            MlKitLanguagePolicy.resolveTarget(pair.second),
        )
        mlKitDownload.start(pair, required - mlKitDownloadedLanguageModels)
    }

    val mlKitCancelRequestId = mlKitModelDownloadState.requestId
    fun stopWaitingForMlKitModelDownload() {
        mlKitDownload.cancel(mlKitCancelRequestId)
    }

    fun deleteMlKitSourceModel(confirmedPair: Pair<String, String>) {
        if (mlKitModelDeleteRunning || mlKitModelDownloadRunning ||
            confirmedPair != (sourceLang to targetLang) ||
            translatorEngine != TranslatorEngine.GOOGLE_ML_KIT
        ) return
        mlKitModelDeleteRunning = true
        mlKitMissingModelsPrompt = null
        mlKitModelPromptDismissedPair = confirmedPair
        mlKitDownload.reset()
        scope.launch {
            try {
                viewModel.deleteMlKitSourceLanguageModel(confirmedPair.first, confirmedPair.second)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "ML Kit source model deletion failed: source=%s", confirmedPair.first)
                scope.launch {
                    snackbarHostState.showSnackbar(settingsWriteErrorMessage(context, error))
                }
            } finally {
                // Re-query the actual SDK inventory on success AND failure. Never infer that both
                // models were removed, or let a late completion mark a different pair as ready.
                mlKitModelStatePair = null
                mlKitModelsReady = null
                mlKitModelDeleteRunning = false
                mlKitModelRefreshVersion++
            }
        }
    }

    LaunchedEffect(mlKitModelDownloadState) {
        val state = mlKitModelDownloadState
        if (state.pair != (sourceLang to targetLang) || translatorEngine != TranslatorEngine.GOOGLE_ML_KIT) return@LaunchedEffect
        if (state.phase == MlKitDownloadPhase.READY) {
            mlKitMissingModelsPrompt = null
            mlKitModelStatePair = state.pair
            mlKitModelsReady = true
            mlKitDownloadedLanguageModels = runCatching {
                viewModel.getDownloadedMlKitLanguageModels()
            }.getOrDefault(mlKitDownloadedLanguageModels)
        }
    }

    fun startModelNetworkTest() {
        if (modelNetworkTestRunning) return
        modelNetworkTestRunning = true
        modelNetworkTestResults = emptyList()
        scope.launch {
            modelNetworkTestResults = viewModel.testModelDownloadNetwork()
            modelNetworkTestRunning = false
        }
    }

    // Both the preset comparison and credential matching read these values from the form.
    fun loadPresetTts(s: Settings) {
        ttsEnabled = s.ttsEnabled
        ttsProvider = s.ttsProvider
        ttsHttpBaseUrl = s.ttsHttpBaseUrl
        ttsHttpBearerToken = s.ttsHttpBearerToken
        ttsVolcengineBaseUrl = s.ttsVolcengineBaseUrl
        ttsVolcengineApiKey = s.ttsVolcengineApiKey
        ttsMiniMaxBaseUrl = s.ttsMiniMaxBaseUrl
        ttsMiniMaxApiKey = s.ttsMiniMaxApiKey
        mimoDraft.baseUrl = s.ttsMimoBaseUrl
        mimoDraft.apiKey = s.ttsMimoApiKey
    }

    fun applyPresetSettingsToUi(s: Settings) {
        // A new preset replaces the pending speech choices and credentials together.
        initialSettings = s
        asrCredentialDraft = null
        asrChoices = null
        baseUrl = s.baseUrl
        apiKey = s.apiKey
        model = s.model
        anthropicBaseUrl = s.anthropicBaseUrl
        anthropicApiKey = s.anthropicApiKey
        anthropicModel = s.anthropicModel
        prompt = s.promptTemplate
        openAiRequestOptions = s.openAiRequestOptions
        sourceLang = s.sourceLang
        targetLang = s.targetLang
        dictionaryPrompt = s.dictionaryPrompt
        translatorEngine = s.translatorEngine
        openAiProvider = s.openAiProvider
        localModelId = s.localModelId
        translationGlossaryEnabled = s.translationGlossaryEnabled
        foregroundAppDetectionMode = s.foregroundAppDetectionMode
        sendAppNameToTranslator = s.sendAppNameToTranslator
        deeplKey = s.deeplApiKey
        deeplCustomToken = s.deeplCustomToken
        niuTransMode = s.niuTransMode
        niuTransApiKey = s.niuTransApiKey
        niuTransAppId = s.niuTransAppId
        niuTransTermLibraryId = s.niuTransTermLibraryId
        niuTransMemoryLibraryId = s.niuTransMemoryLibraryId
        youdaoAppKey = s.youdaoAppKey
        youdaoAppSecret = s.youdaoAppSecret
        volcAk = s.volcAccessKeyId
        volcSk = s.volcSecretAccessKey
        volcRegion = s.volcRegion
        baiduFanyiAppId = s.baiduFanyiAppId
        baiduFanyiSecret = s.baiduFanyiSecretKey
        ocrEngine = s.ocrEngine
        autoOcr = s.autoOcr
        preUpscale = s.preprocess.upscale2x
        preInvert = s.preprocess.invert
        preBinarize = s.preprocess.binarize
        textSize = s.overlayTextSizeSp.toFloat()
        overlayTextStyle = s.overlayTextStyle.normalized()
        alpha = s.overlayAlpha
        overlayFontFileName = s.overlayFontFileName
        overlayFontDisplayName = s.overlayFontDisplayName
        overlayFontEntries = OverlayFontPolicy.upsertImportedFont(
            s.overlayFonts,
            s.overlayFontFileName,
            s.overlayFontDisplayName,
        )
        loopInterval = s.captureLoopIntervalMs.toString()
        loopTriggerMode = s.loopTriggerMode
        loopTextStableDurationMs = s.loopTextStableDurationMs
        loopCaptureVibrationEnabled = s.loopCaptureVibrationEnabled
        loopSkipSimilarFrames = s.loopSkipSimilarFrames
        loopFrameSimilarityThreshold = s.loopFrameSimilarityThreshold
        loopTextRegionMode = s.loopTextRegionMode
        loopTranslateRegionOnly = s.loopTranslateRegionOnly
        developerOptionsEnabled = s.developerOptionsEnabled
        performanceOverlayEnabled = s.performanceOverlayEnabled
        ocrScreenshotSavingEnabled = s.ocrScreenshotSavingEnabled
        disableTranslationCache = s.disableTranslationCache
        hideOcrNoTextHint = s.hideOcrNoTextHint
        shareEntireScreen = s.shareEntireScreen
        ocrRedBoxModeEnabled = s.ocrRedBoxModeEnabled
        ocrRedBoxShowSourceText = s.ocrRedBoxShowSourceText
        ocrRedBoxShowTranslation = s.ocrRedBoxShowTranslation
        streaming = s.streamingTranslate
        retryFailedTranslation = s.retryFailedTranslation
        loadPresetTts(s)
        renderMode = s.renderMode
        floatingWindowContentMode = s.floatingWindowContentMode
        floatingWindowLocked = s.floatingWindowLocked
        floatingWindowAutoCloseSeconds = s.floatingWindowAutoCloseSeconds
        placement = s.overlayPlacement
        overlayStyleMode = s.overlayStyleMode
        overlayTheme = s.overlayTheme
        customBg = s.customBgColor
        customFg = s.customFgColor
        customBorder = s.customBorderColor
        customBorderW = s.customBorderWidth.toFloat()
        customBorderStyle = s.customBorderStyle
        offsetX = s.overlayOffsetX.toFloat()
        offsetY = s.overlayOffsetY.toFloat()
        allowWrap = s.overlayAllowWrap
        avoidCollision = s.overlayAvoidCollision
        deeplPro = s.deeplPro
        deeplProtocol = s.deeplProtocol
        deeplBaseUrl = s.deeplBaseUrl
        deeplBearerAuth = s.deeplBearerAuth
        baiduEndpoint = s.baiduOcrEndpoint
        baiduLanguage = s.baiduOcrLanguage
        baiduKey = s.baiduOcrApiKey
        baiduSecret = s.baiduOcrSecretKey
        umiOcrBaseUrl = s.umiOcrBaseUrl
        lunaOcrBaseUrl = s.lunaOcrBaseUrl
        paddleAiStudioToken = s.paddleAiStudioToken
        deepSeekToolsKey = s.deepSeekToolsApiKey
        tencentId = s.tencentSecretId
        tencentKey = s.tencentSecretKey
        tencentRegion = s.tencentRegion
        tencentEndpoint = s.tencentOcrEndpoint
        tencentLanguage = s.tencentOcrLanguage
        paddleModelVersion = s.paddleModelVersion
        llmMirrorChoice = s.localLlmMirror
        llmMirror = s.localLlmMirrorUrl
        a11yVolume = s.a11yVolumeTrigger
        floatingSize = s.floatingButtonSizeDp.toFloat()
        floatingAlpha = normalizedFloatingButtonAlpha(s.floatingButtonAlpha)
        floatingSnapEdge = s.floatingButtonSnapToEdge
        floatingCompatibilityEnabled = s.floatingButtonAccessibilityOverlay
        floatingAutoDock = s.floatingButtonAutoDock
        floatingDockInset = s.floatingButtonDockInsetDp.toFloat()
        menuOrder = s.floatingMenuItemOrder
        arcMenuPageSize = s.arcMenuPageSize.toFloat()
        currentSkill = s.floatingButtonSkill
        gestureUi.load(s)
        floatingDraft.quickPanelEnabled = s.quickPanelEnabled
        inputTranslationDoubleAction = s.inputTranslationDoubleAction
        selectionDraft.load(s)
        captureRegionBorderStyle = s.captureRegionBorderStyle
        floatingWindowAutoHideWhenObstructing = s.floatingWindowAutoHideWhenObstructing
        apiTimeoutSec = s.apiTimeoutSeconds.toFloat()
        mergeAdjacent = s.mergeAdjacentBlocks
        mergeStrength = s.mergeStrength
        translationContextMode = s.translationContextMode
        textOrientAutoDetect = s.textOrientationAutoDetect
        captureContentOrientation = s.captureContentOrientation
        manualTextOrient = s.manualTextOrientation
        resolveTranslationOutputSettings(
            s.translationOutputFollowRecognition,
            s.translationOutputLayout,
            s.translationOutputDirection,
        ).let { output ->
            translationOutputFollowRecognition = output.followRecognition
            translationOutputLayout = output.layout
            translationOutputDirection = output.direction
        }
        // Inference controls belong to the selected model, not the preset's legacy globals.
        // A changed model is refreshed by the catalog effect; the same model keeps its values.
        dbnetProb = s.dbnetProbThresh
        dbnetScore = s.dbnetBoxScoreThresh
        dbnetUnclip = s.dbnetUnclipRatio
        mangaOcrDbnetUnclip = s.mangaOcrDbnetUnclipRatio
        paddleDetectionProfile = s.paddleDetectionProfile
        translationPresets = s.translationPresets
        activeTranslationPresetId = s.activeTranslationPresetId
        pinnedLanguages = s.pinnedLanguages
        mlKitRecentSources = mlKitRecentSourceLanguages(s.mlKitRecentSourceLanguages)
        cleartextHostsText = s.cleartextAllowedHosts.joinToString("\n")
    }
    fun presetDisplayNameForMessage(preset: TranslationPreset): String = when (preset.id) {
        TranslationPresetCatalog.BUILTIN_MANGA_JA_ZH ->
            context.getString(R.string.settings_translation_preset_builtin_manga)
        else -> preset.name
    }

    // —— 搜索：顶部输入 → 下拉匹配项 → 点击 animateScrollTo 到对应 section 顶部 ——
    var settingsViewportTopInWindow by remember { mutableStateOf(Float.NaN) }
    var overlayPreviewTopInWindow by remember { mutableStateOf(Float.NaN) }
    var overlayPreviewHeightPx by remember { mutableStateOf(0) }
    var overlaySectionBottomInWindow by remember { mutableStateOf(Float.NaN) }
    val overlayPreviewSticky by remember {
        derivedStateOf {
            StickyOverlayPreviewPolicy.shouldStick(
                previewTopInWindow = overlayPreviewTopInWindow,
                sectionBottomInWindow = overlaySectionBottomInWindow,
                viewportTopInWindow = settingsViewportTopInWindow,
                previewHeightPx = overlayPreviewHeightPx,
            )
        }
    }
    val overlayFontImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val wasSystemDefaultOnly = shouldShowOverlayFontDeleteTipBeforeImport(
                currentFileName = overlayFontFileName,
                fonts = overlayFontEntries
            )
            when (val result = withContext(Dispatchers.IO) { viewModel.importOverlayFont(uri) }) {
                is OverlayFontImportResult.Success -> {
                    overlayFontFileName = result.fileName
                    overlayFontDisplayName = result.displayName
                    overlayFontEntries = OverlayFontPolicy.upsertImportedFont(
                        overlayFontEntries,
                        result.fileName,
                        result.displayName
                    )
                    overlayFontTypeface = withContext(Dispatchers.IO) {
                        viewModel.overlayTypefaceFor(result.fileName)
                    }
                    overlayFontMessage = context.getString(R.string.settings_overlay_font_import_success)
                    overlayFontMessageIsError = false
                    if (wasSystemDefaultOnly) {
                        showOverlayFontDeleteTip = true
                    }
                }
                is OverlayFontImportResult.Failure -> {
                    overlayFontMessage = overlayFontImportErrorMessage(context, result.error)
                    overlayFontMessageIsError = true
                }
            }
        }
    }

    val presetExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SettingsBundleTransfer.MIME_TYPE)
    ) { uri ->
        val settingsToExport = pendingSettingsExport
        pendingSettingsExport = null
        if (uri == null || settingsToExport == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { viewModel.exportSettingsBundle(uri, settingsToExport) }.onSuccess { result ->
                presetMessage = context.getString(
                    R.string.settings_bundle_exported_format,
                    result.presetCount,
                    result.fontCount,
                    result.glossaryTermCount,
                )
            }.onFailure { error ->
                presetMessage = context.getString(
                    R.string.settings_bundle_export_failed_format,
                    error.message ?: error.javaClass.simpleName
                )
            }
        }
    }
    val presetImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val preview = runCatching { viewModel.previewSettingsBundle(uri) }.getOrElse { error ->
                presetMessage = context.getString(
                    R.string.settings_bundle_import_failed_format,
                    error.message ?: error.javaClass.simpleName
                )
                return@launch
            }
            val plan = TranslationPresetTransfer.planImport(translationPresets, preview.presets)
            if (preview.legacyPresetOnly && plan.importedCount == 0) {
                presetMessage = context.getString(R.string.settings_translation_preset_import_empty)
            } else {
                pendingPresetImportPlan = plan
                pendingSettingsImportUri = uri
                pendingSettingsImportPreview = preview
            }
        }
    }

    val importPreview = pendingSettingsImportPreview
    val importUri = pendingSettingsImportUri
    pendingPresetImportPlan?.takeIf { importPreview != null && importUri != null }?.let { plan ->
        val overwritten = plan.overwrittenNames.joinToString(", ").ifBlank {
            stringResource(R.string.settings_translation_preset_import_none)
        }
        CatalystAlertDialog(
            onDismissRequest = {
                pendingPresetImportPlan = null
                pendingSettingsImportPreview = null
                pendingSettingsImportUri = null
            },
            title = {
                Text(
                    stringResource(
                        if (importPreview!!.legacyPresetOnly) {
                            R.string.settings_translation_preset_import_confirm_title
                        } else {
                            R.string.settings_bundle_import_confirm_title
                        }
                    )
                )
            },
            text = {
                Text(
                    if (importPreview!!.legacyPresetOnly) {
                        stringResource(
                            R.string.settings_translation_preset_import_confirm_message,
                            plan.importedCount,
                            overwritten,
                        )
                    } else {
                        stringResource(
                            R.string.settings_bundle_import_confirm_message,
                            plan.importedCount,
                            overwritten,
                            importPreview.fonts.size,
                            importPreview.glossaryTerms.size,
                            importPreview.skippedSettingFields.size,
                            importPreview.protectedLocalFieldCount,
                        )
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingPresetImportPlan = null
                    pendingSettingsImportPreview = null
                    pendingSettingsImportUri = null
                    scope.launch {
                        runCatching { viewModel.importSettingsBundle(importUri!!) }
                            .onSuccess { result ->
                                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                                    applyPresetSettingsToUi(result.settings)
                                    initialSettings = result.settings
                                }
                                refreshPresetModelReadiness(result.settings.translationPresets)
                                presetMessage = context.getString(
                                    R.string.settings_bundle_imported_format,
                                    result.importedPresetCount,
                                    result.overwrittenPresetNames.size,
                                    result.importedFontCount,
                                    result.importedGlossaryTermCount,
                                    result.skippedSettingFieldCount,
                                )
                            }
                            .onFailure { error ->
                                if (error is com.gameocr.app.data.SettingsSecretStorageException) {
                                    snackbarHostState.showSnackbar(context.getString(R.string.settings_storage_save_failed))
                                }
                                presetMessage = context.getString(
                                    R.string.settings_bundle_import_failed_format,
                                    if (error is com.gameocr.app.data.SettingsSecretStorageException)
                                        context.getString(R.string.settings_storage_save_failed)
                                    else error.message ?: error.javaClass.simpleName
                                )
                            }
                    }
                }) {
                    Text(stringResource(R.string.settings_translation_preset_import))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingPresetImportPlan = null
                    pendingSettingsImportPreview = null
                    pendingSettingsImportUri = null
                }) {
                    Text(stringResource(R.string.settings_model_delete_confirm_no))
                }
            }
        )
    }

    LaunchedEffect(showOverlayFontDeleteTip) {
        if (showOverlayFontDeleteTip) {
            for (remaining in 3 downTo 1) {
                overlayFontDeleteTipCountdown = remaining
                delay(1000L)
            }
            overlayFontDeleteTipCountdown = 0
        }
    }

    LaunchedEffect(overlayFontFileName) {
        overlayFontTypeface = withContext(Dispatchers.IO) {
            viewModel.overlayTypefaceFor(overlayFontFileName)
        }
    }

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var overlayRenderingOpen by rememberSaveable { mutableStateOf(false) }
    var pendingOverlayRenderingSearchTarget by remember { mutableStateOf<Int?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val searchTargetRegistry = remember { SettingsSearchTargetRegistry() }

    // 从完整持久化快照起步，再覆盖本页尚未保存的草稿值。不能从 Settings() 默认值起步，否则
    // 导出会把预设、固定语言、悬浮窗状态和本地 LLM 参数等非当前表单字段静默重置。
    // 类型转换跟 doSave 保持一致（textSize.toInt() / loopInterval.toLongOrNull() 等）。
    fun buildSnapshot(): Settings = (initialSettings ?: Settings()).copy(
        localModelId = localModelId.takeIf { translatorEngine == TranslatorEngine.LOCAL_GGUF },
        captureRegionBorderEnabled = selectionDraft.captureRegionBorderEnabled,
        captureRegionHideOnCapture = selectionDraft.captureRegionHideOnCapture,
        captureRegionAdjustmentEnabled = selectionDraft.captureRegionAdjustmentEnabled,
        wordSelectPreciseAdjust = selectionDraft.wordSelectPreciseAdjust,
        wordSelectCardMode = selectionDraft.wordSelectCardMode,
        wordSelectExtractOnly = selectionDraft.wordSelectExtractOnly,
        wordSelectRememberRegion = selectionDraft.wordSelectRememberRegion,
        baseUrl = baseUrl,
        apiKey = apiKey,
        model = model,
        anthropicBaseUrl = anthropicBaseUrl,
        anthropicApiKey = anthropicApiKey,
        anthropicModel = anthropicModel,
        sourceLang = sourceLang,
        targetLang = targetLang,
        promptTemplate = prompt,
        openAiRequestOptions = openAiRequestOptions.normalized(),
        ocrEngine = ocrEngine,
        autoOcr = autoOcr,
        captureLoopIntervalMs = loopInterval.toLongOrNull() ?: 2000L,
        loopTriggerMode = loopTriggerMode,
        loopTextStableDurationMs = loopTextStableDurationMs,
        loopCaptureVibrationEnabled = loopCaptureVibrationEnabled,
        loopSkipSimilarFrames = loopSkipSimilarFrames,
        loopFrameSimilarityThreshold = loopFrameSimilarityThreshold,
        loopTextRegionMode = loopTextRegionMode,
        loopTranslateRegionOnly = loopTranslateRegionOnly,
        developerOptionsEnabled = developerOptionsEnabled,
        performanceOverlayEnabled = performanceOverlayEnabled,
        ocrScreenshotSavingEnabled = ocrScreenshotSavingEnabled,
        disableTranslationCache = disableTranslationCache,
        hideOcrNoTextHint = hideOcrNoTextHint,
        shareEntireScreen = shareEntireScreen,
        ocrRedBoxModeEnabled = ocrRedBoxModeEnabled,
        ocrRedBoxShowSourceText = ocrRedBoxShowSourceText,
        ocrRedBoxShowTranslation = ocrRedBoxShowTranslation,
        overlayTextSizeSp = textSize.toInt(),
        overlayTextStyle = overlayTextStyle.normalized(),
        overlayAlpha = alpha,
        overlayFonts = overlayFontEntries,
        streamingTranslate = streaming,
        retryFailedTranslation = retryFailedTranslation,
        ttsEnabled = ttsEnabled,
        ttsProvider = ttsProvider,
        ttsVoice = ttsVoice,
        ttsEmotion = ttsEmotion,
        ttsSpeed = ttsSpeed,
        ttsPitch = ttsPitch,
        ttsGainDb = ttsGainDb,
        ttsHttpBaseUrl = ttsHttpBaseUrl,
        ttsHttpBearerToken = ttsHttpBearerToken,
        ttsHttpResponseMode = ttsHttpResponseMode,
        ttsVolcengineResource = ttsVolcengineResource,
        ttsVolcengineBaseUrl = ttsVolcengineBaseUrl,
        ttsVolcengineApiKey = ttsVolcengineApiKey,
        ttsVolcengineSpeaker = ttsVolcengineSpeaker,
        ttsVolcengineModel = ttsVolcengineModel,
        ttsVolcengineContext = ttsVolcengineContext,
        ttsVolcenginePitch = ttsVolcenginePitch,
        ttsVolcengineToneFidelity = ttsVolcengineToneFidelity,
        ttsMiniMaxModel = ttsMiniMaxModel,
        ttsMiniMaxBaseUrl = ttsMiniMaxBaseUrl,
        ttsMiniMaxApiKey = ttsMiniMaxApiKey,
        ttsMiniMaxVoice = ttsMiniMaxVoice,
        ttsMiniMaxEmotion = ttsMiniMaxEmotion,
        ttsMiniMaxSpeed = ttsMiniMaxSpeed,
        ttsMiniMaxPitch = ttsMiniMaxPitch,
        ttsMimoModel = mimoDraft.model,
        ttsMimoBaseUrl = mimoDraft.baseUrl,
        ttsMimoApiKey = mimoDraft.apiKey,
        ttsMimoVoice = mimoDraft.voice,
        ttsMimoInstruction = mimoDraft.instruction,
        ttsMimoVoiceDesignPrompt = mimoDraft.voiceDesignPrompt,
        ttsMimoVoiceCloneInstruction = mimoDraft.voiceCloneInstruction,
        ttsMimoVoiceSampleUri = mimoDraft.voiceSampleUri,
        ttsDeepSeekVoice = ttsDeepSeekVoice,
        renderMode = renderMode,
        overlayPlacement = placement,
        overlayStyleMode = overlayStyleMode,
        overlayTheme = overlayTheme,
        customBgColor = customBg,
        customFgColor = customFg,
        customBorderColor = customBorder,
        customBorderWidth = customBorderW.toInt(),
        overlayOffsetX = offsetX.toInt(),
        overlayOffsetY = offsetY.toInt(),
        preprocess = PreprocessOptions(preUpscale, preInvert, preBinarize),
        baiduOcrApiKey = baiduKey,
        baiduOcrSecretKey = baiduSecret,
        baiduOcrEndpoint = baiduEndpoint,
        baiduOcrLanguage = baiduLanguage,
        umiOcrBaseUrl = umiOcrBaseUrl,
        lunaOcrBaseUrl = lunaOcrBaseUrl,
        paddleAiStudioToken = paddleAiStudioToken,
        deepSeekToolsApiKey = deepSeekToolsKey,
        tencentSecretId = tencentId,
        tencentSecretKey = tencentKey,
        tencentRegion = tencentRegion,
        tencentOcrEndpoint = tencentEndpoint,
        tencentOcrLanguage = tencentLanguage,
        a11yVolumeTrigger = a11yVolume,
        translatorEngine = effectiveTranslatorEngine(),
        openAiProvider = openAiProvider,
        deeplApiKey = deeplKey,
        deeplPro = deeplPro,
        deeplProtocol = deeplProtocol,
        deeplBaseUrl = deeplBaseUrl,
        deeplBearerAuth = deeplBearerAuth,
        deeplCustomToken = deeplCustomToken,
        niuTransMode = niuTransMode,
        niuTransApiKey = niuTransApiKey,
        niuTransAppId = niuTransAppId,
        niuTransTermLibraryId = niuTransTermLibraryId,
        niuTransMemoryLibraryId = niuTransMemoryLibraryId,
        youdaoAppKey = youdaoAppKey,
        youdaoAppSecret = youdaoAppSecret,
        volcAccessKeyId = volcAk,
        volcSecretAccessKey = volcSk,
        volcRegion = volcRegion,
        baiduFanyiAppId = baiduFanyiAppId,
        baiduFanyiSecretKey = baiduFanyiSecret,
        floatingButtonSizeDp = floatingSize.toInt(),
        floatingButtonAlpha = floatingAlpha,
        floatingButtonSnapToEdge = floatingSnapEdge,
        floatingButtonAccessibilityOverlay = floatingCompatibilityEnabled,
        floatingButtonAutoDock = floatingAutoDock,
        floatingButtonDockInsetDp = floatingDockInset.toInt(),
        floatingWindowAutoCloseSeconds = floatingWindowAutoCloseSeconds,
        overlayAllowWrap = allowWrap,
        overlayAvoidCollision = avoidCollision,
        apiTimeoutSeconds = apiTimeoutSec.toInt(),
        mergeAdjacentBlocks = mergeAdjacent,
        mergeStrength = mergeStrength,
        translationContextMode = translationContextMode,
        floatingWindowLocked = floatingWindowLocked,
        floatingWindowAutoHideWhenObstructing = floatingWindowAutoHideWhenObstructing,
        captureRegionBorderStyle = captureRegionBorderStyle,
        inputTranslationDoubleAction = inputTranslationDoubleAction,
        quickPanelEnabled = floatingDraft.quickPanelEnabled,
        gestureGlobalEnabled = gestureUi.globalEnabled,
        gestureEdgeEnabled = gestureUi.edgeEnabled,
        gestureEdgeRight = gestureUi.edgeRight,
        gestureTwistEnabled = gestureUi.twistEnabled,
        gestureTiltEnabled = gestureUi.tiltEnabled,
        customBorderStyle = customBorderStyle,
        paddleDetectionProfile = paddleDetectionProfile,
        textOrientationAutoDetect = textOrientAutoDetect,
        captureContentOrientation = captureContentOrientation,
        manualTextOrientation = manualTextOrient,
        translationOutputFollowRecognition = translationOutputFollowRecognition,
        translationOutputLayout = translationOutputLayout,
        translationOutputDirection = translationOutputDirection,
        translationGlossaryEnabled = translationGlossaryEnabled,
        sendAppNameToTranslator = sendAppNameToTranslator,
        foregroundAppDetectionMode = foregroundAppDetectionMode,
        cleartextAllowedHosts = cleartextHostsWithLocalOcrUrls(
            parseCleartextHosts(cleartextHostsText),
            umiOcrBaseUrl,
            lunaOcrBaseUrl,
            ttsHttpBaseUrl
        )
    ).let(selectionDraft::applyBlockOptionsTo)
        .let { asrCredentialDraft?.applyTo(it) ?: it }
        .let { asrChoices?.applyTo(it) ?: it }

    fun buildTranslationPresetSnapshot(): Settings = buildSnapshot().copy(
        overlayFontFileName = overlayFontFileName,
        overlayFontDisplayName = overlayFontDisplayName,
        dictionaryPrompt = dictionaryPrompt,
        paddleModelVersion = paddleModelVersion,
        dbnetProbThresh = dbnetProb,
        dbnetBoxScoreThresh = dbnetScore,
        dbnetUnclipRatio = dbnetUnclip,
        mangaOcrDbnetUnclipRatio = mangaOcrDbnetUnclip,
        bubbleClusterGap = MangaOcrAdvancedSettingsPolicy.BUBBLE_CLUSTER_GAP,
        mangaOcrCropPaddingPx = MangaOcrAdvancedSettingsPolicy.CROP_PADDING_PX
    )

    fun currentTranslationPresetHash(): String =
        TranslationPresetCatalog.hashForSettings(buildTranslationPresetSnapshot())

    fun currentMatchingTranslationPresetId(settingsHash: String = currentTranslationPresetHash()): String {
        val presets = availableTranslationPresets()
        val legacySettingsHash = TranslationPresetCatalog.hashForSettings(buildTranslationPresetSnapshot(), includeAsr = false)
        val credentialSnapshot = com.gameocr.app.data.PresetCredentialPolicy.capture("", buildTranslationPresetSnapshot())
        if (credentialMatchSnapshot != credentialSnapshot) return ""
        val activeMatch = presets.firstOrNull {
            it.id == activeTranslationPresetId && it.id in credentialMatchedPresetIds &&
                TranslationPresetCatalog.matchesHash(it, settingsHash, legacySettingsHash)
        }
        return activeMatch?.id
            ?: presets.firstOrNull { it.id in credentialMatchedPresetIds && TranslationPresetCatalog.matchesHash(it, settingsHash, legacySettingsHash) }?.id
            ?: ""
    }

    val credentialForm = buildTranslationPresetSnapshot()
    val credentialFormSnapshot = com.gameocr.app.data.PresetCredentialPolicy.capture("", credentialForm)
    LaunchedEffect(initialSettings, translationPresets, credentialFormSnapshot) {
        if (initialSettings == null) return@LaunchedEffect
        credentialMatchedPresetIds = viewModel.matchingCredentialPresetIds(credentialForm)
        credentialMatchSnapshot = credentialFormSnapshot
    }

    suspend fun downloadModelsForPreset(
        preset: TranslationPreset,
        issues: List<TranslationPresetModelIssue>
    ) {
        val llmKinds = issues.mapNotNull { it.llmModelKind }.distinct()
        val paddleVersions = issues.mapNotNull { it.paddleModelVersion }.distinct()

        val mangaMissing = issues.any { it.kind == TranslationPresetModelIssueKind.MANGA_OCR_MISSING }
        val orientationMissing = issues.any { it.kind == TranslationPresetModelIssueKind.ORIENTATION_MISSING }
        val specs = buildList {
            llmKinds.forEach { add(ModelDownloadSpec.llm(it)) }
            paddleVersions.forEach { add(ModelDownloadSpec.paddle(it)) }
            if (mangaMissing) add(ModelDownloadSpec.mangaOcr())
            if (orientationMissing) add(ModelDownloadSpec.orientation())
        }
        if (specs.isEmpty()) return

        llmDownloading = llmKinds.isNotEmpty()
        paddleDownloading = paddleVersions.isNotEmpty()
        mangaOcrDownloading = mangaMissing
        orientationModelDownloading = orientationMissing
        try {
            if (llmKinds.isNotEmpty()) viewModel.saveLlmMirror(llmMirrorChoice, llmMirror)
            viewModel.downloadModelsIndependently(
                specs = specs,
                onProgress = { msg -> presetMessage = msg },
                ownerPresetId = preset.id,
            )
            llmKinds.forEach { refreshLlmModelState(it) }
            paddleVersions.forEach { refreshPaddleModelState(it) }
            if (mangaMissing) refreshMangaOcrModelState()
            if (orientationMissing) refreshOrientationModelState()
        } finally {
            llmDownloading = false
            paddleDownloading = false
            mangaOcrDownloading = false
            orientationModelDownloading = false
        }

        refreshPresetModelReadiness()
        presetMessage = context.getString(
            R.string.settings_translation_preset_download_models_done_format,
            presetDisplayNameForMessage(preset)
        )
    }

    // derivedStateOf 让 lambda 在依赖 state 变化时才重新计算 equals
    val dirty by remember(themeController.mode) {
        derivedStateOf {
            val initial = initialSettings ?: return@derivedStateOf false
            initial != buildSnapshot() || themeMode != themeController.mode || !cleartextHostsValidation.isValid
        }
    }

    fun autoSaveAutoOcrSettings(update: (com.gameocr.app.data.AutoOcrSettings) -> com.gameocr.app.data.AutoOcrSettings) {
        if (initialSettings == null) return
        val value = update(autoOcr).normalized()
        if (value == autoOcr) return
        autoOcr = value
        val revision = ++autoOcrSaveRevision
        val save = viewModel.saveAutoOcrSettings(value)
        scope.launch {
            try {
                val saved = save.await()
                if (revision > autoOcrSavedRevision) {
                    autoOcrSavedRevision = revision
                    initialSettings = initialSettings?.copy(autoOcr = saved)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (revision == autoOcrSaveRevision) {
                    autoOcr = initialSettings?.autoOcr ?: com.gameocr.app.data.AutoOcrSettings()
                }
                snackbarHostState.showSnackbar(settingsWriteErrorMessage(context, error))
            }
        }
    }

    val doSave: suspend () -> Unit = {
        val snapshot = buildSnapshot()
        val selectedTheme = themeMode
        viewModel.save(
            controls = snapshot,
            asrCredentialDraft = asrCredentialDraft,
            autoOcr = autoOcr,
            captureRegionBorderEnabled = selectionDraft.captureRegionBorderEnabled,
            captureRegionHideOnCapture = selectionDraft.captureRegionHideOnCapture,
            captureRegionAdjustmentEnabled = selectionDraft.captureRegionAdjustmentEnabled,
            wordSelectPreciseAdjust = selectionDraft.wordSelectPreciseAdjust,
            wordSelectCardMode = selectionDraft.wordSelectCardMode,
            wordSelectExtractOnly = selectionDraft.wordSelectExtractOnly,
            wordSelectRememberRegion = selectionDraft.wordSelectRememberRegion,
            baseUrl = baseUrl, apiKey = apiKey, model = model,
            anthropicBaseUrl = anthropicBaseUrl,
            anthropicApiKey = anthropicApiKey,
            anthropicModel = anthropicModel,
            targetLang = targetLang, sourceLang = sourceLang, prompt = prompt,
            openAiRequestOptions = openAiRequestOptions,
            textSize = textSize.toInt(), alpha = alpha,
            overlayTextStyle = overlayTextStyle,
            loopMs = loopInterval.toLongOrNull() ?: 2000L,
            loopTriggerMode = loopTriggerMode,
            loopTextStableDurationMs = loopTextStableDurationMs,
            loopCaptureVibrationEnabled = loopCaptureVibrationEnabled,
            loopSkipSimilarFrames = loopSkipSimilarFrames,
            loopFrameSimilarityThreshold = loopFrameSimilarityThreshold,
            loopTextRegionMode = loopTextRegionMode,
            loopTranslateRegionOnly = loopTranslateRegionOnly,
            developerOptionsEnabled = developerOptionsEnabled,
            performanceOverlayEnabled = performanceOverlayEnabled,
            ocrScreenshotSavingEnabled = ocrScreenshotSavingEnabled,
            disableTranslationCache = disableTranslationCache,
            hideOcrNoTextHint = hideOcrNoTextHint,
            shareEntireScreen = shareEntireScreen,
            ocrRedBoxModeEnabled = ocrRedBoxModeEnabled,
            ocrRedBoxShowSourceText = ocrRedBoxShowSourceText,
            ocrRedBoxShowTranslation = ocrRedBoxShowTranslation,
            streaming = streaming,
            retryFailedTranslation = retryFailedTranslation,
            ttsEnabled = ttsEnabled,
            ttsProvider = ttsProvider,
            ttsVoice = ttsVoice,
            ttsEmotion = ttsEmotion,
            ttsSpeed = ttsSpeed,
            ttsPitch = ttsPitch,
            ttsGainDb = ttsGainDb,
            ttsHttpBaseUrl = ttsHttpBaseUrl,
            ttsHttpBearerToken = ttsHttpBearerToken,
            ttsHttpResponseMode = ttsHttpResponseMode,
            ttsVolcengineResource = ttsVolcengineResource,
            ttsVolcengineBaseUrl = ttsVolcengineBaseUrl,
            ttsVolcengineApiKey = ttsVolcengineApiKey,
            ttsVolcengineSpeaker = ttsVolcengineSpeaker,
            ttsVolcengineModel = ttsVolcengineModel,
            ttsVolcengineContext = ttsVolcengineContext,
            ttsVolcenginePitch = ttsVolcenginePitch,
            ttsVolcengineToneFidelity = ttsVolcengineToneFidelity,
            ttsMiniMaxModel = ttsMiniMaxModel,
            ttsMiniMaxBaseUrl = ttsMiniMaxBaseUrl,
            ttsMiniMaxApiKey = ttsMiniMaxApiKey,
            ttsMiniMaxVoice = ttsMiniMaxVoice,
            ttsMiniMaxEmotion = ttsMiniMaxEmotion,
            ttsMiniMaxSpeed = ttsMiniMaxSpeed,
            ttsMiniMaxPitch = ttsMiniMaxPitch,
            ttsMimoModel = mimoDraft.model,
            ttsMimoBaseUrl = mimoDraft.baseUrl,
            ttsMimoApiKey = mimoDraft.apiKey,
            ttsMimoVoice = mimoDraft.voice,
            ttsMimoInstruction = mimoDraft.instruction,
            ttsMimoVoiceDesignPrompt = mimoDraft.voiceDesignPrompt,
            ttsMimoVoiceCloneInstruction = mimoDraft.voiceCloneInstruction,
            ttsMimoVoiceSampleUri = mimoDraft.voiceSampleUri,
            ttsDeepSeekVoice = ttsDeepSeekVoice,
            renderMode = renderMode,
            placement = placement,
            overlayStyleMode = overlayStyleMode,
            overlayTheme = overlayTheme,
            customBg = customBg, customFg = customFg,
            customBorder = customBorder, customBorderW = customBorderW.toInt(),
            offsetX = offsetX.toInt(), offsetY = offsetY.toInt(),
            ocrEngine = ocrEngine,
            baiduKey = baiduKey, baiduSecret = baiduSecret, baiduEndpoint = baiduEndpoint,
            baiduLanguage = baiduLanguage,
            umiOcrBaseUrl = umiOcrBaseUrl,
            lunaOcrBaseUrl = lunaOcrBaseUrl,
            paddleAiStudioToken = paddleAiStudioToken,
            deepSeekToolsApiKey = deepSeekToolsKey,
            tencentId = tencentId, tencentKey = tencentKey, tencentRegion = tencentRegion,
            tencentEndpoint = tencentEndpoint,
            tencentLanguage = tencentLanguage,
            preprocess = PreprocessOptions(preUpscale, preInvert, preBinarize),
            a11yVolume = a11yVolume,
            floatingButtonSizeDp = floatingSize.toInt(),
            floatingButtonAlpha = floatingAlpha,
            floatingButtonSnapToEdge = floatingSnapEdge,
            floatingButtonAccessibilityOverlay = floatingCompatibilityEnabled,
            floatingButtonAutoDock = floatingAutoDock,
            floatingButtonDockInsetDp = floatingDockInset.toInt(),
            floatingWindowAutoCloseSeconds = floatingWindowAutoCloseSeconds,
            allowWrap = allowWrap,
            avoidCollision = avoidCollision,
            apiTimeoutSeconds = apiTimeoutSec.toInt(),
            mergeAdjacentBlocks = mergeAdjacent,
            mergeStrength = mergeStrength,
            translationContextMode = translationContextMode,
            cleartextAllowedHosts = parseCleartextHosts(cleartextHostsText),
            translatorEngine = effectiveTranslatorEngine(),
            openAiProvider = openAiProvider,
            localModelId = localModelId,
            deeplKey = deeplKey,
            deeplPro = deeplPro,
            deeplProtocol = deeplProtocol,
            deeplBaseUrl = deeplBaseUrl,
            deeplBearerAuth = deeplBearerAuth,
            deeplCustomToken = deeplCustomToken,
            niuTransMode = niuTransMode,
            niuTransApiKey = niuTransApiKey,
            niuTransAppId = niuTransAppId,
            niuTransTermLibraryId = niuTransTermLibraryId,
            niuTransMemoryLibraryId = niuTransMemoryLibraryId,
            youdaoAppKey = youdaoAppKey,
            youdaoAppSecret = youdaoAppSecret,
            volcAccessKeyId = volcAk,
            volcSecretAccessKey = volcSk,
            volcRegion = volcRegion,
            baiduFanyiAppId = baiduFanyiAppId,
            baiduFanyiSecretKey = baiduFanyiSecret,
            overlayFonts = overlayFontEntries,
            activeTranslationPresetId = currentMatchingTranslationPresetId(),
        )
        initialSettings = snapshot
        if (selectedTheme != themeController.mode) themeController.setMode(selectedTheme)
    }

    val modelDownloadBusy = backgroundModelDownloadActive || downloadingPresetId != null ||
        llmDownloading || paddleDownloading || mangaOcrDownloading ||
        orientationModelDownloading
    val translationPresetSection: @Composable () -> Unit = {
        SectionCard(
            title = stringResource(R.string.settings_section_translation_presets),
            helpText = stringResource(R.string.settings_translation_preset_desc)
        ) {
            val presetSnapshot = buildTranslationPresetSnapshot()
            val currentLocalModelName = presetSnapshot.localModelId
                ?.takeIf { presetSnapshot.translatorEngine == TranslatorEngine.LOCAL_GGUF }
                ?.let { id ->
                    selectedLocalModel?.takeIf { it.id == id }?.name
                        ?: quickLocalModels.firstOrNull { it.id == id }?.name
                }
            val presetHash = TranslationPresetCatalog.hashForSettings(presetSnapshot)
            val matchingPresetId = currentMatchingTranslationPresetId(presetHash)
            val unsavedPresetName = stringResource(R.string.settings_translation_preset_unsaved_name)
            val unsavedPreset = if (initialSettings != null && matchingPresetId.isBlank()) {
                TranslationPresetCatalog.fromSettings(
                    id = TranslationPresetCatalog.UNSAVED_DRAFT_ID,
                    name = unsavedPresetName,
                    shortName = unsavedPresetName.take(8),
                    settings = presetSnapshot
                )
            } else {
                null
            }
            TranslationPresetSection(
                currentAsr = com.gameocr.app.data.AsrPresetSettings.fromSettings(buildTranslationPresetSnapshot()),
                presets = availableTranslationPresets(),
                activeId = matchingPresetId,
                unsavedPreset = unsavedPreset,
                currentLocalModelName = currentLocalModelName,
                message = presetMessage,
                localLlmDeviceCapable = localLlmDeviceCapable,
                llmModelReady = { kind -> presetLlmModelReady[kind] == true },
                paddleModelReady = { version -> presetPaddleModelReady[version] == true },
                mangaOcrModelReady = presetMangaOcrModelReady,
                orientationModelReady = presetOrientationModelReady,
                modelDownloading = modelDownloadBusy,
                downloadingPresetId = downloadingPresetId ?: backgroundModelDownloadOwnerPresetId,
                onExport = {
                    pendingSettingsExport = buildTranslationPresetSnapshot()
                    presetExportLauncher.launch(SettingsBundleTransfer.DEFAULT_FILE_NAME)
                },
                onImport = {
                    presetImportLauncher.launch(
                        arrayOf(
                            SettingsBundleTransfer.MIME_TYPE,
                            "application/json",
                            "application/octet-stream",
                            "text/plain",
                        )
                    )
                },
                onSaveUnsaved = saveUnsaved@ { preset ->
                    if (initialSettings == null || !cleartextHostsValidation.isValid) return@saveUnsaved
                    launchSettingsWrite {
                        doSave()
                        val saved = viewModel.saveTranslationPreset(preset, buildTranslationPresetSnapshot())
                        translationPresets = TranslationPresetCatalog.upsertCustom(translationPresets, saved)
                        activeTranslationPresetId = saved.id
                        presetMessage = context.getString(
                            R.string.settings_translation_preset_saved_format,
                            saved.name
                        )
                    }
                },
                onApply = { preset ->
                    launchSettingsWrite {
                        val applied = viewModel.applyTranslationPreset(preset.id) ?: return@launchSettingsWrite
                        // Publish the committed settings and their matching IDs together. A stale
                        // credential check must not clear the selection just written by the repository.
                        val matches = viewModel.matchingCredentialPresetIds(applied)
                        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                            applyPresetSettingsToUi(applied)
                            credentialMatchedPresetIds = matches
                            credentialMatchSnapshot = com.gameocr.app.data.PresetCredentialPolicy.capture("", applied)
                        }
                        presetMessage = context.getString(
                            R.string.settings_translation_preset_applied_format,
                            presetDisplayNameForMessage(preset)
                        )
                    }
                },
                onDownloadModels = { preset, issues ->
                    if (translationPresetDownloadRequiresAndroidUpgrade(issues)) {
                        showUnsupportedPresetDownloadDialog = true
                    } else if (modelDownloadBusy) {
                        presetMessage = context.getString(R.string.settings_translation_preset_other_download_busy)
                    } else {
                        val downloadModelLabel = translationPresetDownloadModelLabel(context, issues)
                        requestModelDownload(downloadModelLabel) {
                            scope.launch {
                                if (downloadingPresetId != null ||
                                    llmDownloading || paddleDownloading ||
                                    mangaOcrDownloading || orientationModelDownloading
                                ) {
                                    presetMessage = context.getString(
                                        R.string.settings_translation_preset_other_download_busy
                                    )
                                    return@launch
                                }
                                downloadingPresetId = preset.id
                                try {
                                    downloadModelsForPreset(preset, issues)
                                } catch (t: Throwable) {
                                    presetMessage = context.getString(
                                        R.string.settings_translation_preset_download_models_failed_format,
                                        t.message ?: t.javaClass.simpleName
                                    )
                                    refreshPresetModelReadiness()
                                } finally {
                                    downloadingPresetId = null
                                }
                            }
                        }
                    }
                },
                onDelete = { preset ->
                    launchSettingsWrite {
                        viewModel.deleteTranslationPreset(preset.id)
                        translationPresets = translationPresets.filterNot { it.id == preset.id }
                        if (preset.id == TranslationPresetCatalog.BUILTIN_MANGA_JA_ZH) {
                            initialSettings = initialSettings?.copy(builtInMangaPresetDeleted = true)
                        }
                        if (activeTranslationPresetId == preset.id) activeTranslationPresetId = ""
                    }
                }
            )
        }
    }

    val textOrientationContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_ORIENTATION_DETECTION) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CaptureOrientationPicker(
                current = captureContentOrientation,
                targetLang = targetLang,
            ) { selected ->
                if (captureContentOrientation != selected) {
                    captureContentOrientation = selected
                }
            }
            HorizontalDivider()
            SettingsSearchTarget(searchTargetRegistry, R.string.settings_orient_auto_detect_title, R.string.settings_search_item_manual_orientation) {
                SwitchRow(
                    stringResource(R.string.settings_orient_auto_detect_title),
                    textOrientAutoDetect,
                    helpText = stringResource(R.string.settings_orient_auto_detect_summary)
                ) { enabled ->
                    textOrientAutoDetect = enabled
                }
            }
            if (textOrientAutoDetect) {
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_manual_orientation) {
                    TextOrientationPicker(
                        current = manualTextOrient,
                        targetLang = targetLang,
                    ) { selected ->
                        if (manualTextOrient != selected) {
                            manualTextOrient = selected
                        }
                    }
                }
                if (manualTextOrient != null) {
                    Text(
                        stringResource(R.string.settings_orient_manual_active_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Keep the complete optional-model UI implementation available for a future
                // opt-in flow, while hiding the package from current user-facing settings.
                if (OrientationModelVisibilityPolicy.userManagementVisible) {
                    HorizontalDivider()
                    OrientationModelSection(
                    status = statusDuringBackgroundDownload(
                        ModelDownloadSpec.orientation(),
                        orientationModelStatus,
                    ),
                    downloading = orientationModelDownloading || backgroundModelDownloadActive,
                    modelReady = orientationModelReady,
                    onDownload = {
                        requestModelDownload(context.getString(R.string.settings_orientation_model_name)) {
                            scope.launch {
                                orientationModelDownloading = true
                                try {
                                    viewModel.downloadOrientationModel { msg -> orientationModelStatus = msg }
                                    refreshOrientationModelState()
                                } catch (t: Throwable) {
                                    orientationModelStatus = context.getString(
                                        R.string.settings_orientation_model_download_failed_format,
                                        t.message ?: t.javaClass.simpleName
                                    )
                                    orientationModelReady = withContext(Dispatchers.IO) {
                                        viewModel.orientationModelReady()
                                    }
                                } finally {
                                    orientationModelDownloading = false
                                }
                            }
                        }
                    },
                    onImport = { uris ->
                        scope.launch {
                            orientationModelDownloading = true
                            try {
                                val n = viewModel.importOrientationModelFromLocal(uris)
                                val state = withContext(Dispatchers.IO) { viewModel.orientationModelUiState() }
                                orientationModelStatus = context.getString(
                                    R.string.settings_orientation_model_imported_format,
                                    n, state.status
                                )
                                orientationModelReady = state.ready
                            } finally {
                                orientationModelDownloading = false
                            }
                        }
                    },
                    onDelete = {
                        scope.launch {
                            viewModel.deleteOrientationModel()
                            refreshOrientationModelState()
                        }
                    }
                    )
                }
            }
            }
            }
            HorizontalDivider()
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_ORIENTATION_OUTPUT) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SwitchRow(
                stringResource(R.string.settings_translation_output_follow_title),
                translationOutputFollowRecognition,
                helpText = stringResource(R.string.settings_translation_output_follow_summary),
            ) { enabled ->
                translationOutputFollowRecognition = enabled
            }
            if (!translationOutputFollowRecognition) {
                SettingsSearchTarget(
                    searchTargetRegistry,
                    R.string.settings_translation_output_layout_label,
                    R.string.settings_translation_output_direction_label,
                ) {
                    TranslationOutputPicker(
                        layout = translationOutputLayout,
                        direction = translationOutputDirection,
                        targetLang = targetLang,
                        onLayout = { selected ->
                            if (translationOutputLayout != selected) {
                                translationOutputLayout = selected
                            }
                        },
                        onDirection = { selected ->
                            if (translationOutputDirection != selected) {
                                translationOutputDirection = selected
                            }
                        },
                    )
                }
            }
            }
            }
        }
    }

    val tryBack: () -> Unit = {
        if (dirty) showUnsavedDialog = true else onBack()
    }

    val closeFloatingSettings: () -> Unit = {
        insetPreviewActive = false
        floatingSettingsPage = null
        pendingFloatingSearchTarget = null
    }
    BackHandler {
        when {
            floatingSettingsPage != null -> closeFloatingSettings()
            showAutoOcrSettings -> showAutoOcrSettings = false
            overlayRenderingOpen -> overlayRenderingOpen = false
            else -> tryBack()
        }
    }

    if (showUnsavedDialog) {
        CatalystAlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text(stringResource(R.string.settings_unsaved_title)) },
            text = { Text(stringResource(R.string.settings_unsaved_msg)) },
            confirmButton = {
                TextButton(
                    enabled = cleartextHostsValidation.isValid,
                    onClick = {
                        showUnsavedDialog = false
                        launchSettingsWrite { doSave(); onBack() }
                    }
                ) { Text(stringResource(R.string.settings_unsaved_save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showUnsavedDialog = false
                        onBack()
                    }) { Text(stringResource(R.string.settings_unsaved_discard)) }
                    TextButton(onClick = { showUnsavedDialog = false }) {
                        Text(stringResource(R.string.settings_unsaved_keep_editing))
                    }
                }
            }
        )
    }

    if (showUnsupportedPresetDownloadDialog) {
        CatalystAlertDialog(
            onDismissRequest = { showUnsupportedPresetDownloadDialog = false },
            title = {
                Text(stringResource(R.string.settings_translation_preset_android_unsupported_title))
            },
            text = {
                Text(
                    stringResource(
                        R.string.settings_translation_preset_android_unsupported_message,
                        Build.VERSION.RELEASE,
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { showUnsupportedPresetDownloadDialog = false }) {
                    Text(stringResource(R.string.settings_translation_preset_android_unsupported_confirm))
                }
            },
        )
    }

    // 源语言↔OCR 联动：检查能否识别当前源语言；不能则按"用户刚动的是哪一边"决定推荐方向。
    pendingModelDownload?.let { pending ->
        CatalystAlertDialog(
            onDismissRequest = { pendingModelDownload = null },
            title = { Text(stringResource(R.string.settings_model_download_network_warning_title)) },
            text = {
                Text(
                    stringResource(
                        modelDownloadNetworkWarningMessageRes(pending.warning),
                        pending.modelLabel
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val confirmed = pending.onConfirmed
                    pendingModelDownload = null
                    confirmed()
                }) {
                    Text(stringResource(R.string.settings_model_download_network_warning_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingModelDownload = null }) {
                    Text(stringResource(R.string.settings_model_download_network_warning_cancel))
                }
            }
        )
    }

    pendingLanguageSwapOrigin?.let { origin ->
        val swapAvailable =
            swappedTranslationLanguagePair(sourceLang, targetLang) != null
        val messageRes = when {
            !swapAvailable -> R.string.settings_language_conflict_cannot_swap_message
            origin == LanguageSwapRequestOrigin.SOURCE_PICKER ->
                R.string.settings_source_language_conflict_message
            else -> R.string.settings_target_language_conflict_message
        }
        CatalystAlertDialog(
            onDismissRequest = { pendingLanguageSwapOrigin = null },
            title = {
                Text(stringResource(R.string.settings_language_conflict_title))
            },
            text = { Text(stringResource(messageRes)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingLanguageSwapOrigin = null
                        if (swapAvailable) swapSelectedLanguages()
                    }
                ) {
                    Text(
                        stringResource(
                            if (swapAvailable) {
                                R.string.settings_language_swap_confirm
                            } else {
                                R.string.settings_language_conflict_acknowledge
                            }
                        )
                    )
                }
            },
            dismissButton = if (swapAvailable) {
                {
                    TextButton(onClick = { pendingLanguageSwapOrigin = null }) {
                        Text(stringResource(R.string.settings_language_swap_cancel))
                    }
                }
            } else {
                null
            },
        )
    }

    if (showOverlayFontDeleteTip) {
        CatalystAlertDialog(
            onDismissRequest = {
                if (overlayFontDeleteTipCountdown == 0) showOverlayFontDeleteTip = false
            },
            title = { Text(stringResource(R.string.settings_overlay_font_delete_tip_title)) },
            text = { Text(stringResource(R.string.settings_overlay_font_delete_tip_message)) },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        enabled = overlayFontDeleteTipCountdown == 0,
                        onClick = { showOverlayFontDeleteTip = false }
                    ) {
                        Text(
                            overlayFontDeleteTipAckLabel(
                                baseLabel = stringResource(R.string.settings_overlay_font_delete_tip_ack),
                                countdown = overlayFontDeleteTipCountdown
                            )
                        )
                    }
                }
            }
        )
    }

    pendingOverlayFontDelete?.let { font ->
        CatalystAlertDialog(
            onDismissRequest = { pendingOverlayFontDelete = null },
            title = { Text(stringResource(R.string.settings_overlay_font_delete_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_overlay_font_delete_confirm_message,
                        font.displayName
                    )
                )
            },
            confirmButton = {
                DestructiveTextButton(
                    label = stringResource(R.string.settings_model_delete_confirm_yes),
                    onClick = {
                        pendingOverlayFontDelete = null
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) {
                                viewModel.deleteOverlayFont(font.fileName)
                            }
                            if (deleted) {
                                overlayFontEntries = OverlayFontPolicy.removeImportedFont(
                                    overlayFontEntries,
                                    font.fileName
                                )
                                if (overlayFontFileName == font.fileName) {
                                    overlayFontFileName = ""
                                    overlayFontDisplayName = ""
                                    overlayFontTypeface = null
                                }
                                overlayFontMessage = context.getString(
                                    R.string.settings_overlay_font_delete_success_format,
                                    font.displayName
                                )
                                overlayFontMessageIsError = false
                            } else {
                                overlayFontMessage = context.getString(R.string.settings_overlay_font_error_invalid)
                                overlayFontMessageIsError = true
                            }
                        }
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingOverlayFontDelete = null }) {
                    Text(stringResource(R.string.settings_model_delete_confirm_no))
                }
            }
        )
    }

    mlKitMissingModelsPrompt?.let { prompt ->
        val sourceName = Languages.nameOf(context, prompt.pair.first)
        val targetName = Languages.nameOf(context, prompt.pair.second)
        val missingNames = prompt.missingLanguages.joinToString(", ") { languageTag ->
            Languages.nameOf(context, languageTag)
        }
        CatalystAlertDialog(
            onDismissRequest = {
                mlKitModelPromptDismissedPair = prompt.pair
                mlKitMissingModelsPrompt = null
            },
            title = { Text(stringResource(R.string.mlkit_missing_models_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.mlkit_missing_models_dialog_message,
                        sourceName,
                        targetName,
                        missingNames,
                    )
                )
                    MlKitModelDownloadFeedback(
                        mlKitModelDownloadState.takeIf { it.pair == prompt.pair } ?: MlKitModelDownloadState()
                    )
                }
            },
            confirmButton = {
                MlKitModelDownloadActions(
                    running = mlKitModelDownloadRunning,
                    downloadEnabled = !mlKitModelDeleteRunning,
                    downloadLabel = stringResource(R.string.mlkit_missing_models_dialog_download),
                    onDownload = {
                        startMlKitModelDownload(prompt.pair)
                        mlKitMissingModelsPrompt = prompt
                    },
                    onCancel = ::stopWaitingForMlKitModelDownload,
                    requestId = mlKitModelDownloadState.requestId,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    mlKitModelPromptDismissedPair = prompt.pair
                    mlKitMissingModelsPrompt = null
                    selectTranslatorEngine(TranslatorEngine.OPENAI)
                }) {
                    Text(stringResource(R.string.mlkit_missing_models_dialog_switch_llm))
                }
            },
        )
    }

    if (showSakuraFallbackDialog) {
        val sourceName = com.gameocr.app.data.Languages.nameOf(context, sourceLang)
        val targetName = com.gameocr.app.data.Languages.nameOf(context, targetLang)
        val sakuraLanguageIssue = sakuraLanguageIssue(sourceLang, targetLang)
        val sakuraIssueMessage = when {
            sakuraLanguageIssue.sourceUnsupported && sakuraLanguageIssue.targetUnsupported -> stringResource(
                R.string.sakura_fallback_dialog_issue_pair,
                sourceName,
                targetName
            )
            sakuraLanguageIssue.sourceUnsupported -> stringResource(
                R.string.sakura_fallback_dialog_issue_source,
                sourceName
            )
            sakuraLanguageIssue.targetUnsupported -> stringResource(
                R.string.sakura_fallback_dialog_issue_target,
                targetName
            )
            else -> stringResource(
                R.string.sakura_fallback_dialog_issue_pair,
                sourceName,
                targetName
            )
        }
        val supportedLanguageActionLabel = when {
            sakuraLanguageIssue.sourceUnsupported && sakuraLanguageIssue.targetUnsupported ->
                R.string.sakura_fallback_dialog_set_supported_pair
            sakuraLanguageIssue.targetUnsupported -> R.string.sakura_fallback_dialog_set_target_zh_cn
            else -> R.string.sakura_fallback_dialog_set_japanese
        }
        val missingFallbackFields = missingOpenAiFallbackFields(baseUrl, apiKey, model)
        val fallbackBaseUrlLabel = stringResource(R.string.settings_base_url)
        val fallbackApiKeyLabel = stringResource(R.string.settings_api_key)
        val fallbackModelLabel = stringResource(R.string.settings_model)
        val missingFallbackLabels = missingFallbackFields.joinToString(", ") { field ->
            when (field) {
                OpenAiFallbackField.BASE_URL -> fallbackBaseUrlLabel
                OpenAiFallbackField.API_KEY -> fallbackApiKeyLabel
                OpenAiFallbackField.MODEL -> fallbackModelLabel
            }
        }
        CatalystAlertDialog(
            onDismissRequest = {
                showSakuraFallbackDialog = false
                if (missingFallbackFields.isNotEmpty()) {
                    translatorEngine = TranslatorEngine.OPENAI
                }
            },
            title = { Text(stringResource(R.string.sakura_fallback_dialog_title)) },
            text = {
                Text(
                    if (missingFallbackFields.isEmpty()) {
                        stringResource(R.string.sakura_fallback_dialog_message_configured, sakuraIssueMessage)
                    } else {
                        stringResource(
                            R.string.sakura_fallback_dialog_message_missing,
                            sakuraIssueMessage,
                            missingFallbackLabels
                        )
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSakuraFallbackDialog = false
                    if (missingFallbackFields.isEmpty()) {
                        translatorEngine = TranslatorEngine.LOCAL_SAKURA
                    } else {
                        selectTranslatorEngine(TranslatorEngine.OPENAI)
                    }
                }) {
                    Text(
                        stringResource(
                            if (missingFallbackFields.isEmpty()) {
                                R.string.sakura_fallback_dialog_use_fallback
                            } else {
                                R.string.sakura_fallback_dialog_configure_fallback
                            }
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSakuraFallbackDialog = false
                    if (sakuraLanguageIssue.sourceUnsupported) {
                        sourceLang = "ja"
                    }
                    if (sakuraLanguageIssue.targetUnsupported) {
                        targetLang = SAKURA_TARGET_LANG_ZH_CN
                    }
                    translatorEngine = TranslatorEngine.LOCAL_SAKURA
                }) {
                    Text(stringResource(supportedLanguageActionLabel))
                }
            }
        )
    }

    var ocrLangIssue by remember { mutableStateOf<OcrLangIssue?>(null) }
    var langCheckPrimed by remember { mutableStateOf(false) }
    var lastCheckedLang by remember { mutableStateOf<String?>(null) }
    // dismissedFor 只在"本次会话内同一语言已被用户点过保持不变"时生效；用户切到别的语言再切回
    // 来就重新检查。
    var langDismissedFor by remember { mutableStateOf<String?>(null) }
    // 跟踪上次 OCR 端的完整状态。下次 LaunchedEffect 跑时和当前比对，判断这次"主要"是
    // 改了源语言还是改了 OCR 端，进而决定推荐方向：
    //  - 源语言变 → 推荐改 OCR（旧行为）
    //  - OCR 端变 → 推荐改源语言（修复"撤销用户操作"的 bug）
    var prevOcrEngine by remember { mutableStateOf(ocrEngine) }
    var prevPaddleModelVersion by remember { mutableStateOf(paddleModelVersion) }
    var prevBaiduEndpoint by remember { mutableStateOf(baiduEndpoint) }
    var prevBaiduLanguage by remember { mutableStateOf(baiduLanguage) }
    var prevTencentEndpoint by remember { mutableStateOf(tencentEndpoint) }
    var prevTencentLanguage by remember { mutableStateOf(tencentLanguage) }
    LaunchedEffect(
        sourceLang, ocrEngine, paddleModelVersion, autoOcr,
        baiduEndpoint, baiduLanguage,
        tencentEndpoint, tencentLanguage
    ) {
        timber.log.Timber.tag("OcrLangLink").i(
            "[trigger] sourceLang=%s ocrEngine=%s baiduEp=%s baiduLang=%s tencentEp=%s tencentLang=%s | primed=%s lastChecked=%s dismissedFor=%s",
            sourceLang, ocrEngine, baiduEndpoint, baiduLanguage,
            tencentEndpoint, tencentLanguage,
            langCheckPrimed, lastCheckedLang, langDismissedFor
        )
        // 首次跑（load 完成那一瞬间）跳过；只在用户真正改 state 时触发
        if (!langCheckPrimed) {
            langCheckPrimed = true
            lastCheckedLang = sourceLang
            prevOcrEngine = ocrEngine
            prevPaddleModelVersion = paddleModelVersion
            prevBaiduEndpoint = baiduEndpoint
            prevBaiduLanguage = baiduLanguage
            prevTencentEndpoint = tencentEndpoint
            prevTencentLanguage = tencentLanguage
            timber.log.Timber.tag("OcrLangLink").i(
                "[skip-prime] first run, set primed=true lastChecked=%s -> no dialog", sourceLang
            )
            return@LaunchedEffect
        }
        val sourceChanged = sourceLang != lastCheckedLang
        val ocrSideChanged = ocrEngine != prevOcrEngine ||
            paddleModelVersion != prevPaddleModelVersion ||
            baiduEndpoint != prevBaiduEndpoint || baiduLanguage != prevBaiduLanguage ||
            tencentEndpoint != prevTencentEndpoint || tencentLanguage != prevTencentLanguage
        timber.log.Timber.tag("OcrLangLink").i(
            "[direction] sourceChanged=%s ocrSideChanged=%s", sourceChanged, ocrSideChanged
        )
        // 源语言换成了别的值：清掉上次 dismissed，相当于"用户对新语言态度待定，需要重新提示"
        if (sourceChanged) {
            timber.log.Timber.tag("OcrLangLink").i(
                "[lang-changed] %s -> %s, clearing dismissedFor(was=%s)",
                lastCheckedLang, sourceLang, langDismissedFor
            )
            langDismissedFor = null
            lastCheckedLang = sourceLang
        }
        // 同步 prev（在所有 early return 之前，避免下次再误判同一次变化）
        prevOcrEngine = ocrEngine
        prevPaddleModelVersion = paddleModelVersion
        prevBaiduEndpoint = baiduEndpoint
        prevBaiduLanguage = baiduLanguage
        prevTencentEndpoint = tencentEndpoint
        prevTencentLanguage = tencentLanguage

        if (sourceLang.isBlank()) {
            ocrLangIssue = null
            timber.log.Timber.tag("OcrLangLink").i("[skip-blank] sourceLang is blank -> no dialog")
            return@LaunchedEffect
        }
        if (sourceLang == langDismissedFor) {
            timber.log.Timber.tag("OcrLangLink").i(
                "[skip-dismissed] sourceLang=%s already in dismissedFor -> no dialog", sourceLang
            )
            return@LaunchedEffect
        }
        val supported = if (ocrEngine == OcrEngineKind.ML_KIT_AUTO) {
            com.gameocr.app.ocr.OcrLanguageCapability.supports(buildSnapshot(), sourceLang)
        } else com.gameocr.app.ocr.OcrLanguageCapability.supports(
            engine = ocrEngine,
            sourceCode = sourceLang,
            baiduEndpoint = baiduEndpoint,
            tencentEndpoint = tencentEndpoint,
            baiduLanguage = baiduLanguage,
            tencentLanguage = tencentLanguage,
            paddleModelVersion = paddleModelVersion,
        )
        timber.log.Timber.tag("OcrLangLink").i(
            "[supports] engine=%s lang=%s -> %s", ocrEngine, sourceLang, supported
        )
        val preferredPaddle = com.gameocr.app.ocr.OcrLanguageCapability
            .preferredPaddleModelVersion(sourceLang)
        if (sourceChanged && preferredPaddle != null && ocrEngine != OcrEngineKind.ML_KIT_AUTO &&
            !(ocrEngine == OcrEngineKind.PADDLE_ONNX && paddleModelVersion == preferredPaddle)) {
            ocrLangIssue = viewModel.recommendOcr(buildSnapshot())?.let { OcrLangIssue.FixOcr(sourceLang, it) }
            return@LaunchedEffect
        }
        if (supported) {
            // supports=true 仍可能不是"最优"：云端 AUTO_DETECT / CHN_ENG / MIX 等通用模式
            // 对小语种识别准确率明显低于精确指定 language。如果用户刚改了 sourceLang 或
            // OCR 端，且枚举里有精确匹配项，弹"升级"建议——只是切云端内部 language，不换引擎。
            val better = com.gameocr.app.ocr.OcrLanguageCapability.betterOcrLanguageFor(
                sourceCode = sourceLang,
                engine = ocrEngine,
                baiduEndpoint = baiduEndpoint,
                baiduLanguage = baiduLanguage,
                tencentEndpoint = tencentEndpoint,
                tencentLanguage = tencentLanguage
            )
            if (better != null && (sourceChanged || ocrSideChanged)) {
                timber.log.Timber.tag("OcrLangLink").i(
                    "[upgrade] supports=true but better config available: %s", better
                )
                ocrLangIssue = OcrLangIssue.FixOcr(sourceLang, better)
                timber.log.Timber.tag("OcrLangLink").i(
                    "[dialog] SHOW for sourceLang=%s (upgrade)", sourceLang
                )
            } else {
                ocrLangIssue = null
                timber.log.Timber.tag("OcrLangLink").i("[skip-supported] -> no dialog")
            }
            return@LaunchedEffect
        }
        // 方向选择：用户刚动 OCR 端（且源语言没动）→ 优先反向推荐改源语言；反向无解
        // （OCR 端是通用模式如 CHN_ENG / MIX，没有单一对应 BCP-47）→ fallback 到 forward，
        // 避免静默——总比让用户摸不清当前配置识别不了源语言强。
        if (ocrSideChanged && !sourceChanged) {
            val targetSource = com.gameocr.app.ocr.OcrLanguageCapability.inferSourceFor(
                engine = ocrEngine,
                baiduLanguage = baiduLanguage,
                tencentLanguage = tencentLanguage
            )
            timber.log.Timber.tag("OcrLangLink").i(
                "[reverse-recommend] inferredSource=%s currentSource=%s", targetSource, sourceLang
            )
            if (targetSource != null && targetSource != sourceLang) {
                ocrLangIssue = OcrLangIssue.FixSource(sourceLang, targetSource)
                timber.log.Timber.tag("OcrLangLink").i(
                    "[dialog] SHOW for sourceLang=%s (reverse)", sourceLang
                )
                return@LaunchedEffect
            }
            // 反向失败 → fallthrough 到 forward 推荐（在下面统一处理）
            timber.log.Timber.tag("OcrLangLink").i(
                "[reverse-fallback] no inferred source, fallback to forward recommendation"
            )
        }
        val rec = viewModel.recommendOcr(buildSnapshot())
        timber.log.Timber.tag("OcrLangLink").i("[recommend] rec=%s", rec)
        ocrLangIssue = rec?.let { OcrLangIssue.FixOcr(sourceLang, it) }
        timber.log.Timber.tag("OcrLangLink").i(
            "[dialog] %s for sourceLang=%s (forward)",
            if (ocrLangIssue != null) "SHOW" else "skip(no-rec)", sourceLang
        )
    }
    ocrLangIssue?.let { issue ->
        val sourceName = com.gameocr.app.data.Languages.nameOf(context, issue.sourceCode)
        CatalystAlertDialog(
            onDismissRequest = {
                timber.log.Timber.tag("OcrLangLink").i(
                    "[dialog-dismiss-outside] mark dismissedFor=%s", issue.sourceCode
                )
                langDismissedFor = issue.sourceCode
                ocrLangIssue = null
            },
            title = { Text(stringResource(R.string.ocr_lang_issue_title)) },
            text = {
                when (issue) {
                    is OcrLangIssue.FixOcr -> {
                        // 三段式文案：keysMissing > tune（同引擎，仅改内部语种参数）> 默认（换引擎）
                        val rec = issue.recommendation
                        val recEngineLabel = stringResource(
                            rec.paddleModelVersion?.displayNameRes ?: ocrEngineLabelRes(rec.engine)
                        )
                        val tuneNewLabel: String = when {
                            rec.engine == OcrEngineKind.BAIDU && rec.baiduLanguage != null ->
                                stringResource(rec.baiduLanguage.displayNameRes)
                            rec.engine == OcrEngineKind.TENCENT && rec.tencentLanguage != null ->
                                stringResource(rec.tencentLanguage.displayNameRes)
                            else -> ""
                        }
                        val tuneOldLabel: String = when (rec.engine) {
                            OcrEngineKind.BAIDU -> stringResource(baiduLanguage.displayNameRes)
                            OcrEngineKind.TENCENT -> stringResource(tencentLanguage.displayNameRes)
                            else -> ""
                        }
                        val isTuneMode = !rec.keysMissing && rec.engine == ocrEngine && tuneNewLabel.isNotEmpty()
                        Text(
                            when {
                                rec.keysMissing -> stringResource(
                                    R.string.ocr_lang_issue_msg_keys_missing, sourceName, recEngineLabel
                                )
                                isTuneMode -> stringResource(
                                    R.string.ocr_lang_issue_msg_tune,
                                    sourceName, recEngineLabel, tuneOldLabel, tuneNewLabel
                                )
                                else -> stringResource(
                                    R.string.ocr_lang_issue_msg, sourceName, recEngineLabel
                                )
                            }
                        )
                    }
                    is OcrLangIssue.FixSource -> {
                        // 反向：用户改了 OCR 端，推荐改源语言去匹配
                        val engineLabel = stringResource(ocrEngineLabelRes(ocrEngine))
                        val ocrLangLabel: String = when (ocrEngine) {
                            OcrEngineKind.BAIDU -> stringResource(baiduLanguage.displayNameRes)
                            OcrEngineKind.TENCENT -> stringResource(tencentLanguage.displayNameRes)
                            // ML_KIT 单语种引擎：用引擎自身的 chip label 代替"识别语种"概念
                            else -> engineLabel
                        }
                        val recSourceName = com.gameocr.app.data.Languages.nameOf(
                            context, issue.recommendedSourceCode
                        )
                        Text(stringResource(
                            R.string.ocr_lang_issue_msg_source_tune,
                            engineLabel, ocrLangLabel, sourceName, recSourceName
                        ))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when (issue) {
                        is OcrLangIssue.FixOcr -> {
                            val rec = issue.recommendation
                            timber.log.Timber.tag("OcrLangLink").i(
                                "[dialog-apply-ocr] keysMissing=%s rec=%s", rec.keysMissing, rec
                            )
                            if (rec.keysMissing) {
                                ocrEngine = rec.engine
                                rec.baiduEndpoint?.let { baiduEndpoint = it }
                                rec.tencentEndpoint?.let { tencentEndpoint = it }
                                scope.launch {
                                    settingsSectionIndex(SectionKeys.OCR)?.let { index ->
                                        listState.animateScrollToItem(index)
                                    }
                                }
                            } else {
                                ocrEngine = rec.engine
                                rec.baiduEndpoint?.let { baiduEndpoint = it }
                                rec.baiduLanguage?.let { baiduLanguage = it }
                                rec.paddleModelVersion?.let { paddleModelVersion = it }
                                rec.tencentEndpoint?.let { tencentEndpoint = it }
                                rec.tencentLanguage?.let { tencentLanguage = it }
                            }
                        }
                        is OcrLangIssue.FixSource -> {
                            timber.log.Timber.tag("OcrLangLink").i(
                                "[dialog-apply-source] %s -> %s",
                                sourceLang, issue.recommendedSourceCode
                            )
                            sourceLang = issue.recommendedSourceCode
                        }
                    }
                    ocrLangIssue = null
                }) {
                    val keysMissing = (issue as? OcrLangIssue.FixOcr)?.recommendation?.keysMissing == true
                    Text(stringResource(
                        if (keysMissing) R.string.ocr_lang_issue_btn_setup
                        else R.string.ocr_lang_issue_btn_apply
                    ))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    timber.log.Timber.tag("OcrLangLink").i(
                        "[dialog-keep] mark dismissedFor=%s", issue.sourceCode
                    )
                    langDismissedFor = issue.sourceCode
                    ocrLangIssue = null
                }) { Text(stringResource(R.string.ocr_lang_issue_btn_keep)) }
            }
        )
    }

    LaunchedEffect(Unit) {
        val s = try { viewModel.loadForScreen() }
        catch (_: com.gameocr.app.data.SettingsSecretStorageException) {
            snackbarHostState.showSnackbar(context.getString(R.string.settings_storage_save_failed))
            return@LaunchedEffect
        }
        // suspend 操作必须在 Snapshot 块外做完
        val paddleStatusPlaceholder = context.getString(R.string.settings_paddle_status_checking)
        val mangaOcrStatusPlaceholder = context.getString(R.string.settings_manga_ocr_status_checking)
        val orientationModelStatusPlaceholder = context.getString(R.string.settings_orientation_model_status_checking)
        timber.log.Timber.tag("OcrLangLink").i(
            "[load] sourceLang=%s ocrEngine=%s baiduEp=%s baiduLang=%s tencentEp=%s tencentLang=%s",
            s.sourceLang, s.ocrEngine, s.baiduOcrEndpoint, s.baiduOcrLanguage,
            s.tencentOcrEndpoint, s.tencentOcrLanguage
        )
        // 关键性能：把 40+ state 写入封进同一个 mutable snapshot，原子 apply 后只触发
        // 一次 observer 通知，避免 Compose 在每个 state 变化时 schedule 一次 recomposition
        // / derivedStateOf 重算，进设置页那段"卡一下"主要来自这里。
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            baseUrl = s.baseUrl
            apiKey = s.apiKey
            model = s.model
            anthropicBaseUrl = s.anthropicBaseUrl
            anthropicApiKey = s.anthropicApiKey
            anthropicModel = s.anthropicModel
            prompt = s.promptTemplate
            openAiRequestOptions = s.openAiRequestOptions
            targetLang = s.targetLang
            sourceLang = s.sourceLang
            translatorEngine = if (isLocalLlmEngine(s.translatorEngine) && !localLlmDeviceCapable) {
                TranslatorEngine.OPENAI
            } else {
                s.translatorEngine
            }
            openAiProvider = s.openAiProvider
            localModelId = s.localModelId
            deeplKey = s.deeplApiKey
            youdaoAppKey = s.youdaoAppKey
            volcAk = s.volcAccessKeyId
            volcSk = s.volcSecretAccessKey
            volcRegion = s.volcRegion
            baiduFanyiAppId = s.baiduFanyiAppId
            baiduFanyiSecret = s.baiduFanyiSecretKey
            youdaoAppSecret = s.youdaoAppSecret
            deeplPro = s.deeplPro
            deeplProtocol = s.deeplProtocol
            deeplBaseUrl = s.deeplBaseUrl
            deeplBearerAuth = s.deeplBearerAuth
            deeplCustomToken = s.deeplCustomToken
            niuTransMode = s.niuTransMode
            niuTransApiKey = s.niuTransApiKey
            niuTransAppId = s.niuTransAppId
            niuTransTermLibraryId = s.niuTransTermLibraryId
            niuTransMemoryLibraryId = s.niuTransMemoryLibraryId
            textSize = s.overlayTextSizeSp.toFloat()
            overlayTextStyle = s.overlayTextStyle.normalized()
            alpha = s.overlayAlpha
            overlayFontFileName = s.overlayFontFileName
            overlayFontDisplayName = s.overlayFontDisplayName
            overlayFontEntries = OverlayFontPolicy.upsertImportedFont(
                s.overlayFonts,
                s.overlayFontFileName,
                s.overlayFontDisplayName
            )
            loopInterval = s.captureLoopIntervalMs.toString()
            loopTriggerMode = s.loopTriggerMode
            loopTextStableDurationMs = s.loopTextStableDurationMs
            loopCaptureVibrationEnabled = s.loopCaptureVibrationEnabled
        loopSkipSimilarFrames = s.loopSkipSimilarFrames
            loopFrameSimilarityThreshold = s.loopFrameSimilarityThreshold
            developerOptionsEnabled = s.developerOptionsEnabled
            performanceOverlayEnabled = s.performanceOverlayEnabled
            ocrScreenshotSavingEnabled = s.ocrScreenshotSavingEnabled
            disableTranslationCache = s.disableTranslationCache
            hideOcrNoTextHint = s.hideOcrNoTextHint
            shareEntireScreen = s.shareEntireScreen
            ocrRedBoxModeEnabled = s.ocrRedBoxModeEnabled
            ocrRedBoxShowSourceText = s.ocrRedBoxShowSourceText
            ocrRedBoxShowTranslation = s.ocrRedBoxShowTranslation
            streaming = s.streamingTranslate
            retryFailedTranslation = s.retryFailedTranslation
            loadPresetTts(s)
            ttsVoice = s.ttsVoice
            ttsEmotion = s.ttsEmotion
            ttsSpeed = s.ttsSpeed
            ttsPitch = s.ttsPitch
            ttsGainDb = s.ttsGainDb
            ttsHttpResponseMode = s.ttsHttpResponseMode
            ttsVolcengineResource = s.ttsVolcengineResource
            ttsVolcengineSpeaker = s.ttsVolcengineSpeaker
            ttsVolcengineModel = s.ttsVolcengineModel
            ttsVolcengineContext = s.ttsVolcengineContext
            ttsVolcenginePitch = s.ttsVolcenginePitch
            ttsVolcengineToneFidelity = s.ttsVolcengineToneFidelity
            ttsMiniMaxModel = s.ttsMiniMaxModel
            ttsMiniMaxVoice = s.ttsMiniMaxVoice
            ttsMiniMaxEmotion = s.ttsMiniMaxEmotion
            ttsMiniMaxSpeed = s.ttsMiniMaxSpeed
            ttsMiniMaxPitch = s.ttsMiniMaxPitch
            mimoDraft.model = s.ttsMimoModel
            mimoDraft.voice = s.ttsMimoVoice
            mimoDraft.instruction = s.ttsMimoInstruction
            mimoDraft.voiceDesignPrompt = s.ttsMimoVoiceDesignPrompt
            mimoDraft.voiceCloneInstruction = s.ttsMimoVoiceCloneInstruction
            mimoDraft.voiceSampleUri = s.ttsMimoVoiceSampleUri.ifBlank {
                MIMO_BUILTIN_VOICE_REFERENCE_1
            }
            ttsDeepSeekVoice = s.ttsDeepSeekVoice
            renderMode = s.renderMode
            floatingWindowContentMode = s.floatingWindowContentMode
            floatingWindowLocked = s.floatingWindowLocked
            floatingWindowAutoCloseSeconds = s.floatingWindowAutoCloseSeconds
            customBorderStyle = s.customBorderStyle
            placement = s.overlayPlacement
            overlayStyleMode = s.overlayStyleMode
            overlayTheme = s.overlayTheme
            customBg = s.customBgColor
            customFg = s.customFgColor
            customBorder = s.customBorderColor
            customBorderW = s.customBorderWidth.toFloat()
            selectionDraft.load(s)
            captureRegionBorderColor = s.captureRegionBorderColor
            captureRegionBorderWidth = s.captureRegionBorderWidthDp.toFloat()
            captureRegionBorderStyle = s.captureRegionBorderStyle
            offsetX = s.overlayOffsetX.toFloat()
            offsetY = s.overlayOffsetY.toFloat()
        ocrEngine = s.ocrEngine
        autoOcr = s.autoOcr
            baiduKey = s.baiduOcrApiKey
            baiduSecret = s.baiduOcrSecretKey
            baiduEndpoint = s.baiduOcrEndpoint
            baiduLanguage = s.baiduOcrLanguage
            umiOcrBaseUrl = s.umiOcrBaseUrl
            lunaOcrBaseUrl = s.lunaOcrBaseUrl
            paddleAiStudioToken = s.paddleAiStudioToken
            deepSeekToolsKey = s.deepSeekToolsApiKey
            tencentId = s.tencentSecretId
            tencentKey = s.tencentSecretKey
            tencentRegion = s.tencentRegion
            tencentEndpoint = s.tencentOcrEndpoint
            tencentLanguage = s.tencentOcrLanguage
            paddleModelVersion = s.paddleModelVersion
            llmMirrorChoice = s.localLlmMirror
            llmMirror = s.localLlmMirrorUrl
            // 不阻塞主线程：file.exists() + file.length() 走 IO Dispatcher。先给占位
            // 文字，IO 完成后再覆盖；进设置的瞬间不卡顿。
            paddleStatus = checkingPlaceholderIfUnresolved(paddleStatus, paddleStatusPlaceholder)
            mangaOcrStatus = checkingPlaceholderIfUnresolved(mangaOcrStatus, mangaOcrStatusPlaceholder)
            orientationModelStatus =
                checkingPlaceholderIfUnresolved(orientationModelStatus, orientationModelStatusPlaceholder)
            preUpscale = s.preprocess.upscale2x
            preInvert = s.preprocess.invert
            preBinarize = s.preprocess.binarize
            a11yVolume = s.a11yVolumeTrigger
            floatingSize = s.floatingButtonSizeDp.toFloat()
            floatingAlpha = normalizedFloatingButtonAlpha(s.floatingButtonAlpha)
            floatingSnapEdge = s.floatingButtonSnapToEdge
            floatingCompatibilityEnabled = s.floatingButtonAccessibilityOverlay
            floatingAutoDock = s.floatingButtonAutoDock
            floatingDockInset = s.floatingButtonDockInsetDp.toFloat()
            menuOrder = s.floatingMenuItemOrder
            arcMenuPageSize = s.arcMenuPageSize.toFloat()
            currentSkill = s.floatingButtonSkill
            gestureUi.load(s)
            floatingDraft.quickPanelEnabled = s.quickPanelEnabled
            inputTranslationDoubleAction = s.inputTranslationDoubleAction
            floatingWindowAutoHideWhenObstructing = s.floatingWindowAutoHideWhenObstructing
            dictionaryPrompt = s.dictionaryPrompt
            translationPresets = s.translationPresets
            activeTranslationPresetId = s.activeTranslationPresetId
            pinnedLanguages = s.pinnedLanguages
            mlKitRecentSources = mlKitRecentSourceLanguages(s.mlKitRecentSourceLanguages)
            allowWrap = s.overlayAllowWrap
            avoidCollision = s.overlayAvoidCollision
            apiTimeoutSec = s.apiTimeoutSeconds.toFloat()
            mergeAdjacent = s.mergeAdjacentBlocks
            mergeStrength = s.mergeStrength
            translationContextMode = s.translationContextMode
            textOrientAutoDetect = s.textOrientationAutoDetect
            captureContentOrientation = s.captureContentOrientation
            dbnetProb = s.dbnetProbThresh
            dbnetScore = s.dbnetBoxScoreThresh
            dbnetUnclip = s.dbnetUnclipRatio
            mangaOcrDbnetUnclip = s.mangaOcrDbnetUnclipRatio
            paddleDetectionProfile = s.paddleDetectionProfile
            manualTextOrient = s.manualTextOrientation
            resolveTranslationOutputSettings(
                s.translationOutputFollowRecognition,
                s.translationOutputLayout,
                s.translationOutputDirection,
            ).let { output ->
                translationOutputFollowRecognition = output.followRecognition
                translationOutputLayout = output.layout
                translationOutputDirection = output.direction
            }
            translationGlossaryEnabled = s.translationGlossaryEnabled
            foregroundAppDetectionMode = s.foregroundAppDetectionMode
            sendAppNameToTranslator = s.sendAppNameToTranslator
            cleartextHostsText = s.cleartextAllowedHosts.joinToString("\n")
            // Keep the complete repository value as the baseline. Rebuilding it while
            // initialSettings is still null would start from Settings defaults and lose fields
            // owned by services or other screens before the first export.
            initialSettings = s
        }
    }

    // paddleStatus 独立异步加载：file.exists() / file.length() 走 IO 线程，避免阻塞首帧。
    val settingsLoaded = initialSettings != null
    LaunchedEffect(settingsLoaded, translatorEngine, sourceLang, targetLang, mlKitModelRefreshVersion, mlKitModelDeleteRunning) {
        if (mlKitModelDeleteRunning) return@LaunchedEffect
        if (translatorEngine != TranslatorEngine.GOOGLE_ML_KIT ||
            mlKitModelDownloadState.pair?.let { it != (sourceLang to targetLang) } == true
        ) mlKitDownload.reset()
        if (!settingsLoaded || translatorEngine != TranslatorEngine.GOOGLE_ML_KIT) {
            mlKitModelStatePair = null
            mlKitModelsReady = null
            mlKitMissingModelsPrompt = null
            mlKitDownloadedLanguageModels = emptySet()
            return@LaunchedEffect
        }
        mlKitDownloadedLanguageModels = runCatching {
            viewModel.getDownloadedMlKitLanguageModels()
        }.getOrDefault(emptySet())
        if (
            sourceLang.isBlank() ||
            sourceLang.equals(Languages.AUTO.code, ignoreCase = true) ||
            targetLang.isBlank() ||
            targetLang.equals(Languages.AUTO.code, ignoreCase = true) ||
            !MlKitLanguagePolicy.isSupportedLanguageTag(sourceLang) ||
            !MlKitLanguagePolicy.isSupportedLanguageTag(targetLang)
        ) {
            mlKitModelStatePair = null
            mlKitModelsReady = null
            mlKitMissingModelsPrompt = null
            return@LaunchedEffect
        }
        val pair = sourceLang to targetLang
        mlKitModelStatePair = null
        mlKitModelsReady = null
        mlKitMissingModelsPrompt = null
        val missingResult = runCatching {
            viewModel.getMissingMlKitLanguageModels(pair.first, pair.second)
        }
        val missingLanguages = missingResult.getOrDefault(emptySet())
        mlKitModelsReady = missingResult.isSuccess && missingLanguages.isEmpty()
        mlKitModelStatePair = pair
        if (
            missingResult.isSuccess &&
            missingLanguages.isNotEmpty() &&
            mlKitModelPromptDismissedPair != pair
        ) {
            mlKitMissingModelsPrompt = MlKitMissingModelsPrompt(
                pair = pair,
                missingLanguages = missingLanguages,
            )
        }
    }
    LaunchedEffect(
        settingsLoaded,
        ttsEnabled,
        ttsProvider,
        targetLang,
        systemTtsVoiceRefreshRequest,
    ) {
        if (
            !settingsLoaded ||
            !shouldLoadSystemTtsVoices(ttsEnabled, ttsProvider == TtsProvider.SYSTEM)
        ) {
            return@LaunchedEffect
        }
        systemTtsVoicesLoading = true
        systemTtsVoicesError = null
        try {
            systemTtsVoices = viewModel.loadSystemTtsVoices(targetLang)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            systemTtsVoicesError = error.message ?: error.javaClass.simpleName
        } finally {
            systemTtsVoicesLoading = false
        }
    }
    val modelDownloadStateKey = modelDownloadWorkInfos.map { it.id to it.state }
    val modelDownloadStageKey = unfinishedModelDownloads.map { info ->
        ModelDownloadSpec.decode(
            info.progress.getString(
                com.gameocr.app.download.ModelDownloadWorker.KEY_CURRENT_SPEC
            ).orEmpty()
        ) to info.progress.getInt(
            com.gameocr.app.download.ModelDownloadWorker.KEY_BATCH_INDEX,
            0,
        )
    }
    val modelReadinessRequest = remember(
        translatorEngine, paddleModelVersion, translationPresets, initialSettings?.builtInMangaPresetDeleted,
    ) {
        settingsModelReadinessRequest(translatorEngine, paddleModelVersion, availableTranslationPresets())
    }
    LaunchedEffect(
        settingsLoaded, translatorEngine, paddleModelVersion, modelReadinessRequest,
        modelDownloadStateKey, modelDownloadStageKey,
    ) {
        if (!settingsLoaded) return@LaunchedEffect
        val checkedEngine = translatorEngine
        val checkedPaddleVersion = paddleModelVersion
        val checkedPresets = translationPresets
        val states = viewModel.loadModelStates(modelReadinessRequest)
        // Selection can change before Compose has cancelled the previous effect.
        if (translatorEngine != checkedEngine || paddleModelVersion != checkedPaddleVersion ||
            translationPresets != checkedPresets) return@LaunchedEffect
        val selectedLlm = localLlmModelKindFor(checkedEngine)?.let(states.llm::get)
        val selectedPaddle = states.paddle.getValue(checkedPaddleVersion)
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            selectedLlm?.let { llmModelStatus = it.status }
            llmModelReady = selectedLlm?.ready == true
            paddleStatus = selectedPaddle.status
            paddleModelReady = selectedPaddle.ready
            mangaOcrStatus = states.manga.status
            mangaOcrModelReady = states.manga.ready
            mangaOcrUpgradeAvailable = states.manga.upgradeAvailable
            orientationModelStatus = states.orientation.status
            orientationModelReady = states.orientation.ready
            presetLlmModelReady = states.llm.mapValues { it.value.ready }
            presetPaddleModelReady = states.paddle.mapValues { it.value.ready }
            presetMangaOcrModelReady = states.manga.ready
            presetOrientationModelReady = states.orientation.ready
        }
    }

    val closeSearch: () -> Unit = {
        searchActive = false
        searchQuery = ""
    }
    LaunchedEffect(overlayRenderingOpen, pendingOverlayRenderingSearchTarget) {
        val targetId = pendingOverlayRenderingSearchTarget ?: return@LaunchedEffect
        if (!overlayRenderingOpen) return@LaunchedEffect
        repeat(6) {
            withFrameNanos { }
            val requester = searchTargetRegistry.latest(targetId)
            if (requester != null) {
                requester.bringIntoView()
                pendingOverlayRenderingSearchTarget = null
                return@LaunchedEffect
            }
        }
        pendingOverlayRenderingSearchTarget = null
    }
    val overlayRenderingContent: @Composable () -> Unit = {
        SectionCard(
            title = stringResource(R.string.settings_overlay_rendering_title),
            onBoundsInWindow = { _, bottom -> overlaySectionBottomInWindow = bottom },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        overlayPreviewTopInWindow = coordinates.positionInWindow().y
                        overlayPreviewHeightPx = coordinates.size.height
                    }
            ) {
                OverlayPreviewCard(
                    renderMode = renderMode,
                    floatingWindowContentMode = floatingWindowContentMode,
                    floatingWindowLocked = floatingWindowLocked,
                    theme = overlayTheme,
                    customBg = customBg,
                    customFg = customFg,
                    customBorder = customBorder,
                    customBorderW = customBorderW,
                    customBorderStyle = customBorderStyle,
                    textSize = textSize,
                    alpha = alpha,
                    overlayTypeface = overlayFontTypeface,
                    textStyle = overlayTextStyle,
                )
            }

            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_OVERLAY_THEME) {
                Text(
                    stringResource(R.string.settings_overlay_theme_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EngineChip(overlayTheme, OverlayTheme.CLASSIC_DARK, stringResource(R.string.settings_theme_classic_dark)) { overlayTheme = it }
                    EngineChip(overlayTheme, OverlayTheme.AMBER_GOLD, stringResource(R.string.settings_theme_amber_gold)) { overlayTheme = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EngineChip(overlayTheme, OverlayTheme.PAPER_LIGHT, stringResource(R.string.settings_theme_paper_light)) { overlayTheme = it }
                    EngineChip(overlayTheme, OverlayTheme.FROST_GLASS, stringResource(R.string.settings_theme_frost_glass)) { overlayTheme = it }
                    EngineChip(overlayTheme, OverlayTheme.CUSTOM, stringResource(R.string.settings_theme_custom)) { overlayTheme = it }
                }
                if (overlayTheme == OverlayTheme.CUSTOM) {
                    CustomThemeEditor(
                        bg = customBg,
                        onBgChange = { customBg = it },
                        fg = customFg,
                        onFgChange = { customFg = it },
                        border = customBorder,
                        onBorderChange = { customBorder = it },
                        borderW = customBorderW,
                        onBorderWChange = { customBorderW = it },
                    )
                    Text(
                        stringResource(R.string.settings_floating_window_border_style_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    val customBorderOptions = listOf(
                        com.gameocr.app.data.BorderStyle.SOLID to R.string.settings_border_style_solid,
                        com.gameocr.app.data.BorderStyle.DASHED to R.string.settings_border_style_dashed,
                        com.gameocr.app.data.BorderStyle.DOTTED to R.string.settings_border_style_dotted,
                        com.gameocr.app.data.BorderStyle.DOUBLE to R.string.settings_border_style_double,
                        com.gameocr.app.data.BorderStyle.GROOVE to R.string.settings_border_style_groove,
                    )
                    SettingsChoiceRow(Modifier.fillMaxWidth()) {
                        customBorderOptions.forEach { (style, labelRes) ->
                            SettingsChoiceButton(
                                selected = customBorderStyle == style,
                                onClick = {
                                    customBorderStyle = style
                                },
                                label = { Text(stringResource(labelRes)) },
                            )
                        }
                    }
                }
            }

            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_OVERLAY_TEXT) {
                Text(
                    stringResource(R.string.settings_textsize_label_format, textSize.toInt()),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = textSize,
                    onValueChange = { textSize = it },
                    valueRange = 10f..28f,
                    steps = 17,
                )
                Text(
                    stringResource(R.string.settings_overlay_font_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                val defaultOverlayFontName = stringResource(R.string.settings_overlay_font_default)
                val overlayFontChipEntries = OverlayFontPolicy.upsertImportedFont(
                    overlayFontEntries,
                    overlayFontFileName,
                    overlayFontDisplayName,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    OverlayFontChip(
                        selected = overlayFontFileName.isBlank(),
                        onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { viewModel.resetOverlayFont() }
                                overlayFontFileName = ""
                                overlayFontDisplayName = ""
                                overlayFontTypeface = null
                                overlayFontMessage = context.getString(R.string.settings_overlay_font_reset_success)
                                overlayFontMessageIsError = false
                            }
                        },
                        label = defaultOverlayFontName,
                        onLongClick = {},
                    )
                    overlayFontChipEntries.forEach { font ->
                        OverlayFontChip(
                            selected = overlayFontFileName == font.fileName,
                            label = font.displayName,
                            onClick = {
                                scope.launch {
                                    val selected = withContext(Dispatchers.IO) {
                                        viewModel.selectOverlayFont(font.fileName, font.displayName)
                                    }
                                    if (selected) {
                                        overlayFontFileName = font.fileName
                                        overlayFontDisplayName = font.displayName
                                        overlayFontEntries = OverlayFontPolicy.upsertImportedFont(
                                            overlayFontEntries,
                                            font.fileName,
                                            font.displayName,
                                        )
                                        overlayFontTypeface = withContext(Dispatchers.IO) {
                                            viewModel.overlayTypefaceFor(font.fileName)
                                        }
                                        overlayFontMessage = null
                                        overlayFontMessageIsError = false
                                    } else {
                                        overlayFontMessage = context.getString(R.string.settings_overlay_font_error_invalid)
                                        overlayFontMessageIsError = true
                                    }
                                }
                            },
                            onLongClick = { pendingOverlayFontDelete = font },
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        overlayFontMessage = null
                        overlayFontImportLauncher.launch(OverlayFontPolicy.OPEN_DOCUMENT_MIME_TYPES)
                    }
                ) {
                    Text(stringResource(R.string.settings_overlay_font_import))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 20.dp)
                ) {
                    overlayFontMessage?.let { message ->
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overlayFontMessageIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
                OverlayTextStyleEditor(
                    style = overlayTextStyle,
                    onChange = { overlayTextStyle = it.normalized() },
                )
                Text(
                    stringResource(R.string.settings_alpha_label_format, (alpha * 100).toInt()),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(value = alpha, onValueChange = { alpha = it }, valueRange = 0.3f..1f)
            }
        }
    }

    val modelDownloadFeedback: @Composable (Boolean) -> Unit = { textOnly ->
        if (activeModelDownloads.isNotEmpty() || unresolvedModelDownloadFailure != null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = if (textOnly) 0.dp else 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                activeModelDownloads.forEach { download ->
                    androidx.compose.runtime.key(download.id) {
                        ModelDownloadProgressCard(
                            textOnly = textOnly,
                            requestKey = download.id.toString(),
                            label = download.spec?.let { modelDownloadSpecDisplayName(context, it) }
                                ?: context.getString(R.string.model_download_in_app_title),
                            status = download.status
                                .ifBlank { context.getString(R.string.model_download_waiting) },
                            downloaded = download.downloaded,
                            total = download.total,
                            bytesPerSecond = download.bytesPerSecond,
                            active = download.active,
                            onCancel = {
                                viewModel.cancelModelDownload(download.id)
                            },
                        )
                    }
                }
                unresolvedModelDownloadFailure?.let { failure ->
                    ModelDownloadFailureCard(
                        failure = failure,
                        onRetry = {
                            val modelLabel = failure.specs.joinToString(", ") {
                                modelDownloadSpecDisplayName(context, it)
                            }
                            requestModelDownload(modelLabel) {
                                if (textOnly) autoOcrDownloadComplete = false
                                scope.launch {
                                    try {
                                        viewModel.downloadModelsIndependently(
                                            specs = failure.specs,
                                            onProgress = {},
                                            ownerPresetId = failure.ownerPresetId,
                                        )
                                        if (textOnly) autoOcrDownloadComplete = showAutoOcrSettings
                                    } catch (t: Throwable) {
                                        Timber.w(t, "Retry model download failed")
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
    }


    LaunchedEffect(translatorEngine, localModelId, showModelManagement, quickLocalModelsRevision, initialSettings != null) {
        if (initialSettings == null) return@LaunchedEffect
        try {
            selectedLocalModel = null
            selectedLocalModel = viewModel.selectedLocalModel(buildSnapshot())
            // The draft must not save an import that was deleted in the model manager.
            if (translatorEngine == TranslatorEngine.LOCAL_GGUF && localModelId != null &&
                selectedLocalModel == null) localModelId = null
            quickLocalModels = viewModel.quickLocalModels(buildSnapshot())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.e(error, "Failed to refresh local model shortcuts")
            snackbarHostState.showSnackbar(settingsWriteErrorMessage(context, error))
        }
    }
    if (showModelManagement) {
        ModelManagementScreen(
            initialDetailsId = modelManagementDetailsId,
            openInitialization = openModelInitialization,
            onBack = {
                showModelManagement = false
                modelManagementDetailsId = null
                openModelInitialization = false
            },
            onModelSelected = { saved ->
                // Only explicit model selection changes the outer draft; inspecting the list does not.
                localModelId = saved.localModelId
                initialSettings = initialSettings?.copy(
                    translatorEngine = saved.translatorEngine,
                    localModelId = saved.localModelId,
                )
                selectTranslatorEngine(saved.translatorEngine)
                if (saved.translatorEngine == TranslatorEngine.LOCAL_SAKURA &&
                    !supportsSakuraLanguagePair(sourceLang, targetLang)) {
                    showModelManagement = false
                    modelManagementDetailsId = null
                    openModelInitialization = false
                }
            },
        )
        return
    }
    // Keep the settings draft and load effects mounted while this full-screen subpage is open.
    if (showAutoOcrSettings) {
        DisposableEffect(Unit) {
            onDispose {
                autoOcrDownloadComplete = false
                mlKitOcrDownload.clearFinished()
            }
        }
        AutoOcrSettingsScreen(
            settings = buildSnapshot(),
            loadAvailable = viewModel::availableAutoOcrRoutes,
            availabilityRevision = Triple(modelDownloadWorkInfos.map { it.id to it.state }, autoOcrModelRefresh, mlKitOcrDownloadState),
            activeModels = activeModelDownloadBySpec.keys,
            activeModules = if (mlKitOcrDownloading) OcrEngineCatalog.downloadable else emptySet(),
            downloadBusy = modelDownloadBusy || autoOcrDownloadPending || mlKitOcrDownloading,
            downloadStatus = {
                MlKitOcrDownloadFeedback(mlKitOcrDownloadState) { mlKitOcrDownload.cancel(mlKitOcrDownloadState.requestId) }
                modelDownloadFeedback(true)
                if (autoOcrDownloadComplete && activeModelDownloads.isEmpty() && !autoOcrDownloadPending) {
                    Text(
                        stringResource(R.string.settings_auto_ocr_download_complete),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            onDownload = { route ->
                if (route.engine in OcrEngineCatalog.downloadable) mlKitOcrDownload.start(apiTimeoutSec.toInt())
                val spec = autoOcrModelSpec(route)
                if (spec != null && !modelDownloadBusy && !autoOcrDownloadPending) {
                    requestModelDownload(modelDownloadSpecDisplayName(context, spec)) {
                        autoOcrDownloadPending = true
                        autoOcrDownloadComplete = false
                        scope.launch {
                            try {
                                viewModel.downloadModels(listOf(spec), onProgress = {})
                                autoOcrDownloadComplete = showAutoOcrSettings
                            } catch (t: Throwable) {
                                if (t is CancellationException) throw t
                                Timber.w(t, "Automatic OCR model download failed")
                            } finally {
                                autoOcrDownloadPending = false
                                autoOcrModelRefresh++
                            }
                        }
                    }
                }
            },
            onChange = ::autoSaveAutoOcrSettings,
            onBack = { showAutoOcrSettings = false },
            snackbarHostState = snackbarHostState,
        )
        return
    }

    val floatingAppearanceContent: @Composable () -> Unit = {
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_floating_size) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.settings_floating_size_format, floatingSize.toInt()), style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = floatingSize,
                    onValueChange = { floatingSize = it },
                    onValueChangeFinished = ::autoSaveFloatingButtonSettings,
                    valueRange = 32f..96f,
                    steps = (96 - 32) / 4 - 1
                )
                }
                }

                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_floating_alpha) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_alpha_label_format, (floatingAlpha * 100).roundToInt()),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = floatingAlpha,
                    onValueChange = { floatingAlpha = it },
                    onValueChangeFinished = ::autoSaveFloatingButtonSettings,
                    valueRange = 0.1f..1f,
                )
                }
                }


    }
    val floatingDockContent: @Composable () -> Unit = {
        SectionCard(title = null) {
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_floating_snap) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchRow(stringResource(R.string.settings_floating_snap_edge_label), floatingSnapEdge) {
                    floatingSnapEdge = it
                }
                Text(
                    stringResource(R.string.settings_floating_snap_edge_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                }
                }

                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_floating_auto_dock) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchRow(
                    stringResource(R.string.settings_floating_auto_dock_label),
                    floatingAutoDock,
                    enabled = floatingSnapEdge
                ) {
                    floatingAutoDock = it
                }
                Text(
                    stringResource(R.string.settings_floating_auto_dock_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alpha(if (floatingSnapEdge) 1f else 0.4f)
                )
                }
                }

                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_floating_dock_inset) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_floating_dock_inset_format, floatingDockInset.toInt()),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.alpha(if (floatingSnapEdge) 1f else 0.4f)
                )
                Slider(
                    value = floatingDockInset,
                    onValueChange = { floatingDockInset = it },
                    onValueChangeFinished = ::autoSaveFloatingButtonSettings,
                    valueRange = 0f..40f,
                    steps = 39,
                    enabled = floatingSnapEdge
                )
                OutlinedButton(
                    onClick = { insetPreviewActive = !insetPreviewActive },
                    enabled = floatingSnapEdge,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(
                        if (insetPreviewActive) R.string.settings_floating_dock_inset_preview_stop
                        else R.string.settings_floating_dock_inset_preview_start
                    ))
                }
                Text(
                    stringResource(R.string.settings_floating_dock_inset_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alpha(if (floatingSnapEdge) 1f else 0.4f)
                )
                }
                }
        }
    }
    val floatingMenuContent: @Composable () -> Unit = {
            SectionCard(
                title = stringResource(R.string.settings_section_arc_menu),
            ) {
                Text(
                    stringResource(R.string.settings_arc_menu_page_size, arcMenuPageSize.toInt()),
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = arcMenuPageSize,
                    onValueChange = { arcMenuPageSize = it.roundToInt().coerceIn(
                        FloatingMenu.MIN_PAGE_SIZE,
                        FloatingMenu.MAX_PAGE_SIZE
                    ).toFloat() },
                    onValueChangeFinished = {
                        val size = arcMenuPageSize.toInt()
                        launchSettingsWrite {
                            viewModel.saveArcMenuPageSize(size)
                            initialSettings = initialSettings?.copy(arcMenuPageSize = size)
                        }
                    },
                    valueRange = FloatingMenu.MIN_PAGE_SIZE.toFloat()..FloatingMenu.MAX_PAGE_SIZE.toFloat(),
                    steps = FloatingMenu.MAX_PAGE_SIZE - FloatingMenu.MIN_PAGE_SIZE - 1
                )
                Text(
                    stringResource(R.string.settings_arc_menu_page_size_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(
                        R.string.settings_arc_menu_order_desc,
                        arcMenuPageSize.toInt()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ArcMenuOrderEditor(
                    order = menuOrder,
                    currentSkill = currentSkill,
                    onReorder = { next ->
                        menuOrder = next
                        launchSettingsWrite {
                            viewModel.saveArcMenuOrder(next)
                            initialSettings = initialSettings?.copy(floatingMenuItemOrder = next)
                        }
                    }
                )
            }

    }
    val quickPanelEnabled = floatingDraft.quickPanelEnabled
    var savingQuickPanelModes by remember { mutableStateOf(false) }
    val floatingSettingsLoaded = initialSettings != null
    LaunchedEffect(floatingSettingsPage, quickPanelEnabled, floatingSettingsLoaded) {
        val page = floatingSettingsPage
        if (floatingSettingsLoaded && page != null && !canOpenFloatingSettingsPage(page, quickPanelEnabled)) {
            closeFloatingSettings()
        }
    }
    LaunchedEffect(floatingSettingsPage, pendingFloatingSearchTarget) {
        val target = pendingFloatingSearchTarget ?: return@LaunchedEffect
        if (floatingSettingsPage == null) return@LaunchedEffect
        repeat(6) {
            withFrameNanos { }
            searchTargetRegistry.latest(target)?.let { requester ->
                requester.bringIntoView()
                pendingFloatingSearchTarget = null
                return@LaunchedEffect
            }
        }
        pendingFloatingSearchTarget = null
    }
    floatingSettingsPage?.let { page ->
        FloatingSettingsDetail(page, snackbarHostState, closeFloatingSettings) {
            when (page) {
                FloatingSettingsPage.DOCKING -> floatingDockContent()
                FloatingSettingsPage.MENU -> if (!quickPanelEnabled) floatingMenuContent()
                FloatingSettingsPage.QUICK_PANEL -> if (quickPanelEnabled) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_quick_panel_title) {
                        QuickPanelOrderPreview(
                            currentSkill = currentSkill,
                            slots = com.gameocr.app.data.QuickPanelModes.normalize(initialSettings?.quickPanelModeSlots),
                            enabled = !savingQuickPanelModes,
                            onSlotsChange = { next ->
                                if (!savingQuickPanelModes) {
                                    savingQuickPanelModes = true
                                    val save = viewModel.saveQuickPanelModeSlots(next)
                                    launchSettingsWrite {
                                        try {
                                            val saved = save.await()
                                            initialSettings = initialSettings?.copy(quickPanelModeSlots = saved)
                                        } finally {
                                            savingQuickPanelModes = false
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
                FloatingSettingsPage.WAKE, FloatingSettingsPage.BINDINGS -> {
                    SettingsSearchTarget(searchTargetRegistry, R.string.gesture_mode, page.titleRes) {
                        GestureSettingsSection(
                            page = page, scope = scope, state = gestureUi, viewModel = viewModel,
                            onSaved = { update -> initialSettings = initialSettings?.let(update) },
                        )
                    }
                }
            }
        }
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (searchActive) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.settings_search_placeholder)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.background,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.background,
                                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                                    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant
                                )
                            )
                            LaunchedEffect(Unit) { searchFocusRequester.requestFocus() }
                        } else {
                            Text(
                                stringResource(
                                    if (overlayRenderingOpen) {
                                        R.string.settings_overlay_rendering_title
                                    } else {
                                        R.string.settings_title
                                    }
                                )
                            )
                        }
                    },
                    navigationIcon = {
                        val navigateBack = {
                            when {
                                overlayRenderingOpen -> overlayRenderingOpen = false
                                else -> tryBack()
                            }
                        }
                        IconButton(onClick = if (searchActive) closeSearch else navigateBack) {
                            Icon(
                                if (searchActive) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(
                                    if (searchActive) R.string.settings_search_close else R.string.common_back
                                )
                            )
                        }
                    },
                    actions = {
                        if (!searchActive && !overlayRenderingOpen) {
                            IconButton(onClick = { searchActive = true }) {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = stringResource(R.string.settings_search_btn)
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background
                    )
                )
                modelDownloadFeedback(false)
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    // 防护：load 完成前 state 是默认占位值，此时保存会把空字符串 / 默认 enum
                    // 写入 DataStore，覆盖用户实际数据。LaunchedEffect 完成（~13ms）才把
                    // initialSettings 设值，那之后才允许保存。
                    if (initialSettings == null || !cleartextHostsValidation.isValid) {
                        return@ExtendedFloatingActionButton
                    }
                    launchSettingsWrite {
                        doSave()
                        if (overlayRenderingOpen) overlayRenderingOpen = false else onBack()
                    }
                },
                icon = { Icon(Icons.Default.Save, contentDescription = null) },
                text = { Text(stringResource(if (dirty) R.string.settings_save_btn else R.string.settings_saved_btn)) },
                containerColor = if (cleartextHostsValidation.isValid) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                contentColor = if (cleartextHostsValidation.isValid) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    ) { inner ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .onGloballyPositioned { coordinates ->
                    settingsViewportTopInWindow = coordinates.positionInWindow().y
                }
        ) {
            if (overlayRenderingOpen) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "overlay_rendering") { overlayRenderingContent() }
                    item(key = "overlay_rendering_bottom_spacer") {
                        Box(modifier = Modifier.size(80.dp))
                    }
                }
            } else {
            // 直接 inflate Column——不显示 spinner，避免"按下设置 → spinner → UI"那段空白卡顿感。
            // state 默认值（空字符串 / 默认 enum）会先短暂显示，LaunchedEffect 在 ~13ms 内 Snapshot
            // 原子更新所有 state 到实际保存值——肉眼几乎不察觉闪烁。代价：用户在 initialSettings
            // 还是 null 时点保存按钮会用默认值覆盖数据，所以下面 FAB 加了 enabled 防护。
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            // —— 通用 ——
            item(key = SectionKeys.GENERAL) {
                SectionCard(title = null) {
                    SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_APP_LANGUAGE) {
                        Text(
                            text = stringResource(R.string.settings_section_app_lang),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        AppLanguageSelector()
                    }
                    HorizontalDivider()
                    SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_THEME_MODE) {
                        Text(
                            text = stringResource(R.string.settings_section_theme_mode),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        ThemeModeSelector(themeMode) { themeMode = it }
                    }
                }
            }

            item(key = SectionKeys.PRESETS) {
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_PRESETS) {
                    translationPresetSection()
                }
            }

            // —— 翻译引擎 ——
            item(key = SectionKeys.TRANSLATE) {
            SectionCard(title = stringResource(R.string.settings_section_translator)) {
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_TRANSLATOR_ENGINE) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // All on-device shortcuts share one wrapping group and keep their own More action.
                Text(
                    stringResource(R.string.settings_translator_group_on_device),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val quickMlKitSources = mlKitRecentSourceLanguages(
                    stored = mlKitRecentSources,
                    selected = sourceLang.takeIf {
                        translatorEngine == TranslatorEngine.GOOGLE_ML_KIT
                    },
                )
                val downloadedMlKitPickerCodes = mlKitDownloadedPickerLanguageCodes(
                    mlKitDownloadedLanguageModels
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    quickMlKitSources.forEach { languageTag ->
                        val defaultOption = MlKitQuickSourceLanguage.fromLanguageTag(languageTag)
                        FilterChip(
                            selected = translatorEngine == TranslatorEngine.GOOGLE_ML_KIT &&
                                mlKitLanguageTagsMatch(languageTag, sourceLang),
                            onClick = { selectMlKitSourceLanguage(languageTag) },
                            label = {
                                Text(
                                    defaultOption?.let { stringResource(it.labelRes) }
                                        ?: Languages.nameOf(context, languageTag)
                                )
                            },
                        )
                    }
                    MoreOptionsChip(
                        label = stringResource(R.string.settings_on_device_more_languages),
                        onClick = {
                            showMlKitMoreLanguages = true
                            scope.launch {
                                mlKitDownloadedLanguageModels = runCatching {
                                    viewModel.getDownloadedMlKitLanguageModels()
                                }.getOrDefault(mlKitDownloadedLanguageModels)
                            }
                        },
                    )
                    quickLocalModels.forEach { entry ->
                        FilterChip(
                            selected = selectedLocalModelId(buildSnapshot()) == entry.id,
                            enabled = localLlmDeviceCapable,
                            onClick = {
                                if (entry.installed) {
                                    val selected = modelManagementSelectionSettings(buildSnapshot(), entry.kind, entry.id)
                                    localModelId = selected.localModelId
                                    selectTranslatorEngine(selected.translatorEngine)
                                    scope.launch {
                                        try {
                                            viewModel.rememberLocalModel(entry.id)
                                            quickLocalModelsRevision++
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (error: Exception) {
                                            Timber.e(error, "Failed to remember local model shortcut")
                                            snackbarHostState.showSnackbar(settingsWriteErrorMessage(context, error))
                                        }
                                    }
                                } else showModelManagement = true
                            },
                            label = { Text(modelManagerDisplayName(entry)) },
                        )
                    }
                    MoreOptionsChip(
                        label = stringResource(R.string.model_manager_title),
                        enabled = localLlmDeviceCapable,
                        onClick = { showModelManagement = true },
                    )
                }
                // Every per-model parameter lives on the model's own page; this row is only a shortcut.
                val parameterModel = selectedLocalModel?.takeIf {
                    isLocalLlmEngine(translatorEngine) && localLlmDeviceCapable &&
                        it.id == selectedLocalModelId(buildSnapshot())
                }
                if (parameterModel != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) {
                                modelManagementDetailsId = parameterModel.id
                                showModelManagement = true
                            }
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_local_model_parameters,
                                modelManagerDisplayName(parameterModel)),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (showMlKitMoreLanguages) {
                    LanguagePickerSheet(
                        currentCode = sourceLang,
                        pinned = pinnedLanguages,
                        allowAuto = false,
                        allowedLanguageCodes = mlKitLanguagePickerCodes,
                        priorityCodes = downloadedMlKitPickerCodes,
                        badgedLanguageCodes = downloadedMlKitPickerCodes.toSet(),
                        badgeLabel = stringResource(R.string.settings_mlkit_model_downloaded_short),
                        unbadgedStatusLabel = stringResource(R.string.settings_mlkit_model_download_short),
                        disabledLanguageCodes = setOf(targetLang),
                        disabledStatusLabel = stringResource(R.string.lang_picker_already_target),
                        onDisabledSelect = {
                            pendingLanguageSwapOrigin = LanguageSwapRequestOrigin.SOURCE_PICKER
                            showMlKitMoreLanguages = false
                        },
                        onSelect = { languageTag ->
                            selectMlKitSourceLanguage(languageTag)
                            showMlKitMoreLanguages = false
                        },
                        onTogglePin = null,
                        onDismiss = { showMlKitMoreLanguages = false },
                    )
                }
                Text(
                    stringResource(R.string.settings_translator_group_cloud_llm),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EngineChip(
                        translatorEngine,
                        TranslatorEngine.OPENAI,
                        stringResource(R.string.settings_engine_openai_llm),
                        selected = translatorEngine == TranslatorEngine.OPENAI && !bilibiliSelected,
                    ) { selectTranslatorEngine(it) }
                    EngineChip(translatorEngine, TranslatorEngine.ANTHROPIC, stringResource(R.string.settings_engine_anthropic_llm)) { selectTranslatorEngine(it) }
                }
                Text(
                    stringResource(R.string.settings_translator_group_cloud),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EngineChip(translatorEngine, TranslatorEngine.DEEPL, stringResource(R.string.settings_engine_deepl)) { selectTranslatorEngine(it) }
                    EngineChip(translatorEngine, TranslatorEngine.NIUTRANS, stringResource(R.string.settings_engine_niutrans)) { selectTranslatorEngine(it) }
                    EngineChip(translatorEngine, TranslatorEngine.GOOGLE, stringResource(R.string.settings_engine_google)) { selectTranslatorEngine(it) }
                    EngineChip(
                        translatorEngine,
                        TranslatorEngine.OPENAI,
                        stringResource(R.string.settings_engine_bilibili_index),
                        selected = bilibiliSelected,
                    ) {
                        translatorEngine = it
                        openAiProvider = OpenAiProvider.BILIBILI
                    }
                    EngineChip(translatorEngine, TranslatorEngine.VOLC, stringResource(R.string.settings_engine_volc)) { selectTranslatorEngine(it) }
                    EngineChip(translatorEngine, TranslatorEngine.BAIDU_FANYI, stringResource(R.string.settings_engine_baidu_fanyi)) { selectTranslatorEngine(it) }
                    EngineChip(translatorEngine, TranslatorEngine.TENCENT, stringResource(R.string.settings_engine_tencent)) { selectTranslatorEngine(it) }
                    EngineChip(translatorEngine, TranslatorEngine.YOUDAO_PICTRANS, stringResource(R.string.settings_engine_youdao_pictrans)) { selectTranslatorEngine(it) }
                }

                if (translatorEngine == TranslatorEngine.OPENAI && !bilibiliSelected) {
                    SettingsSearchTarget(
                        searchTargetRegistry,
                        R.string.settings_search_item_base_url,
                        R.string.settings_search_item_api_key,
                        R.string.settings_search_item_model_name,
                    ) {
                    OutlinedTextField(
                        value = baseUrl, onValueChange = { baseUrl = it },
                        label = { Text(stringResource(R.string.settings_base_url)) },
                        placeholder = { Text(stringResource(R.string.settings_base_url_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    SecretTextField(
                        value = apiKey, onValueChange = { apiKey = it },
                        label = stringResource(R.string.settings_api_key),
                        placeholder = stringResource(R.string.settings_api_key_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = model, onValueChange = { model = it },
                        label = { Text(stringResource(R.string.settings_model)) },
                        placeholder = { Text(stringResource(R.string.settings_model_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    // 测试连接成功时，下面这块允许从拉到的 model 列表里选一个回填到 model 字段。
                    TranslatorModelPicker(fetchedModels) { model = it }
                    }
                } else if (translatorEngine == TranslatorEngine.ANTHROPIC) {
                    SettingsSearchTarget(
                        searchTargetRegistry,
                        R.string.settings_search_item_anthropic_base_url,
                        R.string.settings_search_item_anthropic_api_key,
                        R.string.settings_search_item_anthropic_model,
                    ) {
                    OutlinedTextField(
                        value = anthropicBaseUrl,
                        onValueChange = { anthropicBaseUrl = it },
                        label = { Text(stringResource(R.string.settings_base_url)) },
                        placeholder = { Text(stringResource(R.string.settings_anthropic_base_url_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    SecretTextField(
                        value = anthropicApiKey,
                        onValueChange = { anthropicApiKey = it },
                        label = stringResource(R.string.settings_api_key),
                        placeholder = stringResource(R.string.settings_anthropic_api_key_placeholder),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = anthropicModel,
                        onValueChange = { anthropicModel = it },
                        label = { Text(stringResource(R.string.settings_model)) },
                        placeholder = { Text(stringResource(R.string.settings_anthropic_model_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Text(
                        stringResource(R.string.settings_anthropic_compatibility_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TranslatorModelPicker(fetchedModels) { anthropicModel = it }
                    }
                } else if (translatorEngine == TranslatorEngine.DEEPL) {
                    SettingsSearchTarget(
                        searchTargetRegistry,
                        R.string.settings_search_item_deepl_api_key,
                        R.string.settings_search_item_deepl_pro,
                        R.string.settings_search_item_deepl_advanced,
                    ) {
                    SecretTextField(
                        value = deeplKey, onValueChange = { deeplKey = it },
                        label = stringResource(R.string.settings_deepl_api_key),
                        placeholder = stringResource(R.string.settings_deepl_key_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SwitchRow(
                        stringResource(R.string.settings_deepl_use_pro),
                        deeplPro,
                        // OFFICIAL / AUTO 协议都会走官方端点（AUTO 用作 fallback），Pro 都生效；纯 DEEPLX 协议下 Pro 无意义
                        enabled = deeplProtocol != com.gameocr.app.data.DeeplProtocol.DEEPLX
                    ) { deeplPro = it }
                    Text(
                        stringResource(R.string.settings_deepl_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // —— 高级（自架 / deeplx）——
                    // 折叠掉避免吓到只用官方 DeepL 的用户；展开有自定义 URL + Bearer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { deeplAdvancedExpanded = !deeplAdvancedExpanded }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            (if (deeplAdvancedExpanded) "▼ " else "▶ ") +
                                stringResource(R.string.settings_deepl_advanced_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (deeplAdvancedExpanded) {
                        Text(
                            stringResource(R.string.settings_deepl_protocol_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EngineChip(deeplProtocol, com.gameocr.app.data.DeeplProtocol.OFFICIAL,
                                stringResource(R.string.settings_deepl_protocol_official)) { deeplProtocol = it }
                            EngineChip(deeplProtocol, com.gameocr.app.data.DeeplProtocol.DEEPLX,
                                stringResource(R.string.settings_deepl_protocol_deeplx)) { deeplProtocol = it }
                            EngineChip(deeplProtocol, com.gameocr.app.data.DeeplProtocol.AUTO,
                                stringResource(R.string.settings_deepl_protocol_auto)) { deeplProtocol = it }
                        }
                        Text(
                            stringResource(when (deeplProtocol) {
                                com.gameocr.app.data.DeeplProtocol.OFFICIAL -> R.string.settings_deepl_protocol_official_hint
                                com.gameocr.app.data.DeeplProtocol.DEEPLX -> R.string.settings_deepl_protocol_deeplx_hint
                                com.gameocr.app.data.DeeplProtocol.AUTO -> R.string.settings_deepl_protocol_auto_hint
                            }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = deeplBaseUrl,
                            onValueChange = { deeplBaseUrl = it },
                            label = { Text(stringResource(R.string.settings_deepl_base_url)) },
                            placeholder = { Text(stringResource(R.string.settings_deepl_base_url_placeholder)) },
                            modifier = Modifier.fillMaxWidth(), singleLine = true
                        )
                        Text(
                            stringResource(R.string.settings_deepl_base_url_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SecretTextField(
                            value = deeplCustomToken,
                            onValueChange = { deeplCustomToken = it },
                            label = stringResource(R.string.settings_deepl_custom_token),
                            placeholder = stringResource(R.string.settings_deepl_custom_token_placeholder),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            stringResource(R.string.settings_deepl_custom_token_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SwitchRow(
                            stringResource(R.string.settings_deepl_bearer_label),
                            deeplBearerAuth,
                            // DEEPLX / AUTO 都用 customToken，Bearer 才有意义；OFFICIAL 不读
                            enabled = deeplProtocol != com.gameocr.app.data.DeeplProtocol.OFFICIAL
                        ) { deeplBearerAuth = it }
                        Text(
                            stringResource(R.string.settings_deepl_bearer_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.alpha(
                                if (deeplProtocol != com.gameocr.app.data.DeeplProtocol.OFFICIAL) 1f else 0.4f
                            )
                        )
                    }
                    }
                } else if (translatorEngine == TranslatorEngine.NIUTRANS) {
                    SettingsSearchTarget(
                        searchTargetRegistry,
                        R.string.settings_search_item_niutrans,
                    ) {
                        Text(
                            stringResource(R.string.settings_niutrans_mode),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        val niuTransModes = listOf(
                            com.gameocr.app.data.NiuTransMode.FLASH to
                                R.string.settings_niutrans_flash,
                            com.gameocr.app.data.NiuTransMode.PRO to
                                R.string.settings_niutrans_pro,
                        )
                        SettingsChoiceRow(modifier = Modifier.fillMaxWidth()) {
                            niuTransModes.forEachIndexed { index, (mode, labelRes) ->
                                SettingsChoiceButton(
                                    selected = niuTransMode == mode,
                                    onClick = {
                                        if (niuTransMode != mode) {
                                            niuTransMode = mode
                                        }
                                    },
                                    label = { Text(stringResource(labelRes)) },
                                )
                            }
                        }
                        SecretTextField(
                            value = niuTransApiKey,
                            onValueChange = { niuTransApiKey = it },
                            label = stringResource(R.string.settings_niutrans_api_key),
                            placeholder = stringResource(R.string.settings_niutrans_api_key),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (niuTransMode == com.gameocr.app.data.NiuTransMode.FLASH) {
                            SecretTextField(
                                value = niuTransAppId,
                                onValueChange = { niuTransAppId = it },
                                label = stringResource(R.string.settings_niutrans_app_id),
                                placeholder = stringResource(R.string.settings_niutrans_app_id),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Text(
                            stringResource(R.string.settings_niutrans_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { niuTransAdvancedExpanded = !niuTransAdvancedExpanded }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                (if (niuTransAdvancedExpanded) "▼ " else "▶ ") +
                                    stringResource(R.string.settings_niutrans_advanced),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (niuTransAdvancedExpanded) {
                            OutlinedTextField(
                                value = niuTransTermLibraryId,
                                onValueChange = { niuTransTermLibraryId = it },
                                label = { Text(stringResource(R.string.settings_niutrans_term_library_id)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                            OutlinedTextField(
                                value = niuTransMemoryLibraryId,
                                onValueChange = { niuTransMemoryLibraryId = it },
                                label = { Text(stringResource(R.string.settings_niutrans_memory_library_id)) },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                            )
                        }
                    }
                } else if (translatorEngine == TranslatorEngine.YOUDAO_PICTRANS) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_youdao_pictrans) {
                    // YOUDAO_PICTRANS：端到端引擎，OCR + 翻译一起出，会绕过 ocrEngine 设置
                    SecretTextField(
                        value = youdaoAppKey, onValueChange = { youdaoAppKey = it },
                        label = stringResource(R.string.settings_youdao_app_key),
                        placeholder = stringResource(R.string.settings_youdao_app_key_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecretTextField(
                        value = youdaoAppSecret, onValueChange = { youdaoAppSecret = it },
                        label = stringResource(R.string.settings_youdao_app_secret),
                        placeholder = stringResource(R.string.settings_youdao_app_secret_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        stringResource(R.string.settings_youdao_pictrans_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                } else if (translatorEngine == TranslatorEngine.VOLC) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_volc) {
                    // 火山引擎机器翻译：AK + SK + region；SignV4 鉴权
                    SecretTextField(
                        value = volcAk, onValueChange = { volcAk = it },
                        label = stringResource(R.string.settings_volc_access_key_id),
                        placeholder = stringResource(R.string.settings_volc_ak_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecretTextField(
                        value = volcSk, onValueChange = { volcSk = it },
                        label = stringResource(R.string.settings_volc_secret_access_key),
                        placeholder = stringResource(R.string.settings_volc_sk_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = volcRegion, onValueChange = { volcRegion = it },
                        label = { Text(stringResource(R.string.settings_volc_region)) },
                        placeholder = { Text("cn-north-1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        stringResource(R.string.settings_volc_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                } else if (translatorEngine == TranslatorEngine.BAIDU_FANYI) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_baidu_fanyi) {
                    // 百度翻译开放平台（fanyi-api.baidu.com）—— 与百度智能云 OCR 不是一回事
                    OutlinedTextField(
                        value = baiduFanyiAppId, onValueChange = { baiduFanyiAppId = it },
                        label = { Text(stringResource(R.string.settings_baidu_fanyi_app_id)) },
                        placeholder = { Text(stringResource(R.string.settings_baidu_fanyi_app_id_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecretTextField(
                        value = baiduFanyiSecret, onValueChange = { baiduFanyiSecret = it },
                        label = stringResource(R.string.settings_baidu_fanyi_secret_key),
                        placeholder = stringResource(R.string.settings_baidu_fanyi_secret_key_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        stringResource(R.string.settings_baidu_fanyi_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                } else if (translatorEngine == TranslatorEngine.TENCENT) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_tencent_translator) {
                    // 腾讯云翻译：与 OCR 共用同一套 SecretId/Key/Region（state 双向绑定，
                    // 在这里改和在 OCR 区改完全等价）。region 默认 ap-guangzhou，TMT 各地域通用。
                    OutlinedTextField(
                        value = tencentId, onValueChange = { tencentId = it },
                        label = { Text(stringResource(R.string.settings_tencent_id_label)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    SecretTextField(
                        value = tencentKey, onValueChange = { tencentKey = it },
                        label = stringResource(R.string.settings_tencent_key_label),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tencentRegion, onValueChange = { tencentRegion = it },
                        label = { Text(stringResource(R.string.settings_tencent_region)) },
                        placeholder = { Text("ap-guangzhou") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    Text(
                        stringResource(R.string.settings_tencent_trans_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    }
                } else if (translatorEngine == TranslatorEngine.GOOGLE_ML_KIT) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_google_mlkit) {
                    Text(
                        stringResource(R.string.settings_google_mlkit_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.settings_mlkit_data_disclosure),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val sourceSelected = sourceLang.isNotBlank() &&
                        !sourceLang.equals(Languages.AUTO.code, ignoreCase = true)
                    val targetSelected = targetLang.isNotBlank() &&
                        !targetLang.equals(Languages.AUTO.code, ignoreCase = true)
                    val sourceSupported = sourceSelected &&
                        MlKitLanguagePolicy.isSupportedLanguageTag(sourceLang)
                    val targetSupported = targetSelected &&
                        MlKitLanguagePolicy.isSupportedLanguageTag(targetLang)
                    val currentPair = sourceLang to targetLang
                    val currentPairReady = mlKitModelStatePair == currentPair &&
                        mlKitModelsReady == true
                    val currentPairChecked = mlKitModelStatePair == currentPair &&
                        mlKitModelsReady != null
                    when {
                        !sourceSupported -> Text(
                            text = stringResource(
                                R.string.settings_mlkit_unsupported_source_language,
                                Languages.nameOf(context, sourceLang),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        !targetSupported -> Text(
                            text = stringResource(
                                R.string.settings_mlkit_unsupported_target_language,
                                Languages.nameOf(context, targetLang),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        !currentPairChecked -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        else -> MlKitModelDownloadActions(
                            running = mlKitModelDownloadRunning,
                            downloadEnabled = !currentPairReady && !mlKitModelDeleteRunning,
                            downloadLabel = if (currentPairReady) stringResource(R.string.settings_mlkit_model_ready) else stringResource(
                                R.string.settings_mlkit_download_pair,
                                Languages.nameOf(context, sourceLang),
                                Languages.nameOf(context, targetLang),
                            ),
                            onDownload = { startMlKitModelDownload(currentPair) },
                            onCancel = ::stopWaitingForMlKitModelDownload,
                            requestId = mlKitModelDownloadState.requestId,
                            trailingAction = {
                                if (MlKitSourceModelPolicy.deletableSource(
                                        currentPair.first, currentPair.second, mlKitDownloadedLanguageModels,
                                    ) != null
                                ) {
                                    MlKitSourceModelDeleteButton(
                                        pair = currentPair,
                                        sourceLanguageName = Languages.nameOf(context, sourceLang),
                                        enabled = !mlKitModelDownloadRunning && !mlKitModelDeleteRunning,
                                        onDelete = ::deleteMlKitSourceModel,
                                    )
                                }
                            },
                        )
                    }
                    MlKitModelDownloadFeedback(
                        mlKitModelDownloadState.takeIf { it.pair == currentPair } ?: MlKitModelDownloadState()
                    )
                    }
                } else if (translatorEngine == TranslatorEngine.GOOGLE) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_google) {
                    // GOOGLE：无 key，仅提示风险。改 else if 明确匹配——避免后续新增枚举（如 LOCAL_*）
                    // 落入 else 兜底，错误显示 Google 文案。
                    Text(
                        stringResource(R.string.settings_google_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    }
                } else if (bilibiliSelected) {
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_engine_bilibili_index) {
                        Text(
                            stringResource(R.string.settings_bilibili_index_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // —— 测试连接 ——
                // 验证 baseUrl/key/model（或 DeepL key/endpoint）能不能用；DeepL 顺便返回剩余额度，
                // OpenAI 顺便拉 model 列表回填到上方下拉。状态文字按成功/失败着色，下次点击覆盖。
                if (translatorEngine != TranslatorEngine.GOOGLE_ML_KIT) {
                TranslatorConnectionTestPanel(
                    inputKey = buildSnapshot(),
                    onTest = {
                        viewModel.testTranslator(
                                        translatorEngine = translatorEngine,
                                        openAiProvider = openAiProvider,
                                        baseUrl = baseUrl,
                                        apiKey = apiKey,
                                        model = model,
                                        anthropicBaseUrl = anthropicBaseUrl,
                                        anthropicApiKey = anthropicApiKey,
                                        anthropicModel = anthropicModel,
                                        deeplKey = deeplKey,
                                        deeplPro = deeplPro,
                                        deeplProtocol = deeplProtocol,
                                        deeplBaseUrl = deeplBaseUrl,
                                        deeplBearerAuth = deeplBearerAuth,
                                        deeplCustomToken = deeplCustomToken,
                                        niuTransMode = niuTransMode,
                                        niuTransApiKey = niuTransApiKey,
                                        niuTransAppId = niuTransAppId,
                                        niuTransTermLibraryId = niuTransTermLibraryId,
                                        niuTransMemoryLibraryId = niuTransMemoryLibraryId,
                                        youdaoAppKey = youdaoAppKey,
                                        youdaoAppSecret = youdaoAppSecret,
                                        apiTimeoutSeconds = apiTimeoutSec.toInt(),
                                        volcAccessKeyId = volcAk,
                                        volcSecretAccessKey = volcSk,
                                        volcRegion = volcRegion,
                                        baiduFanyiAppId = baiduFanyiAppId,
                                        baiduFanyiSecretKey = baiduFanyiSecret,
                                        tencentSecretId = tencentId,
                                        tencentSecretKey = tencentKey,
                                        tencentRegion = tencentRegion
                        )
                    },
                    onModels = { fetchedModels = it },
                )
                }
                    // 乐观更新本地 + 异步落盘。togglePinLanguage 内部用 repo.update 是原子的。
                // Prompt / 流式开关只对 LLM 类（OpenAI 兼容）翻译引擎有意义；
                // DeepL 是机器翻译 API，不读 prompt、也不走 SSE，隐藏避免误导。
                }
                }
                val onTogglePin: (String) -> Unit = { code ->
                    pinnedLanguages = if (pinnedLanguages.contains(code)) {
                        pinnedLanguages - code
                    } else {
                        pinnedLanguages + code
                    }
                    launchSettingsWrite { viewModel.togglePinLanguage(code) }
                }
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_SOURCE_LANGUAGE) {
                LanguagePicker(
                    label = stringResource(R.string.settings_source_lang),
                    currentCode = sourceLang,
                    onSelect = {
                        if (translationLanguageCodesConflict(it, targetLang)) {
                            return@LanguagePicker
                        }
                        if (translatorEngine == TranslatorEngine.GOOGLE_ML_KIT) {
                            selectMlKitSourceLanguage(it)
                        } else {
                            timber.log.Timber.tag("OcrLangLink").i(
                                "[user-select-source] %s -> %s", sourceLang, it
                            )
                            sourceLang = it
                            mlKitDownload.reset()
                            if (
                                translatorEngine == TranslatorEngine.LOCAL_SAKURA &&
                                !supportsSakuraLanguagePair(it, targetLang)
                            ) {
                                translatorEngine = translationEngineAfterLanguageChange(
                                    translatorEngine,
                                    it,
                                    targetLang,
                                )
                            }
                        }
                    },
                    pinned = pinnedLanguages,
                    onTogglePin = onTogglePin,
                    allowAuto = translatorEngine != TranslatorEngine.GOOGLE_ML_KIT,
                    disabledLanguageCodes = setOf(targetLang),
                    disabledStatusLabel = stringResource(R.string.lang_picker_already_target),
                    onDisabledSelect = {
                        pendingLanguageSwapOrigin = LanguageSwapRequestOrigin.SOURCE_PICKER
                    },
                    allowedLanguageCodes = if (translatorEngine == TranslatorEngine.GOOGLE_ML_KIT) {
                        mlKitLanguagePickerCodes
                    } else {
                        null
                    },
                )
                }
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_TARGET_LANGUAGE) {
                LanguagePicker(
                    label = stringResource(R.string.settings_target_lang),
                    currentCode = targetLang,
                    onSelect = {
                        if (translationLanguageCodesConflict(sourceLang, it)) {
                            return@LanguagePicker
                        }
                        targetLang = it
                        mlKitDownload.reset()
                        if (
                            translatorEngine == TranslatorEngine.LOCAL_SAKURA &&
                            !supportsSakuraLanguagePair(sourceLang, it)
                        ) {
                            translatorEngine = translationEngineAfterLanguageChange(
                                translatorEngine,
                                sourceLang,
                                it,
                            )
                        }
                    },
                    pinned = pinnedLanguages,
                    onTogglePin = onTogglePin,
                    allowAuto = false,
                    disabledLanguageCodes = setOf(sourceLang),
                    disabledStatusLabel = stringResource(R.string.lang_picker_already_source),
                    onDisabledSelect = {
                        pendingLanguageSwapOrigin = LanguageSwapRequestOrigin.TARGET_PICKER
                    },
                    allowedLanguageCodes = if (translatorEngine == TranslatorEngine.GOOGLE_ML_KIT) {
                        mlKitLanguagePickerCodes
                    } else {
                        null
                    },
                )
                }
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_TRANSLATION_ASSISTANCE) {
                TranslationAssistanceSettings(
                    searchTargetRegistry = searchTargetRegistry,
                    translatorEngine = translatorEngine,
                    streaming = streaming,
                    onStreamingChange = { streaming = it },
                    requestOptions = openAiRequestOptions,
                    onRequestOptionsChange = { openAiRequestOptions = it },
                    translationContextMode = translationContextMode,
                    onTranslationContextModeChange = { translationContextMode = it },
                    onUnsupportedTranslationContextMode = { message ->
                        scope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar(message)
                        }
                    },
                    glossaryEnabled = translationGlossaryEnabled,
                    onGlossaryEnabledChange = { enabled ->
                        translationGlossaryEnabled = enabled
                    },
                    foregroundAppDetectionMode = foregroundAppDetectionMode,
                    onForegroundAppDetectionModeChange = { mode ->
                        foregroundAppDetectionMode = mode
                    },
                    sendAppName = sendAppNameToTranslator,
                    onSendAppNameChange = { enabled ->
                        sendAppNameToTranslator = enabled
                    },
                    usageAccessGranted = usageAccessGranted,
                    onOpenUsageAccess = {
                        val packageIntent = Intent(
                            AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS
                        ).apply {
                            data = Uri.parse(usageAccessPackageUri(context.packageName))
                        }
                        runCatching { context.startActivity(packageIntent) }
                            .recoverCatching {
                                context.startActivity(
                                    Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)
                                )
                            }.onFailure {
                                Toast.makeText(
                                    context,
                                    R.string.settings_usage_access_unavailable,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                    },
                    onOpenGlossary = onOpenGlossary,
                    onOpenTextProcessing = onOpenTextProcessing,
                    onOpenDictionaryLibrary = onOpenDictionaryLibrary,
                    retryFailedTranslation = retryFailedTranslation,
                    onRetryFailedTranslationChange = { retryFailedTranslation = it },
                )
                }
                if (translatorEngine == TranslatorEngine.OPENAI ||
                    translatorEngine == TranslatorEngine.ANTHROPIC
                ) {
                    SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_PROMPTS) {
                        OpenAiPromptSettings(
                            searchTargetRegistry = searchTargetRegistry,
                            storedPrompt = prompt,
                            onPromptChange = { prompt = it },
                            advancedExpanded = promptAdvancedExpanded,
                            onAdvancedExpandedChange = { promptAdvancedExpanded = it },
                            requestOptions = openAiRequestOptions,
                            onRequestOptionsChange = { openAiRequestOptions = it },
                            sourceLang = sourceLang,
                            targetLang = targetLang,
                        )
                    }
                }
            }

            // —— OCR 引擎 ——
            // 端到端翻译引擎（有道图翻）会跳过 OCR 阶段，整个 OCR 设置区当前会被无视——
            // 灰显 + 禁用 chip 让用户一眼明白 + 不能误操作。
            }

            item(key = SectionKeys.TTS) {
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_TTS) {
                    SectionCard(title = stringResource(R.string.settings_section_tts)) {
                        TtsSettings(
                            searchTargetRegistry = searchTargetRegistry,
                            enabled = ttsEnabled,
                            onEnabledChange = { ttsEnabled = it },
                            provider = ttsProvider,
                            onProviderChange = { nextProvider ->
                                if (shouldResetTtsTestFeedback(ttsProvider, nextProvider)) {
                                    ttsTestGeneration++
                                    viewModel.stopTts()
                                    ttsProvider = nextProvider
                                    ttsTestRunning = false
                                    ttsTestMessage = null
                                    ttsTestSuccess = false
                                }
                            },
                            voice = ttsVoice,
                            onVoiceChange = { ttsVoice = it },
                            systemVoices = systemTtsVoices,
                            systemVoicesLoading = systemTtsVoicesLoading,
                            systemVoicesError = systemTtsVoicesError,
                            onRefreshSystemVoices = { systemTtsVoiceRefreshRequest++ },
                            testText = ttsTestText,
                            previewLanguageTag = targetLang,
                            onTestTextChange = {
                                ttsTestText = it
                                ttsTestMessage = null
                            },
                            testRunning = ttsTestRunning,
                            testMessage = ttsTestMessage,
                            testSuccess = ttsTestSuccess,
                            onTest = { text ->
                                val draftSettings = buildSnapshot()
                                val generation = ttsTestGeneration + 1
                                ttsTestGeneration = generation
                                ttsTestRunning = true
                                ttsTestMessage = null
                                scope.launch {
                                    try {
                                        viewModel.testTts(text, draftSettings)
                                        if (generation == ttsTestGeneration) {
                                            ttsTestSuccess = true
                                            ttsTestMessage = context.getString(
                                                R.string.settings_tts_test_success
                                            )
                                        }
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (error: Throwable) {
                                        if (generation == ttsTestGeneration) {
                                            ttsTestSuccess = false
                                            ttsTestMessage = context.ttsFailureMessage(error)
                                        }
                                    } finally {
                                        if (generation == ttsTestGeneration) {
                                            ttsTestRunning = false
                                        }
                                    }
                                }
                            },
                            emotion = ttsEmotion,
                            onEmotionChange = { ttsEmotion = it },
                            speed = ttsSpeed,
                            onSpeedChange = { ttsSpeed = it },
                            pitch = ttsPitch,
                            onPitchChange = { ttsPitch = it },
                            gainDb = ttsGainDb,
                            onGainDbChange = { ttsGainDb = it },
                            httpBaseUrl = ttsHttpBaseUrl,
                            onHttpBaseUrlChange = { ttsHttpBaseUrl = it },
                            httpBearerToken = ttsHttpBearerToken,
                            onHttpBearerTokenChange = { ttsHttpBearerToken = it },
                            httpResponseMode = ttsHttpResponseMode,
                            onHttpResponseModeChange = { ttsHttpResponseMode = it },
                            volcengineResource = ttsVolcengineResource,
                            onVolcengineResourceChange = { ttsVolcengineResource = it },
                            volcengineBaseUrl = ttsVolcengineBaseUrl,
                            onVolcengineBaseUrlChange = { ttsVolcengineBaseUrl = it },
                            volcengineApiKey = ttsVolcengineApiKey,
                            onVolcengineApiKeyChange = { ttsVolcengineApiKey = it },
                            volcengineSpeaker = ttsVolcengineSpeaker,
                            onVolcengineSpeakerChange = { ttsVolcengineSpeaker = it },
                            volcengineModel = ttsVolcengineModel,
                            onVolcengineModelChange = { ttsVolcengineModel = it },
                            volcengineContext = ttsVolcengineContext,
                            onVolcengineContextChange = { ttsVolcengineContext = it },
                            volcenginePitch = ttsVolcenginePitch,
                            onVolcenginePitchChange = { ttsVolcenginePitch = it },
                            volcengineToneFidelity = ttsVolcengineToneFidelity,
                            onVolcengineToneFidelityChange = { ttsVolcengineToneFidelity = it },
                            miniMaxModel = ttsMiniMaxModel,
                            onMiniMaxModelChange = { ttsMiniMaxModel = it },
                            miniMaxBaseUrl = ttsMiniMaxBaseUrl,
                            onMiniMaxBaseUrlChange = { ttsMiniMaxBaseUrl = it },
                            miniMaxApiKey = ttsMiniMaxApiKey,
                            onMiniMaxApiKeyChange = { ttsMiniMaxApiKey = it },
                            miniMaxVoice = ttsMiniMaxVoice,
                            onMiniMaxVoiceChange = { ttsMiniMaxVoice = it },
                            onLoadMiniMaxManagedVoices = viewModel::loadMiniMaxManagedVoices,
                            onCloneMiniMaxVoice = viewModel::cloneMiniMaxVoice,
                            onDesignMiniMaxVoice = viewModel::designMiniMaxVoice,
                            onPlayMiniMaxTrialAudio = { audioHex ->
                                viewModel.playMiniMaxTrialAudio(audioHex, ttsGainDb)
                            },
                            onGenerateMiniMaxVoiceDescription = { draft ->
                                viewModel.generateMiniMaxVoiceDescription(
                                    draft = draft,
                                    settings = buildSnapshot(),
                                    outputLanguageTag = context.resources.configuration.locales[0]
                                        .toLanguageTag(),
                                )
                            },
                            onPreviewMiniMaxVoice = { voiceId, previewText ->
                                viewModel.testTts(
                                    previewText,
                                    buildSnapshot().copy(
                                        ttsEnabled = true,
                                        ttsProvider = TtsProvider.MINIMAX,
                                        ttsMiniMaxVoice = voiceId,
                                    ),
                                )
                            },
                            onDeleteMiniMaxVoice = viewModel::deleteMiniMaxVoice,
                            miniMaxEmotion = ttsMiniMaxEmotion,
                            onMiniMaxEmotionChange = { ttsMiniMaxEmotion = it },
                            miniMaxSpeed = ttsMiniMaxSpeed,
                            onMiniMaxSpeedChange = { ttsMiniMaxSpeed = it },
                            miniMaxPitch = ttsMiniMaxPitch,
                            onMiniMaxPitchChange = { ttsMiniMaxPitch = it },
                            mimoModel = mimoDraft.model,
                            onMimoModelChange = { mimoDraft.model = it },
                            mimoBaseUrl = mimoDraft.baseUrl,
                            onMimoBaseUrlChange = { mimoDraft.baseUrl = it },
                            mimoApiKey = mimoDraft.apiKey,
                            onMimoApiKeyChange = { mimoDraft.apiKey = it },
                            mimoVoice = mimoDraft.voice,
                            onMimoVoiceChange = { mimoDraft.voice = it },
                            mimoInstruction = mimoDraft.instruction,
                            onMimoInstructionChange = {
                                mimoDraft.instruction = it
                                mimoDraft.presetStyleMessage = null
                            },
                            mimoVoiceDesignPrompt = mimoDraft.voiceDesignPrompt,
                            onMimoVoiceDesignPromptChange = {
                                mimoDraft.voiceDesignPrompt = it
                                mimoDraft.voiceDesignMessage = null
                            },
                            mimoVoiceCloneInstruction = mimoDraft.voiceCloneInstruction,
                            onMimoVoiceCloneInstructionChange = {
                                mimoDraft.voiceCloneInstruction = it
                                mimoDraft.cloneStyleMessage = null
                            },
                            mimoStyleGenerating = when (mimoDraft.model) {
                                MimoTtsModel.PRESET -> mimoDraft.presetStyleGenerating
                                MimoTtsModel.VOICE_CLONE -> mimoDraft.cloneStyleGenerating
                                MimoTtsModel.VOICE_DESIGN -> false
                            },
                            mimoStyleMessage = when (mimoDraft.model) {
                                MimoTtsModel.PRESET -> mimoDraft.presetStyleMessage
                                MimoTtsModel.VOICE_CLONE -> mimoDraft.cloneStyleMessage
                                MimoTtsModel.VOICE_DESIGN -> null
                            },
                            onPolishMimoStyle = { model, draft ->
                                if (model != MimoTtsModel.VOICE_DESIGN) {
                                    if (draft.isBlank()) {
                                        val message = context.getString(
                                            R.string.settings_tts_mimo_style_instruction_required
                                        )
                                        when (model) {
                                            MimoTtsModel.PRESET -> mimoDraft.presetStyleMessage = message
                                            MimoTtsModel.VOICE_CLONE -> mimoDraft.cloneStyleMessage = message
                                            MimoTtsModel.VOICE_DESIGN -> Unit
                                        }
                                    } else {
                                        val draftSettings = buildSnapshot()
                                        val outputLanguageTag =
                                            context.resources.configuration.locales[0].toLanguageTag()
                                        when (model) {
                                            MimoTtsModel.PRESET -> {
                                                mimoDraft.presetStyleGenerating = true
                                                mimoDraft.presetStyleMessage = null
                                            }
                                            MimoTtsModel.VOICE_CLONE -> {
                                                mimoDraft.cloneStyleGenerating = true
                                                mimoDraft.cloneStyleMessage = null
                                            }
                                            MimoTtsModel.VOICE_DESIGN -> Unit
                                        }
                                        scope.launch {
                                            try {
                                                val polished = viewModel.polishMimoStyleInstruction(
                                                    draft = draft,
                                                    settings = draftSettings,
                                                    outputLanguageTag = outputLanguageTag,
                                                )
                                                when (model) {
                                                    MimoTtsModel.PRESET -> mimoDraft.instruction = polished
                                                    MimoTtsModel.VOICE_CLONE -> {
                                                        mimoDraft.voiceCloneInstruction = polished
                                                    }
                                                    MimoTtsModel.VOICE_DESIGN -> Unit
                                                }
                                            } catch (error: CancellationException) {
                                                throw error
                                            } catch (error: Throwable) {
                                                val message = context.getString(
                                                    R.string.settings_tts_mimo_style_polish_error,
                                                    error.message ?: error.javaClass.simpleName,
                                                )
                                                when (model) {
                                                    MimoTtsModel.PRESET -> {
                                                        mimoDraft.presetStyleMessage = message
                                                    }
                                                    MimoTtsModel.VOICE_CLONE -> {
                                                        mimoDraft.cloneStyleMessage = message
                                                    }
                                                    MimoTtsModel.VOICE_DESIGN -> Unit
                                                }
                                            } finally {
                                                when (model) {
                                                    MimoTtsModel.PRESET -> {
                                                        mimoDraft.presetStyleGenerating = false
                                                    }
                                                    MimoTtsModel.VOICE_CLONE -> {
                                                        mimoDraft.cloneStyleGenerating = false
                                                    }
                                                    MimoTtsModel.VOICE_DESIGN -> Unit
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            mimoVoiceDesignGenerating = mimoDraft.voiceDesignGenerating,
                            mimoVoiceDesignMessage = mimoDraft.voiceDesignMessage,
                            onGenerateMimoVoiceDesign = { draft ->
                                if (draft.isBlank()) {
                                    mimoDraft.voiceDesignMessage = context.getString(
                                        R.string.settings_tts_mimo_voice_description_required
                                    )
                                    return@TtsSettings
                                }
                                val draftSettings = buildSnapshot()
                                val outputLanguageTag = context.resources.configuration.locales[0]
                                    .toLanguageTag()
                                mimoDraft.voiceDesignGenerating = true
                                mimoDraft.voiceDesignMessage = null
                                scope.launch {
                                    try {
                                        mimoDraft.voiceDesignPrompt = viewModel.generateMimoVoiceDesign(
                                            draft = draft,
                                            settings = draftSettings,
                                            outputLanguageTag = outputLanguageTag,
                                        )
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (error: Throwable) {
                                        mimoDraft.voiceDesignMessage = context.getString(
                                            R.string.settings_tts_mimo_ai_generate_error,
                                            error.message ?: error.javaClass.simpleName,
                                        )
                                    } finally {
                                        mimoDraft.voiceDesignGenerating = false
                                    }
                                }
                            },
                            mimoVoiceSampleUri = mimoDraft.voiceSampleUri,
                            onMimoVoiceSampleUriChange = { mimoDraft.voiceSampleUri = it },
                            deepSeekApiKey = deepSeekToolsKey,
                            savedDeepSeekApiKey = initialSettings?.deepSeekToolsApiKey.orEmpty(),
                            onDeepSeekApiKeyChange = { deepSeekToolsKey = it },
                            deepSeekVoice = ttsDeepSeekVoice,
                            onDeepSeekVoiceChange = { ttsDeepSeekVoice = it },
                        )
                    }
                }
            }

            item(key = SectionKeys.OCR) {
            val ocrSectionDisabled = translatorEngine == TranslatorEngine.YOUDAO_PICTRANS
            SectionCard(
                title = stringResource(R.string.settings_section_ocr),
                helpText = stringResource(R.string.settings_ocr_intro)
            ) {
                if (ocrSectionDisabled) {
                    Text(
                        stringResource(R.string.settings_ocr_disabled_by_pictrans),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_OCR_ENGINE) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.alpha(if (ocrSectionDisabled) 0.5f else 1f)
                ) {
                // Manual chips and automatic routing share the same names, groups and order.
                OcrEngineGroup.entries.forEach { group ->
                    Text(
                        stringResource(when (group) {
                            OcrEngineGroup.ON_DEVICE -> R.string.settings_ocr_group_local
                            OcrEngineGroup.LOCAL -> R.string.settings_ocr_group_local_http
                            OcrEngineGroup.CLOUD -> R.string.settings_ocr_group_cloud
                        }),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OcrEngineCatalog.quickOptions(group, availableOcrModules.orEmpty()).forEach { option ->
                            EngineChip(
                                ocrEngine, option.engine, stringResource(option.labelRes),
                                enabled = !ocrSectionDisabled,
                                onSettingsClick = if (option.engine == OcrEngineKind.ML_KIT_AUTO) {
                                    { showAutoOcrSettings = true }
                                } else null,
                            ) { ocrEngine = it }
                        }
                    }
                    if (group == OcrEngineGroup.ON_DEVICE) {
                        MlKitOcrDownloadControl(mlKitOcrDownload)
                    }
                }
                if (ocrEngine == OcrEngineKind.BAIDU) {
                    SecretTextField(
                        value = baiduKey, onValueChange = { baiduKey = it },
                        label = stringResource(R.string.settings_baidu_api_key),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecretTextField(
                        value = baiduSecret, onValueChange = { baiduSecret = it },
                        label = stringResource(R.string.settings_baidu_secret_key),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        stringResource(R.string.settings_baidu_endpoint_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineChip(baiduEndpoint, com.gameocr.app.data.BaiduOcrEndpoint.GENERAL_BASIC, stringResource(R.string.settings_baidu_endpoint_standard)) { baiduEndpoint = it }
                        EngineChip(baiduEndpoint, com.gameocr.app.data.BaiduOcrEndpoint.GENERAL, stringResource(R.string.settings_baidu_endpoint_standard_loc)) { baiduEndpoint = it }
                        EngineChip(baiduEndpoint, com.gameocr.app.data.BaiduOcrEndpoint.WEBIMAGE, stringResource(R.string.settings_baidu_endpoint_webimage)) { baiduEndpoint = it }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineChip(baiduEndpoint, com.gameocr.app.data.BaiduOcrEndpoint.ACCURATE_BASIC, stringResource(R.string.settings_baidu_endpoint_accurate)) { baiduEndpoint = it }
                        EngineChip(baiduEndpoint, com.gameocr.app.data.BaiduOcrEndpoint.ACCURATE, stringResource(R.string.settings_baidu_endpoint_accurate_loc)) { baiduEndpoint = it }
                    }
                    // 除 webimage 外四个端点都支持 language_type：
                    //  - 标准系（general_basic / general）只支持 10 种主流
                    //  - 高精度系（accurate_basic / accurate）支持全 25 种
                    val baiduAcceptsLang = baiduEndpoint != com.gameocr.app.data.BaiduOcrEndpoint.WEBIMAGE
                    if (baiduAcceptsLang) {
                        EnumLanguagePicker(
                            label = stringResource(R.string.settings_baidu_lang_label),
                            current = baiduLanguage,
                            options = com.gameocr.app.data.BaiduOcrLanguage.entries
                                .filter { it.supportedOn(baiduEndpoint) },
                            labelResOf = { it.displayNameRes },
                            bcp47Of = { it.bcp47 },
                            pinnedBcp47 = pinnedLanguages,
                            onTogglePin = { code -> launchSettingsWrite { viewModel.togglePinLanguage(code) } },
                            onSelect = { baiduLanguage = it }
                        )
                    } else {
                        Text(
                            stringResource(R.string.settings_baidu_lang_loc_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        stringResource(
                            R.string.settings_baidu_current_format,
                            stringResource(baiduEndpoint.displayNameRes),
                            stringResource(baiduEndpoint.freeQuotaRes),
                            stringResource(if (baiduEndpoint.hasLocation) R.string.settings_baidu_with_loc_hint else R.string.settings_baidu_no_loc_hint)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.settings_baidu_image_limit_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (ocrEngine == OcrEngineKind.UMI_OCR) {
                    OutlinedTextField(
                        value = umiOcrBaseUrl,
                        onValueChange = { umiOcrBaseUrl = it },
                        label = { Text(stringResource(R.string.settings_umi_ocr_url_label)) },
                        placeholder = { Text(stringResource(R.string.settings_umi_ocr_url_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    Text(
                        stringResource(R.string.settings_umi_ocr_url_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (ocrEngine == OcrEngineKind.LUNA_OCR) {
                    OutlinedTextField(
                        value = lunaOcrBaseUrl,
                        onValueChange = { lunaOcrBaseUrl = it },
                        label = { Text(stringResource(R.string.settings_luna_ocr_url_label)) },
                        placeholder = { Text(stringResource(R.string.settings_luna_ocr_url_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    Text(
                        stringResource(R.string.settings_luna_ocr_url_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (ocrEngine == OcrEngineKind.TENCENT) {
                    OutlinedTextField(
                        value = tencentId, onValueChange = { tencentId = it },
                        label = { Text(stringResource(R.string.settings_tencent_id_label)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    SecretTextField(
                        value = tencentKey, onValueChange = { tencentKey = it },
                        label = stringResource(R.string.settings_tencent_key_label),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tencentRegion, onValueChange = { tencentRegion = it },
                        label = { Text(stringResource(R.string.settings_tencent_region)) },
                        placeholder = { Text("ap-guangzhou") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    Text(
                        stringResource(R.string.settings_tencent_endpoint_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        EngineChip(tencentEndpoint, com.gameocr.app.data.TencentOcrEndpoint.GENERAL_BASIC, stringResource(R.string.settings_tencent_endpoint_general_basic)) { tencentEndpoint = it }
                        EngineChip(tencentEndpoint, com.gameocr.app.data.TencentOcrEndpoint.GENERAL_ACCURATE, stringResource(R.string.settings_tencent_endpoint_general_accurate)) { tencentEndpoint = it }
                        EngineChip(tencentEndpoint, com.gameocr.app.data.TencentOcrEndpoint.RECOGNIZE_AGENT, stringResource(R.string.settings_tencent_endpoint_recognize_agent)) { tencentEndpoint = it }
                    }
                    // 只有 GeneralBasicOCR 真正接受 LanguageType；其它端点不显示选择器并给提示
                    if (tencentEndpoint == com.gameocr.app.data.TencentOcrEndpoint.GENERAL_BASIC) {
                        EnumLanguagePicker(
                            label = stringResource(R.string.settings_tencent_lang_label),
                            current = tencentLanguage,
                            options = com.gameocr.app.data.TencentOcrLanguage.entries,
                            labelResOf = { it.displayNameRes },
                            bcp47Of = { it.bcp47 },
                            pinnedBcp47 = pinnedLanguages,
                            onTogglePin = { code -> launchSettingsWrite { viewModel.togglePinLanguage(code) } },
                            onSelect = { tencentLanguage = it }
                        )
                    } else if (tencentEndpoint == com.gameocr.app.data.TencentOcrEndpoint.GENERAL_ACCURATE) {
                        Text(
                            stringResource(R.string.settings_tencent_lang_accurate_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        stringResource(
                            R.string.settings_tencent_current_format,
                            stringResource(tencentEndpoint.displayNameRes),
                            stringResource(tencentEndpoint.descRes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (ocrEngine == OcrEngineKind.YOUDAO) {
                    SecretTextField(
                        value = youdaoAppKey, onValueChange = { youdaoAppKey = it },
                        label = stringResource(R.string.settings_youdao_app_key),
                        placeholder = stringResource(R.string.settings_youdao_app_key_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecretTextField(
                        value = youdaoAppSecret, onValueChange = { youdaoAppSecret = it },
                        label = stringResource(R.string.settings_youdao_app_secret),
                        placeholder = stringResource(R.string.settings_youdao_app_secret_placeholder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        stringResource(R.string.settings_youdao_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (shouldShowPaddleAiStudioHelp(ocrEngine)) {
                    Text(
                        stringResource(R.string.settings_paddle_ai_studio_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val openPageLabel = stringResource(R.string.settings_paddle_ai_studio_open_page)
                    ExternalBrowserLinkButton(
                        url = PADDLE_AI_STUDIO_PAGE_URL,
                        actionLabel = openPageLabel,
                    )
                    SecretTextField(
                        value = paddleAiStudioToken,
                        onValueChange = { paddleAiStudioToken = it },
                        label = stringResource(R.string.settings_paddle_ai_studio_token),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (ocrEngine == OcrEngineKind.PADDLE_ONNX) {
                    PaddleSection(
                        status = statusDuringBackgroundDownload(
                            ModelDownloadSpec.paddle(paddleModelVersion),
                            paddleStatus,
                        ),
                        downloading = paddleDownloading || backgroundModelDownloadActive,
                        modelReady = paddleModelReady,
                        modelVersion = paddleModelVersion,
                        onModelVersionChange = { newVer ->
                            paddleModelVersion = newVer
                            paddleModelReady = false
                            launchSettingsWrite { viewModel.savePaddleModelVersion(newVer) }
                        },
                        onDownload = {
                            requestModelDownload(context.getString(paddleModelVersion.displayNameRes)) {
                                scope.launch {
                                    paddleDownloading = true
                                    try {
                                        viewModel.downloadPaddleModels(paddleModelVersion) { msg -> paddleStatus = msg }
                                        refreshPaddleModelState(paddleModelVersion)
                                    } catch (t: Throwable) {
                                        paddleStatus = context.getString(
                                            R.string.settings_paddle_download_failed_format,
                                            t.message ?: ""
                                        )
                                        paddleModelReady = withContext(Dispatchers.IO) {
                                            viewModel.isPaddleInstalled(paddleModelVersion)
                                        }
                                    } finally {
                                        paddleDownloading = false
                                    }
                                }
                            }
                        },
                        onImport = { uris ->
                            scope.launch {
                                paddleDownloading = true
                                try {
                                    val n = viewModel.importPaddleFromLocal(paddleModelVersion, uris)
                                    val state = withContext(Dispatchers.IO) {
                                        viewModel.paddleModelUiState(paddleModelVersion)
                                    }
                                    paddleStatus = context.getString(
                                        R.string.settings_paddle_imported_format,
                                        n, state.status
                                    )
                                    paddleModelReady = state.ready
                                } finally {
                                    paddleDownloading = false
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                viewModel.deletePaddleModels()
                                refreshPaddleModelState(paddleModelVersion)
                            }
                        }
                    )
                }

                if (ocrEngine == OcrEngineKind.BABERU_OCR) {
                    BaberuOcrModelRow(viewModel, ::requestModelDownload, backgroundModelDownloadActive)
                }
                if (ocrEngine == OcrEngineKind.MANGA_OCR_JA) {
                    MangaOcrSection(
                        status = statusDuringBackgroundDownload(
                            ModelDownloadSpec.mangaOcr(),
                            mangaOcrStatus,
                        ),
                        downloading = mangaOcrDownloading || backgroundModelDownloadActive,
                        modelReady = mangaOcrModelReady,
                        upgradeAvailable = mangaOcrUpgradeAvailable,
                        onDownload = {
                            requestModelDownload(context.getString(R.string.settings_manga_ocr_model_name)) {
                                scope.launch {
                                mangaOcrDownloading = true
                                val upgrading = mangaOcrModelReady && mangaOcrUpgradeAvailable
                                try {
                                    viewModel.downloadMangaOcrModels { msg -> mangaOcrStatus = msg }
                                    refreshMangaOcrModelState()
                                    refreshPaddleModelState(paddleModelVersion)
                                    // The optional file failing leaves the model usable, so the
                                    // download succeeds; say why the offer is still there.
                                    if (upgrading && mangaOcrUpgradeAvailable) {
                                        mangaOcrStatus = context.getString(R.string.settings_manga_ocr_faster_failed)
                                    }
                                } catch (t: Throwable) {
                                    if (t is kotlinx.coroutines.CancellationException) throw t
                                    mangaOcrStatus = context.getString(
                                        R.string.settings_manga_ocr_download_failed_format,
                                        t.message ?: t.javaClass.simpleName
                                    )
                                    mangaOcrModelReady = withContext(Dispatchers.IO) {
                                        viewModel.mangaOcrModelReady()
                                    }
                                } finally {
                                    mangaOcrDownloading = false
                                }
                            }
                            }
                        },
                        onImport = { uris ->
                            scope.launch {
                                mangaOcrDownloading = true
                                try {
                                    val n = viewModel.importMangaOcrFromLocal(uris)
                                    val state = withContext(Dispatchers.IO) { viewModel.mangaOcrModelUiState() }
                                    mangaOcrStatus = context.getString(
                                        R.string.settings_manga_ocr_imported_format,
                                        n, state.status
                                    )
                                    mangaOcrModelReady = state.ready
                                    mangaOcrUpgradeAvailable = state.upgradeAvailable
                                } finally {
                                    mangaOcrDownloading = false
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                viewModel.deleteMangaOcrModels()
                                refreshMangaOcrModelState()
                            }
                        }
                    )
                }

                if (ocrEngine == OcrEngineKind.PADDLE_ONNX || ocrEngine == OcrEngineKind.MANGA_OCR_JA ||
                    ocrEngine == OcrEngineKind.BABERU_OCR
                ) {
                    HorizontalDivider()
                    Text(
                        stringResource(R.string.settings_paddle_detection_profile),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    val detectionProfiles =
                        com.gameocr.app.data.PaddleDetectionProfile.entries
                    SettingsChoiceRow(
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        detectionProfiles.forEach { profile ->
                            SettingsChoiceButton(
                                selected = paddleDetectionProfile == profile,
                                onClick = {
                                    if (paddleDetectionProfile != profile) {
                                        paddleDetectionProfile = profile
                                    }
                                },
                                label = { Text(stringResource(profile.labelRes)) },
                            )
                        }
                    }
                    Text(
                        stringResource(paddleDetectionProfile.descRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // DBNet post-process tuning is only relevant for PaddleOCR / MangaOCR.
                if (ocrEngine == OcrEngineKind.PADDLE_ONNX || ocrEngine == OcrEngineKind.MANGA_OCR_JA) {
                    val isMangaOcrDbnet = ocrEngine == OcrEngineKind.MANGA_OCR_JA
                    val officialDetection = com.gameocr.app.data.MangaOcrModelPolicy
                        .effectiveDetectorVersion(ocrEngine, paddleModelVersion)
                        .officialDetectionThresholds
                    val shownDbnetProb = dbnetProb ?: officialDetection.binThresh
                    val shownDbnetScore = dbnetScore ?: officialDetection.boxThresh
                    val currentDbnetUnclip = if (isMangaOcrDbnet) {
                        mangaOcrDbnetUnclip
                    } else {
                        dbnetUnclip ?: officialDetection.unclipRatio
                    }
                    val defaultSettings = Settings()
                    val defaultDbnetUnclip = if (isMangaOcrDbnet) {
                        defaultSettings.mangaOcrDbnetUnclipRatio
                    } else {
                        defaultSettings.dbnetUnclipRatio
                    }
                    val saveDbnetNow: () -> Unit = {
                        launchSettingsWrite {
                            val unclipToSave = if (ocrEngine == OcrEngineKind.MANGA_OCR_JA) {
                                mangaOcrDbnetUnclip
                            } else {
                                dbnetUnclip
                            }
                            viewModel.saveDbnetThresholds(
                                ocrEngine,
                                dbnetProb,
                                dbnetScore,
                                unclipToSave,
                            )
                        }
                    }
                    val resetDbnetDefaults: () -> Unit = {
                        dbnetProb = defaultSettings.dbnetProbThresh
                        dbnetScore = defaultSettings.dbnetBoxScoreThresh
                        if (isMangaOcrDbnet) {
                            mangaOcrDbnetUnclip = defaultSettings.mangaOcrDbnetUnclipRatio
                        } else {
                            dbnetUnclip = defaultSettings.dbnetUnclipRatio
                        }
                        launchSettingsWrite {
                            viewModel.saveDbnetThresholds(
                                ocrEngine,
                                defaultSettings.dbnetProbThresh,
                                defaultSettings.dbnetBoxScoreThresh,
                                defaultDbnetUnclip,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { dbnetAdvancedExpanded = !dbnetAdvancedExpanded }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            (if (dbnetAdvancedExpanded) "▼ " else "▶ ") +
                                stringResource(R.string.settings_dbnet_advanced_header),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (dbnetAdvancedExpanded) {
                        Text(
                            stringResource(R.string.settings_dbnet_section_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(onClick = { showDbnetResetConfirm = true }) {
                                Text(stringResource(R.string.settings_dbnet_restore_defaults))
                            }
                        }
                        DbnetAdvancedSliderSection(
                            title = stringResource(R.string.settings_dbnet_prob_label, shownDbnetProb),
                            description = stringResource(R.string.settings_dbnet_prob_desc),
                            value = shownDbnetProb,
                            onValueChange = { dbnetProb = it },
                            onValueChangeFinished = saveDbnetNow,
                            valueRange = 0.10f..0.40f,
                            steps = 29
                        )
                        DbnetAdvancedSliderSection(
                            title = stringResource(R.string.settings_dbnet_score_label, shownDbnetScore),
                            description = stringResource(R.string.settings_dbnet_score_desc),
                            value = shownDbnetScore,
                            onValueChange = { dbnetScore = it },
                            onValueChangeFinished = saveDbnetNow,
                            valueRange = 0.20f..0.70f,
                            steps = 49
                        )
                        DbnetAdvancedSliderSection(
                            title = stringResource(R.string.settings_dbnet_unclip_label, currentDbnetUnclip),
                            description = stringResource(R.string.settings_dbnet_unclip_desc),
                            value = currentDbnetUnclip,
                            onValueChange = {
                                if (isMangaOcrDbnet) {
                                    mangaOcrDbnetUnclip = it
                                } else {
                                    dbnetUnclip = it
                                }
                            },
                            onValueChangeFinished = saveDbnetNow,
                            valueRange = 1.2f..2.5f,
                            steps = 25
                        )
                    }
                    if (showDbnetResetConfirm) {
                        CatalystAlertDialog(
                            onDismissRequest = { showDbnetResetConfirm = false },
                            title = {
                                Text(stringResource(R.string.settings_dbnet_restore_defaults_confirm_title))
                            },
                            text = {
                                Text(stringResource(R.string.settings_dbnet_restore_defaults_confirm_message))
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        showDbnetResetConfirm = false
                                        resetDbnetDefaults()
                                    }
                                ) {
                                    Text(stringResource(R.string.settings_dbnet_restore_defaults))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDbnetResetConfirm = false }) {
                                    Text(stringResource(R.string.settings_model_delete_confirm_no))
                                }
                            }
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { preprocessExpanded = !preprocessExpanded }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        (if (preprocessExpanded) "▼ " else "▶ ") +
                            stringResource(R.string.settings_section_preprocess),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (preprocessExpanded) {
                    SwitchRow(
                        stringResource(R.string.settings_preprocess_upscale),
                        preUpscale,
                        helpText = stringResource(R.string.settings_preprocess_upscale_help)
                    ) { preUpscale = it }
                    if (cloudOcrUpscaleWarningVisible(ocrEngine, preUpscale)) {
                        Text(
                            stringResource(R.string.settings_preprocess_upscale_cloud_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    SwitchRow(
                        stringResource(R.string.settings_preprocess_invert),
                        preInvert
                    ) { preInvert = it }
                    SwitchRow(
                        stringResource(R.string.settings_preprocess_binarize),
                        preBinarize
                    ) { preBinarize = it }
                }
                } // 关闭 OCR section 内的"灰显 Column"（ocrSectionDisabled 控制 alpha）

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { textOrientationExpanded = !textOrientationExpanded }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        (if (textOrientationExpanded) "▼ " else "▶ ") +
                            stringResource(R.string.settings_text_orientation_section_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (textOrientationExpanded) {
                    textOrientationContent()
                }
            }
            }

            }

            item(key = SectionKeys.ASR) {
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_ASR) {
                AsrSettingsSection(
                    searchTargetRegistry = searchTargetRegistry,
                    advancedExpanded = asrAdvancedExpanded,
                    onAdvancedExpandedChange = { asrAdvancedExpanded = it },
                    settings = initialSettings?.let { buildSnapshot() },
                    viewModel = viewModel,
                    snackbarHostState = snackbarHostState,
                    requestModelDownload = ::requestModelDownload,
                    savedDeepSeekToolsApiKey = initialSettings?.deepSeekToolsApiKey.orEmpty(),
                    onChoicesEdited = { transform ->
                        asrChoices = AsrChoiceDraft.from(transform(buildSnapshot()))
                    },
                    onCredentialsEdited = { transform ->
                        initialSettings?.let {
                            val next = transform(buildSnapshot())
                            tencentId = next.tencentSecretId
                            tencentKey = next.tencentSecretKey
                            deepSeekToolsKey = next.deepSeekToolsApiKey
                            asrCredentialDraft = com.gameocr.app.data.AsrCredentialDraft.from(next)
                        }
                    },
                    onSaved = { next ->
                        initialSettings = initialSettings?.withImmediateSpeechOptions(next)
                    },
                )
                }
            }

            // —— 译文显示 ——
            item(key = SectionKeys.OVERLAY) {
            SectionCard(title = stringResource(R.string.settings_section_overlay)) {
                val overlayThemeLabel = stringResource(
                    when (overlayTheme) {
                        OverlayTheme.CLASSIC_DARK -> R.string.settings_theme_classic_dark
                        OverlayTheme.AMBER_GOLD -> R.string.settings_theme_amber_gold
                        OverlayTheme.PAPER_LIGHT -> R.string.settings_theme_paper_light
                        OverlayTheme.FROST_GLASS -> R.string.settings_theme_frost_glass
                        OverlayTheme.CUSTOM -> R.string.settings_theme_custom
                    }
                )
                ListItem(
                    headlineContent = {
                        Text(stringResource(R.string.settings_overlay_rendering_title))
                    },
                    supportingContent = { Text(overlayThemeLabel) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { overlayRenderingOpen = true },
                )

                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_OVERLAY_MODE) {
                    OverlaySubsectionLabel(stringResource(R.string.settings_render_mode_label))
                    OverlayDisplayModeCards(
                        renderMode = renderMode,
                        onSelect = { mode -> if (renderMode != mode) renderMode = mode },
                    )
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_skip_free_text_title) {
                        SwitchRow(
                            label = stringResource(R.string.settings_skip_free_text_title),
                            checked = selectionDraft.skipFreeTextTranslation,
                            helpText = stringResource(R.string.settings_skip_free_text_desc),
                        ) { selectionDraft.skipFreeTextTranslation = it }
                    }
                    if (renderMode == RenderMode.BLOCKS) {
                        SettingsSearchTarget(searchTargetRegistry, R.string.settings_translation_switch_button) {
                            TranslationSwitchButtonRow(
                                checked = selectionDraft.translationSwitchButtonEnabled,
                            ) { selectionDraft.translationSwitchButtonEnabled = it }
                        }
                        SettingsSearchTarget(searchTargetRegistry, R.string.settings_bubble_zoom) {
                            SwitchRow(
                                label = stringResource(R.string.settings_bubble_zoom),
                                checked = selectionDraft.bubbleZoomEnabled,
                                helpText = stringResource(R.string.settings_bubble_zoom_desc),
                                onChange = selectionDraft::selectBubbleZoom,
                            )
                        }
                    }
                    if (renderMode == RenderMode.FLOATING_WINDOW) {
                        Text(
                            stringResource(R.string.settings_floating_window_content_label),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            EngineChip(
                                floatingWindowContentMode,
                                com.gameocr.app.data.FloatingWindowContentMode.SRC_AND_DST,
                                stringResource(R.string.settings_floating_window_content_src_and_dst),
                            ) {
                                floatingWindowContentMode = it
                                launchSettingsWrite { viewModel.saveFloatingWindowContentMode(it) }
                            }
                            EngineChip(
                                floatingWindowContentMode,
                                com.gameocr.app.data.FloatingWindowContentMode.DST_ONLY,
                                stringResource(R.string.settings_floating_window_content_dst_only),
                            ) {
                                floatingWindowContentMode = it
                                launchSettingsWrite { viewModel.saveFloatingWindowContentMode(it) }
                            }
                        }
                    }
                }

                // —— 几何项（预览看不到，只能实际触发翻译时看到效果）——
                SettingsSearchTarget(
                    searchTargetRegistry,
                    *(SEARCH_TARGET_OVERLAY_DISPLAY + SEARCH_TARGET_OVERLAY_WINDOW + SEARCH_TARGET_OVERLAY_LAYOUT),
                ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val layoutControlsEnabled =
                    manualOverlayLayoutControlsEnabled(overlayStyleMode, renderMode)
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_overlay_style_adaptive) {
                    AdaptiveScreenToggle(
                        checked = overlayStyleMode == OverlayStyleMode.ADAPTIVE,
                        enabled = renderMode == RenderMode.BLOCKS,
                    ) { enabled ->
                        overlayStyleMode = if (enabled) {
                            OverlayStyleMode.ADAPTIVE
                        } else {
                            OverlayStyleMode.FIXED
                        }
                    }
                }

                if (renderMode == RenderMode.FLOATING_WINDOW) {
                    SwitchRow(stringResource(R.string.settings_floating_window_locked), floatingWindowLocked) {
                        floatingWindowLocked = it
                    }
                    Text(
                        stringResource(R.string.settings_floating_window_locked_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    androidx.compose.material3.OutlinedButton(onClick = {
                        launchSettingsWrite { viewModel.resetFloatingWindowGeometry() }
                    }) {
                        Text(stringResource(R.string.settings_floating_window_reset_geometry))
                    }
                    FloatingWindowAutoCloseSlider(floatingWindowAutoCloseSeconds) {
                        floatingWindowAutoCloseSeconds = it
                    }
                }

                if (renderMode == RenderMode.BLOCKS) {
                    val adaptiveLocksLayout = !layoutControlsEnabled
                    OverlaySubsectionDivider()
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_translation_block_interaction) {
                        TranslationBlockCopyOptions(
                            selected = selectionDraft.translationBlockInteractionMode,
                            onSelect = selectionDraft::selectBlockInteraction,
                        )
                    }

                    OverlaySubsectionDivider()
                    OverlaySubsectionLabel(
                        stringResource(R.string.settings_overlay_layout_label),
                        lockedByAdaptive = adaptiveLocksLayout,
                    )
                    if (adaptiveLocksLayout) {
                        Text(
                            stringResource(R.string.settings_overlay_adaptive_layout_locked),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        OverlayPlacementCards(selected = placement, onSelect = { option -> placement = option })
                        SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_offset) {
                            Text(
                                stringResource(R.string.settings_offset_x_format, offsetX.toInt()),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Slider(value = offsetX, onValueChange = { offsetX = it }, valueRange = -200f..200f)
                            Text(
                                stringResource(R.string.settings_offset_y_format, offsetY.toInt()),
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Slider(value = offsetY, onValueChange = { offsetY = it }, valueRange = -100f..100f)
                        }
                    }
                }
                if (layoutControlsEnabled) {
                    SwitchRow(
                        label = stringResource(R.string.settings_allow_wrap),
                        checked = allowWrap,
                    ) { allowWrap = it }
                    SwitchRow(
                        label = stringResource(R.string.settings_avoid_collision),
                        checked = avoidCollision,
                    ) { avoidCollision = it }
                    Text(
                        stringResource(R.string.settings_avoid_collision_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                    if (settingsLoaded && adjacentBoxMergeAvailableIn(renderMode)) {
                        SwitchRow(stringResource(R.string.settings_merge_adjacent), mergeAdjacent) {
                            mergeAdjacent = it
                        }
                    }
                    if (settingsLoaded && adjacentBoxMergeAvailableIn(renderMode) && mergeAdjacent) {
                        Text(
                            stringResource(R.string.settings_merge_strength_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        val shownMergeStrength = displayedMergeStrength(renderMode, mergeStrength)
                        val mergeStrengthOptions = mergeStrengthOptionsFor(renderMode).map { strength ->
                            strength to when (strength) {
                                com.gameocr.app.data.MergeStrength.CONSERVATIVE ->
                                    R.string.settings_merge_strength_conservative
                                com.gameocr.app.data.MergeStrength.STANDARD ->
                                    R.string.settings_merge_strength_standard
                                com.gameocr.app.data.MergeStrength.AGGRESSIVE ->
                                    R.string.settings_merge_strength_aggressive
                                com.gameocr.app.data.MergeStrength.ALL ->
                                    R.string.settings_merge_strength_all
                            }
                        }
                        SettingsChoiceRow(modifier = Modifier.fillMaxWidth()) {
                            mergeStrengthOptions.forEachIndexed { index, (strength, labelRes) ->
                                SettingsChoiceButton(
                                    selected = shownMergeStrength == strength,
                                    onClick = {
                                        if (mergeStrength != strength) {
                                            mergeStrength = strength
                                        }
                                    },
                                    label = { Text(stringResource(labelRes)) },
                                )
                            }
                        }
                        Text(
                            stringResource(when (shownMergeStrength) {
                                com.gameocr.app.data.MergeStrength.CONSERVATIVE -> R.string.settings_merge_strength_conservative_hint
                                com.gameocr.app.data.MergeStrength.STANDARD -> R.string.settings_merge_strength_standard_hint
                                com.gameocr.app.data.MergeStrength.AGGRESSIVE -> R.string.settings_merge_strength_aggressive_hint
                                com.gameocr.app.data.MergeStrength.ALL -> R.string.settings_merge_strength_all_hint
                            }),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        stringResource(R.string.settings_merge_adjacent_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                }

            }

            // —— 悬浮按钮 ——
            }

            // —— 划词翻译 ——
            item(key = SectionKeys.WORD_SELECT) {
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_WORD_SELECT) {
            SectionCard(title = stringResource(R.string.settings_section_word_select)) {
                SwitchRow(
                    stringResource(R.string.settings_word_select_extract_only),
                    selectionDraft.wordSelectExtractOnly,
                    helpText = stringResource(R.string.settings_word_select_extract_only_help),
                ) { selectionDraft.wordSelectExtractOnly = it }
                SwitchRow(
                    stringResource(R.string.settings_word_select_precise_adjust),
                    selectionDraft.wordSelectPreciseAdjust,
                    helpText = stringResource(R.string.settings_word_select_precise_adjust_help)
                ) { selectionDraft.wordSelectPreciseAdjust = it }
                SwitchRow(
                    stringResource(R.string.settings_word_select_card_mode),
                    selectionDraft.wordSelectCardMode || selectionDraft.wordSelectExtractOnly,
                    enabled = !selectionDraft.wordSelectExtractOnly,
                    helpText = stringResource(R.string.settings_word_select_card_mode_help)
                ) { selectionDraft.wordSelectCardMode = it }
                SwitchRow(
                    stringResource(R.string.settings_word_select_remember_region),
                    selectionDraft.wordSelectRememberRegion,
                    helpText = stringResource(R.string.settings_word_select_remember_region_help)
                ) { selectionDraft.wordSelectRememberRegion = it }
                SwitchRow(
                    stringResource(R.string.settings_floating_window_auto_hide),
                    floatingWindowAutoHideWhenObstructing,
                    helpText = stringResource(R.string.settings_floating_window_auto_hide_help)
                ) {
                    floatingWindowAutoHideWhenObstructing = it
                }
            }
            }
            }

            item(key = SectionKeys.CAPTURE_REGION) {
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_CAPTURE_REGION) {
            SectionCard(title = stringResource(R.string.settings_section_capture_region)) {
                SwitchRow(
                    stringResource(R.string.settings_capture_region_border_enabled),
                    selectionDraft.captureRegionBorderEnabled,
                ) { selectionDraft.captureRegionBorderEnabled = it }
                SwitchRow(
                    stringResource(R.string.settings_capture_region_hide_on_capture),
                    selectionDraft.captureRegionHideOnCapture,
                ) { selectionDraft.captureRegionHideOnCapture = it }
                SwitchRow(
                    stringResource(R.string.settings_capture_region_move_enabled),
                    selectionDraft.captureRegionAdjustmentEnabled,
                    helpText = stringResource(R.string.settings_capture_region_move_help),
                ) { selectionDraft.captureRegionAdjustmentEnabled = it }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) {
                            captureRegionStyleExpanded = !captureRegionStyleExpanded
                        }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            R.string.settings_capture_region_style_customization
                        ),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.graphicsLayer {
                            rotationZ = if (captureRegionStyleExpanded) 180f else 0f
                        },
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                if (captureRegionStyleExpanded) {
                    VisualColorPickerRow(
                        stringResource(R.string.settings_capture_region_border_color),
                        captureRegionBorderColor,
                    ) { color ->
                        captureRegionBorderColor = color
                        launchSettingsWrite { viewModel.saveCaptureRegionBorderColor(color) }
                    }
                    Text(
                        stringResource(
                            R.string.settings_capture_region_border_width_format,
                            captureRegionBorderWidth.roundToInt(),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = captureRegionBorderWidth,
                        onValueChange = { captureRegionBorderWidth = it },
                        onValueChangeFinished = {
                            launchSettingsWrite {
                                viewModel.saveCaptureRegionBorderWidth(
                                    captureRegionBorderWidth.roundToInt()
                                )
                            }
                        },
                        valueRange = MIN_CAPTURE_REGION_BORDER_WIDTH_DP.toFloat()..
                            MAX_CAPTURE_REGION_BORDER_WIDTH_DP.toFloat(),
                        steps = MAX_CAPTURE_REGION_BORDER_WIDTH_DP -
                            MIN_CAPTURE_REGION_BORDER_WIDTH_DP - 1,
                    )
                    Text(
                        stringResource(R.string.settings_floating_window_border_style_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    val captureBorderOptions = listOf(
                        CaptureRegionBorderStyle.SOLID to R.string.settings_border_style_solid,
                        CaptureRegionBorderStyle.DASHED to R.string.settings_border_style_dashed,
                        CaptureRegionBorderStyle.DOTTED to R.string.settings_border_style_dotted,
                    )
                    SettingsChoiceRow(Modifier.fillMaxWidth()) {
                        captureBorderOptions.forEach { (style, labelRes) ->
                            SettingsChoiceButton(
                                selected = captureRegionBorderStyle == style,
                                onClick = {
                                    captureRegionBorderStyle = style
                                },
                                label = { Text(stringResource(labelRes)) },
                            )
                        }
                    }
                }
            }
            }
            }

            // —— 输入翻译 ——
            item(key = SectionKeys.INPUT_TRANSLATION) {
            SettingsSearchTarget(
                searchTargetRegistry,
                R.string.settings_search_item_input_translation,
            ) {
            SectionCard(title = stringResource(R.string.settings_section_input_translation)) {
                Text(
                    stringResource(R.string.settings_input_translation_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.settings_input_translation_double_action),
                    style = MaterialTheme.typography.labelLarge,
                )
                SettingsChoiceRow(modifier = Modifier.fillMaxWidth()) {
                    InputTranslationDoubleAction.entries.forEachIndexed { index, action ->
                        SettingsChoiceButton(
                            selected = inputTranslationDoubleAction == action,
                            onClick = {
                                inputTranslationDoubleAction = action
                            },
                            label = {
                                Text(
                                    stringResource(
                                        when (action) {
                                            InputTranslationDoubleAction.FULL_SCREEN ->
                                                R.string.settings_input_translation_double_full_screen
                                            InputTranslationDoubleAction.WORD_SELECT ->
                                                R.string.settings_input_translation_double_word_select
                                        }
                                    )
                                )
                            },
                        )
                    }
                }
                Text(
                    stringResource(R.string.settings_input_translation_double_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.settings_input_translation_permission),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    enabled = !accessibilityServiceEnabled,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        scope.launch {
                            if (!viewModel.enableAccessibilityIfReady()) {
                                context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (accessibilityServiceEnabled) {
                                R.string.settings_btn_a11y_enabled
                            } else {
                                R.string.settings_btn_open_a11y
                            }
                        )
                    )
                }
            }
            }
            }

            // —— 循环触发器 ——
            item(key = SectionKeys.TRIGGER) {
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_TRIGGER) {
            SectionCard(title = stringResource(R.string.settings_section_trigger)) {
                SettingsSearchTarget(
                    searchTargetRegistry,
                    R.string.settings_search_item_loop_trigger_mode,
                    R.string.settings_search_item_loop_interval,
                ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_loop_trigger_mode_label),
                    style = MaterialTheme.typography.labelLarge,
                )
                val loopTriggerOptions = listOf(
                    LoopTriggerMode.FIXED_INTERVAL to R.string.settings_loop_trigger_fixed,
                    LoopTriggerMode.WAIT_FOR_TEXT_COMPLETE to R.string.settings_loop_trigger_smart,
                    LoopTriggerMode.SETTLED_PAGE to R.string.settings_loop_trigger_settled,
                )
                SettingsChoiceRow(Modifier.fillMaxWidth()) {
                    loopTriggerOptions.forEach { (mode, labelRes) ->
                        SettingsChoiceButton(
                            selected = loopTriggerMode == mode,
                            onClick = { if (loopTriggerMode != mode) loopTriggerMode = mode },
                            weight = if (mode == LoopTriggerMode.WAIT_FOR_TEXT_COMPLETE) 1.6f else 1f,
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
                if (loopTriggerMode == LoopTriggerMode.FIXED_INTERVAL) {
                    OutlinedTextField(
                        value = loopInterval,
                        onValueChange = { loopInterval = it.filter { c -> c.isDigit() } },
                        label = { Text(stringResource(R.string.settings_loop_interval_label)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                } else {
                    Text(
                        stringResource(
                            R.string.settings_loop_text_stable_duration_format,
                            loopTextStableDurationMs,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = loopTextStableDurationMs.toFloat(),
                        onValueChange = {
                            loopTextStableDurationMs =
                                ((it / 100f).roundToInt() * 100L).coerceIn(
                                    LoopFrameStabilityPolicy.MIN_STABLE_DURATION_MS,
                                    LoopFrameStabilityPolicy.MAX_STABLE_DURATION_MS,
                                )
                        },
                        valueRange = LoopFrameStabilityPolicy.MIN_STABLE_DURATION_MS.toFloat()..
                            LoopFrameStabilityPolicy.MAX_STABLE_DURATION_MS.toFloat(),
                        steps = 18,
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.settings_loop_text_stable_faster),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            stringResource(R.string.settings_loop_text_stable_complete),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (loopTriggerMode == LoopTriggerMode.WAIT_FOR_TEXT_COMPLETE) {
                    Text(
                        stringResource(R.string.settings_loop_text_stable_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_loop_region) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.settings_loop_text_region_mode_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        EngineChip(
                            loopTextRegionMode,
                            LoopTextRegionMode.AUTO,
                            stringResource(R.string.settings_loop_text_region_auto),
                        ) { loopTextRegionMode = it }
                        EngineChip(
                            loopTextRegionMode,
                            LoopTextRegionMode.LOWER_SCREEN_FIRST,
                            stringResource(R.string.settings_loop_text_region_lower),
                        ) { loopTextRegionMode = it }
                        EngineChip(
                            loopTextRegionMode,
                            LoopTextRegionMode.ANYWHERE,
                            stringResource(R.string.settings_loop_text_region_anywhere),
                        ) { loopTextRegionMode = it }
                    }
                    Text(
                        stringResource(R.string.settings_loop_text_region_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SwitchRow(
                        label = stringResource(R.string.settings_loop_translate_region_only_label),
                        checked = loopTranslateRegionOnly,
                        helpText = stringResource(R.string.settings_loop_translate_region_only_hint),
                    ) { loopTranslateRegionOnly = it }
                    }
                    }
                    }
                }
                }
                }
                SwitchRow(
                    label = stringResource(R.string.settings_loop_capture_vibration),
                    checked = loopCaptureVibrationEnabled,
                ) { loopCaptureVibrationEnabled = it }
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_loop_similarity) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchRow(
                    stringResource(R.string.settings_loop_skip_similar_label),
                    loopSkipSimilarFrames
                ) { loopSkipSimilarFrames = it }
                Text(
                    stringResource(
                        R.string.settings_loop_similarity_format,
                        (loopFrameSimilarityThreshold * 100f).roundToInt()
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (loopSkipSimilarFrames) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Slider(
                    value = loopFrameSimilarityThreshold,
                    onValueChange = {
                        loopFrameSimilarityThreshold =
                            ((it * 100f).roundToInt() / 100f).coerceIn(
                                LoopFrameChangePolicy.MIN_SIMILARITY_THRESHOLD,
                                LoopFrameChangePolicy.MAX_SIMILARITY_THRESHOLD
                            )
                    },
                    enabled = loopSkipSimilarFrames,
                    valueRange = LoopFrameChangePolicy.MIN_SIMILARITY_THRESHOLD..
                        LoopFrameChangePolicy.MAX_SIMILARITY_THRESHOLD,
                    steps = 48
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.settings_loop_similarity_resource_saving),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(R.string.settings_loop_similarity_sensitive),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    stringResource(R.string.settings_loop_similarity_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                }
                }
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_a11y_volume) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SwitchRow(stringResource(R.string.settings_a11y_volume_label), a11yVolume) { a11yVolume = it }
                Text(
                    stringResource(R.string.settings_a11y_volume_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    enabled = !accessibilityServiceEnabled,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        scope.launch {
                            if (!viewModel.enableAccessibilityIfReady()) {
                                context.startActivity(Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(
                            if (accessibilityServiceEnabled) {
                                R.string.settings_btn_a11y_enabled
                            } else {
                                R.string.settings_btn_open_a11y
                            }
                        )
                    )
                }
                }
                }
            }

            // —— 悬浮按钮 ——
            }

            }

            item(key = SectionKeys.GESTURES) {
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_GESTURES) {
                    GestureSettingsOverview(
                        globalGesturesEnabled = gestureUi.globalEnabled,
                        onGlobalGesturesChange = { gestureUi.globalEnabled = it },
                        onOpen = { page -> floatingSettingsPage = page },
                    )
                }
            }

            item(key = SectionKeys.FLOATING) {
                SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_FLOATING, *SEARCH_TARGET_ARC_MENU) {
                    FloatingSettingsOverview(
                        appearance = floatingAppearanceContent,
                        menuMode = {
                            SettingsSearchTarget(searchTargetRegistry, R.string.settings_quick_panel_enabled) {
                                QuickPanelSettingsControl(
                                    enabled = quickPanelEnabled,
                                    loaded = settingsLoaded,
                                    onChange = { floatingDraft.quickPanelEnabled = it },
                                )
                            }
                        },
                        dockSummary = stringResource(if (floatingSnapEdge) R.string.main_status_enabled else R.string.common_close),
                        quickPanelEnabled = quickPanelEnabled,
                        compatibility = {
                            SettingsSearchTarget(searchTargetRegistry, R.string.settings_floating_button_compatibility) {
                                SwitchRow(
                                    label = stringResource(R.string.settings_floating_button_compatibility),
                                    checked = floatingCompatibilityEnabled,
                                    enabled = initialSettings != null,
                                    helpText = stringResource(R.string.settings_floating_button_compatibility_hint),
                                ) { floatingCompatibilityEnabled = it }
                            }
                        },
                        onOpen = { page ->
                            if (canOpenFloatingSettingsPage(page, quickPanelEnabled)) floatingSettingsPage = page
                        },
                    )
                }
            }

            item(key = SectionKeys.DEVELOPER) {
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_DEVELOPER) {
            SectionCard(
                title = stringResource(R.string.settings_section_developer),
            ) {
                SwitchRow(
                    label = stringResource(R.string.settings_developer_mode_label),
                    checked = developerOptionsEnabled,
                    helpText = stringResource(R.string.settings_developer_mode_hint),
                ) { developerOptionsEnabled = it }
                if (developerOptionsEnabled) {
                    Column(
                        modifier = Modifier.padding(start = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SwitchRow(
                            label = stringResource(R.string.settings_share_entire_screen),
                            checked = shareEntireScreen,
                        ) { shareEntireScreen = it }
                        SwitchRow(
                            label = stringResource(R.string.settings_performance_overlay_label),
                            checked = performanceOverlayEnabled,
                            helpText = stringResource(R.string.settings_performance_overlay_hint),
                        ) { performanceOverlayEnabled = it }
                        SwitchRow(
                            label = stringResource(R.string.settings_disable_translation_cache_label),
                            checked = disableTranslationCache,
                            helpText = stringResource(R.string.settings_disable_translation_cache_hint),
                        ) { disableTranslationCache = it }
                        SwitchRow(
                            label = stringResource(R.string.settings_hide_ocr_no_text_hint_label),
                            checked = hideOcrNoTextHint,
                            helpText = stringResource(R.string.settings_hide_ocr_no_text_hint_hint),
                        ) { hideOcrNoTextHint = it }
                        SwitchRow(
                            label = stringResource(R.string.settings_ocr_red_box_mode_label),
                            checked = ocrRedBoxModeEnabled,
                            helpText = stringResource(R.string.settings_ocr_red_box_mode_hint),
                        ) { ocrRedBoxModeEnabled = it }
                        if (ocrRedBoxModeEnabled) {
                            Column(
                                modifier = Modifier.padding(start = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SwitchRow(
                                    stringResource(R.string.settings_ocr_red_box_source_label),
                                    ocrRedBoxShowSourceText,
                                ) { ocrRedBoxShowSourceText = it }
                                SwitchRow(
                                    stringResource(R.string.settings_ocr_red_box_translation_label),
                                    ocrRedBoxShowTranslation,
                                ) { ocrRedBoxShowTranslation = it }
                                Text(
                                    stringResource(R.string.settings_ocr_red_box_translation_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // —— 网络（全局，跨 OCR / 翻译）——
            }

            }

            item(key = SectionKeys.NETWORK) {
            SettingsSearchTarget(searchTargetRegistry, *SEARCH_TARGET_NETWORK) {
            SectionCard(title = stringResource(R.string.settings_section_network)) {
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_api_timeout) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.settings_api_timeout_format, apiTimeoutSec.toInt()),
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = apiTimeoutSec,
                    onValueChange = { apiTimeoutSec = it },
                    valueRange = 5f..120f,
                    steps = 22
                )
                Text(
                    stringResource(R.string.settings_api_timeout_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                }
                }

                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_cleartext_hosts) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val cleartextHostError = cleartextHostsValidation.firstIssue?.let { issue ->
                    val messageRes = when (issue.kind) {
                        CleartextHostIssueKind.SCHEME -> R.string.settings_cleartext_hosts_error_scheme
                        CleartextHostIssueKind.PATH_OR_PARAMETERS ->
                            R.string.settings_cleartext_hosts_error_path
                        CleartextHostIssueKind.PORT -> R.string.settings_cleartext_hosts_error_port
                        CleartextHostIssueKind.INVALID_HOST ->
                            R.string.settings_cleartext_hosts_error_invalid
                    }
                    stringResource(messageRes, issue.lineNumber)
                }
                Text(
                    stringResource(R.string.settings_cleartext_hosts_label),
                    style = MaterialTheme.typography.labelLarge
                )
                OutlinedTextField(
                    value = cleartextHostsText,
                    onValueChange = { cleartextHostsText = it },
                    placeholder = { Text(stringResource(R.string.settings_cleartext_hosts_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    minLines = 2,
                    isError = cleartextHostError != null,
                    supportingText = cleartextHostError?.let { message ->
                        { Text(message) }
                    }
                )
                Text(
                    stringResource(R.string.settings_cleartext_hosts_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                }
                }

                // —— 端侧 LLM 下载源 ——
                // 放在网络 section（而非端侧 LLM section）：
                //   1) 选源是网络行为，跟"明文白名单 / 超时"是同一层抽象；
                //   2) 用户切 chip 时不必每次重看 radio 列表，UI 更紧凑。
                // Radio 切换立即落盘，避免用户切完忘点下载导致丢失；自定义 URL 字段编辑频繁，
                // 仅在切回别的 radio 或点下载时落盘。
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_llm_mirror) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.llm_mirror_section_label),
                    style = MaterialTheme.typography.labelLarge
                )
                val saveLlmMirrorNow: (com.gameocr.app.data.LlmMirrorChoice) -> Unit = { c ->
                    llmMirrorChoice = c
                    launchSettingsWrite { viewModel.saveLlmMirror(c, llmMirror) }
                }
                LlmMirrorRadioRow(
                    label = stringResource(R.string.llm_mirror_hf_official),
                    selected = llmMirrorChoice == com.gameocr.app.data.LlmMirrorChoice.HF_OFFICIAL,
                    enabled = true
                ) { saveLlmMirrorNow(com.gameocr.app.data.LlmMirrorChoice.HF_OFFICIAL) }
                LlmMirrorRadioRow(
                    label = stringResource(R.string.llm_mirror_hf_mirror),
                    selected = llmMirrorChoice == com.gameocr.app.data.LlmMirrorChoice.HF_MIRROR,
                    enabled = true
                ) { saveLlmMirrorNow(com.gameocr.app.data.LlmMirrorChoice.HF_MIRROR) }
                LlmMirrorRadioRow(
                    label = stringResource(R.string.llm_mirror_custom),
                    selected = llmMirrorChoice == com.gameocr.app.data.LlmMirrorChoice.CUSTOM,
                    enabled = true
                ) { saveLlmMirrorNow(com.gameocr.app.data.LlmMirrorChoice.CUSTOM) }
                if (llmMirrorChoice == com.gameocr.app.data.LlmMirrorChoice.CUSTOM) {
                    OutlinedTextField(
                        value = llmMirror,
                        onValueChange = { llmMirror = it },
                        label = { Text(stringResource(R.string.llm_mirror_label)) },
                        placeholder = { Text(stringResource(R.string.llm_mirror_placeholder)) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                }
                }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.settings_model_network_test_label),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        stringResource(R.string.settings_model_network_test_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = ::startModelNetworkTest,
                        enabled = !modelNetworkTestRunning,
                    ) {
                        if (modelNetworkTestRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            stringResource(
                                if (modelNetworkTestRunning) {
                                    R.string.settings_model_network_test_running
                                } else {
                                    R.string.settings_model_network_test_action
                                }
                            )
                        )
                    }
                    modelNetworkTestResults.forEach { result ->
                        val targetName = stringResource(modelNetworkTargetLabel(result.target))
                        Text(
                            text = if (result.successful) {
                                stringResource(
                                    R.string.settings_model_network_test_success,
                                    targetName,
                                    result.elapsedMs,
                                )
                            } else {
                                stringResource(
                                    R.string.settings_model_network_test_failure,
                                    modelNetworkFailureMessage(context, result),
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (result.successful) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                    }
                }
            }

            // 给 FAB 留出底部空间，避免最后一项被遮挡
            }

            }

            item(key = "bottom_spacer") {
                Box(modifier = Modifier.size(80.dp))
            }
            }
            }

            if (overlayPreviewSticky && overlayRenderingOpen) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .zIndex(1f),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 3.dp,
                ) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        OverlayPreviewCard(
                            renderMode = renderMode,
                            floatingWindowContentMode = floatingWindowContentMode,
                            floatingWindowLocked = floatingWindowLocked,
                            theme = overlayTheme,
                            customBg = customBg,
                            customFg = customFg,
                            customBorder = customBorder,
                            customBorderW = customBorderW,
                            customBorderStyle = customBorderStyle,
                            textSize = textSize,
                            alpha = alpha,
                            overlayTypeface = overlayFontTypeface,
                            textStyle = overlayTextStyle
                        )
                    }
                }
            }

            // 搜索下拉：浮在 Column 之上。匹配项点击后滚到对应 section 顶部并关闭搜索。
            if (searchActive && searchQuery.isNotBlank()) {
                val searchCurrentValues = mapOf(
                    settingsSearchEntryId(R.string.settings_search_item_translator_engine) to translatorEngine.name,
                    settingsSearchEntryId(R.string.settings_search_item_source_lang) to sourceLang,
                    settingsSearchEntryId(R.string.settings_search_item_target_lang) to targetLang,
                    settingsSearchEntryId(R.string.settings_search_item_ocr_switch) to ocrEngine.name,
                    settingsSearchEntryId(R.string.settings_translation_output_layout_label) to translationOutputLayout.name,
                    settingsSearchEntryId(R.string.settings_translation_output_direction_label) to translationOutputDirection.name,
                    settingsSearchEntryId(R.string.settings_search_item_render_mode) to renderMode.name,
                    settingsSearchEntryId(R.string.settings_search_item_placement) to placement.name,
                    settingsSearchEntryId(R.string.settings_search_item_overlay_theme) to overlayTheme.name,
                    settingsSearchEntryId(R.string.settings_search_item_loop_trigger_mode) to loopTriggerMode.name,
                    settingsSearchEntryId(R.string.settings_search_item_loop_region) to loopTextRegionMode.name,
                    settingsSearchEntryId(R.string.settings_search_item_llm_mirror) to llmMirrorChoice.name,
                )
                val deepSeekTts = ttsEnabled && ttsProvider == TtsProvider.DEEPSEEK
                val matches = remember(searchQuery, searchCurrentValues, quickPanelEnabled, deepSeekTts, context) {
                    settingsSearchResults(searchQuery, searchCurrentValues, quickPanelEnabled, deepSeekTts, context::getString)
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .heightIn(max = 320.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                ) {
                    if (matches.isEmpty()) {
                        Text(
                            stringResource(R.string.settings_search_no_match),
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn {
                            items(matches) { entry ->
                                ListItem(
                                    headlineContent = { Text(stringResource(entry.itemLabelRes)) },
                                    supportingContent = {
                                        Text(
                                            listOfNotNull(
                                                stringResource(entry.sectionLabelRes),
                                                searchCurrentValues[entry.entryId]?.takeIf(String::isNotBlank),
                                            ).joinToString(" ")
                                        )
                                    },
                                    colors = ListItemDefaults.colors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    modifier = Modifier.clickable {
                                        if (entry.targetId == R.string.settings_openai_request_options_title ||
                                            entry.targetId == R.string.settings_search_item_thinking_mode
                                        ) {
                                            promptAdvancedExpanded = true
                                        }
                                        if (entry.targetId in ASR_ADVANCED_SEARCH_TARGETS) asrAdvancedExpanded = true
                                        if (entry.targetId in CAPTURE_REGION_STYLE_SEARCH_TARGET_RES_IDS) {
                                            captureRegionStyleExpanded = true
                                        }
                                        if (entry.targetId in ORIENTATION_SEARCH_TARGET_RES_IDS) {
                                            textOrientationExpanded = true
                                        }
                                        closeSearch()
                                        when (entry.targetId) {
                                            R.string.settings_search_item_local_llm_model,
                                            R.string.model_init_gpu_backend,
                                            R.string.model_advanced_init -> if (localLlmDeviceCapable) {
                                                openModelInitialization = entry.targetId != R.string.settings_search_item_local_llm_model
                                                modelManagementDetailsId = selectedLocalModel?.takeIf {
                                                    openModelInitialization && isLocalLlmEngine(translatorEngine) &&
                                                        it.id == selectedLocalModelId(buildSnapshot())
                                                }?.id
                                                showModelManagement = true
                                                return@clickable
                                            }
                                        }
                                        if (entry.targetId in OVERLAY_RENDERING_SEARCH_TARGET_RES_IDS) {
                                            pendingOverlayRenderingSearchTarget = entry.targetId
                                            overlayRenderingOpen = true
                                            return@clickable
                                        }
                                        floatingSettingsPageForTarget(entry.targetId, quickPanelEnabled)?.let { page ->
                                            if (canOpenFloatingSettingsPage(page, quickPanelEnabled)) {
                                                pendingFloatingSearchTarget = entry.targetId
                                                floatingSettingsPage = page
                                                return@clickable
                                            }
                                        }
                                        scope.launch {
                                            settingsSectionIndex(entry.sectionKey)?.let { index ->
                                                listState.scrollToItem(index)
                                                repeat(4) {
                                                    withFrameNanos { }
                                                    val requester = searchTargetRegistry.latest(entry.targetId)
                                                    if (requester != null) {
                                                        requester.bringIntoView()
                                                        return@launch
                                                    }
                                                }
                                                if (entry.requiredTranslatorEngine != null) {
                                                    searchTargetRegistry.latest(
                                                        R.string.settings_search_item_translator_engine
                                                    )?.bringIntoView()
                                                }
                                            }
                                        }
                                    }
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberUsageAccessGranted(context: Context): Boolean {
    var granted by remember(context) { mutableStateOf(isUsageAccessGranted(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = isUsageAccessGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return granted
}

internal fun usageAccessPackageUri(packageName: String): String = "package:$packageName"

private fun ttsProviderGroupLabelRes(group: TtsProviderGroup): Int = when (group) {
    TtsProviderGroup.ON_DEVICE -> R.string.settings_tts_group_on_device
    TtsProviderGroup.LOCAL -> R.string.settings_tts_group_local
    TtsProviderGroup.ONLINE -> R.string.settings_tts_group_online
}

private fun ttsProviderLabelRes(provider: TtsProvider): Int = when (provider) {
    TtsProvider.SYSTEM -> R.string.settings_tts_provider_system
    TtsProvider.GENERIC_HTTP -> R.string.settings_tts_provider_generic_http
    TtsProvider.VOLCENGINE -> R.string.settings_tts_provider_volc
    TtsProvider.MINIMAX -> R.string.settings_tts_provider_minimax
    TtsProvider.MIMO -> R.string.settings_tts_provider_mimo
    TtsProvider.DEEPSEEK -> R.string.deepseek_provider_name
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TtsSettings(
    searchTargetRegistry: SettingsSearchTargetRegistry,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    provider: TtsProvider,
    onProviderChange: (TtsProvider) -> Unit,
    voice: String,
    onVoiceChange: (String) -> Unit,
    systemVoices: List<SystemTtsVoiceOption>,
    systemVoicesLoading: Boolean,
    systemVoicesError: String?,
    onRefreshSystemVoices: () -> Unit,
    testText: String,
    previewLanguageTag: String,
    onTestTextChange: (String) -> Unit,
    testRunning: Boolean,
    testMessage: String?,
    testSuccess: Boolean,
    onTest: (String) -> Unit,
    emotion: String,
    onEmotionChange: (String) -> Unit,
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    pitch: Float,
    onPitchChange: (Float) -> Unit,
    gainDb: Int,
    onGainDbChange: (Int) -> Unit,
    httpBaseUrl: String,
    onHttpBaseUrlChange: (String) -> Unit,
    httpBearerToken: String,
    onHttpBearerTokenChange: (String) -> Unit,
    httpResponseMode: TtsHttpResponseMode,
    onHttpResponseModeChange: (TtsHttpResponseMode) -> Unit,
    volcengineResource: VolcengineTtsResource,
    onVolcengineResourceChange: (VolcengineTtsResource) -> Unit,
    volcengineBaseUrl: String,
    onVolcengineBaseUrlChange: (String) -> Unit,
    volcengineApiKey: String,
    onVolcengineApiKeyChange: (String) -> Unit,
    volcengineSpeaker: String,
    onVolcengineSpeakerChange: (String) -> Unit,
    volcengineModel: String,
    onVolcengineModelChange: (String) -> Unit,
    volcengineContext: String,
    onVolcengineContextChange: (String) -> Unit,
    volcenginePitch: Int,
    onVolcenginePitchChange: (Int) -> Unit,
    volcengineToneFidelity: Boolean,
    onVolcengineToneFidelityChange: (Boolean) -> Unit,
    miniMaxModel: MiniMaxTtsModel,
    onMiniMaxModelChange: (MiniMaxTtsModel) -> Unit,
    miniMaxBaseUrl: String,
    onMiniMaxBaseUrlChange: (String) -> Unit,
    miniMaxApiKey: String,
    onMiniMaxApiKeyChange: (String) -> Unit,
    miniMaxVoice: String,
    onMiniMaxVoiceChange: (String) -> Unit,
    onLoadMiniMaxManagedVoices: suspend (String, String) -> List<MiniMaxManagedVoice>,
    onCloneMiniMaxVoice: suspend (MiniMaxVoiceCloneRequest) -> MiniMaxVoiceCreationResult,
    onDesignMiniMaxVoice: suspend (MiniMaxVoiceDesignRequest) -> MiniMaxVoiceCreationResult,
    onPlayMiniMaxTrialAudio: suspend (String) -> Unit,
    onGenerateMiniMaxVoiceDescription: suspend (String) -> String,
    onPreviewMiniMaxVoice: suspend (String, String) -> Unit,
    onDeleteMiniMaxVoice: suspend (String, String, MiniMaxManagedVoice) -> Unit,
    miniMaxEmotion: String,
    onMiniMaxEmotionChange: (String) -> Unit,
    miniMaxSpeed: Float,
    onMiniMaxSpeedChange: (Float) -> Unit,
    miniMaxPitch: Int,
    onMiniMaxPitchChange: (Int) -> Unit,
    mimoModel: MimoTtsModel,
    onMimoModelChange: (MimoTtsModel) -> Unit,
    mimoBaseUrl: String,
    onMimoBaseUrlChange: (String) -> Unit,
    mimoApiKey: String,
    onMimoApiKeyChange: (String) -> Unit,
    mimoVoice: String,
    onMimoVoiceChange: (String) -> Unit,
    mimoInstruction: String,
    onMimoInstructionChange: (String) -> Unit,
    mimoVoiceDesignPrompt: String,
    onMimoVoiceDesignPromptChange: (String) -> Unit,
    mimoVoiceCloneInstruction: String,
    onMimoVoiceCloneInstructionChange: (String) -> Unit,
    mimoStyleGenerating: Boolean,
    mimoStyleMessage: String?,
    onPolishMimoStyle: (MimoTtsModel, String) -> Unit,
    mimoVoiceDesignGenerating: Boolean,
    mimoVoiceDesignMessage: String?,
    onGenerateMimoVoiceDesign: (String) -> Unit,
    mimoVoiceSampleUri: String,
    onMimoVoiceSampleUriChange: (String) -> Unit,
    deepSeekApiKey: String,
    savedDeepSeekApiKey: String,
    onDeepSeekApiKeyChange: (String) -> Unit,
    deepSeekVoice: com.gameocr.app.data.DeepSeekTtsVoice,
    onDeepSeekVoiceChange: (com.gameocr.app.data.DeepSeekTtsVoice) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SwitchRow(
            label = stringResource(R.string.settings_tts_enable),
            checked = enabled,
            helpText = stringResource(R.string.settings_tts_enable_hint),
            onChange = onEnabledChange,
        )
        if (!enabled) return@Column
        val context = LocalContext.current
        val mimoVoiceSampleLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            uri ?: return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onMimoVoiceSampleUriChange(uri.toString())
        }
        TtsProviderGroup.entries.forEach { group ->
            Text(
                stringResource(ttsProviderGroupLabelRes(group)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TtsProvider.entries
                    .filter { ttsProviderGroup(it) == group }
                    .forEach { option ->
                        EngineChip(
                            provider,
                            option,
                            stringResource(ttsProviderLabelRes(option)),
                            onSelect = onProviderChange,
                        )
                    }
            }
        }
        Text(
            stringResource(
                when (provider) {
                    TtsProvider.SYSTEM -> R.string.settings_tts_system_hint
                    TtsProvider.VOLCENGINE -> R.string.settings_tts_volcengine_hint
                    TtsProvider.MINIMAX -> R.string.settings_tts_minimax_hint
                    TtsProvider.MIMO -> R.string.settings_tts_mimo_hint
                    TtsProvider.DEEPSEEK -> R.string.settings_tts_deepseek_hint
                    else -> R.string.settings_tts_http_hint
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (provider) {
            TtsProvider.SYSTEM -> {
                SystemTtsVoicePicker(
                    value = voice,
                    voices = systemVoices,
                    loading = systemVoicesLoading,
                    error = systemVoicesError,
                    onValueChange = onVoiceChange,
                    onRefresh = onRefreshSystemVoices,
                )
                TtsSpeedPitchControls(speed, onSpeedChange, pitch, onPitchChange)
            }
            TtsProvider.GENERIC_HTTP -> {
                TtsVoiceField(voice, onVoiceChange)
                TtsEmotionField(emotion, onEmotionChange)
                TtsSpeedPitchControls(speed, onSpeedChange, pitch, onPitchChange)
                OutlinedTextField(
                    value = httpBaseUrl,
                    onValueChange = onHttpBaseUrlChange,
                    label = { Text(stringResource(R.string.settings_tts_http_base_url)) },
                    placeholder = { Text(stringResource(R.string.settings_tts_http_base_url_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                SecretTextField(
                    value = httpBearerToken,
                    onValueChange = onHttpBearerTokenChange,
                    label = stringResource(R.string.settings_tts_http_token),
                    placeholder = stringResource(R.string.settings_tts_http_token_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.settings_tts_http_response_mode),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    EngineChip(
                        httpResponseMode,
                        TtsHttpResponseMode.BINARY_AUDIO,
                        stringResource(R.string.settings_tts_response_binary),
                        onSelect = onHttpResponseModeChange,
                    )
                    EngineChip(
                        httpResponseMode,
                        TtsHttpResponseMode.JSON_BASE64,
                        stringResource(R.string.settings_tts_response_json_base64),
                        onSelect = onHttpResponseModeChange,
                    )
                }
            }
            TtsProvider.VOLCENGINE -> {
                val volcengineResourceLabels = mapOf(
                    VolcengineTtsResource.PRESET_VOICE_2_0 to
                        stringResource(R.string.settings_tts_volcengine_preset_resource),
                    VolcengineTtsResource.VOICE_CLONE_2_0 to
                        stringResource(R.string.settings_tts_volcengine_clone_resource),
                )
                SettingsOptionDropdown(
                    label = stringResource(R.string.settings_tts_volcengine_resource),
                    value = volcengineResource,
                    options = VolcengineTtsResource.entries,
                    optionLabel = { resource -> volcengineResourceLabels[resource].orEmpty() },
                    onValueChange = onVolcengineResourceChange,
                )
                TtsApiBaseUrlSelector(
                    value = volcengineBaseUrl,
                    options = listOf(
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_volcengine_official),
                            DEFAULT_VOLCENGINE_TTS_BASE_URL,
                        ),
                    ),
                    onValueChange = onVolcengineBaseUrlChange,
                    endpointResolver = ::volcengineTtsEndpointUrlOrNull,
                    showSelectedUrl = false,
                    showResolvedEndpoint = false,
                )
                SecretTextField(
                    value = volcengineApiKey,
                    onValueChange = onVolcengineApiKeyChange,
                    label = stringResource(R.string.settings_tts_api_key),
                    placeholder = stringResource(R.string.settings_tts_api_key_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = volcengineSpeaker,
                    onValueChange = onVolcengineSpeakerChange,
                    label = { Text(stringResource(R.string.settings_tts_voice_id)) },
                    placeholder = { Text("zh_female_vv_uranus_bigtts") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                if (volcengineResource == VolcengineTtsResource.VOICE_CLONE_2_0) {
                    OutlinedTextField(
                        value = volcengineModel,
                        onValueChange = onVolcengineModelChange,
                        label = { Text(stringResource(R.string.settings_tts_model)) },
                        placeholder = { Text("seed-tts-2.0-standard") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    SwitchRow(
                        label = stringResource(R.string.settings_tts_volcengine_tone_fidelity),
                        checked = volcengineToneFidelity,
                        helpText = stringResource(R.string.settings_tts_volcengine_tone_fidelity_hint),
                        onChange = onVolcengineToneFidelityChange,
                    )
                } else {
                    OutlinedTextField(
                        value = volcengineContext,
                        onValueChange = onVolcengineContextChange,
                        label = { Text(stringResource(R.string.settings_tts_volcengine_context)) },
                        placeholder = {
                            Text(stringResource(R.string.settings_tts_volcengine_context_placeholder))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                    )
                }
                Text(
                    stringResource(R.string.settings_tts_volcengine_pitch_format, volcenginePitch),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = volcenginePitch.coerceIn(-12, 12).toFloat(),
                    onValueChange = { onVolcenginePitchChange(it.roundToInt()) },
                    valueRange = -12f..12f,
                    steps = 23,
                )
            }
            // DeepSeek TTS has no speech rate or pitch parameters, so no controls are shown.
            TtsProvider.DEEPSEEK -> {
                SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_tts_provider) {
                    DeepSeekToolsKeyField(deepSeekApiKey, savedDeepSeekApiKey, onDeepSeekApiKeyChange)
                }
                SettingsOptionDropdown(
                    label = stringResource(R.string.settings_tts_voice),
                    value = deepSeekVoice,
                    options = com.gameocr.app.data.DeepSeekTtsVoice.entries,
                    optionLabel = { option ->
                        stringResource(when (option) {
                            com.gameocr.app.data.DeepSeekTtsVoice.STELLA -> R.string.settings_tts_deepseek_voice_stella
                            com.gameocr.app.data.DeepSeekTtsVoice.TIDE -> R.string.settings_tts_deepseek_voice_tide
                        })
                    },
                    onValueChange = onDeepSeekVoiceChange,
                )
            }
            TtsProvider.MINIMAX -> {
                SettingsOptionDropdown(
                    label = stringResource(R.string.settings_tts_model),
                    value = miniMaxModel,
                    options = MiniMaxTtsModel.entries,
                    optionLabel = { model -> model.apiId },
                    onValueChange = onMiniMaxModelChange,
                )
                TtsApiBaseUrlSelector(
                    value = miniMaxBaseUrl,
                    options = listOf(
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_minimax_cn),
                            DEFAULT_MINIMAX_TTS_BASE_URL,
                        ),
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_minimax_cn_low_latency),
                            MINIMAX_CN_LOW_LATENCY_BASE_URL,
                        ),
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_minimax_global),
                            MINIMAX_GLOBAL_BASE_URL,
                        ),
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_minimax_global_low_latency),
                            MINIMAX_GLOBAL_LOW_LATENCY_BASE_URL,
                        ),
                    ),
                    onValueChange = onMiniMaxBaseUrlChange,
                    endpointResolver = ::miniMaxTtsEndpointUrlOrNull,
                    showSelectedUrl = false,
                    showResolvedEndpoint = false,
                )
                SecretTextField(
                    value = miniMaxApiKey,
                    onValueChange = onMiniMaxApiKeyChange,
                    label = stringResource(R.string.settings_tts_api_key),
                    placeholder = stringResource(R.string.settings_tts_api_key_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                )
                MiniMaxVoiceField(
                    value = miniMaxVoice,
                    onValueChange = onMiniMaxVoiceChange,
                    baseUrl = miniMaxBaseUrl,
                    apiKey = miniMaxApiKey,
                    onLoadManagedVoices = onLoadMiniMaxManagedVoices,
                    onCloneVoice = onCloneMiniMaxVoice,
                    onDesignVoice = onDesignMiniMaxVoice,
                    onPlayTrialAudio = onPlayMiniMaxTrialAudio,
                    onGenerateVoiceDescription = onGenerateMiniMaxVoiceDescription,
                    onDeleteVoice = onDeleteMiniMaxVoice,
                    previewLanguageTag = previewLanguageTag,
                    onTestTextChange = onTestTextChange,
                    onPreviewVoice = onPreviewMiniMaxVoice,
                )
                TtsEmotionField(miniMaxEmotion, onMiniMaxEmotionChange)
                Text(
                    stringResource(R.string.settings_tts_speed_format, miniMaxSpeed),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = miniMaxSpeed.coerceIn(0.5f, 2.0f),
                    onValueChange = onMiniMaxSpeedChange,
                    valueRange = 0.5f..2.0f,
                    steps = 14,
                )
                Text(
                    stringResource(R.string.settings_tts_minimax_pitch_format, miniMaxPitch),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = miniMaxPitch.coerceIn(-12, 12).toFloat(),
                    onValueChange = { onMiniMaxPitchChange(it.roundToInt()) },
                    valueRange = -12f..12f,
                    steps = 23,
                )
            }
            TtsProvider.MIMO -> {
                Text(
                    stringResource(R.string.settings_tts_model),
                    style = MaterialTheme.typography.labelLarge,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    EngineChip(mimoModel, MimoTtsModel.PRESET, stringResource(R.string.settings_tts_mimo_preset), onSelect = onMimoModelChange)
                    EngineChip(mimoModel, MimoTtsModel.VOICE_DESIGN, stringResource(R.string.settings_tts_mimo_voice_design), onSelect = onMimoModelChange)
                    EngineChip(mimoModel, MimoTtsModel.VOICE_CLONE, stringResource(R.string.settings_tts_mimo_voice_clone), onSelect = onMimoModelChange)
                }
                Text(
                    mimoModel.apiId,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TtsApiBaseUrlSelector(
                    value = mimoBaseUrl,
                    options = listOf(
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_mimo_official),
                            DEFAULT_MIMO_TTS_BASE_URL,
                        ),
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_mimo_token_plan_cn),
                            MIMO_TOKEN_PLAN_CN_BASE_URL,
                        ),
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_mimo_token_plan_sgp),
                            MIMO_TOKEN_PLAN_SGP_BASE_URL,
                        ),
                        TtsApiBaseUrlOption(
                            stringResource(R.string.settings_tts_endpoint_mimo_token_plan_eu),
                            MIMO_TOKEN_PLAN_EU_BASE_URL,
                        ),
                    ),
                    onValueChange = onMimoBaseUrlChange,
                    endpointResolver = ::mimoTtsEndpointUrlOrNull,
                    showSelectedUrl = false,
                    showResolvedEndpoint = false,
                )
                if (isMimoTokenPlanBaseUrl(mimoBaseUrl)) {
                    Text(
                        text = stringResource(R.string.settings_tts_mimo_token_plan_restriction),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                SecretTextField(
                    value = mimoApiKey,
                    onValueChange = onMimoApiKeyChange,
                    label = stringResource(R.string.settings_tts_api_key),
                    placeholder = stringResource(R.string.settings_tts_api_key_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                )
                when (mimoModel) {
                    MimoTtsModel.PRESET -> {
                        SettingsOptionDropdown(
                            label = stringResource(R.string.settings_tts_voice),
                            value = mimoVoice.ifBlank { "mimo_default" },
                            options = MIMO_PRESET_VOICES,
                            optionLabel = { it },
                            onValueChange = onMimoVoiceChange,
                        )
                        MimoStyleInstructionEditor(
                            value = mimoInstruction,
                            onValueChange = onMimoInstructionChange,
                            generating = mimoStyleGenerating,
                            message = mimoStyleMessage,
                            onPolish = {
                                onPolishMimoStyle(MimoTtsModel.PRESET, mimoInstruction)
                            },
                        )
                    }
                    MimoTtsModel.VOICE_DESIGN -> {
                        OutlinedTextField(
                            value = mimoVoiceDesignPrompt,
                            onValueChange = onMimoVoiceDesignPromptChange,
                            label = { Text(stringResource(R.string.settings_tts_mimo_voice_description)) },
                            placeholder = {
                                Text(stringResource(R.string.settings_tts_mimo_voice_description_placeholder))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 4,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { onGenerateMimoVoiceDesign(mimoVoiceDesignPrompt) },
                                enabled = canGenerateVoiceDesignPrompt(
                                    mimoVoiceDesignPrompt,
                                    mimoVoiceDesignGenerating,
                                ),
                            ) {
                                if (mimoVoiceDesignGenerating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                                }
                                Text(
                                    stringResource(
                                        if (mimoVoiceDesignGenerating) {
                                            R.string.settings_tts_mimo_ai_generating
                                        } else {
                                            R.string.settings_tts_mimo_ai_generate
                                        }
                                    ),
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            SettingHelpTooltip(
                                text = stringResource(R.string.settings_tts_mimo_ai_generate_hint)
                            )
                        }
                        mimoVoiceDesignMessage?.let { message ->
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    MimoTtsModel.VOICE_CLONE -> {
                        MimoStyleInstructionEditor(
                            value = mimoVoiceCloneInstruction,
                            onValueChange = onMimoVoiceCloneInstructionChange,
                            generating = mimoStyleGenerating,
                            message = mimoStyleMessage,
                            onPolish = {
                                onPolishMimoStyle(
                                    MimoTtsModel.VOICE_CLONE,
                                    mimoVoiceCloneInstruction,
                                )
                            },
                        )
                    }
                }
                if (mimoModel == MimoTtsModel.VOICE_CLONE) {
                    val selectedReference = when (mimoVoiceSampleUri) {
                        MIMO_BUILTIN_VOICE_REFERENCE_1,
                        MIMO_BUILTIN_VOICE_REFERENCE_2 -> mimoVoiceSampleUri
                        else -> MIMO_CUSTOM_VOICE_REFERENCE
                    }
                    val referenceLabels = mapOf(
                        MIMO_BUILTIN_VOICE_REFERENCE_1 to
                            stringResource(R.string.settings_tts_mimo_builtin_sample_1),
                        MIMO_BUILTIN_VOICE_REFERENCE_2 to
                            stringResource(R.string.settings_tts_mimo_builtin_sample_2),
                        MIMO_CUSTOM_VOICE_REFERENCE to
                            stringResource(R.string.settings_tts_mimo_custom_sample),
                    )
                    SettingsOptionDropdown(
                        label = stringResource(R.string.settings_tts_mimo_sample_source),
                        value = selectedReference,
                        options = MIMO_VOICE_REFERENCE_OPTIONS,
                        optionLabel = { option -> referenceLabels[option].orEmpty() },
                        onValueChange = { option ->
                            if (option == MIMO_CUSTOM_VOICE_REFERENCE) {
                                mimoVoiceSampleLauncher.launch(
                                    arrayOf("audio/mpeg", "audio/wav", "audio/x-wav")
                                )
                            } else {
                                onMimoVoiceSampleUriChange(option)
                            }
                        },
                    )
                    if (selectedReference == MIMO_CUSTOM_VOICE_REFERENCE) {
                    Text(
                        text = mimoVoiceSampleUri.takeIf(String::isNotBlank)
                            ?.let { Uri.parse(it).lastPathSegment }
                            ?: stringResource(R.string.settings_tts_mimo_no_sample),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { mimoVoiceSampleLauncher.launch(arrayOf("audio/mpeg", "audio/wav", "audio/x-wav")) },
                        ) {
                            Icon(Icons.Default.AudioFile, contentDescription = null)
                            Text(
                                stringResource(R.string.settings_tts_mimo_select_sample),
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        if (mimoVoiceSampleUri.isNotBlank()) {
                            IconButton(onClick = {
                                onMimoVoiceSampleUriChange(MIMO_BUILTIN_VOICE_REFERENCE_1)
                            }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.settings_tts_mimo_clear_sample),
                                )
                            }
                        }
                    }
                    }
                    Text(
                        stringResource(R.string.settings_tts_mimo_sample_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (supportsTtsPlaybackGain(provider)) {
            val normalizedGainDb = normalizedTtsPlaybackGainDb(gainDb)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_tts_gain_format, normalizedGainDb),
                    style = MaterialTheme.typography.labelLarge,
                )
                SettingHelpTooltip(text = stringResource(R.string.settings_tts_gain_hint))
            }
            Slider(
                value = normalizedGainDb.toFloat(),
                onValueChange = { onGainDbChange(it.roundToInt()) },
                valueRange = MIN_TTS_PLAYBACK_GAIN_DB.toFloat()..
                    MAX_TTS_PLAYBACK_GAIN_DB.toFloat(),
                steps = MAX_TTS_PLAYBACK_GAIN_DB - MIN_TTS_PLAYBACK_GAIN_DB - 1,
            )
        }
        HorizontalDivider()
        if (ttsTestMayIncurCharges(provider)) {
            Text(
                stringResource(R.string.settings_tts_test_cost_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        OutlinedTextField(
            value = testText,
            onValueChange = onTestTextChange,
            label = { Text(stringResource(R.string.settings_tts_test_text)) },
            placeholder = { Text(stringResource(R.string.settings_tts_test_text_placeholder)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { onTest(testText) },
                enabled = testText.isNotBlank() && !testRunning,
            ) {
                Text(
                    if (testRunning) {
                        stringResource(R.string.settings_tts_test_testing)
                    } else {
                        stringResource(R.string.settings_tts_test_action)
                    }
                )
            }
            if (testRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
        testMessage?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (testSuccess) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
    }
}

private val MIMO_PRESET_VOICES = listOf(
    "mimo_default",
    "冰糖",
    "茉莉",
    "苏打",
    "白桦",
    "Mia",
    "Chloe",
    "Milo",
    "Dean",
)

private const val MIMO_CUSTOM_VOICE_REFERENCE = "custom:mimo_voice_reference"

private val MIMO_VOICE_REFERENCE_OPTIONS = listOf(
    MIMO_BUILTIN_VOICE_REFERENCE_1,
    MIMO_BUILTIN_VOICE_REFERENCE_2,
    MIMO_CUSTOM_VOICE_REFERENCE,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SystemTtsVoicePicker(
    value: String,
    voices: List<SystemTtsVoiceOption>,
    loading: Boolean,
    error: String?,
    onValueChange: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedVoice = voices.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }
    val selectedVoiceConnection = selectedVoice?.let { voice ->
        stringResource(
            if (voice.networkConnectionRequired) {
                R.string.settings_tts_system_voice_network
            } else {
                R.string.settings_tts_system_voice_offline
            }
        )
    }
    val selectedLabel = when {
        value.isBlank() -> stringResource(R.string.settings_tts_system_voice_default)
        selectedVoice != null -> selectedVoice.name
        else -> stringResource(R.string.settings_tts_system_voice_unavailable, value.trim())
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.weight(1f),
        ) {
            OutlinedTextField(
                value = selectedLabel,
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                label = { Text(stringResource(R.string.settings_tts_system_voice)) },
                supportingText = selectedVoice?.let { voice ->
                    { Text("${Languages.nameOf(LocalContext.current, voice.localeTag)} - $selectedVoiceConnection") }
                },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_tts_system_voice_default)) },
                    onClick = {
                        expanded = false
                        onValueChange("")
                    },
                )
                voices.forEach { voice ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(voice.name)
                                Text(
                                    "${Languages.nameOf(LocalContext.current, voice.localeTag)} - " + stringResource(
                                        if (voice.networkConnectionRequired) {
                                            R.string.settings_tts_system_voice_network
                                        } else {
                                            R.string.settings_tts_system_voice_offline
                                        }
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        onClick = {
                            expanded = false
                            onValueChange(voice.name)
                        },
                    )
                }
            }
        }
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = {
                PlainTooltip { Text(stringResource(R.string.settings_tts_system_voice_refresh)) }
            },
            state = rememberTooltipState(),
        ) {
            IconButton(
                onClick = onRefresh,
                enabled = !loading,
                modifier = Modifier.size(48.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = stringResource(R.string.settings_tts_system_voice_refresh),
                    )
                }
            }
        }
    }

    when {
        error != null -> Text(
            text = stringResource(R.string.settings_tts_system_voice_error, error),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        !loading && voices.isEmpty() -> Text(
            text = stringResource(R.string.settings_tts_system_voice_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TtsVoiceField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.settings_tts_voice)) },
        placeholder = { Text(stringResource(R.string.settings_tts_voice_placeholder)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
}

@Composable
private fun TtsEmotionField(value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.settings_tts_emotion)) },
        placeholder = { Text(stringResource(R.string.settings_tts_emotion_placeholder)) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
}

@Composable
private fun TtsSpeedPitchControls(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    pitch: Float,
    onPitchChange: (Float) -> Unit,
) {
    Text(
        stringResource(R.string.settings_tts_speed_format, speed),
        style = MaterialTheme.typography.labelLarge,
    )
    Slider(
        value = speed.coerceIn(0.25f, 4.0f),
        onValueChange = onSpeedChange,
        valueRange = 0.25f..4.0f,
        steps = 14,
    )
    Text(
        stringResource(R.string.settings_tts_pitch_format, pitch),
        style = MaterialTheme.typography.labelLarge,
    )
    Slider(
        value = pitch.coerceIn(0.25f, 4.0f),
        onValueChange = onPitchChange,
        valueRange = 0.25f..4.0f,
        steps = 14,
    )
}

@Composable
private fun MimoStyleInstructionEditor(
    value: String,
    onValueChange: (String) -> Unit,
    generating: Boolean,
    message: String?,
    onPolish: () -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(R.string.settings_tts_mimo_style_instruction)) },
        placeholder = {
            Text(stringResource(R.string.settings_tts_mimo_style_instruction_placeholder))
        },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        maxLines = 6,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onPolish,
            enabled = canPolishMimoStyleInstruction(value, generating),
        ) {
            if (generating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(Icons.Default.AutoAwesome, contentDescription = null)
            }
            Text(
                stringResource(
                    if (generating) {
                        R.string.settings_tts_mimo_ai_polishing
                    } else {
                        R.string.settings_tts_mimo_ai_polish
                    }
                ),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        SettingHelpDialogButton(
            title = stringResource(R.string.settings_tts_mimo_style_help_title),
            text = stringResource(R.string.settings_tts_mimo_style_help),
        )
    }
    message?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

private data class TtsApiBaseUrlOption(
    val label: String,
    val baseUrl: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TtsApiBaseUrlSelector(
    value: String,
    options: List<TtsApiBaseUrlOption>,
    onValueChange: (String) -> Unit,
    endpointResolver: (String) -> String?,
    showSelectedUrl: Boolean = true,
    showResolvedEndpoint: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    var forceCustom by remember { mutableStateOf(false) }
    val normalized = value.trim().trimEnd('/')
    val matched = options.firstOrNull {
        it.baseUrl.trimEnd('/').equals(normalized, ignoreCase = true)
    }
    val customSelected = forceCustom || matched == null
    val selectedLabel = matched?.label
        ?.takeUnless { customSelected }
        ?: stringResource(R.string.settings_tts_endpoint_custom)

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.settings_tts_endpoint_plan)) },
            supportingText = value.takeIf { showSelectedUrl && it.isNotBlank() }?.let { current ->
                { Text(current, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            singleLine = true,
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.label)
                            Text(
                                option.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        forceCustom = false
                        onValueChange(option.baseUrl)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_tts_endpoint_custom)) },
                onClick = {
                    expanded = false
                    forceCustom = true
                },
            )
        }
    }

    if (customSelected) {
        val customEndpointValid = endpointResolver(value) != null
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.settings_tts_api_base_url)) },
            placeholder = { Text(stringResource(R.string.settings_tts_api_base_url_placeholder)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = value.isNotBlank() && !customEndpointValid,
        )
    }

    if (showResolvedEndpoint) {
        val endpoint = endpointResolver(value)
        Text(
            text = if (endpoint != null) {
                stringResource(R.string.settings_tts_resolved_endpoint, endpoint)
            } else {
                stringResource(R.string.settings_tts_invalid_base_url)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (endpoint != null) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SettingsOptionDropdown(
    label: String,
    value: T,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    optionEnabled: (T) -> Boolean = { true },
    compactRow: Boolean = false,
    showLabel: Boolean = true,
    modifier: Modifier = Modifier,
    onValueChange: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        if (compactRow) {
            Row(
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // The value only takes the width it needs, so short choices never squeeze the label.
                Text(
                    text = optionLabel(value),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                ExposedDropdownMenuDefaults.TrailingIcon(expanded)
            }
        } else {
            OutlinedTextField(
                value = optionLabel(value),
                onValueChange = {},
                readOnly = true,
                label = if (showLabel) ({ Text(label) }) else null,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth()
                    .semantics { if (!showLabel) contentDescription = label },
                textStyle = if (showLabel) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                singleLine = true,
            )
        }
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    enabled = optionEnabled(option),
                    onClick = {
                        expanded = false
                        onValueChange(option)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TranslationContextModeSelector(
    value: TranslationContextMode,
    translatorEngine: TranslatorEngine,
    onValueChange: (TranslationContextMode) -> Unit,
    onUnsupportedSelection: (String) -> Unit,
) {
    val supportsContext = supportsTranslationPromptContext(translatorEngine)
    val unsupportedMessage = stringResource(
        R.string.settings_translation_mode_unsupported,
        stringResource(translationContextServiceNameRes(translatorEngine)),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.settings_translation_mode),
            style = MaterialTheme.typography.labelLarge,
        )
        val modes = TranslationContextMode.entries
        SettingsChoiceRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, mode ->
                SettingsChoiceButton(
                    selected = value == mode,
                    onClick = {
                        if (!canSelectTranslationContextMode(supportsContext, mode)) {
                            onUnsupportedSelection(unsupportedMessage)
                        } else if (value != mode) {
                            onValueChange(mode)
                        }
                    },
                    label = {
                        Text(
                            text = stringResource(translationContextModeLabelRes(mode)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        Text(
            text = if (!supportsContext) {
                unsupportedMessage
            } else {
                stringResource(
                when {
                    value == TranslationContextMode.FAST_PER_SEGMENT ->
                        R.string.settings_translation_mode_fast_hint
                    value == TranslationContextMode.PAGE_CONTEXT ->
                        R.string.settings_translation_mode_page_hint
                    else -> R.string.settings_translation_mode_continuous_hint
                }
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun canSelectTranslationContextMode(
    supportsContext: Boolean,
    requestedMode: TranslationContextMode,
): Boolean = supportsContext || requestedMode == TranslationContextMode.FAST_PER_SEGMENT

@androidx.annotation.StringRes
private fun translationContextServiceNameRes(engine: TranslatorEngine): Int = when (engine) {
    TranslatorEngine.DEEPL -> R.string.settings_translation_service_deepl
    TranslatorEngine.YOUDAO_PICTRANS -> R.string.settings_translation_service_youdao
    TranslatorEngine.GOOGLE -> R.string.settings_translation_service_google
    TranslatorEngine.GOOGLE_ML_KIT -> R.string.settings_translation_service_mlkit
    TranslatorEngine.VOLC -> R.string.settings_translation_service_volc
    TranslatorEngine.BAIDU_FANYI -> R.string.settings_translation_service_baidu
    TranslatorEngine.TENCENT -> R.string.settings_translation_service_tencent
    else -> translatorEngineLabelRes(engine)
}

@androidx.annotation.StringRes
private fun translationContextModeLabelRes(mode: TranslationContextMode): Int = when (mode) {
    TranslationContextMode.FAST_PER_SEGMENT -> R.string.settings_translation_mode_fast
    TranslationContextMode.PAGE_CONTEXT -> R.string.settings_translation_mode_page
    TranslationContextMode.CONTINUOUS_CONTEXT -> R.string.settings_translation_mode_continuous
}

@androidx.annotation.StringRes
private fun reasoningEffortLabelRes(effort: RemoteReasoningEffort): Int = when (effort) {
    RemoteReasoningEffort.AUTO -> R.string.settings_reasoning_effort_auto
    RemoteReasoningEffort.LOW -> R.string.settings_reasoning_effort_low
    RemoteReasoningEffort.MEDIUM -> R.string.settings_reasoning_effort_medium
    RemoteReasoningEffort.HIGH -> R.string.settings_reasoning_effort_high
    RemoteReasoningEffort.XHIGH -> R.string.settings_reasoning_effort_xhigh
    RemoteReasoningEffort.MAX -> R.string.settings_reasoning_effort_max
    RemoteReasoningEffort.CUSTOM -> R.string.settings_reasoning_effort_custom
}

@androidx.annotation.StringRes
private fun imageDetailLabelRes(detail: RemoteImageDetail): Int = when (detail) {
    RemoteImageDetail.OMIT -> R.string.settings_image_detail_omit
    RemoteImageDetail.LOW -> R.string.settings_image_detail_low
    RemoteImageDetail.AUTO -> R.string.settings_image_detail_auto
    RemoteImageDetail.HIGH -> R.string.settings_image_detail_high
    RemoteImageDetail.CUSTOM -> R.string.settings_image_detail_custom
}

internal fun imageDetailStep(detail: RemoteImageDetail): Float =
    RemoteImageDetail.entries.indexOf(detail).toFloat()

internal fun imageDetailAtStep(step: Float): RemoteImageDetail {
    val details = RemoteImageDetail.entries
    return details[step.roundToInt().coerceIn(details.indices)]
}

internal val imageDetailSliderSteps: Int
    get() = (RemoteImageDetail.entries.size - 2).coerceAtLeast(0)

internal fun reasoningEffortStep(effort: RemoteReasoningEffort): Float =
    RemoteReasoningEffort.entries.indexOf(effort).toFloat()

internal fun reasoningEffortAtStep(step: Float): RemoteReasoningEffort {
    val efforts = RemoteReasoningEffort.entries
    return efforts[step.roundToInt().coerceIn(efforts.indices)]
}

internal val reasoningEffortSliderSteps: Int
    get() = (RemoteReasoningEffort.entries.size - 2).coerceAtLeast(0)

@androidx.annotation.StringRes
internal fun thinkingParameterFormatLabelRes(format: RemoteThinkingParameterFormat): Int =
    when (format) {
        RemoteThinkingParameterFormat.AUTO -> R.string.settings_thinking_format_auto
        RemoteThinkingParameterFormat.OPENAI_CHAT_COMPLETIONS ->
            R.string.settings_thinking_format_openai_chat
        RemoteThinkingParameterFormat.OPENAI_RESPONSES ->
            R.string.settings_thinking_format_openai_responses
        RemoteThinkingParameterFormat.DEEPSEEK -> R.string.settings_thinking_format_deepseek
        RemoteThinkingParameterFormat.ANTHROPIC -> R.string.settings_thinking_format_anthropic
        RemoteThinkingParameterFormat.DASHSCOPE -> R.string.settings_thinking_format_dashscope
        RemoteThinkingParameterFormat.CUSTOM_JSON -> R.string.settings_thinking_format_custom_json
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TranslationAssistanceSettings(
    searchTargetRegistry: SettingsSearchTargetRegistry,
    translatorEngine: TranslatorEngine,
    streaming: Boolean,
    onStreamingChange: (Boolean) -> Unit,
    requestOptions: OpenAiRequestOptions,
    onRequestOptionsChange: (OpenAiRequestOptions) -> Unit,
    translationContextMode: TranslationContextMode,
    onTranslationContextModeChange: (TranslationContextMode) -> Unit,
    onUnsupportedTranslationContextMode: (String) -> Unit,
    glossaryEnabled: Boolean,
    onGlossaryEnabledChange: (Boolean) -> Unit,
    foregroundAppDetectionMode: com.gameocr.app.data.ForegroundAppDetectionMode,
    onForegroundAppDetectionModeChange: (com.gameocr.app.data.ForegroundAppDetectionMode) -> Unit,
    sendAppName: Boolean,
    onSendAppNameChange: (Boolean) -> Unit,
    usageAccessGranted: Boolean,
    onOpenUsageAccess: () -> Unit,
    onOpenGlossary: () -> Unit,
    onOpenTextProcessing: () -> Unit,
    onOpenDictionaryLibrary: () -> Unit,
    retryFailedTranslation: Boolean,
    onRetryFailedTranslationChange: (Boolean) -> Unit,
) {
    TranslationContextModeSelector(
        value = translationContextMode,
        translatorEngine = translatorEngine,
        onValueChange = onTranslationContextModeChange,
        onUnsupportedSelection = onUnsupportedTranslationContextMode,
    )
    if (translatorEngine == TranslatorEngine.OPENAI ||
        translatorEngine == TranslatorEngine.ANTHROPIC
    ) {
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_streaming) {
        SwitchRow(stringResource(R.string.settings_streaming), streaming, onChange = onStreamingChange)
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_send_screen_image) {
        SwitchRow(
            label = stringResource(R.string.settings_send_screen_image),
            checked = requestOptions.sendScreenImage,
            helpText = stringResource(R.string.settings_send_screen_image_hint),
            onChange = { enabled ->
                onRequestOptionsChange(requestOptions.copy(sendScreenImage = enabled))
            },
        )
        }
        if (requestOptions.sendScreenImage && translatorEngine == TranslatorEngine.OPENAI) {
            SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_image_detail) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val selectedDetailLabel =
                        stringResource(imageDetailLabelRes(requestOptions.imageDetail))
                    val selectedDetailValue = requestOptions.imageDetailWireValue()
                        ?: stringResource(R.string.settings_request_value_omitted)
                    Text(
                        text = stringResource(
                            R.string.settings_image_detail_value,
                            selectedDetailLabel,
                            selectedDetailValue,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Slider(
                        value = imageDetailStep(requestOptions.imageDetail),
                        onValueChange = { step ->
                            val detail = imageDetailAtStep(step)
                            if (detail != requestOptions.imageDetail) {
                                onRequestOptionsChange(requestOptions.copy(imageDetail = detail))
                            }
                        },
                        valueRange = 0f..RemoteImageDetail.entries.lastIndex.toFloat(),
                        steps = imageDetailSliderSteps,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { stateDescription = selectedDetailLabel },
                    )
                    Text(
                        text = stringResource(R.string.settings_image_detail_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (requestOptions.imageDetail == RemoteImageDetail.CUSTOM) {
                        OutlinedTextField(
                            value = requestOptions.customImageDetail,
                            onValueChange = { raw ->
                                val sanitized = raw.filter { character ->
                                    character.isLetterOrDigit() || character in "._-"
                                }.take(64)
                                onRequestOptionsChange(
                                    requestOptions.copy(customImageDetail = sanitized)
                                )
                            },
                            label = { Text(stringResource(R.string.settings_image_detail_custom)) },
                            placeholder = {
                                Text(stringResource(R.string.settings_image_detail_custom_hint))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                    }
                }
            }
        }
    }
    if (!isLocalLlmEngine(translatorEngine)) {
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_failed_translation_retry) {
            SwitchRow(
                label = stringResource(R.string.settings_retry_failed_translation_label),
                checked = retryFailedTranslation,
                helpText = stringResource(R.string.settings_retry_failed_translation_hint),
                onChange = onRetryFailedTranslationChange,
            )
        }
    }
    if (supportsTranslationPromptContext(translatorEngine)) {
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_glossary_enabled) {
        SwitchRow(
            label = stringResource(R.string.settings_glossary_enabled),
            checked = glossaryEnabled,
            helpText = stringResource(R.string.settings_glossary_enabled_summary),
            onChange = onGlossaryEnabledChange,
        )
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_send_app_name) {
        SwitchRow(
            label = stringResource(R.string.settings_send_app_name),
            checked = sendAppName,
            helpText = stringResource(R.string.settings_send_app_name_summary),
            onChange = onSendAppNameChange,
        )
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_foreground_app_detection) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.settings_foreground_app_detection),
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            com.gameocr.app.data.ForegroundAppDetectionMode.entries.forEach { mode ->
                val label = when (mode) {
                    com.gameocr.app.data.ForegroundAppDetectionMode.AUTO ->
                        stringResource(R.string.settings_foreground_app_auto)
                    com.gameocr.app.data.ForegroundAppDetectionMode.ACCESSIBILITY ->
                        stringResource(R.string.settings_foreground_app_accessibility)
                    com.gameocr.app.data.ForegroundAppDetectionMode.USAGE_ACCESS ->
                        stringResource(R.string.settings_foreground_app_usage_access)
                    com.gameocr.app.data.ForegroundAppDetectionMode.DISABLED ->
                        stringResource(R.string.settings_foreground_app_disabled)
                }
                EngineChip(foregroundAppDetectionMode, mode, label, onSelect = onForegroundAppDetectionModeChange)
            }
        }
        }
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_grant_usage_access) {
        SettingsLinkCell(
            label = stringResource(R.string.settings_grant_usage_access),
            status = stringResource(
                if (usageAccessGranted) R.string.settings_permission_granted
                else R.string.settings_permission_not_granted
            ),
            statusGranted = usageAccessGranted,
            onClick = onOpenUsageAccess,
        )
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_manage_glossary) {
        SettingsLinkCell(
            label = stringResource(R.string.settings_manage_glossary),
            onClick = onOpenGlossary,
        )
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_text_processing) {
        TextProcessingSettingsLink(onClick = onOpenTextProcessing)
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_manage_dictionary_library) {
        SettingsLinkCell(
            label = stringResource(R.string.settings_manage_dictionary_library),
            onClick = onOpenDictionaryLibrary,
        )
        }
    } else {
        Text(
            text = stringResource(R.string.settings_translation_context_unsupported),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_manage_glossary) {
        SettingsLinkCell(
            label = stringResource(R.string.settings_manage_glossary),
            onClick = onOpenGlossary,
        )
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_text_processing) {
        TextProcessingSettingsLink(onClick = onOpenTextProcessing)
        }
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_manage_dictionary_library) {
        SettingsLinkCell(
            label = stringResource(R.string.settings_manage_dictionary_library),
            onClick = onOpenDictionaryLibrary,
        )
        }
    }
    HorizontalDivider()
}


@Composable
private fun rememberAccessibilityServiceEnabled(context: Context): Boolean {
    var enabled by remember(context) {
        mutableStateOf(AccessibilityServiceStatus.isEnabled(context))
    }
    val connected by com.gameocr.app.trigger.GameOcrAccessibilityService.connected.collectAsState()
    LaunchedEffect(connected) {
        enabled = AccessibilityServiceStatus.isEnabled(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = AccessibilityServiceStatus.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return enabled
}

/**
 * 译文样式实时预览卡。展示一段假的"原文 + 译文"，按当前 theme/字号/透明度/自定义色/边框/边框样式渲染。
 *
 * 与 [com.gameocr.app.overlay.OverlayManager] / [com.gameocr.app.overlay.DraggableOverlayWindow] 的视觉保持一致：
 * - 主题颜色映射见 [overlayThemeColors]（务必与 OverlayManager 同步）
 * - alpha 整体应用到 box（模拟 view.setAlpha 的效果，叠加自身像素 alpha）
 * - 棋盘格底色用 linear gradient 模拟实际屏幕背景，让透明度变化肉眼可见
 * - 边框样式：仅 CUSTOM 主题下读 [customBorderStyle]，预设主题恒为 SOLID（与 DraggableOverlayWindow 一致）；
 *   DASH/DOT 间距、DOUBLE 间隙、GROOVE 明暗各 ±40% 全部复制 OverlayManager / DraggableOverlayWindow 的硬编码
 */
private fun overlayFontImportErrorMessage(
    context: android.content.Context,
    error: OverlayFontImportError
): String = context.getString(
    when (error) {
        OverlayFontImportError.UNSUPPORTED_EXTENSION -> R.string.settings_overlay_font_error_extension
        OverlayFontImportError.EMPTY_FILE -> R.string.settings_overlay_font_error_empty
        OverlayFontImportError.TOO_LARGE -> R.string.settings_overlay_font_error_too_large
        OverlayFontImportError.UNREADABLE -> R.string.settings_overlay_font_error_unreadable
        OverlayFontImportError.INVALID_FONT -> R.string.settings_overlay_font_error_invalid
        OverlayFontImportError.COPY_FAILED -> R.string.settings_overlay_font_error_copy_failed
    }
)

@Composable
private fun OverlayTextStyleEditor(
    style: OverlayTextStyle,
    onChange: (OverlayTextStyle) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_text_style_label), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StyleIconToggle(
                checked = style.bold,
                icon = Icons.Default.FormatBold,
                label = stringResource(R.string.settings_text_style_bold),
                onCheckedChange = { onChange(style.copy(bold = it)) }
            )
            StyleIconToggle(
                checked = style.italic,
                icon = Icons.Default.FormatItalic,
                label = stringResource(R.string.settings_text_style_italic),
                onCheckedChange = { onChange(style.copy(italic = it)) }
            )
            StyleIconToggle(
                checked = style.underline,
                icon = Icons.Default.FormatUnderlined,
                label = stringResource(R.string.settings_text_style_underline),
                onCheckedChange = { onChange(style.copy(underline = it)) }
            )
        }

        Text(
            stringResource(R.string.settings_letter_spacing_format, style.letterSpacingEm),
            style = MaterialTheme.typography.labelLarge
        )
        Slider(
            value = style.letterSpacingEm,
            onValueChange = { value ->
                onChange(style.copy(letterSpacingEm = (value * 100f).roundToInt() / 100f))
            },
            valueRange = OverlayTextStyle.MIN_LETTER_SPACING_EM..OverlayTextStyle.MAX_LETTER_SPACING_EM,
            steps = 19
        )

        Text(
            stringResource(R.string.settings_line_spacing_format, style.lineSpacingMultiplier),
            style = MaterialTheme.typography.labelLarge
        )
        Slider(
            value = style.lineSpacingMultiplier,
            onValueChange = { value ->
                onChange(style.copy(lineSpacingMultiplier = (value * 20f).roundToInt() / 20f))
            },
            valueRange = OverlayTextStyle.MIN_LINE_SPACING..OverlayTextStyle.MAX_LINE_SPACING,
            steps = 19
        )

        Text(stringResource(R.string.settings_text_alignment_label), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StyleIconToggle(
                checked = style.alignment == OverlayTextAlignment.START,
                icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
                label = stringResource(R.string.settings_text_alignment_start),
                onCheckedChange = { if (it) onChange(style.copy(alignment = OverlayTextAlignment.START)) }
            )
            StyleIconToggle(
                checked = style.alignment == OverlayTextAlignment.CENTER,
                icon = Icons.Default.FormatAlignCenter,
                label = stringResource(R.string.settings_text_alignment_center),
                onCheckedChange = { if (it) onChange(style.copy(alignment = OverlayTextAlignment.CENTER)) }
            )
            StyleIconToggle(
                checked = style.alignment == OverlayTextAlignment.END,
                icon = Icons.AutoMirrored.Filled.FormatAlignRight,
                label = stringResource(R.string.settings_text_alignment_end),
                onCheckedChange = { if (it) onChange(style.copy(alignment = OverlayTextAlignment.END)) }
            )
        }

        SwitchRow(stringResource(R.string.settings_text_stroke_enabled), style.strokeEnabled) {
            onChange(style.copy(strokeEnabled = it))
        }
        if (style.strokeEnabled) {
            Text(
                stringResource(R.string.settings_text_stroke_width_format, style.strokeWidthDp),
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = style.strokeWidthDp,
                onValueChange = { value ->
                    onChange(style.copy(strokeWidthDp = (value * 2f).roundToInt() / 2f))
                },
                valueRange = OverlayTextStyle.MIN_STROKE_WIDTH_DP..OverlayTextStyle.MAX_STROKE_WIDTH_DP,
                steps = 10
            )
            VisualColorPickerRow(
                stringResource(R.string.settings_text_stroke_color),
                style.strokeColor
            ) { onChange(style.copy(strokeColor = it)) }
        }

        SwitchRow(stringResource(R.string.settings_text_shadow_enabled), style.shadowEnabled) {
            onChange(style.copy(shadowEnabled = it))
        }
        if (style.shadowEnabled) {
            Text(
                stringResource(R.string.settings_text_shadow_radius_format, style.shadowRadiusDp),
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = style.shadowRadiusDp,
                onValueChange = { onChange(style.copy(shadowRadiusDp = it.roundToInt().toFloat())) },
                valueRange = OverlayTextStyle.MIN_SHADOW_RADIUS_DP..OverlayTextStyle.MAX_SHADOW_RADIUS_DP,
                steps = 11
            )
            Text(
                stringResource(R.string.settings_text_shadow_offset_x_format, style.shadowOffsetXDp),
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = style.shadowOffsetXDp,
                onValueChange = { onChange(style.copy(shadowOffsetXDp = it.roundToInt().toFloat())) },
                valueRange = OverlayTextStyle.MIN_SHADOW_OFFSET_DP..OverlayTextStyle.MAX_SHADOW_OFFSET_DP,
                steps = 15
            )
            Text(
                stringResource(R.string.settings_text_shadow_offset_y_format, style.shadowOffsetYDp),
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = style.shadowOffsetYDp,
                onValueChange = { onChange(style.copy(shadowOffsetYDp = it.roundToInt().toFloat())) },
                valueRange = OverlayTextStyle.MIN_SHADOW_OFFSET_DP..OverlayTextStyle.MAX_SHADOW_OFFSET_DP,
                steps = 15
            )
            VisualColorPickerRow(
                stringResource(R.string.settings_text_shadow_color),
                style.shadowColor
            ) { onChange(style.copy(shadowColor = it)) }
        }

        TextButton(onClick = { onChange(OverlayTextStyle()) }) {
            Text(stringResource(R.string.settings_text_style_reset))
        }
    }
}

@Composable
private fun StyleIconToggle(
    checked: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onCheckedChange: (Boolean) -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState()
    ) {
        IconToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .size(48.dp)
                .background(
                    if (checked) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    RoundedCornerShape(4.dp)
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (checked) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun OverlayPreviewCard(
    renderMode: RenderMode,
    floatingWindowContentMode: com.gameocr.app.data.FloatingWindowContentMode,
    floatingWindowLocked: Boolean,
    theme: OverlayTheme,
    customBg: Int,
    customFg: Int,
    customBorder: Int,
    customBorderW: Float,
    customBorderStyle: com.gameocr.app.data.BorderStyle,
    textSize: Float,
    alpha: Float,
    overlayTypeface: android.graphics.Typeface?,
    textStyle: OverlayTextStyle,
) {
    val colors = overlayThemeColors(theme, customBg, customFg, customBorder, customBorderW.toInt())
    // 仅 CUSTOM 主题 + borderDp > 0 时让用户选的 borderStyle 生效；与 DraggableOverlayWindow 一致
    val effectiveBorderStyle = if (theme == OverlayTheme.CUSTOM)
        customBorderStyle else com.gameocr.app.data.BorderStyle.SOLID
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.settings_overlay_preview_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF1F2937), Color(0xFF374151), Color(0xFF1F2937))
                    ),
                    shape = RoundedCornerShape(8.dp)
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            if (overlayPreviewUsesFloatingWindow(renderMode)) {
                FloatingWindowPreview(
                    colors = colors,
                    borderStyle = effectiveBorderStyle,
                    contentMode = floatingWindowContentMode,
                    locked = floatingWindowLocked,
                    textSize = textSize,
                    alpha = alpha,
                    overlayTypeface = overlayTypeface,
                    textStyle = textStyle,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(alpha)
                        .background(
                            Color(colors.bg),
                            shape = RoundedCornerShape(6.dp)
                        )
                        .borderStyleOverlay(
                            borderDp = colors.borderDp,
                            borderColor = colors.border,
                            borderStyle = effectiveBorderStyle,
                            cornerRadiusDp = 6f
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    val previewText = stringResource(R.string.settings_overlay_preview_sample)
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp),
                        factory = { ctx ->
                            StyledTranslationTextView(ctx).apply {
                                setIncludeFontPadding(true)
                                gravity = android.view.Gravity.CENTER_VERTICAL
                            }
                        },
                        update = { view ->
                            view.text = previewText
                            view.setTextColor(colors.fg)
                            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
                            view.applyOverlayTextStyle(textStyle, overlayTypeface)
                        }
                    )
                }
            }
        }
    }
}

internal fun overlayPreviewUsesFloatingWindow(renderMode: RenderMode): Boolean =
    renderMode == RenderMode.FLOATING_WINDOW

@Composable
private fun FloatingWindowPreview(
    colors: ThemeColors,
    borderStyle: com.gameocr.app.data.BorderStyle,
    contentMode: com.gameocr.app.data.FloatingWindowContentMode,
    locked: Boolean,
    textSize: Float,
    alpha: Float,
    overlayTypeface: android.graphics.Typeface?,
    textStyle: OverlayTextStyle,
) {
    val previewText = stringResource(R.string.settings_overlay_preview_sample)
    val previewLines = previewText.lines()
    val sourceText = previewLines.firstOrNull().orEmpty()
    val translationText = previewLines.drop(1).joinToString("\n").ifBlank { previewText }
    val mutedColor = android.graphics.Color.argb(
        0x99,
        android.graphics.Color.red(colors.fg),
        android.graphics.Color.green(colors.fg),
        android.graphics.Color.blue(colors.fg),
    )
    val renderedText = styledFloatingWindowText(
        pairs = listOf(sourceText to translationText),
        mode = contentMode,
        textSizeSp = textSize,
        foregroundColor = colors.fg,
        mutedColor = mutedColor,
    )
    Box(
        modifier = Modifier
            .fillMaxWidth(0.86f)
            .alpha(alpha)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(colors.bg), RoundedCornerShape(6.dp))
            .borderStyleOverlay(
                borderDp = colors.borderDp,
                borderColor = colors.border,
                borderStyle = borderStyle,
                cornerRadiusDp = 6f,
            )
    ) {
        Column {
            if (!locked) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(Color.Black.copy(alpha = 0.16f)),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(width = 32.dp, height = 4.dp)
                            .background(Color(mutedColor), RoundedCornerShape(99.dp))
                    )
                    Icon(
                        Icons.Default.Close,
                        contentDescription = null,
                        tint = Color(colors.fg),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 6.dp)
                            .size(18.dp),
                    )
                }
            }
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(96.dp),
                factory = { ctx ->
                    StyledTranslationTextView(ctx).apply {
                        setIncludeFontPadding(true)
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        val horizontal = (16 * resources.displayMetrics.density).roundToInt()
                        val vertical = (12 * resources.displayMetrics.density).roundToInt()
                        setPadding(horizontal, vertical, horizontal, vertical)
                    }
                },
                update = { view ->
                    view.text = renderedText
                    view.setTextColor(colors.fg)
                    view.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
                    view.applyOverlayTextStyle(textStyle, overlayTypeface)
                },
            )
            if (!locked) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp)
                        .background(Color.Black.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 8.dp)
                            .size(width = 40.dp, height = 5.dp)
                            .background(Color(mutedColor), RoundedCornerShape(99.dp))
                    )
                }
            }
        }
        Icon(
            imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
            contentDescription = null,
            tint = Color(colors.fg),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
                .size(18.dp),
        )
    }
}

/**
 * 按 [borderStyle] 在 box 上画一圈边框，五种样式行为复制
 * [com.gameocr.app.overlay.DraggableOverlayWindow.shellBackground]：
 * - SOLID：单条 stroke
 * - DASHED：dashPathEffect(8dp on, 5dp off)
 * - DOTTED：dashPathEffect(2dp on, 3dp off)
 * - DOUBLE：外圈 + 内圈两条同色 stroke，间距 = w + 3dp
 * - GROOVE：外圈暗色 (-40%)、内圈亮色 (+40%)，inset = w
 *
 * borderDp <= 0 时直接 noop。
 */
private fun Modifier.borderStyleOverlay(
    borderDp: Int,
    borderColor: Int,
    borderStyle: com.gameocr.app.data.BorderStyle,
    cornerRadiusDp: Float
): Modifier = this.then(
    Modifier.drawBehind {
        if (borderDp <= 0) return@drawBehind
        val w = borderDp.dp.toPx()
        val cornerPx = cornerRadiusDp.dp.toPx()
        val color = Color(borderColor)
        // stroke 居中绘制，rect 往内 inset w/2 才能让外缘正好贴 box 边
        val inset = w / 2f
        val outerRect = androidx.compose.ui.geometry.Rect(
            left = inset,
            top = inset,
            right = size.width - inset,
            bottom = size.height - inset
        )
        val outerRadius = (cornerPx - inset).coerceAtLeast(0f)
        when (borderStyle) {
            com.gameocr.app.data.BorderStyle.SOLID -> drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(outerRect.left, outerRect.top),
                size = androidx.compose.ui.geometry.Size(outerRect.width, outerRect.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
            )
            com.gameocr.app.data.BorderStyle.DASHED -> drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(outerRect.left, outerRect.top),
                size = androidx.compose.ui.geometry.Size(outerRect.width, outerRect.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(8.dp.toPx(), 5.dp.toPx())
                    )
                )
            )
            com.gameocr.app.data.BorderStyle.DOTTED -> drawRoundRect(
                color = color,
                topLeft = androidx.compose.ui.geometry.Offset(outerRect.left, outerRect.top),
                size = androidx.compose.ui.geometry.Size(outerRect.width, outerRect.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(2.dp.toPx(), 3.dp.toPx())
                    )
                )
            )
            com.gameocr.app.data.BorderStyle.DOUBLE -> {
                // 外圈
                drawRoundRect(
                    color = color,
                    topLeft = androidx.compose.ui.geometry.Offset(outerRect.left, outerRect.top),
                    size = androidx.compose.ui.geometry.Size(outerRect.width, outerRect.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
                )
                // 内圈：间距 = w + 3dp（与 LayerDrawable.setLayerInset 一致）
                val gap = w + 3.dp.toPx()
                val innerInset = inset + gap
                val innerRect = androidx.compose.ui.geometry.Rect(
                    left = innerInset, top = innerInset,
                    right = size.width - innerInset, bottom = size.height - innerInset
                )
                if (innerRect.width > 0f && innerRect.height > 0f) {
                    drawRoundRect(
                        color = color,
                        topLeft = androidx.compose.ui.geometry.Offset(innerRect.left, innerRect.top),
                        size = androidx.compose.ui.geometry.Size(innerRect.width, innerRect.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                            (outerRadius - gap).coerceAtLeast(0f)
                        ),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
                    )
                }
            }
            com.gameocr.app.data.BorderStyle.GROOVE -> {
                // 外圈暗色
                drawRoundRect(
                    color = Color(shadeArgb(borderColor, -0.4f)),
                    topLeft = androidx.compose.ui.geometry.Offset(outerRect.left, outerRect.top),
                    size = androidx.compose.ui.geometry.Size(outerRect.width, outerRect.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(outerRadius),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
                )
                // 内圈亮色，inset = w
                val innerInset = inset + w
                val innerRect = androidx.compose.ui.geometry.Rect(
                    left = innerInset, top = innerInset,
                    right = size.width - innerInset, bottom = size.height - innerInset
                )
                if (innerRect.width > 0f && innerRect.height > 0f) {
                    drawRoundRect(
                        color = Color(shadeArgb(borderColor, 0.4f)),
                        topLeft = androidx.compose.ui.geometry.Offset(innerRect.left, innerRect.top),
                        size = androidx.compose.ui.geometry.Size(innerRect.width, innerRect.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                            (outerRadius - w).coerceAtLeast(0f)
                        ),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
                    )
                }
            }
        }
    }
)

/** 与 [com.gameocr.app.overlay.DraggableOverlayWindow.shadeColor] 行为一致。factor>0 加亮、<0 加暗。 */
private fun shadeArgb(color: Int, factor: Float): Int {
    val a = (color shr 24) and 0xFF
    val r = (color shr 16) and 0xFF
    val g = (color shr 8) and 0xFF
    val b = color and 0xFF
    val nr = if (factor >= 0) r + ((255 - r) * factor).toInt() else (r * (1 + factor)).toInt()
    val ng = if (factor >= 0) g + ((255 - g) * factor).toInt() else (g * (1 + factor)).toInt()
    val nb = if (factor >= 0) b + ((255 - b) * factor).toInt() else (b * (1 + factor)).toInt()
    return (a shl 24) or
        (nr.coerceIn(0, 255) shl 16) or
        (ng.coerceIn(0, 255) shl 8) or
        nb.coerceIn(0, 255)
}

/** 主题 → ARGB 颜色映射。与 [com.gameocr.app.overlay.OverlayManager] 内的硬编码必须保持一致。 */
private data class ThemeColors(val bg: Int, val fg: Int, val border: Int, val borderDp: Int)

private fun overlayThemeColors(
    theme: OverlayTheme,
    customBg: Int,
    customFg: Int,
    customBorder: Int,
    customBorderW: Int
): ThemeColors = when (theme) {
    OverlayTheme.CLASSIC_DARK ->
        ThemeColors(bg = 0xE6000000.toInt(), fg = 0xFFFFFFFF.toInt(), border = 0, borderDp = 0)
    OverlayTheme.AMBER_GOLD ->
        ThemeColors(bg = 0xF0241608.toInt(), fg = 0xFFFFD27F.toInt(), border = 0xFFB8860B.toInt(), borderDp = 2)
    OverlayTheme.PAPER_LIGHT ->
        ThemeColors(bg = 0xF0F5EFE0.toInt(), fg = 0xFF3E2A1F.toInt(), border = 0xFFB68850.toInt(), borderDp = 1)
    OverlayTheme.FROST_GLASS ->
        ThemeColors(bg = 0xCC1E293B.toInt(), fg = 0xFFE0F2FE.toInt(), border = 0xFF60A5FA.toInt(), borderDp = 1)
    OverlayTheme.CUSTOM ->
        ThemeColors(bg = customBg, fg = customFg, border = customBorder, borderDp = customBorderW.coerceAtLeast(0))
}

/** 搜索可用的 section key 常量。和 [SETTING_ITEMS] 的 sectionKey 对齐。 */
/** Home presets card "Manage" opens Settings at this section. */
internal const val SETTINGS_SECTION_PRESETS = "presets"

private object SectionKeys {
    const val TRANSLATE = "translate"
    const val TTS = "tts"
    const val PRESETS = SETTINGS_SECTION_PRESETS
    const val OCR = "ocr"
    const val CAPTURE_REGION = "capture_region"
    const val OVERLAY = "overlay"
    const val WORD_SELECT = "word_select"
    const val INPUT_TRANSLATION = "input_translation"
    const val FLOATING = "floating"
    const val ARC_MENU = "arc_menu"
    const val ASR = "asr"
    const val TRIGGER = "trigger"
    const val GESTURES = "gestures"
    const val DEVELOPER = "developer"
    const val NETWORK = "network"
    const val GENERAL = "general"
}

internal val SETTINGS_SECTION_KEYS_IN_ORDER = listOf(
    SectionKeys.GENERAL,
    SectionKeys.PRESETS,
    SectionKeys.TRANSLATE,
    SectionKeys.TTS,
    SectionKeys.OCR,
    SectionKeys.ASR,
    SectionKeys.OVERLAY,
    SectionKeys.WORD_SELECT,
    SectionKeys.CAPTURE_REGION,
    SectionKeys.INPUT_TRANSLATION,
    SectionKeys.TRIGGER,
    SectionKeys.GESTURES,
    SectionKeys.FLOATING,
    SectionKeys.DEVELOPER,
    SectionKeys.NETWORK,
)

internal fun settingsSectionIndex(sectionKey: String): Int? =
    SETTINGS_SECTION_KEYS_IN_ORDER.indexOf(
        if (sectionKey == SectionKeys.ARC_MENU) SectionKeys.FLOATING else sectionKey
    ).takeIf { it >= 0 }

private val SEARCH_TARGET_APP_LANGUAGE = intArrayOf(R.string.settings_section_app_lang)
private val SEARCH_TARGET_THEME_MODE = intArrayOf(R.string.settings_section_theme_mode)
private val SEARCH_TARGET_CAPTURE_REGION = intArrayOf(
    R.string.settings_section_capture_region,
    R.string.settings_capture_region_border_enabled,
    R.string.settings_capture_region_hide_on_capture,
    R.string.settings_capture_region_move_enabled,
    R.string.settings_capture_region_style_customization,
    R.string.settings_capture_region_border_color,
    R.string.settings_capture_region_border_width_format,
    R.string.settings_floating_window_border_style_label,
)
private val CAPTURE_REGION_STYLE_SEARCH_TARGET_RES_IDS = intArrayOf(
    R.string.settings_capture_region_style_customization,
    R.string.settings_capture_region_border_color,
    R.string.settings_capture_region_border_width_format,
    R.string.settings_floating_window_border_style_label,
)
private val SEARCH_TARGET_PRESETS = intArrayOf(
    R.string.settings_section_translation_presets,
    R.string.settings_search_item_preset_transfer,
)
private val SEARCH_TARGET_TRANSLATOR_ENGINE = intArrayOf(
    R.string.settings_search_item_translator_engine,
    R.string.settings_search_item_local_llm_model,
    R.string.model_init_gpu_backend,
    R.string.model_advanced_init,
)
private val SEARCH_TARGET_TRANSLATOR_PROVIDERS = intArrayOf(
    R.string.settings_search_item_base_url,
    R.string.settings_search_item_api_key,
    R.string.settings_search_item_model_name,
    R.string.settings_search_item_anthropic_base_url,
    R.string.settings_search_item_anthropic_api_key,
    R.string.settings_search_item_anthropic_model,
    R.string.settings_search_item_deepl_api_key,
    R.string.settings_search_item_deepl_pro,
    R.string.settings_search_item_deepl_advanced,
    R.string.settings_search_item_niutrans,
    R.string.settings_search_item_youdao_pictrans,
    R.string.settings_search_item_google,
    R.string.settings_search_item_google_mlkit,
    R.string.settings_search_item_volc,
    R.string.settings_search_item_baidu_fanyi,
    R.string.settings_search_item_tencent_translator,
)
private val SEARCH_TARGET_SOURCE_LANGUAGE = intArrayOf(R.string.settings_search_item_source_lang)
private val SEARCH_TARGET_TARGET_LANGUAGE = intArrayOf(R.string.settings_search_item_target_lang)
private val SEARCH_TARGET_TRANSLATION_ASSISTANCE = intArrayOf(
    R.string.settings_translation_mode,
    R.string.settings_search_item_streaming,
    R.string.settings_search_item_send_screen_image,
    R.string.settings_search_item_failed_translation_retry,
    R.string.settings_glossary_enabled,
    R.string.settings_foreground_app_detection,
    R.string.settings_send_app_name,
    R.string.settings_grant_usage_access,
    R.string.settings_manage_glossary,
    R.string.settings_text_processing,
    R.string.settings_manage_dictionary_library,
)
private val SEARCH_TARGET_TTS = intArrayOf(
    R.string.settings_section_tts,
    R.string.settings_search_item_tts_enable,
    R.string.settings_search_item_tts_provider,
    R.string.settings_search_item_tts_http,
)
private val SEARCH_TARGET_ASR = intArrayOf(
    R.string.settings_search_item_deepseek_tools,
    R.string.settings_asr_audio_source,
    R.string.settings_asr_transcription_only,
    R.string.settings_asr_hint_mode,
    R.string.settings_asr_vocabulary_id,
    R.string.settings_asr_hint_prompt,
    R.string.settings_asr_hotwords,
    R.string.settings_asr_use_glossary,
    R.string.settings_asr_title,
    R.string.settings_asr_current_model,
    R.string.settings_asr_whisper_variant,
    R.string.settings_asr_group_cloud,
    R.string.settings_asr_cloud_model,
    R.string.settings_asr_protocol,
    R.string.settings_asr_language,
    R.string.settings_asr_max_records,
    R.string.settings_asr_pause_duration,
    R.string.settings_asr_max_segment_duration,
)
private val ASR_ADVANCED_SEARCH_TARGETS = setOf(R.string.settings_asr_hint_prompt, R.string.settings_asr_hotwords,
    R.string.settings_asr_hint_mode, R.string.settings_asr_vocabulary_id,
    R.string.settings_asr_use_glossary,
    R.string.settings_asr_pause_duration, R.string.settings_asr_max_segment_duration, R.string.settings_asr_max_records)
private val SEARCH_TARGET_PROMPTS = intArrayOf(
    R.string.settings_search_item_prompt,
    R.string.settings_search_item_thinking_mode,
    R.string.settings_openai_request_options_title,
)
private val SEARCH_TARGET_OCR_ENGINE = intArrayOf(
    R.string.settings_search_item_ocr_switch,
    R.string.settings_search_item_paddle_ai_studio,
    R.string.settings_search_item_paddle_download,
    R.string.settings_search_item_manga_ocr_download,
    R.string.settings_search_item_umi_ocr,
    R.string.settings_search_item_luna_ocr,
    R.string.settings_search_item_baidu_api_key,
    R.string.settings_search_item_baidu_endpoint,
    R.string.settings_search_item_baidu_lang,
    R.string.settings_search_item_tencent_secret,
    R.string.settings_search_item_tencent_endpoint,
    R.string.settings_search_item_tencent_lang,
    R.string.settings_search_item_tencent_region,
    R.string.settings_search_item_youdao_ocr,
    R.string.settings_search_item_dbnet_advanced,
    R.string.settings_search_item_upscale,
    R.string.settings_search_item_invert,
    R.string.settings_search_item_binarize,
)
private val SEARCH_TARGET_ORIENTATION_DETECTION = buildList {
    add(R.string.settings_capture_content_orientation_label)
    add(R.string.settings_orient_auto_detect_title)
    add(R.string.settings_search_item_manual_orientation)
    if (OrientationModelVisibilityPolicy.userManagementVisible) {
        add(R.string.settings_search_item_orientation_model)
    }
}.toIntArray()
private val SEARCH_TARGET_ORIENTATION_OUTPUT = intArrayOf(
    R.string.settings_translation_output_follow_title,
    R.string.settings_translation_output_layout_label,
    R.string.settings_translation_output_direction_label,
)
internal val ORIENTATION_SEARCH_TARGET_RES_IDS: Set<Int> = listOf(
    SEARCH_TARGET_ORIENTATION_DETECTION,
    SEARCH_TARGET_ORIENTATION_OUTPUT,
).flatMap { it.asIterable() }.toSet()
private val SEARCH_TARGET_OVERLAY_DISPLAY = intArrayOf(
    R.string.settings_overlay_style_adaptive,
    R.string.settings_search_item_translation_block_interaction,
    R.string.settings_search_item_placement,
    R.string.settings_search_item_offset,
)
private val SEARCH_TARGET_OVERLAY_MODE = intArrayOf(
    R.string.settings_search_item_render_mode,
    R.string.settings_search_item_floating_window_content,
    R.string.settings_skip_free_text_title,
    R.string.settings_translation_switch_button,
    R.string.settings_bubble_zoom,
)
private val SEARCH_TARGET_OVERLAY_THEME = intArrayOf(
    R.string.settings_search_item_overlay_theme,
    R.string.settings_search_item_custom_theme,
    R.string.settings_search_item_border_style,
)
private val SEARCH_TARGET_OVERLAY_TEXT = intArrayOf(
    R.string.settings_search_item_text_size,
    R.string.settings_search_item_text_style,
    R.string.settings_search_item_overlay_font,
    R.string.settings_search_item_alpha,
)
private val SEARCH_TARGET_OVERLAY_WINDOW = intArrayOf(
    R.string.settings_search_item_floating_window_locked,
    R.string.settings_search_item_floating_window_reset,
    R.string.settings_floating_window_auto_close_seconds,
)
internal val OVERLAY_RENDERING_SEARCH_TARGET_RES_IDS: Set<Int> = listOf(
    SEARCH_TARGET_OVERLAY_THEME,
    SEARCH_TARGET_OVERLAY_TEXT,
).flatMap { it.asIterable() }.toSet()
private val SEARCH_TARGET_OVERLAY_LAYOUT = intArrayOf(
    R.string.settings_search_item_allow_wrap,
    R.string.settings_search_item_avoid_collision,
    R.string.settings_search_item_merge_adjacent,
    R.string.settings_search_item_merge_strength,
)
private val SEARCH_TARGET_FLOATING = intArrayOf(
    R.string.settings_search_item_floating_size,
    R.string.settings_search_item_floating_alpha,
    R.string.settings_search_item_floating_snap,
    R.string.settings_search_item_floating_auto_dock,
    R.string.settings_search_item_floating_dock_inset,
    R.string.settings_floating_button_compatibility,
    R.string.settings_search_item_input_translation,
)
private val SEARCH_TARGET_ARC_MENU = intArrayOf(
    R.string.settings_search_item_arc_menu_order,
    R.string.settings_quick_panel_enabled,
    R.string.settings_quick_panel_title,
)
private val SEARCH_TARGET_GESTURES = intArrayOf(
    R.string.gesture_global_enabled,
    R.string.gesture_mode,
    R.string.gesture_wake_title,
    R.string.gesture_binding_title,
)
private val SEARCH_TARGET_WORD_SELECT = intArrayOf(
    R.string.settings_word_select_extract_only,
    R.string.settings_search_item_word_select_precise,
    R.string.settings_search_item_word_select_card_mode,
    R.string.settings_search_item_word_select_remember,
    R.string.settings_search_item_floating_window_auto_hide,
)
private val SEARCH_TARGET_TRIGGER = intArrayOf(
    R.string.settings_loop_capture_vibration,
    R.string.settings_search_item_loop_interval,
    R.string.settings_search_item_loop_trigger_mode,
    R.string.settings_search_item_loop_similarity,
    R.string.settings_search_item_loop_region,
    R.string.settings_search_item_a11y_volume,
)
private val SEARCH_TARGET_DEVELOPER = intArrayOf(
    R.string.settings_hide_ocr_no_text_hint_label,
    R.string.settings_share_entire_screen,
    R.string.settings_search_item_developer_ocr,
    R.string.settings_performance_overlay_label,
)
private val SEARCH_TARGET_NETWORK = intArrayOf(
    R.string.settings_search_item_api_timeout,
    R.string.settings_search_item_llm_mirror,
    R.string.settings_search_item_cleartext_hosts,
)

internal val SETTINGS_SEARCH_TARGET_RES_IDS: Set<Int> = listOf(
    SEARCH_TARGET_APP_LANGUAGE,
    SEARCH_TARGET_THEME_MODE,
    SEARCH_TARGET_PRESETS,
    SEARCH_TARGET_TRANSLATOR_ENGINE,
    SEARCH_TARGET_TRANSLATOR_PROVIDERS,
    SEARCH_TARGET_SOURCE_LANGUAGE,
    SEARCH_TARGET_TARGET_LANGUAGE,
    SEARCH_TARGET_TRANSLATION_ASSISTANCE,
    SEARCH_TARGET_TTS,
    SEARCH_TARGET_ASR,
    SEARCH_TARGET_PROMPTS,
    SEARCH_TARGET_OCR_ENGINE,
    SEARCH_TARGET_ORIENTATION_DETECTION,
    SEARCH_TARGET_ORIENTATION_OUTPUT,
    SEARCH_TARGET_CAPTURE_REGION,
    SEARCH_TARGET_OVERLAY_DISPLAY,
    SEARCH_TARGET_OVERLAY_MODE,
    SEARCH_TARGET_OVERLAY_THEME,
    SEARCH_TARGET_OVERLAY_TEXT,
    SEARCH_TARGET_OVERLAY_WINDOW,
    SEARCH_TARGET_OVERLAY_LAYOUT,
    SEARCH_TARGET_FLOATING,
    SEARCH_TARGET_ARC_MENU,
    SEARCH_TARGET_GESTURES,
    SEARCH_TARGET_WORD_SELECT,
    SEARCH_TARGET_TRIGGER,
    SEARCH_TARGET_DEVELOPER,
    SEARCH_TARGET_NETWORK,
).flatMap { it.asIterable() }.toSet()

/**
 * 搜索索引条目。sectionLabel/itemLabel 走 res id 跟随系统语言；keywords 同时塞中英文，
 * 让用户用任何一种语言搜索都能命中（i18n 后用户可能习惯输入哪种都说不定）。
 */
/** 把 UI 多行输入框文本拆成 host 列表，trim 每行、去空。保存 / snapshot 对比都走这里保证一致。 */
private fun parseCleartextHosts(text: String): List<String> =
    CleartextHostPolicy.validateMultiline(text).hosts

internal data class SearchEntry(
    val sectionKey: String,
    @androidx.annotation.StringRes val sectionLabelRes: Int,
    @androidx.annotation.StringRes val itemLabelRes: Int,
    val keywords: List<String> = emptyList(),
    val entryId: String = settingsSearchEntryId(itemLabelRes),
    @androidx.annotation.StringRes val targetId: Int = itemLabelRes,
    val optionLabelResIds: List<Int> = emptyList(),
    val requiredTranslatorEngine: TranslatorEngine? = null,
) {
    fun score(label: (Int) -> String, q: String, currentValue: String?): Int? {
        return settingsSearchScore(
            query = q,
            itemLabel = label(itemLabelRes),
            sectionLabel = label(sectionLabelRes),
            keywords = keywords,
            optionLabels = optionLabelResIds.map(label),
            currentValue = currentValue,
        )
    }
}

internal fun settingsSearchResults(
    query: String,
    currentValues: Map<String, String>,
    quickPanelEnabled: Boolean,
    deepSeekTts: Boolean,
    label: (Int) -> String,
): List<SearchEntry> = SETTING_ITEMS.mapNotNull { item ->
    if (!isMenuSettingsSearchTargetVisible(item.targetId, quickPanelEnabled)) return@mapNotNull null
    val entry = when {
        // ASR and TTS share a key. Only route to TTS when its key field is visible.
        item.targetId == R.string.settings_search_item_deepseek_tools && deepSeekTts ->
            item.copy(sectionKey = SectionKeys.TTS, sectionLabelRes = R.string.settings_section_tts,
                targetId = R.string.settings_search_item_tts_provider)
        // When the panel is off, let its options lead to the style selector.
        item.targetId == R.string.settings_quick_panel_enabled && !quickPanelEnabled ->
            item.copy(keywords = item.keywords + QUICK_PANEL_MODE_KEYWORDS, optionLabelResIds = QUICK_PANEL_MODE_LABELS)
        else -> item
    }
    entry.score(label, query, currentValues[entry.entryId])?.let { score -> entry to score }
}.sortedWith(
    compareByDescending<Pair<SearchEntry, Int>> { it.second }
        .thenBy { label(it.first.itemLabelRes) }
).take(20).map { it.first }

private val SETTINGS_SEARCH_SEPARATOR = Regex("[^\\p{L}\\p{N}]+")

internal val SETTINGS_SEARCH_LLM_REQUEST_OPTION_KEYWORDS = listOf(
    "LLM request parameters",
    "LLM 请求参数",
    "user message template",
    "用户消息模板",
    "Base64",
    "Unicode",
    "system prompt suffix",
    "系统提示词后缀",
    "temperature",
    "top_p",
    "max_tokens",
)

private fun normalizeSettingsSearchText(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace(SETTINGS_SEARCH_SEPARATOR, " ")
        .trim()

internal fun settingsSearchScore(
    query: String,
    itemLabel: String,
    sectionLabel: String,
    keywords: List<String> = emptyList(),
    optionLabels: List<String> = emptyList(),
    currentValue: String? = null,
): Int? {
    val normalizedQuery = normalizeSettingsSearchText(query)
    val terms = normalizedQuery.split(' ').filter { it.isNotBlank() }
    if (terms.isEmpty()) return null
    val normalizedItem = normalizeSettingsSearchText(itemLabel)
    val normalizedSection = normalizeSettingsSearchText(sectionLabel)
    val normalizedCurrent = normalizeSettingsSearchText(currentValue.orEmpty())
    val normalizedOptions = optionLabels.joinToString(" ") { normalizeSettingsSearchText(it) }
    val normalizedKeywords = keywords.joinToString(" ") { normalizeSettingsSearchText(it) }
    val haystack = listOf(
        normalizedItem,
        normalizedSection,
        normalizedCurrent,
        normalizedOptions,
        normalizedKeywords,
    ).joinToString(" ")
    if (!terms.all(haystack::contains)) return null
    return when {
        normalizedItem == normalizedQuery -> 1_000
        normalizedItem.startsWith(normalizedQuery) -> 900
        terms.all(normalizedItem::contains) -> 800
        normalizedCurrent == normalizedQuery -> 700
        normalizedCurrent.contains(normalizedQuery) -> 650
        normalizedOptions.contains(normalizedQuery) -> 550
        normalizedKeywords.contains(normalizedQuery) -> 400
        normalizedSection.contains(normalizedQuery) -> 200
        else -> 100
    }
}

internal fun settingsSearchMatches(query: String, searchableTexts: List<String>): Boolean =
    settingsSearchScore(
        query = query,
        itemLabel = searchableTexts.firstOrNull().orEmpty(),
        sectionLabel = searchableTexts.getOrNull(1).orEmpty(),
        keywords = searchableTexts.drop(2),
    ) != null

/**
 * 设置项可搜索索引。新增设置项时同步加一行；匹配后跳到所在 section 顶部。
 * keywords 混合中英文：英文系统下用户用英文输入仍能搜到中文 section / 反之亦然。
 */
internal val SETTINGS_SEARCH_TRANSFER_KEYWORDS = listOf(
    "settings import", "settings export", "preset import", "preset export", "font backup",
    "configuration backup", "backup", "restore", "设置导入", "设置导出", "预设导入",
    "预设导出", "字体备份", "配置备份", "备份", "恢复",
)

internal val SETTINGS_SEARCH_COLOR_KEYWORDS = listOf(
    "custom", "color", "colour", "background color", "text color", "border color", "hue",
    "saturation", "brightness", "opacity", "border", "自定义", "配色", "颜色", "背景色",
    "文字色", "文字颜色", "边框色", "边框颜色", "色相", "鲜艳度", "饱和度", "亮度",
    "透明度", "边框",
)

internal val SETTINGS_SEARCH_FAILED_TRANSLATION_RETRY_KEYWORDS = listOf(
    "translation failed", "failed translation", "empty translation", "blank response", "retry",
    "翻译失败", "空译文", "异常译文", "自动重试", "重试",
)

internal val SETTINGS_SEARCH_TRANSLATION_BLOCK_INTERACTION_KEYWORDS = listOf(
    "translation block", "copy translation", "long press", "selection handles", "select text", "copy panel",
    "tap translation", "译文块", "复制译文", "长按", "选择把手", "选择文字", "选择复制", "点击译文",
    "translation block copy", "copy text", "译文块复制方式", "复制文字", "复制面板", "点击弹出卡片",
)

private val QUICK_PANEL_MODE_KEYWORDS = listOf(
    "quick panel", "visible modes", "hidden modes", "drag to reorder", "sort modes",
    "快捷面板", "模式切换", "模式排序", "拖动排序", "拖拽排序", "显示模式", "隐藏模式", "面板中的模式", "未显示的模式",
)
private val QUICK_PANEL_MODE_LABELS = listOf(
    R.string.settings_quick_panel_visible_modes,
    R.string.settings_quick_panel_hidden_modes,
)

internal val SETTINGS_SEARCH_LOOP_SIMILARITY_KEYWORDS = listOf(
    "loop", "frame", "image", "hash", "similarity", "threshold", "skip", "duplicate",
    "循环", "画面", "图片", "相似度", "阈值", "去重", "跳过", "重复翻译",
)

internal val SETTINGS_SEARCH_LOOP_TRIGGER_KEYWORDS = listOf(
    "loop trigger", "fixed interval", "wait for text", "text complete", "text stability",
    "translate when settled", "settled page",
    "stable duration", "typing", "dialogue", "subtitle", "循环触发", "固定间隔",
    "智能等待", "文字完成", "文字稳定", "稳定等待", "停稳翻译", "报幕", "对话", "字幕",
)

internal val SETTINGS_SEARCH_LOOP_REGION_KEYWORDS = listOf(
    "dialogue region", "subtitle region", "text region", "lower screen", "anywhere",
    "region only", "translate all text", "报幕区域", "字幕区域", "文字区域", "下半屏",
    "全屏自由", "仅翻译报幕区域", "翻译全部文字",
)

internal val SETTINGS_SEARCH_DEVELOPER_OCR_KEYWORDS = listOf(
    "developer", "developer mode", "debug", "diagnostic", "ocr box", "red box",
    "bounding box", "source text", "translation text", "screenshot", "save screenshot",
    "translation cache", "disable cache", "network log", "request body", "response body",
    "headers", "timing", "开发者", "开发者模式", "调试", "诊断", "网络日志",
    "请求体", "响应体", "请求头", "响应头", "耗时", "OCR 红框", "红框", "边界框",
    "原文", "译文", "截图保存", "翻译缓存", "禁用缓存",
)

private val SETTING_ITEMS: List<SearchEntry> = listOfNotNull(
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_hint_mode,
        listOf("ASR", "prompt", "keywords", "提示支持方式", "兼容接口")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_vocabulary_id,
        listOf("ASR", "vocabulary_id", "词表", "热词表 ID", "阿里云")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_hint_prompt,
        listOf("ASR", "recognition prompt", "识别提示", "识别背景", "高级设置")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_hotwords,
        listOf("ASR", "hotwords", "keywords", "识别热词", "专有名词")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_use_glossary,
        listOf("ASR", "glossary", "术语表", "辅助识别")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_title,
        listOf("ASR", "speech recognition", "video translation", "live subtitles", "语音识别", "视频翻译", "视频实时翻译", "游戏对白", "双语字幕")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_current_model,
        listOf("ASR", "SenseVoice", "Zipformer", "Whisper", "offline", "download", "import", "离线", "端侧", "模型下载", "模型导入")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_whisper_variant,
        listOf("Whisper", "tiny", "base", "small", "模型规格")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_group_cloud,
        listOf("ASR", "OpenAI", "SiliconFlow", "DashScope", "Alibaba", "Tencent", "Volcengine", "DeepSeek", "在线识别", "云端服务", "硅基流动", "阿里", "腾讯", "火山", "API Key", "密钥", "Base URL", "接口地址")),
    SearchEntry(
        SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_search_item_deepseek_tools,
        listOf("DeepSeek", "API key", "apikey", "ASR", "TTS", "speech recognition", "speech synthesis",
            "text to speech", "read aloud", "voice", "密钥", "语音识别", "语音合成", "朗读", "语音工具"),
    ),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_cloud_model,
        listOf("ASR", "Paraformer", "Qwen", "FunASR", "云端模型", "在线模型")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_protocol,
        listOf("Realtime", "WebSocket", "HTTP", "ASR", "protocol", "接口协议", "音频文件转写", "实时语音识别")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_audio_source,
        listOf("ASR", "microphone", "system audio", "audio source", "recording source", "麦克风声音", "系统内录", "音频来源", "录音来源"),
        optionLabelResIds = listOf(R.string.settings_asr_microphone, R.string.settings_asr_system_audio)),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_transcription_only,
        listOf("ASR", "transcription only", "speech to text", "仅音频转文字", "语音转文字", "仅转写", "不翻译")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_language,
        listOf("ASR", "speech language", "识别语言", "语音语言")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_max_records,
        listOf("ASR", "subtitle records", "history limit", "字幕记录", "语音记录", "显示条数", "记录数量")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_pause_duration,
        listOf("ASR", "VAD", "pause", "silence", "endpoint", "断句", "停顿", "静音", "切段")),
    SearchEntry(SectionKeys.ASR, R.string.settings_asr_title, R.string.settings_asr_max_segment_duration,
        listOf("ASR", "segment duration", "audio length", "分段", "最长时长", "音频时长", "切段")),
    SearchEntry(SectionKeys.DEVELOPER, R.string.settings_section_developer, R.string.settings_hide_ocr_no_text_hint_label,
        listOf("OCR", "low confidence", "error hint", "低置信度", "无有效文字", "红色提示", "隐藏提示")),
    SearchEntry(SectionKeys.DEVELOPER, R.string.settings_section_developer, R.string.settings_share_entire_screen,
        listOf("share entire screen", "共享整个屏幕", "屏幕共享")),
    SearchEntry(SectionKeys.TRIGGER, R.string.settings_section_trigger, R.string.settings_loop_capture_vibration,
        listOf("vibration", "vibrate", "haptic", "震动", "振动", "轻震动", "触觉反馈")),
    SearchEntry(
        SectionKeys.TRANSLATE,
        R.string.settings_section_translator,
        R.string.settings_search_item_failed_translation_retry,
        SETTINGS_SEARCH_FAILED_TRANSLATION_RETRY_KEYWORDS,
    ),
    SearchEntry(
        SectionKeys.TTS,
        R.string.settings_section_tts,
        R.string.settings_section_tts,
        listOf("tts", "text to speech", "voice output", "语音", "朗读"),
    ),
    SearchEntry(
        SectionKeys.TTS,
        R.string.settings_section_tts,
        R.string.settings_search_item_tts_enable,
        listOf("tts", "text to speech", "speak", "voice output", "read aloud", "语音", "朗读", "播报"),
    ),
    SearchEntry(
        SectionKeys.TTS,
        R.string.settings_section_tts,
        R.string.settings_search_item_tts_provider,
        listOf("system tts", "android tts", "generic http", "luna", "pc", "volcengine", "aliyun",
            "DeepSeek", "speech synthesis", "read aloud", "voice", "火山", "阿里", "音色", "情绪", "语音合成", "朗读"),
        optionLabelResIds = listOf(
            R.string.settings_tts_provider_minimax, R.string.settings_tts_provider_mimo,
            R.string.settings_tts_deepseek_voice_stella, R.string.settings_tts_deepseek_voice_tide,
        ),
    ),
    SearchEntry(
        SectionKeys.TTS,
        R.string.settings_section_tts,
        R.string.settings_search_item_tts_http,
        listOf("tts url", "tts token", "http tts", "gateway", "adapter", "base url", "json base64", "binary audio", "本地网关", "适配器"),
    ),
    SearchEntry(SectionKeys.PRESETS, R.string.settings_section_translation_presets, R.string.settings_section_translation_presets, listOf("preset", "presets", "profile", "mode", "系统预设方案", "翻译预设", "预设", "模式")),
    SearchEntry(SectionKeys.PRESETS, R.string.settings_section_translation_presets, R.string.settings_search_item_preset_transfer, SETTINGS_SEARCH_TRANSFER_KEYWORDS),

    // —— 翻译引擎 ——
    SearchEntry(
        SectionKeys.TRANSLATE,
        R.string.settings_section_translator,
        R.string.settings_search_item_translator_engine,
        listOf("OpenAI", "DeepL", "LLM", "翻译引擎"),
        optionLabelResIds = listOf(
            R.string.settings_engine_openai_llm,
            R.string.settings_engine_anthropic_llm,
            R.string.settings_engine_deepl,
            R.string.settings_engine_niutrans,
            R.string.settings_engine_youdao_pictrans,
            R.string.settings_engine_google,
            R.string.settings_engine_bilibili_index,
            R.string.settings_on_device_translation_english,
            R.string.settings_ocr_chip_chinese,
            R.string.settings_ocr_chip_japanese,
            R.string.settings_ocr_chip_korean,
            R.string.settings_engine_volc,
            R.string.settings_engine_baidu_fanyi,
            R.string.settings_engine_tencent,
            R.string.settings_engine_local_sakura,
            R.string.settings_engine_local_hymt2,
            R.string.settings_engine_local_index_translate,
            R.string.settings_engine_local_qwen3,
        ),
    ),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_base_url, listOf("base url"), requiredTranslatorEngine = TranslatorEngine.OPENAI),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_api_key, listOf("api key"), requiredTranslatorEngine = TranslatorEngine.OPENAI),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_model_name, listOf("model", "模型名"), requiredTranslatorEngine = TranslatorEngine.OPENAI),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_anthropic_base_url, listOf("anthropic", "claude", "messages api", "base url"), requiredTranslatorEngine = TranslatorEngine.ANTHROPIC),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_anthropic_api_key, listOf("anthropic", "claude", "x-api-key"), requiredTranslatorEngine = TranslatorEngine.ANTHROPIC),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_anthropic_model, listOf("anthropic", "claude", "model", "模型名"), requiredTranslatorEngine = TranslatorEngine.ANTHROPIC),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_deepl_api_key, listOf("deepl"), requiredTranslatorEngine = TranslatorEngine.DEEPL),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_deepl_pro, listOf("deepl pro"), requiredTranslatorEngine = TranslatorEngine.DEEPL),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_deepl_advanced, listOf("deeplx", "bearer", "official", "protocol", "自架", "高级", "协议", "deepl base url"), requiredTranslatorEngine = TranslatorEngine.DEEPL),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_niutrans, listOf("niutrans", "小牛翻译", "flash", "pro", "术语词典", "翻译记忆"), requiredTranslatorEngine = TranslatorEngine.NIUTRANS),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_youdao_pictrans, listOf("youdao", "有道", "图片翻译", "pictrans", "ocrtransapi", "端到端"), requiredTranslatorEngine = TranslatorEngine.YOUDAO_PICTRANS),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_google, listOf("google", "谷歌", "translate"), requiredTranslatorEngine = TranslatorEngine.GOOGLE),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_google_mlkit, listOf("google ml kit", "mlkit", "on-device", "offline", "端侧", "离线"), requiredTranslatorEngine = TranslatorEngine.GOOGLE_ML_KIT),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_volc, listOf("volc", "volcengine", "火山", "字节", "doubao", "bytedance", "access key", "AK", "SK", "region", "区域"), requiredTranslatorEngine = TranslatorEngine.VOLC),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_baidu_fanyi, listOf("baidu fanyi", "百度翻译", "fanyi-api", "appid", "开放平台"), requiredTranslatorEngine = TranslatorEngine.BAIDU_FANYI),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_tencent_translator, listOf("tencent", "腾讯", "tmt", "tmtcloud", "腾讯云翻译"), requiredTranslatorEngine = TranslatorEngine.TENCENT),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_source_lang, listOf("source", "源语言")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_target_lang, listOf("target", "目标语言")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_prompt, listOf("prompt", "提示词", "system")),
    SearchEntry(
        SectionKeys.TRANSLATE,
        R.string.settings_section_translator,
        R.string.settings_openai_request_options_title,
        SETTINGS_SEARCH_LLM_REQUEST_OPTION_KEYWORDS,
    ),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_streaming, listOf("streaming", "流式")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_send_screen_image, listOf("vision", "image", "multimodal", "画面", "图片", "多模态", "发送画面")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_thinking_mode, listOf("thinking", "reasoning", "思考", "推理")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_translation_mode, listOf("translation mode", "context", "翻译模式", "上下文", "同屏", "连续")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_glossary_enabled, listOf("name consistency", "term memory", "译名一致性", "人名", "专名")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_send_app_name, listOf("send app name", "prompt app context", "发送应用名称", "模型应用名称")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_foreground_app_detection, listOf("app detection", "foreground app", "accessibility", "usage access", "应用识别", "前台应用")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_grant_usage_access, listOf("usage permission", "usage access", "permission", "使用情况权限", "使用情况访问", "授权")),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_manage_glossary, listOf("translation library", "glossary", "terminology", "translation memory", "翻译库", "术语库", "翻译记忆", "专业名词")),
    SearchEntry(
        SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_text_processing,
        listOf("pre-processing", "post-processing", "before translation", "after translation",
            "string replacement", "regex", "regular expression", "custom Lua", "script", "Unicode", "Base64",
            "翻译前后处理", "翻译前处理", "翻译后处理", "预处理", "后处理", "字符串替换", "正则表达式", "自定义Lua", "脚本"),
        optionLabelResIds = listOf(
            R.string.text_processing_tab_pre, R.string.text_processing_tab_post,
            R.string.text_processing_type_replace, R.string.text_processing_type_lua,
            R.string.text_processing_rule_regex, R.string.text_processing_rule_case, R.string.text_processing_rule_exact,
        ),
    ),
    SearchEntry(SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_manage_dictionary_library, listOf("dictionary library", "offline dictionary", "word definition", "词典库", "离线词典", "单词释义")),
    SearchEntry(
        SectionKeys.OCR,
        R.string.settings_section_ocr,
        R.string.settings_translation_output_follow_title,
        listOf("follow recognition", "recognized layout", "跟随识别", "识别文字排列"),
        optionLabelResIds = listOf(R.string.settings_translation_output_follow),
    ),
    SearchEntry(
        SectionKeys.OCR,
        R.string.settings_section_ocr,
        R.string.settings_translation_output_layout_label,
        listOf("translation layout", "writing mode", "译文排列", "译文排版"),
        optionLabelResIds = listOf(
            R.string.settings_translation_output_horizontal,
            R.string.settings_translation_output_vertical,
        ),
    ),
    SearchEntry(
        SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_translation_output_direction_label,
        listOf("output direction", "translation order", "left to right", "right to left", "LTR", "RTL",
            "译文顺序", "译文方向", "从左到右", "从右到左"),
        optionLabelResIds = listOf(R.string.settings_translation_output_ltr, R.string.settings_translation_output_rtl),
    ),
    SearchEntry(
        SectionKeys.TRANSLATE, R.string.settings_section_translator, R.string.settings_search_item_local_llm_model,
        listOf("local llm", "gguf", "hy-mt", "hy-mt3", "hymt3", "hy mt 3", "sakura", "indextranslate",
            "model download", "model import", "端侧模型", "本地模型", "模型下载", "模型导入", "混元"),
        optionLabelResIds = listOf(R.string.model_manager_title),
    ),
    SearchEntry(
        SectionKeys.TRANSLATE, R.string.model_manager_title, R.string.model_init_gpu_backend,
        listOf("local model", "GPU backend", "GPU layers", "GPU acceleration", "Vulkan", "Adreno OpenCL",
            "本地模型", "GPU后端", "GPU加速", "GPU层数", "显卡", "硬件加速"),
        optionLabelResIds = listOf(R.string.model_init_gpu, R.string.model_init_gpu_layers),
    ),
    SearchEntry(
        SectionKeys.TRANSLATE, R.string.model_manager_title, R.string.model_advanced_init,
        listOf("local model", "model parameters", "KV cache", "Flash Attention", "本地模型", "模型参数", "初始化设置"),
        optionLabelResIds = listOf(
            R.string.model_tab_loading, R.string.model_init_header,
            R.string.model_init_generation_threads, R.string.model_init_prompt_threads, R.string.model_init_batch,
            R.string.model_init_micro_batch, R.string.model_init_cache_k, R.string.model_init_cache_v, R.string.model_init_flash,
        ),
    ),

    // —— OCR 引擎 ——
    SearchEntry(
        SectionKeys.OCR,
        R.string.settings_section_ocr,
        R.string.settings_search_item_ocr_switch,
        listOf("ML Kit", "百度", "腾讯", "Paddle", "OCR engine", "Baberu", "BaberuOCR"),
        optionLabelResIds = listOf(
            R.string.settings_baberu_ocr_name,
            R.string.settings_ocr_chip_auto,
            R.string.settings_ocr_chip_japanese,
            R.string.settings_ocr_chip_korean,
            R.string.settings_ocr_chip_chinese,
            R.string.settings_ocr_chip_latin,
            R.string.settings_ocr_chip_baidu,
            R.string.settings_ocr_chip_tencent,
            R.string.settings_ocr_chip_youdao,
            R.string.settings_ocr_chip_paddle_ai_studio,
            R.string.settings_ocr_chip_paddle,
            R.string.settings_ocr_chip_umi,
            R.string.settings_ocr_chip_luna,
            R.string.settings_ocr_chip_manga_ocr_ja,
        ),
    ),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_paddle_ai_studio, listOf("PP-OCRv6 Online", "Paddle AI Studio", "Access Token", "在线 OCR", "云端 OCR")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_paddle_download, listOf("ONNX", "v5", "v6", "PP-OCRv6", "V5_ESLAV", "eslav", "East Slavic", "Russian", "Korean", "东斯拉夫语", "俄语", "白俄罗斯语", "乌克兰语", "韩语", "模型", "model", "镜像", "mirror", "本地导入", "local import", "import", "导入", "delete", "删除")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_manga_ocr_download, listOf("manga", "manga-ocr", "日漫", "漫画", "竖排", "vertical", "ONNX", "模型", "model", "download", "下载", "本地导入", "local import", "import", "导入", "delete", "删除")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_umi_ocr, listOf("umi", "Umi-OCR", "local http", "局域网", "本机", "PC", "1224", "api/ocr")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_luna_ocr, listOf("luna", "LunaTranslator", "露娜", "local http", "局域网", "本机", "PC", "api/ocr")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_baidu_api_key, listOf("baidu", "百度", "secret key", "secret", "密钥")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_baidu_endpoint, listOf("百度", "baidu", "general", "accurate", "webimage", "含位置", "标准版", "高精度")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_baidu_lang, listOf("百度", "baidu", "language", "语种", "CHN_ENG", "JAP", "KOR", "auto_detect")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_tencent_secret, listOf("tencent", "腾讯", "secret id", "secret key", "secretid", "secretkey", "密钥")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_tencent_endpoint, listOf("tencent", "腾讯", "general basic", "general accurate", "recognize agent", "高精度", "智能 agent")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_tencent_lang, listOf("tencent", "腾讯", "language", "语种", "mix", "zh_rare", "auto")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_tencent_region, listOf("tencent", "腾讯", "region", "区域", "ap-guangzhou", "广州")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_youdao_ocr, listOf("youdao", "有道", "ocrapi", "app key", "app secret")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_dbnet_advanced, listOf("dbnet", "threshold", "prob", "box score", "unclip", "bubble", "cluster", "gap", "advanced", "阈值", "二值化", "连通域", "外扩", "气泡", "聚类", "高级")),
    SearchEntry(
        SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_capture_content_orientation_label,
        listOf("content orientation", "cloud phone", "remote desktop", "landscape", "portrait", "指定方向", "云手机", "远程桌面", "横屏", "竖屏"),
        optionLabelResIds = listOf(
            R.string.settings_capture_orientation_detect,
            R.string.settings_capture_orientation_fixed,
            R.string.settings_capture_orientation_upright,
            R.string.settings_capture_orientation_inverted,
            R.string.settings_capture_orientation_left,
            R.string.settings_capture_orientation_right,
            // Keep the old localized terms searchable after replacing the aspect-ratio controls.
            R.string.settings_capture_content_orientation_auto,
            R.string.settings_capture_content_orientation_landscape,
            R.string.settings_capture_content_orientation_portrait,
            R.string.settings_capture_content_orientation_summary,
        ),
    ),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_orient_auto_detect_title,
        listOf("orientation", "text orientation", "direction", "vertical", "horizontal", "auto detect layout",
            "自动判别排版方向", "排版方向增强", "文本方向", "竖排", "横排")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_manual_orientation,
        listOf("manual text orientation lock", "text layout", "vertical", "horizontal", "stacked", "logo",
            "手动锁定文本方向", "手动锁定方向", "排版方式", "竖排", "横排", "纵向堆叠", "逐字"),
        optionLabelResIds = listOf(R.string.settings_orient_manual_auto, R.string.settings_orient_horizontal_ltr,
            R.string.settings_orient_vertical_rtl, R.string.settings_orient_stacked)),
    if (OrientationModelVisibilityPolicy.userManagementVisible) {
        SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_orientation_model, listOf("orientation model", "doc orientation", "direction model", "ONNX", "方向模型", "文本方向模型", "模型", "download", "下载", "本地导入", "local import", "导入", "delete", "删除"))
    } else {
        null
    },

    SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_section_capture_region, listOf("capture region", "screenshot region", "截屏区域", "截图区域")),
        SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_capture_region_border_enabled, listOf("show border", "indicator", "显示边框", "区域状态")),
        SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_capture_region_hide_on_capture, listOf("hide during capture", "auto hide border", "截屏时自动隐藏", "截图隐藏", "边框闪烁")),
    SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_capture_region_move_enabled, listOf("move", "resize", "drag", "调整", "移动", "缩放", "拖动")),
    SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_capture_region_style_customization, listOf("region style", "customize", "区域样式", "样式自定义")),
    SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_capture_region_border_color, SETTINGS_SEARCH_COLOR_KEYWORDS),
    SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_capture_region_border_width_format, listOf("border width", "thickness", "边框粗细", "线宽")),
    SearchEntry(SectionKeys.CAPTURE_REGION, R.string.settings_section_capture_region, R.string.settings_floating_window_border_style_label, listOf("solid", "dashed", "dotted", "实线", "虚线", "点线", "边框样式")),

    // —— 图像预处理（在 OCR section 内）——
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_upscale, listOf("upscale", "放大", "上采样", "preprocess", "图像预处理")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_invert, listOf("invert", "反色", "暗底白字", "preprocess", "图像预处理")),
    SearchEntry(SectionKeys.OCR, R.string.settings_section_ocr, R.string.settings_search_item_binarize, listOf("binarize", "otsu", "二值化", "preprocess", "图像预处理")),

    // —— 显示 ——
    SearchEntry(
        SectionKeys.OVERLAY,
        R.string.settings_section_overlay,
        R.string.settings_search_item_render_mode,
        listOf("紧贴", "横幅", "banner", "render", "display mode", "floating window", "悬浮窗"),
        optionLabelResIds = listOf(
            R.string.settings_render_blocks_chip,
            R.string.settings_render_banner_chip,
            R.string.settings_render_floating_window_chip,
        ),
    ),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_skip_free_text_title, listOf("free text", "outside bubbles", "sound effect", "自由文本", "气泡外", "框外文字", "拟声词", "保持原样", "不翻译")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_translation_switch_button,
        listOf("translation switch button", "show original", "toggle translation", "source text",
            "译文原文切换按钮", "原文译文切换", "译文切换", "原文切换", "切换原文", "切换译文", "原文对照")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_bubble_zoom,
        listOf("tap to zoom", "bubble zoom", "magnify text", "单击放大", "点击放大", "气泡放大", "文字放大")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_overlay_style_adaptive,
        listOf("adapt to screen", "adaptive layout", "adaptive overlay", "自动适配画面", "自适应", "气泡形状", "自动匹配颜色")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_translation_block_interaction,
        SETTINGS_SEARCH_TRANSLATION_BLOCK_INTERACTION_KEYWORDS,
        optionLabelResIds = listOf(R.string.settings_translation_block_interaction_copy_button,
            R.string.settings_translation_block_interaction_open_panel, R.string.settings_translation_block_interaction_adaptive_title)),
    SearchEntry(
        SectionKeys.OVERLAY,
        R.string.settings_section_overlay,
        R.string.settings_search_item_placement,
        listOf("下方", "上方", "覆盖", "below", "above", "overlap", "placement"),
        optionLabelResIds = listOf(
            R.string.settings_placement_below_chip,
            R.string.settings_placement_overlap_chip,
            R.string.settings_placement_above_chip,
        ),
    ),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_offset,
        listOf("horizontal offset", "vertical offset", "水平微调", "垂直微调", "水平偏移", "垂直偏移"),
        optionLabelResIds = listOf(R.string.settings_offset_x_label, R.string.settings_offset_y_label)),
    SearchEntry(
        SectionKeys.OVERLAY,
        R.string.settings_overlay_rendering_title,
        R.string.settings_search_item_overlay_theme,
        listOf("深色", "浅色", "纸张", "霜玻璃", "琥珀", "theme", "dark", "light", "frost", "amber"),
        optionLabelResIds = listOf(
            R.string.settings_theme_classic_dark,
            R.string.settings_theme_amber_gold,
            R.string.settings_theme_paper_light,
            R.string.settings_theme_frost_glass,
            R.string.settings_theme_custom,
        ),
    ),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_overlay_rendering_title, R.string.settings_search_item_custom_theme, SETTINGS_SEARCH_COLOR_KEYWORDS),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_overlay_rendering_title, R.string.settings_search_item_border_style, listOf("solid", "dashed", "dotted", "double", "groove", "实线", "虚线", "点线", "双线", "凹槽", "边框样式")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_overlay_rendering_title, R.string.settings_search_item_text_size, listOf("font size", "字号", "字体大小")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_overlay_rendering_title, R.string.settings_search_item_text_style, listOf("bold", "italic", "underline", "letter spacing", "line spacing", "alignment", "outline", "stroke", "shadow", "加粗", "倾斜", "下划线", "字符间距", "行距", "对齐", "描边", "阴影")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_overlay_rendering_title, R.string.settings_search_item_overlay_font, listOf("font", "ttf", "字体", "自定义字体", "译文字体")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_overlay_rendering_title, R.string.settings_search_item_alpha, listOf("alpha", "opacity", "透明度")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_floating_window_content, listOf("floating window", "悬浮窗", "原文+译文", "仅译文", "src dst", "content mode")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_floating_window_locked, listOf("lock", "锁定", "悬浮窗")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_floating_window_auto_close_seconds, listOf("auto close", "idle timeout", "自动关闭", "空闲", "悬浮窗")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_floating_window_reset, listOf("reset", "重置", "还原", "默认", "default", "floating window", "悬浮窗", "geometry", "几何", "位置", "尺寸", "size")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_allow_wrap, listOf("wrap", "换行", "single line", "多行")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_avoid_collision, listOf("collision", "碰撞", "避撞", "重叠")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_merge_adjacent, listOf("merge", "合并", "重叠", "拆段")),
    SearchEntry(SectionKeys.OVERLAY, R.string.settings_section_overlay, R.string.settings_search_item_merge_strength, listOf("strength", "强度", "保守", "标准", "激进", "conservative", "standard", "aggressive")),

    // —— 悬浮按钮 ——
    // 注意：floating_size 历史误指 OVERLAY，0.3.x 起改成 FLOATING（实际控件在 floating section）。
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_search_item_floating_size, listOf("floating", "圆球", "悬浮", "size", "大小")),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_search_item_floating_alpha, listOf("floating", "button", "操作球", "悬浮按钮", "透明度", "opacity", "alpha")),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_search_item_floating_snap, listOf("snap", "贴边", "edge")),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_search_item_floating_auto_dock, listOf("auto dock", "自动停靠", "停靠", "藏边")),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_search_item_floating_dock_inset, listOf("inset", "贴边距离", "手势", "全面屏", "gesture")),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_floating_button_compatibility, listOf("点不动", "无法拖动", "悬浮按钮兼容模式", "无障碍", "overlay", "compatibility")),
    SearchEntry(SectionKeys.INPUT_TRANSLATION, R.string.settings_section_input_translation, R.string.settings_search_item_input_translation, listOf("input translation", "输入翻译", "输入框", "双击", "full screen", "word select", "全屏翻译", "划词翻译")),

    // —— 弧菜单按钮顺序 ——
    SearchEntry(SectionKeys.FLOATING, R.string.settings_quick_panel_title, R.string.settings_quick_panel_enabled, listOf("quick panel", "快捷面板", "模式切换", "快捷操作", "menu", "菜单")),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_floating, R.string.settings_quick_panel_title,
        QUICK_PANEL_MODE_KEYWORDS, optionLabelResIds = QUICK_PANEL_MODE_LABELS),
    SearchEntry(SectionKeys.FLOATING, R.string.settings_section_arc_menu, R.string.settings_search_item_arc_menu_order, listOf("arc menu", "弧菜单", "弧形", "顺序", "order", "reorder", "排序", "拖动", "menu", "按钮", "page", "page size", "分页", "每页", "翻页", "loop", "region", "home", "skill", "技能", "划词", "language", "语言", "源语言", "目标语言")),
    SearchEntry(SectionKeys.GESTURES, R.string.gesture_motion_title, R.string.gesture_global_enabled, listOf("global gestures", "全局手势", "手势", "体感", "全局")),
    SearchEntry(SectionKeys.GESTURES, R.string.gesture_motion_title, R.string.gesture_mode, listOf("gesture", "手势", "体感", "主球", "绑定", "唤起", "侧滑", "旋转", "拧动", "倾斜", "灵敏度", "twist", "tilt", "sensitivity", "S", "O")),
    SearchEntry(SectionKeys.GESTURES, R.string.gesture_motion_title, R.string.gesture_wake_title, listOf("gesture", "wake", "手势", "体感", "触发", "侧滑", "旋转", "倾斜")),
    SearchEntry(SectionKeys.GESTURES, R.string.gesture_motion_title, R.string.gesture_binding_title, listOf("gesture", "binding", "手势", "体感", "绑定")),

    // —— 划词翻译 ——
    SearchEntry(SectionKeys.WORD_SELECT, R.string.settings_section_word_select, R.string.settings_search_item_word_select_precise, listOf("划词", "word select", "precise", "adjust", "松手", "精确调整", "release")),
    SearchEntry(SectionKeys.WORD_SELECT, R.string.settings_section_word_select, R.string.settings_search_item_word_select_card_mode, listOf("划词", "word select", "card", "overlay", "卡片", "叠加", "全屏模式")),
    SearchEntry(SectionKeys.WORD_SELECT, R.string.settings_section_word_select, R.string.settings_search_item_word_select_remember, listOf("划词", "word select", "remember", "记住", "选框", "region")),
    SearchEntry(SectionKeys.WORD_SELECT, R.string.settings_section_word_select, R.string.settings_word_select_extract_only, listOf("划词", "word select", "extract", "OCR", "仅提取文字", "识别")),
    SearchEntry(SectionKeys.WORD_SELECT, R.string.settings_section_word_select, R.string.settings_search_item_floating_window_auto_hide, listOf("划词", "word select", "floating window", "悬浮窗", "遮挡", "自动隐藏", "闪烁", "capture")),

    // —— 触发器 ——
    SearchEntry(SectionKeys.TRIGGER, R.string.settings_section_trigger, R.string.settings_search_item_loop_interval, listOf("loop", "循环", "interval", "间隔")),
    SearchEntry(
        SectionKeys.TRIGGER,
        R.string.settings_section_trigger,
        R.string.settings_search_item_loop_trigger_mode,
        SETTINGS_SEARCH_LOOP_TRIGGER_KEYWORDS,
        optionLabelResIds = listOf(
            R.string.settings_loop_trigger_fixed,
            R.string.settings_loop_trigger_smart,
            R.string.settings_loop_trigger_settled,
        ),
    ),
    SearchEntry(SectionKeys.TRIGGER, R.string.settings_section_trigger, R.string.settings_search_item_loop_similarity, SETTINGS_SEARCH_LOOP_SIMILARITY_KEYWORDS),
    SearchEntry(
        SectionKeys.TRIGGER,
        R.string.settings_section_trigger,
        R.string.settings_search_item_loop_region,
        SETTINGS_SEARCH_LOOP_REGION_KEYWORDS,
        optionLabelResIds = listOf(
            R.string.settings_loop_text_region_auto,
            R.string.settings_loop_text_region_lower,
            R.string.settings_loop_text_region_anywhere,
        ),
    ),
    SearchEntry(SectionKeys.TRIGGER, R.string.settings_section_trigger, R.string.settings_search_item_a11y_volume, listOf("无障碍", "a11y", "accessibility", "volume", "音量")),

    // —— 开发者诊断 ——
    SearchEntry(
        SectionKeys.DEVELOPER,
        R.string.settings_section_developer,
        R.string.settings_search_item_developer_ocr,
        SETTINGS_SEARCH_DEVELOPER_OCR_KEYWORDS,
    ),
    SearchEntry(SectionKeys.DEVELOPER, R.string.settings_section_developer, R.string.settings_performance_overlay_label,
        listOf("performance", "overlay", "timing", "diagnostics", "性能", "耗时", "诊断", "悬浮")),

    // —— 网络 ——
    SearchEntry(SectionKeys.NETWORK, R.string.settings_section_network, R.string.settings_search_item_api_timeout, listOf("timeout", "超时", "网络", "network")),
    SearchEntry(SectionKeys.NETWORK, R.string.settings_section_network, R.string.settings_search_item_llm_mirror, listOf("mirror", "hf-mirror", "huggingface", "download source", "模型下载源", "下载源", "镜像", "自定义 URL", "local llm", "llm model")),
    SearchEntry(SectionKeys.NETWORK, R.string.settings_section_network, R.string.settings_search_item_cleartext_hosts, listOf("cleartext", "http", "明文", "白名单", "host", "自架", "私有")),

    SearchEntry(SectionKeys.GENERAL, R.string.settings_section_app_lang, R.string.settings_section_app_lang, listOf("language", "locale", "语言", "中文", "english", "i18n")),

    SearchEntry(SectionKeys.GENERAL, R.string.settings_section_theme_mode, R.string.settings_section_theme_mode, listOf("theme", "夜间", "白天", "深色", "浅色", "dark", "light", "night")),
)

internal fun settingsSearchSectionKeys(): Set<String> = SETTING_ITEMS.mapTo(linkedSetOf()) { it.sectionKey }
internal fun settingsSearchItemLabelResIds(): Set<Int> = SETTING_ITEMS.mapTo(linkedSetOf()) { it.itemLabelRes }
internal fun settingsSearchTargetResIds(): Set<Int> = SETTING_ITEMS.mapTo(linkedSetOf()) { it.targetId }
internal fun settingsSearchEntryIds(): Set<String> = SETTING_ITEMS.mapTo(linkedSetOf()) { it.entryId }
internal fun settingsSearchEntryCount(): Int = SETTING_ITEMS.size

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun TranslationPresetSection(
    currentAsr: com.gameocr.app.data.AsrPresetSettings,
    presets: List<TranslationPreset>,
    activeId: String,
    unsavedPreset: TranslationPreset?,
    currentLocalModelName: String?,
    message: String?,
    localLlmDeviceCapable: Boolean,
    llmModelReady: (LlmModelKind) -> Boolean,
    paddleModelReady: (PaddleModelVersion) -> Boolean,
    mangaOcrModelReady: Boolean,
    orientationModelReady: Boolean,
    modelDownloading: Boolean,
    downloadingPresetId: String?,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onSaveUnsaved: (TranslationPreset) -> Unit,
    onApply: (TranslationPreset) -> Unit,
    onDownloadModels: (TranslationPreset, List<TranslationPresetModelIssue>) -> Unit,
    onDelete: (TranslationPreset) -> Unit
) {
    var pendingDeletePreset by remember { mutableStateOf<TranslationPreset?>(null) }
    var pendingSavePreset by remember { mutableStateOf<TranslationPreset?>(null) }
    var presetsExpanded by remember { mutableStateOf(false) }

    message?.let {
        Text(
            it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedButton(onClick = onImport) {
            Text(stringResource(R.string.settings_translation_preset_import))
        }
        OutlinedButton(
            onClick = onExport,
        ) {
            Text(stringResource(R.string.settings_translation_preset_export))
        }
    }
    HorizontalDivider()
    TranslationPresetUnsavedSlot(
        currentAsr = currentAsr,
        preset = unsavedPreset,
        localModelName = currentLocalModelName,
        onSave = { preset ->
            pendingSavePreset = preset
        }
    )
    HorizontalDivider()
    val allPresets = presets.filterNot { unsavedPreset != null && it.id == TranslationPresetCatalog.UNSAVED_DRAFT_ID }
    val existingPresetNames = allPresets.map { translationPresetDisplayName(it) }
    translationPresetVisibleItems(allPresets, presetsExpanded).forEach { preset ->
        val modelIssues = translationPresetModelIssues(
            preset = preset,
            localLlmDeviceCapable = localLlmDeviceCapable,
            llmModelReady = llmModelReady,
            paddleModelReady = paddleModelReady,
            mangaOcrModelReady = mangaOcrModelReady,
            orientationModelReady = orientationModelReady
        )
        TranslationPresetRow(
            currentAsr = currentAsr,
            preset = preset,
            selected = preset.id == activeId,
            localModelName = currentLocalModelName.takeIf { preset.id == activeId },
            modelIssues = modelIssues,
            downloadState = translationPresetModelDownloadState(
                presetId = preset.id,
                activePresetDownloadId = downloadingPresetId,
                modelDownloading = modelDownloading,
            ),
            onApply = { onApply(preset) },
            onDownloadModels = { onDownloadModels(preset, modelIssues) },
            onDelete = { pendingDeletePreset = preset }
        )
    }
    if (translationPresetCollapseToggleVisible(allPresets.size)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            TextButton(onClick = { presetsExpanded = !presetsExpanded }) {
                Text(
                    if (presetsExpanded) {
                        stringResource(R.string.settings_translation_preset_collapse)
                    } else {
                        stringResource(R.string.settings_translation_preset_expand_format, allPresets.size)
                    }
                )
                Icon(
                    imageVector = Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer {
                            rotationZ = if (presetsExpanded) 180f else 0f
                        }
                )
            }
        }
    }
    pendingDeletePreset?.let { preset ->
        CatalystAlertDialog(
            onDismissRequest = { pendingDeletePreset = null },
            title = { Text(stringResource(R.string.settings_translation_preset_delete_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_translation_preset_delete_confirm_message,
                        translationPresetDisplayName(preset)
                    )
                )
            },
            confirmButton = {
                DestructiveTextButton(
                    label = stringResource(R.string.settings_translation_preset_delete),
                    onClick = {
                        pendingDeletePreset = null
                        onDelete(preset)
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletePreset = null }) {
                    Text(stringResource(R.string.settings_model_delete_confirm_no))
                }
            }
        )
    }
    pendingSavePreset?.let { preset ->
        PresetNameDialog(existingPresetNames, onDismiss = { pendingSavePreset = null }) { name ->
            val named = namedTranslationPresetOrNull(preset, name, newCustomPresetId())
                ?: return@PresetNameDialog
            pendingSavePreset = null
            onSaveUnsaved(named)
        }
    }
}

@Composable
internal fun PresetNameDialog(
    existingPresetNames: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pendingSavePresetName by remember { mutableStateOf("") }
    val duplicateName = translationPresetNameExists(pendingSavePresetName, existingPresetNames)
    val saveNameValid = normalizedTranslationPresetName(pendingSavePresetName) != null && !duplicateName
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_translation_preset_save_dialog_title)) },
        text = {
            OutlinedTextField(
                value = pendingSavePresetName,
                onValueChange = { pendingSavePresetName = it },
                label = { Text(stringResource(R.string.settings_translation_preset_name)) },
                placeholder = { Text(stringResource(R.string.settings_translation_preset_name_placeholder)) },
                isError = duplicateName,
                supportingText = if (duplicateName) {
                    { Text(stringResource(R.string.settings_translation_preset_name_duplicate)) }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = saveNameValid,
                onClick = { onConfirm(pendingSavePresetName.trim()) }
            ) {
                Text(stringResource(R.string.settings_translation_preset_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_model_delete_confirm_no))
            }
        }
    )
}

@Composable
private fun ModelDownloadProgressCard(
    requestKey: String,
    label: String,
    status: String,
    downloaded: Long,
    total: Long,
    bytesPerSecond: Long,
    active: Boolean,
    onCancel: () -> Unit,
    textOnly: Boolean = false,
) {
    if (textOnly) {
        // Compact form for embedded pages (auto OCR settings): no card, same progress line.
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (active) label else status,
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ModelDownloadCancelButton(requestKey = requestKey, onCancel = onCancel)
            }
            ModelDownloadProgressLine(downloaded, total, bytesPerSecond, active)
        }
        return
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            // Same progress line as model management; queued work shows its waiting status instead.
            ModelDownloadProgressLine(downloaded, total, bytesPerSecond, active)
            if (!active) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            ModelDownloadCancelButton(requestKey = requestKey, onCancel = onCancel)
        }
    }
}

@Composable
private fun ModelDownloadFailureCard(
    failure: ModelDownloadTerminalRecord,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val modelLabel = failure.specs.joinToString(", ") {
        modelDownloadSpecDisplayName(context, it)
    }
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.model_download_failure_card_title),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.model_download_failure_model_format, modelLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                failure.status.ifBlank { failure.error },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                modelDownloadByteSummary(context, failure.downloaded, failure.total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.model_download_retry))
            }
        }
    }
}

private fun modelDownloadSpecDisplayName(
    context: Context,
    spec: ModelDownloadSpec,
): String = runCatching {
    when (spec.type) {
        ModelDownloadType.LLM -> LlmModelKind.valueOf(spec.variant).displayName
        ModelDownloadType.PADDLE ->
            context.getString(PaddleModelVersion.valueOf(spec.variant).displayNameRes)
        ModelDownloadType.BABERU_OCR -> context.getString(R.string.settings_baberu_ocr_name)
        ModelDownloadType.MANGA_OCR ->
            context.getString(R.string.settings_manga_ocr_model_name)
        ModelDownloadType.ORIENTATION ->
            context.getString(R.string.settings_orientation_model_name)
        ModelDownloadType.ASR -> com.gameocr.app.asr.AsrModelId.valueOf(spec.variant).displayName
    }
}.getOrDefault(spec.encode())

private fun modelDownloadByteSummary(
    context: Context,
    downloaded: Long,
    total: Long,
): String {
    val downloadedLabel = Formatter.formatFileSize(context, downloaded.coerceAtLeast(0L))
    return if (total > 0L) {
        context.getString(
            R.string.model_download_failure_downloaded_total_format,
            downloadedLabel,
            Formatter.formatFileSize(context, total),
        )
    } else {
        context.getString(
            R.string.model_download_failure_downloaded_format,
            downloadedLabel,
        )
    }
}

@Composable
private fun TranslationPresetUnsavedSlot(
    currentAsr: com.gameocr.app.data.AsrPresetSettings,
    preset: TranslationPreset?,
    localModelName: String?,
    onSave: (TranslationPreset) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp),
        contentAlignment = Alignment.Center
    ) {
        if (preset != null) {
            UnsavedTranslationPresetRow(
                currentAsr = currentAsr,
                preset = preset,
                localModelName = localModelName,
                onSave = { onSave(preset) },
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = stringResource(R.string.settings_translation_preset_matched_placeholder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun UnsavedTranslationPresetRow(
    currentAsr: com.gameocr.app.data.AsrPresetSettings,
    preset: TranslationPreset,
    localModelName: String?,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            translationPresetDisplayName(preset),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            translationPresetSummary(preset, currentAsr, localModelName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onSave) {
            Text(stringResource(R.string.settings_translation_preset_save))
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun TranslationPresetRow(
    currentAsr: com.gameocr.app.data.AsrPresetSettings,
    preset: TranslationPreset,
    selected: Boolean,
    localModelName: String?,
    modelIssues: List<TranslationPresetModelIssue>,
    downloadState: TranslationPresetModelDownloadState,
    onApply: () -> Unit,
    onDownloadModels: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    translationPresetDisplayName(preset),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = settingsTranslationPresetNameMaxLines(preset.id),
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    translationPresetSummary(preset, currentAsr, localModelName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            OutlinedButton(
                onClick = onApply,
                enabled = !selected && translationPresetCanApply(modelIssues)
            ) {
                Text(
                    stringResource(
                        if (selected) {
                            R.string.settings_translation_preset_applied_button
                        } else {
                            R.string.settings_translation_preset_apply
                        }
                    )
                )
            }
            if (modelIssues.any { it.downloadable }) {
                OutlinedButton(
                    onClick = onDownloadModels,
                    enabled = translationPresetModelDownloadEnabled(
                        issues = modelIssues,
                        downloadState = downloadState
                    )
                ) {
                    Text(
                        stringResource(
                            if (downloadState == TranslationPresetModelDownloadState.CURRENT_PRESET) {
                                R.string.settings_translation_preset_downloading_models
                            } else {
                                R.string.settings_translation_preset_download_models
                            }
                        )
                    )
                }
            }
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.settings_translation_preset_delete))
            }
        }
        if (translationPresetOtherDownloadHintVisible(modelIssues, downloadState)) {
            Text(
                stringResource(R.string.settings_translation_preset_other_download_busy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (modelIssues.isNotEmpty()) {
            val context = LocalContext.current
            val missingText = modelIssues.joinToString("、") { issue ->
                translationPresetModelIssueLabel(context, issue)
            }
            Text(
                stringResource(R.string.settings_translation_preset_missing_models_format, missingText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

internal fun settingsTranslationPresetNameMaxLines(presetId: String): Int =
    if (TranslationPresetCatalog.isBuiltIn(presetId)) 2 else Int.MAX_VALUE

@Composable
internal fun translationPresetDisplayName(preset: TranslationPreset): String = when (preset.id) {
    TranslationPresetCatalog.BUILTIN_MANGA_JA_ZH ->
        stringResource(R.string.settings_translation_preset_builtin_manga)
    else -> preset.name
}

private fun translationPresetModelIssueLabel(
    context: Context,
    issue: TranslationPresetModelIssue
): String = when (issue.kind) {
    TranslationPresetModelIssueKind.LOCAL_LLM_UNSUPPORTED ->
        context.getString(R.string.settings_translation_preset_local_llm_unsupported)
    TranslationPresetModelIssueKind.LOCAL_LLM_MISSING ->
        context.getString(
            R.string.settings_translation_preset_missing_llm_format,
            issue.llmModelKind?.displayName.orEmpty()
        )
    TranslationPresetModelIssueKind.PADDLE_MISSING ->
        context.getString(
            R.string.settings_translation_preset_missing_paddle_format,
            issue.paddleModelVersion?.let { context.getString(it.displayNameRes) }.orEmpty()
        )
    TranslationPresetModelIssueKind.MANGA_OCR_MISSING ->
        context.getString(R.string.settings_translation_preset_missing_manga_ocr)
    TranslationPresetModelIssueKind.ORIENTATION_MISSING ->
        context.getString(R.string.settings_translation_preset_missing_orientation)
}

private fun translationPresetDownloadModelLabel(
    context: Context,
    issues: List<TranslationPresetModelIssue>
): String {
    val labels = translationPresetDownloadModelLabels(
        issues = issues,
        paddleModelLabel = { version -> context.getString(version.displayNameRes) },
        mangaOcrModelLabel = context.getString(R.string.settings_manga_ocr_model_name),
        orientationModelLabel = context.getString(R.string.settings_orientation_model_name)
    )
    return labels.joinToString(
        separator = context.getString(R.string.settings_translation_preset_download_model_separator)
    ).ifBlank {
        context.getString(R.string.settings_translation_preset_download_models)
    }
}

@Composable
internal fun translationPresetSummary(
    preset: TranslationPreset,
    currentAsr: com.gameocr.app.data.AsrPresetSettings,
    localModelName: String? = null,
): String {
    val context = LocalContext.current
    return stringResource(
        R.string.preset_quick_summary_format,
        ocrEngineLabel(preset.ocrEngine),
        presetLlmLabel(preset, localModelName),
        Languages.nameOf(context, preset.sourceLang),
        Languages.nameOf(context, preset.targetLang),
        stringResource(ttsPresetSummaryLabelRes(preset.ttsEnabled, preset.ttsProvider)),
        com.gameocr.app.asr.asrPresetSummaryLabel(context, preset.asr ?: currentAsr),
    )
}

@Composable
private fun presetLlmLabel(preset: TranslationPreset, localModelName: String?): String = when (preset.translatorEngine) {
    TranslatorEngine.OPENAI -> if (preset.openAiProvider == OpenAiProvider.BILIBILI) {
        stringResource(R.string.settings_engine_bilibili_index)
    } else {
        preset.model.ifBlank { stringResource(R.string.settings_engine_openai_llm) }
    }
    TranslatorEngine.ANTHROPIC -> preset.anthropicModel.ifBlank {
        stringResource(R.string.settings_engine_anthropic_llm)
    }
    TranslatorEngine.LOCAL_SAKURA -> stringResource(R.string.settings_engine_local_sakura)
    TranslatorEngine.LOCAL_HY_MT2 -> stringResource(R.string.settings_engine_local_hymt2)
    TranslatorEngine.LOCAL_INDEX_TRANSLATE -> stringResource(R.string.settings_engine_local_index_translate)
    TranslatorEngine.LOCAL_GGUF -> localModelName ?: stringResource(R.string.settings_engine_local_qwen3)
    TranslatorEngine.GOOGLE_ML_KIT -> stringResource(
        MlKitQuickSourceLanguage.fromLanguageTag(preset.sourceLang)?.labelRes
            ?: R.string.settings_translator_group_on_device
    )
    else -> translatorEngineLabel(preset.translatorEngine)
}

@Composable
private fun ocrEngineLabel(engine: OcrEngineKind): String = stringResource(
    OcrEngineCatalog.option(engine).labelRes
)

@Composable
private fun translatorEngineLabel(engine: TranslatorEngine): String = stringResource(
    when (engine) {
        TranslatorEngine.OPENAI -> R.string.settings_engine_openai_llm
        TranslatorEngine.ANTHROPIC -> R.string.settings_engine_anthropic_llm
        TranslatorEngine.DEEPL -> R.string.settings_engine_deepl
        TranslatorEngine.NIUTRANS -> R.string.settings_engine_niutrans
        TranslatorEngine.YOUDAO_PICTRANS -> R.string.settings_engine_youdao_pictrans
        TranslatorEngine.GOOGLE -> R.string.settings_engine_google
        TranslatorEngine.GOOGLE_ML_KIT -> R.string.settings_translator_group_on_device
        TranslatorEngine.VOLC -> R.string.settings_engine_volc
        TranslatorEngine.BAIDU_FANYI -> R.string.settings_engine_baidu_fanyi
        TranslatorEngine.TENCENT -> R.string.settings_engine_tencent
        TranslatorEngine.LOCAL_SAKURA -> R.string.settings_engine_local_sakura
        TranslatorEngine.LOCAL_HY_MT2 -> R.string.settings_engine_local_hymt2
        TranslatorEngine.LOCAL_INDEX_TRANSLATE -> R.string.settings_engine_local_index_translate
        TranslatorEngine.LOCAL_GGUF -> R.string.settings_engine_local_qwen3
    }
)

@Composable
private fun DbnetAdvancedSliderSection(
    title: String,
    description: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps
        )
    }
}

internal fun newCustomPresetId(): String = "custom_${System.currentTimeMillis()}"

internal const val TRANSLATION_PRESET_COLLAPSED_LIMIT: Int = 3

internal fun translationPresetCollapseToggleVisible(totalCount: Int): Boolean =
    totalCount > TRANSLATION_PRESET_COLLAPSED_LIMIT

internal fun <T> translationPresetVisibleItems(
    items: List<T>,
    expanded: Boolean
): List<T> = if (expanded || !translationPresetCollapseToggleVisible(items.size)) {
    items
} else {
    items.take(TRANSLATION_PRESET_COLLAPSED_LIMIT)
}

internal fun shouldShowOverlayFontDeleteTipBeforeImport(
    currentFileName: String,
    fonts: List<OverlayFontEntry>
): Boolean = currentFileName.isBlank() && OverlayFontPolicy.normalizeImportedFonts(fonts).isEmpty()

internal fun overlayFontDeleteTipAckLabel(
    baseLabel: String,
    countdown: Int
): String = if (countdown > 0) "($countdown) $baseLabel" else baseLabel

@Composable
internal fun SectionCard(
    title: String?,
    onBoundsInWindow: ((top: Float, bottom: Float) -> Unit)? = null,
    helpText: String? = null,
    modifier: Modifier = Modifier,
    contentPadding: androidx.compose.ui.unit.Dp = 16.dp,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    content: @Composable () -> Unit
) {
    val cardModifier = modifier
        .fillMaxWidth()
        .onGloballyPositioned { coordinates ->
            onBoundsInWindow?.let { callback ->
                val top = coordinates.positionInWindow().y
                callback(top, top + coordinates.size.height)
            }
        }
    Card(
        modifier = cardModifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            borderColor
        )
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (title != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    helpText?.let { SettingHelpTooltip(text = it) }
                }
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingHelpTooltip(
    text: String,
    modifier: Modifier = Modifier
) {
    val state = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            PlainTooltip {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.widthIn(max = 280.dp)
                )
            }
        },
        state = state,
        modifier = modifier
    ) {
        IconButton(
            onClick = {
                if (state.isVisible) {
                    state.dismiss()
                } else {
                    scope.launch { state.show() }
                }
            },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = stringResource(R.string.settings_help_content_description),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingHelpDialogButton(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
) {
    var visible by remember { mutableStateOf(false) }
    IconButton(
        onClick = { visible = true },
        modifier = modifier.size(32.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.HelpOutline,
            contentDescription = stringResource(R.string.settings_help_content_description),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (visible) {
        CatalystAlertDialog(
            onDismissRequest = { visible = false },
            title = { Text(title) },
            text = {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { visible = false }) {
                    Text(stringResource(R.string.common_close))
                }
            },
        )
    }
}

@Composable
internal fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = placeholder?.let { p -> { Text(p) } },
        singleLine = true,
        modifier = modifier,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = stringResource(
                        if (visible) R.string.secret_hide else R.string.secret_show
                    )
                )
            }
        }
    )
}

/**
 * 应用专属语言选项。tag = "" 表示跟随系统；其余是 BCP-47 标签。
 * 增加新语言时只需在 [APP_LANGUAGE_OPTIONS] 追加一行 + `values-xxx/strings.xml` 提供翻译
 * + `xml/locales_config.xml` 声明，无需改 UI 代码。
 */
/**
 * 应用专属语言切换。基于 [androidx.appcompat.app.AppCompatDelegate] 的 Per-App Languages，
 * 由系统持久化（LocaleManager），无需我们写本地存储；Android 13+ 切换后 framework 自动
 * 重建 Activity（[com.gameocr.app.ui.MainActivity] 的 route 用 rememberSaveable 保持）。
 *
 * "跟随系统" = 写入空 LocaleListCompat。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AppLanguageSelector() {
    val context = LocalContext.current
    val initial = remember { com.gameocr.app.data.normalizeAppLanguageTag(com.gameocr.app.data.AppLocalePrefs.read(context)) }
    var tag by remember { mutableStateOf(initial) }
    var expanded by remember { mutableStateOf(false) }

    val currentOption = APP_LANGUAGE_OPTIONS.firstOrNull { it.tag == tag } ?: APP_LANGUAGE_OPTIONS.first()
    val currentLabel = stringResource(currentOption.labelRes)

    val apply: (String) -> Unit = { newTag ->
        if (newTag != tag) {
            tag = newTag
            // 自管持久化：MainActivity.attachBaseContext 会在 recreate 后读 prefs 并包装
            // Configuration locale，绕开 AppCompatDelegate 在 ComponentActivity 上的持久化不稳问题。
            com.gameocr.app.data.AppLocalePrefs.write(context, newTag)
            (context as? android.app.Activity)?.recreate()
        }
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            APP_LANGUAGE_OPTIONS.forEach { opt ->
                DropdownMenuItem(
                    text = { Text(stringResource(opt.labelRes)) },
                    onClick = {
                        expanded = false
                        apply(opt.tag)
                    }
                )
            }
        }
    }
    Text(
        stringResource(R.string.settings_app_lang_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ThemeModeSelector(mode: Int, onSelect: (Int) -> Unit) {
    val themeOptions = listOf(
        com.gameocr.app.ui.theme.ThemeMode.FOLLOW_SYSTEM to R.string.settings_theme_follow_system,
        com.gameocr.app.ui.theme.ThemeMode.LIGHT to R.string.settings_theme_light,
        com.gameocr.app.ui.theme.ThemeMode.DARK to R.string.settings_theme_dark,
    )
    SettingsChoiceRow(Modifier.fillMaxWidth()) {
        themeOptions.forEach { (option, labelRes) ->
            SettingsChoiceButton(
                selected = mode == option,
                onClick = { onSelect(option) },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
}

@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    helpText: String? = null,
    onChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        SettingsSwitch(checked = checked, enabled = enabled, onChange = onChange)
        Text(
            text = label,
            modifier = Modifier
                .padding(start = 12.dp)
                .weight(1f)
                .alpha(if (enabled) 1f else 0.4f)
        )
        helpText?.let { SettingHelpTooltip(text = it) }
    }
}

@Composable
internal fun SettingsSwitch(
    checked: Boolean,
    enabled: Boolean = true,
    filledTrack: Boolean = false,
    /** Null when a surrounding toggleable row owns the click. */
    onChange: ((Boolean) -> Unit)?,
) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        enabled = enabled,
        thumbContent = if (filledTrack) ({}) else null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = if (filledTrack) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.outline,
            uncheckedTrackColor = if (filledTrack) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.surface,
            uncheckedBorderColor = if (filledTrack) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outline,
        ),
    )
}

@Composable
internal fun SettingsLinkCell(
    label: String,
    status: String? = null,
    statusGranted: Boolean? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        headlineContent = {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                status?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (statusGranted) {
                            true -> MaterialTheme.colorScheme.primary
                            false -> MaterialTheme.colorScheme.error
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

@Composable
internal fun MoreOptionsChip(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilterChip(
        selected = false,
        enabled = enabled,
        onClick = onClick,
        label = { Text(label) },
    )
}

@Composable
internal fun <T> EngineChip(
    current: T,
    target: T,
    label: String,
    enabled: Boolean = true,
    onSettingsClick: (() -> Unit)? = null,
    selected: Boolean = current == target,
    onSelect: (T) -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = { onSelect(target) },
        label = { Text(label) },
        trailingIcon = onSettingsClick?.let { open -> {
            IconButton(onClick = open, enabled = enabled, modifier = Modifier.size(32.dp)) {
                Icon(
                    androidx.compose.material.icons.Icons.Default.Settings,
                    contentDescription = stringResource(R.string.settings_auto_ocr_title),
                    modifier = Modifier.size(18.dp),
                )
            }
        } },
        enabled = enabled
    )
}

/** OCR 引擎 → 用户可读 chip 标签资源 id（联动提示 dialog 复用）。 */
@Composable
private fun OpenAiPromptSettings(
    searchTargetRegistry: SettingsSearchTargetRegistry,
    storedPrompt: String,
    onPromptChange: (String) -> Unit,
    advancedExpanded: Boolean,
    onAdvancedExpandedChange: (Boolean) -> Unit,
    requestOptions: OpenAiRequestOptions,
    onRequestOptionsChange: (OpenAiRequestOptions) -> Unit,
    sourceLang: String,
    targetLang: String,
) {
    val context = LocalContext.current
    var showResetMainPromptDialog by remember { mutableStateOf(false) }
    var showResetRequestOptionsDialog by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button) {
                onAdvancedExpandedChange(!advancedExpanded)
            }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.settings_prompt_advanced_header),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = null,
            modifier = Modifier.graphicsLayer {
                rotationZ = if (advancedExpanded) 180f else 0f
            },
            tint = MaterialTheme.colorScheme.primary,
        )
    }
    if (!advancedExpanded) return

    val defaultPrompt = stringResource(R.string.default_prompt)
    val prompt = remember(context, storedPrompt, defaultPrompt) {
        context.translationPrompt(storedPrompt, defaultPrompt)
    }
    OutlinedTextField(
        value = prompt,
        onValueChange = onPromptChange,
        label = { Text(stringResource(R.string.settings_prompt_label)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 3,
        maxLines = 6,
    )

    val hasTargetPlaceholder = prompt.contains("{target}") || prompt.contains("{target_lang}")
    val hasSourcePlaceholder = prompt.contains("{source}") || prompt.contains("{source_lang}")
    val targetName = Languages.nameOf(context, targetLang)
    val sourceName = Languages.nameOf(context, sourceLang)
    val autoName = Languages.nameOf(context, Languages.AUTO.code)
    val canFixTarget = !hasTargetPlaceholder && targetName.isNotBlank() && prompt.contains(targetName)
    val canFixSource = !hasSourcePlaceholder && sourceName.isNotBlank() &&
        sourceName != autoName && prompt.contains(sourceName)
    if (!hasTargetPlaceholder || !hasSourcePlaceholder) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val missingPart = buildString {
                    if (!hasTargetPlaceholder) append("{target}")
                    if (!hasTargetPlaceholder && !hasSourcePlaceholder) append(" / ")
                    if (!hasSourcePlaceholder) append("{source}")
                }
                Text(
                    stringResource(R.string.settings_prompt_warn_missing_format, missingPart),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    stringResource(R.string.settings_prompt_warn_hint_format, targetName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (canFixTarget) {
                    TextButton(onClick = { onPromptChange(prompt.replace(targetName, "{target}")) }) {
                        Text(stringResource(R.string.settings_prompt_replace_target_format, targetName))
                    }
                }
                if (canFixSource) {
                    TextButton(onClick = { onPromptChange(prompt.replace(sourceName, "{source}")) }) {
                        Text(stringResource(R.string.settings_prompt_replace_source_format, sourceName))
                    }
                }
            }
        }
    }

    TextButton(onClick = { showResetMainPromptDialog = true }) {
        Text(stringResource(R.string.settings_prompt_reset))
    }
    if (showResetMainPromptDialog) {
        CatalystAlertDialog(
            onDismissRequest = { showResetMainPromptDialog = false },
            title = { Text(stringResource(R.string.settings_prompt_reset_confirm_title)) },
            text = { Text(stringResource(R.string.settings_reset_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    onPromptChange(Settings.DEFAULT_PROMPT)
                    showResetMainPromptDialog = false
                }) { Text(stringResource(R.string.settings_reset_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetMainPromptDialog = false }) {
                    Text(stringResource(R.string.settings_reset_confirm_no))
                }
            },
        )
    }
    SettingsSearchTarget(searchTargetRegistry, R.string.settings_openai_request_options_title) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
    Text(
        stringResource(R.string.settings_openai_request_options_title),
        style = MaterialTheme.typography.labelLarge,
    )
    OutlinedTextField(
        value = requestOptions.userMessageTemplate,
        onValueChange = { onRequestOptionsChange(requestOptions.copy(userMessageTemplate = it)) },
        label = { Text(stringResource(R.string.settings_openai_user_template)) },
        supportingText = { Text(stringResource(R.string.settings_openai_user_template_hint)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        maxLines = 6,
    )
    OutlinedTextField(
        value = requestOptions.resolveSystemPromptSuffix(
            stringResource(R.string.settings_openai_system_suffix_default),
        ),
        onValueChange = { onRequestOptionsChange(requestOptions.copy(systemPromptSuffix = it)) },
        label = { Text(stringResource(R.string.settings_openai_system_suffix)) },
        supportingText = { Text(stringResource(R.string.settings_openai_system_suffix_hint)) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        maxLines = 8,
    )
    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_thinking_mode) {
        SwitchRow(
            label = stringResource(R.string.settings_thinking_mode),
            checked = requestOptions.thinkingModeEnabled,
            helpText = stringResource(R.string.settings_thinking_mode_hint),
            onChange = { enabled ->
                onRequestOptionsChange(requestOptions.copy(thinkingModeEnabled = enabled))
            },
        )
    }
    SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_thinking_parameter_format) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsOptionDropdown(
                label = stringResource(R.string.settings_thinking_parameter_format),
                value = requestOptions.thinkingParameterFormat,
                options = RemoteThinkingParameterFormat.entries,
                optionLabel = { format ->
                    stringResource(thinkingParameterFormatLabelRes(format))
                },
                onValueChange = { format ->
                    onRequestOptionsChange(requestOptions.copy(thinkingParameterFormat = format))
                },
            )
            if (requestOptions.thinkingParameterFormat ==
                RemoteThinkingParameterFormat.CUSTOM_JSON
            ) {
                OutlinedTextField(
                    value = requestOptions.customThinkingEnabledJson,
                    onValueChange = { raw ->
                        onRequestOptionsChange(requestOptions.copy(customThinkingEnabledJson = raw))
                    },
                    label = {
                        Text(stringResource(R.string.settings_thinking_custom_enabled_json))
                    },
                    supportingText = {
                        Text(stringResource(R.string.settings_thinking_custom_json_hint))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 6,
                )
                OutlinedTextField(
                    value = requestOptions.customThinkingDisabledJson,
                    onValueChange = { raw ->
                        onRequestOptionsChange(requestOptions.copy(customThinkingDisabledJson = raw))
                    },
                    label = {
                        Text(stringResource(R.string.settings_thinking_custom_disabled_json))
                    },
                    supportingText = {
                        Text(stringResource(R.string.settings_thinking_custom_json_hint))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 6,
                )
            }
        }
    }
    if (requestOptions.thinkingModeEnabled) {
        SettingsSearchTarget(searchTargetRegistry, R.string.settings_search_item_reasoning_effort) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val selectedEffortLabel =
                    stringResource(reasoningEffortLabelRes(requestOptions.reasoningEffort))
                val selectedEffortValue = when (requestOptions.reasoningEffort) {
                    RemoteReasoningEffort.CUSTOM ->
                        requestOptions.customReasoningEffort.trim().ifBlank { null }
                    else -> requestOptions.reasoningEffort.wireValue
                }
                Text(
                    text = selectedEffortValue?.let { wireValue ->
                        stringResource(
                            R.string.settings_reasoning_effort_value_with_wire,
                            selectedEffortLabel,
                            wireValue,
                        )
                    } ?: stringResource(
                        R.string.settings_reasoning_effort_value,
                        selectedEffortLabel,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = reasoningEffortStep(requestOptions.reasoningEffort),
                    onValueChange = { step ->
                        val effort = reasoningEffortAtStep(step)
                        if (effort != requestOptions.reasoningEffort) {
                            onRequestOptionsChange(requestOptions.copy(reasoningEffort = effort))
                        }
                    },
                    valueRange = 0f..RemoteReasoningEffort.entries.lastIndex.toFloat(),
                    steps = reasoningEffortSliderSteps,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { stateDescription = selectedEffortLabel },
                )
                Text(
                    text = stringResource(R.string.settings_reasoning_effort_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (requestOptions.reasoningEffort == RemoteReasoningEffort.CUSTOM) {
                    OutlinedTextField(
                        value = requestOptions.customReasoningEffort,
                        onValueChange = { raw ->
                            val sanitized = raw.filter { character ->
                                character.isLetterOrDigit() || character in "._-"
                            }.take(64)
                            onRequestOptionsChange(
                                requestOptions.copy(customReasoningEffort = sanitized)
                            )
                        },
                        label = {
                            Text(stringResource(R.string.settings_reasoning_effort_custom))
                        },
                        placeholder = {
                            Text(stringResource(R.string.settings_reasoning_effort_custom_hint))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                }
            }
        }
    }
    Text(
        stringResource(
            R.string.settings_openai_temperature_format,
            requestOptions.temperature,
        ),
        style = MaterialTheme.typography.bodySmall,
    )
    Slider(
        value = requestOptions.temperature.toFloat().coerceIn(0f, 2f),
        onValueChange = {
            onRequestOptionsChange(requestOptions.copy(temperature = it.toDouble()))
        },
        valueRange = 0f..2f,
        steps = 19,
        modifier = Modifier.fillMaxWidth(),
    )
    SwitchRow(
        label = stringResource(R.string.settings_openai_top_p),
        checked = requestOptions.topP != null,
    ) { enabled ->
        onRequestOptionsChange(requestOptions.copy(topP = if (enabled) 0.3 else null))
    }
    requestOptions.topP?.let { topP ->
        Text(
            stringResource(R.string.settings_openai_top_p_format, topP),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = topP.toFloat().coerceIn(0f, 1f),
            onValueChange = {
                onRequestOptionsChange(requestOptions.copy(topP = it.toDouble()))
            },
            valueRange = 0f..1f,
            steps = 9,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    OutlinedTextField(
        value = requestOptions.maxTokens?.toString().orEmpty(),
        onValueChange = { raw ->
            val digits = raw.filter(Char::isDigit)
            onRequestOptionsChange(
                requestOptions.copy(maxTokens = digits.toIntOrNull()?.coerceIn(1, 16_384))
            )
        },
        label = { Text(stringResource(R.string.settings_openai_max_tokens)) },
        supportingText = { Text(stringResource(R.string.settings_openai_max_tokens_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
    )
    TextButton(onClick = { showResetRequestOptionsDialog = true }) {
        Text(stringResource(R.string.settings_openai_request_options_reset))
    }
    if (showResetRequestOptionsDialog) {
        CatalystAlertDialog(
            onDismissRequest = { showResetRequestOptionsDialog = false },
            title = {
                Text(stringResource(R.string.settings_openai_request_options_reset_confirm_title))
            },
            text = {
                Text(stringResource(R.string.settings_openai_request_options_reset_confirm_message))
            },
            confirmButton = {
                TextButton(onClick = {
                    onRequestOptionsChange(OpenAiRequestOptions())
                    showResetRequestOptionsDialog = false
                }) { Text(stringResource(R.string.settings_reset_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetRequestOptionsDialog = false }) {
                    Text(stringResource(R.string.settings_reset_confirm_no))
                }
            },
        )
    }
    }

}

@Composable
private fun OverlayFontChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val fg = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val border = if (selected) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.outline
    }
    Box(
        modifier = Modifier
            .height(36.dp)
            .widthIn(max = 180.dp)
            .background(bg, RoundedCornerShape(8.dp))
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .pointerInput(label, selected) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = { onLongClick() }
                )
            }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = fg,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@androidx.annotation.StringRes
internal fun ocrEngineLabelRes(engine: com.gameocr.app.data.OcrEngineKind): Int =
    OcrEngineCatalog.option(engine).labelRes

@androidx.annotation.StringRes
internal fun translatorEngineLabelRes(
    engine: TranslatorEngine,
    openAiProvider: OpenAiProvider = OpenAiProvider.CUSTOM,
): Int = when (engine) {
    TranslatorEngine.OPENAI -> if (openAiProvider == OpenAiProvider.BILIBILI) {
        R.string.settings_engine_bilibili_index
    } else {
        R.string.settings_engine_openai_llm
    }
    TranslatorEngine.ANTHROPIC -> R.string.settings_engine_anthropic_llm
    TranslatorEngine.DEEPL -> R.string.settings_engine_deepl
    TranslatorEngine.NIUTRANS -> R.string.settings_engine_niutrans
    TranslatorEngine.YOUDAO_PICTRANS -> R.string.settings_engine_youdao_pictrans
    TranslatorEngine.GOOGLE -> R.string.settings_engine_google
    TranslatorEngine.GOOGLE_ML_KIT -> R.string.settings_translator_group_on_device
    TranslatorEngine.VOLC -> R.string.settings_engine_volc
    TranslatorEngine.BAIDU_FANYI -> R.string.settings_engine_baidu_fanyi
    TranslatorEngine.TENCENT -> R.string.settings_engine_tencent
    TranslatorEngine.LOCAL_SAKURA -> R.string.settings_engine_local_sakura
    TranslatorEngine.LOCAL_HY_MT2 -> R.string.settings_engine_local_hymt2
    TranslatorEngine.LOCAL_INDEX_TRANSLATE -> R.string.settings_engine_local_index_translate
    TranslatorEngine.LOCAL_GGUF -> R.string.settings_engine_local_qwen3
}

/**
 * OCR 联动提示用。两种方向：
 *  - [FixOcr]：用户改源语言后当前 OCR 不支持，推荐改 OCR 端（旧行为）
 *  - [FixSource]：用户改 OCR 端（引擎 / 端点 / 内部语种）后与当前源语言不匹配，
 *                 推荐改源语言到匹配值——不是撤销用户操作
 */
private sealed class OcrLangIssue {
    abstract val sourceCode: String

    data class FixOcr(
        override val sourceCode: String,
        val recommendation: com.gameocr.app.ocr.OcrLanguageCapability.Recommendation
    ) : OcrLangIssue()

    data class FixSource(
        override val sourceCode: String,
        /** 建议把 sourceLang 改成这个 BCP-47 值，跟 OCR 端当前设置匹配。 */
        val recommendedSourceCode: String
    ) : OcrLangIssue()
}

/** Four OCR-oriented shortcuts for the explicit source required by on-device translation. */
internal enum class MlKitQuickSourceLanguage(
    val languageTag: String,
    @androidx.annotation.StringRes val labelRes: Int,
) {
    ENGLISH("en", R.string.settings_on_device_translation_english),
    CHINESE("zh-CN", R.string.settings_ocr_chip_chinese),
    JAPANESE("ja", R.string.settings_ocr_chip_japanese),
    KOREAN("ko", R.string.settings_ocr_chip_korean);

    fun matches(languageTag: String): Boolean = when (this) {
        ENGLISH -> languageTag.equals("en", ignoreCase = true) ||
            languageTag.startsWith("en-", ignoreCase = true)
        CHINESE -> languageTag.equals("zh", ignoreCase = true) ||
            languageTag.startsWith("zh-", ignoreCase = true)
        JAPANESE -> languageTag.equals("ja", ignoreCase = true) ||
            languageTag.startsWith("ja-", ignoreCase = true)
        KOREAN -> languageTag.equals("ko", ignoreCase = true) ||
            languageTag.startsWith("ko-", ignoreCase = true)
    }

    companion object {
        fun fromLanguageTag(languageTag: String): MlKitQuickSourceLanguage? =
            entries.firstOrNull { it.matches(languageTag) }
    }
}

internal val mlKitLanguagePickerCodes: Set<String> = Languages.ALL
    .asSequence()
    .map { it.code }
    .filter(MlKitLanguagePolicy::isSupportedLanguageTag)
    .toSet()

internal data class MlKitMissingModelsPrompt(
    val pair: Pair<String, String>,
    val missingLanguages: Set<String>,
)

internal enum class OpenAiFallbackField {
    BASE_URL,
    API_KEY,
    MODEL,
}

internal const val SAKURA_TARGET_LANG_ZH_CN = "zh-CN"

internal data class SakuraLanguageIssue(
    val sourceUnsupported: Boolean,
    val targetUnsupported: Boolean,
)

internal fun sakuraLanguageIssue(sourceLang: String, targetLang: String): SakuraLanguageIssue {
    return SakuraLanguageIssue(
        sourceUnsupported = !supportsSakuraSource(sourceLang),
        targetUnsupported = !supportsSakuraTarget(targetLang),
    )
}

internal fun supportsSakuraSource(sourceLang: String): Boolean {
    return com.gameocr.app.translate.RoutingTranslator.supportsSakuraSource(sourceLang)
}

internal fun supportsSakuraTarget(targetLang: String): Boolean {
    return com.gameocr.app.translate.RoutingTranslator.supportsSakuraTarget(targetLang)
}

internal fun supportsSakuraLanguagePair(sourceLang: String, targetLang: String): Boolean {
    return supportsSakuraSource(sourceLang) && supportsSakuraTarget(targetLang)
}

/** Keeps a user-selected language intact when it leaves Sakura's fixed Japanese→Chinese pair. */
internal fun translationEngineAfterLanguageChange(
    engine: TranslatorEngine,
    sourceLang: String,
    targetLang: String,
): TranslatorEngine =
    if (engine == TranslatorEngine.LOCAL_SAKURA && !supportsSakuraLanguagePair(sourceLang, targetLang)) {
        TranslatorEngine.LOCAL_HY_MT2
    } else {
        engine
    }

internal fun isLocalLlmEngine(engine: TranslatorEngine): Boolean = when (engine) {
    TranslatorEngine.LOCAL_SAKURA,
    TranslatorEngine.LOCAL_HY_MT2,
    TranslatorEngine.LOCAL_INDEX_TRANSLATE,
    TranslatorEngine.LOCAL_GGUF -> true
    else -> false
}

internal fun localLlmModelKindFor(engine: TranslatorEngine): LlmModelKind? = when (engine) {
    TranslatorEngine.LOCAL_SAKURA -> LlmModelKind.SAKURA_1_5B_Q4
    TranslatorEngine.LOCAL_HY_MT2 -> LlmModelKind.HY_MT2_1_8B_Q4_K_M
    TranslatorEngine.LOCAL_INDEX_TRANSLATE -> LlmModelKind.INDEX_TRANSLATE_2B_Q4_K_M
    TranslatorEngine.LOCAL_GGUF -> LlmModelKind.QWEN3_0_6B_Q8_0
    else -> null
}

internal enum class TranslationPresetModelIssueKind {
    LOCAL_LLM_UNSUPPORTED,
    LOCAL_LLM_MISSING,
    PADDLE_MISSING,
    MANGA_OCR_MISSING,
    ORIENTATION_MISSING,
}

internal data class TranslationPresetModelIssue(
    val kind: TranslationPresetModelIssueKind,
    val llmModelKind: LlmModelKind? = null,
    val paddleModelVersion: PaddleModelVersion? = null,
) {
    val downloadable: Boolean
        get() = kind != TranslationPresetModelIssueKind.LOCAL_LLM_UNSUPPORTED
}

internal fun translationPresetModelIssues(
    preset: TranslationPreset,
    localLlmDeviceCapable: Boolean,
    llmModelReady: (LlmModelKind) -> Boolean,
    paddleModelReady: (PaddleModelVersion) -> Boolean,
    mangaOcrModelReady: Boolean,
    orientationModelReady: Boolean,
): List<TranslationPresetModelIssue> = buildList {
    localLlmModelKindFor(preset.translatorEngine)?.let { kind ->
        if (!localLlmDeviceCapable) {
            add(TranslationPresetModelIssue(TranslationPresetModelIssueKind.LOCAL_LLM_UNSUPPORTED))
        } else if (!llmModelReady(kind)) {
            add(
                TranslationPresetModelIssue(
                    kind = TranslationPresetModelIssueKind.LOCAL_LLM_MISSING,
                    llmModelKind = kind
                )
            )
        }
    }
    when (preset.ocrEngine) {
        OcrEngineKind.PADDLE_ONNX -> {
            if (!paddleModelReady(preset.paddleModelVersion)) {
                add(
                    TranslationPresetModelIssue(
                        kind = TranslationPresetModelIssueKind.PADDLE_MISSING,
                        paddleModelVersion = preset.paddleModelVersion
                    )
                )
            }
        }
        OcrEngineKind.MANGA_OCR_JA -> {
            if (!mangaOcrModelReady) {
                add(TranslationPresetModelIssue(TranslationPresetModelIssueKind.MANGA_OCR_MISSING))
            }
            if (!paddleModelReady(preset.paddleModelVersion)) {
                add(
                    TranslationPresetModelIssue(
                        kind = TranslationPresetModelIssueKind.PADDLE_MISSING,
                        paddleModelVersion = preset.paddleModelVersion
                    )
                )
            }
        }
        OcrEngineKind.ML_KIT_AUTO,
        OcrEngineKind.ML_KIT_LATIN,
        OcrEngineKind.ML_KIT_DEVANAGARI,
        OcrEngineKind.ML_KIT_JAPANESE,
        OcrEngineKind.ML_KIT_KOREAN,
        OcrEngineKind.ML_KIT_CHINESE,
        OcrEngineKind.BAIDU,
        OcrEngineKind.TENCENT,
        OcrEngineKind.YOUDAO,
        OcrEngineKind.PADDLE_AI_STUDIO,
        OcrEngineKind.UMI_OCR,
        OcrEngineKind.LUNA_OCR,
        OcrEngineKind.BABERU_OCR -> Unit
    }
    // Preserve the optional model readiness implementation without surfacing a hidden package as
    // a required preset download. Geometry-based orientation fallback remains available.
    if (OrientationModelVisibilityPolicy.shouldReportMissingForPreset(
            textOrientationAutoDetect = preset.textOrientationAutoDetect,
            modelReady = orientationModelReady,
        )
    ) {
        add(TranslationPresetModelIssue(TranslationPresetModelIssueKind.ORIENTATION_MISSING))
    }
}

internal fun translationPresetCanApply(issues: List<TranslationPresetModelIssue>): Boolean =
    issues.isEmpty()

internal fun translationPresetDownloadRequiresAndroidUpgrade(
    issues: List<TranslationPresetModelIssue>,
): Boolean = issues.any { it.kind == TranslationPresetModelIssueKind.LOCAL_LLM_UNSUPPORTED }

internal fun normalizedTranslationPresetName(input: String): String? =
    input.trim().takeIf { it.isNotEmpty() }

internal fun translationPresetNameExists(
    nameInput: String,
    existingNames: Iterable<String>,
): Boolean {
    val name = normalizedTranslationPresetName(nameInput) ?: return false
    return existingNames.any { existingName ->
        normalizedTranslationPresetName(existingName)?.equals(name, ignoreCase = true) == true
    }
}

internal fun translationPresetShortNameFor(name: String): String =
    name.take(8)

internal fun namedTranslationPresetOrNull(
    preset: TranslationPreset,
    nameInput: String,
    id: String = preset.id,
): TranslationPreset? {
    val name = normalizedTranslationPresetName(nameInput) ?: return null
    return preset.copy(
        id = id,
        name = name,
        shortName = translationPresetShortNameFor(name),
    )
}

internal enum class TranslationPresetModelDownloadState {
    IDLE,
    CURRENT_PRESET,
    BLOCKED_BY_OTHER_DOWNLOAD,
}

private data class ActiveModelDownloadUi(
    val id: java.util.UUID,
    val active: Boolean,
    val spec: ModelDownloadSpec?,
    val specs: List<ModelDownloadSpec>,
    val status: String,
    val downloaded: Long,
    val total: Long,
    val bytesPerSecond: Long,
    val ownerPresetId: String?,
)

internal fun translationPresetModelDownloadState(
    presetId: String,
    activePresetDownloadId: String?,
    modelDownloading: Boolean,
): TranslationPresetModelDownloadState = when {
    activePresetDownloadId == presetId -> TranslationPresetModelDownloadState.CURRENT_PRESET
    modelDownloading -> TranslationPresetModelDownloadState.BLOCKED_BY_OTHER_DOWNLOAD
    else -> TranslationPresetModelDownloadState.IDLE
}

internal fun translationPresetModelDownloadEnabled(
    issues: List<TranslationPresetModelIssue>,
    downloadState: TranslationPresetModelDownloadState,
): Boolean = downloadState == TranslationPresetModelDownloadState.IDLE && issues.any { it.downloadable }

internal fun translationPresetDownloadModelLabels(
    issues: List<TranslationPresetModelIssue>,
    paddleModelLabel: (PaddleModelVersion) -> String,
    mangaOcrModelLabel: String,
    orientationModelLabel: String,
): List<String> = issues.asSequence()
    .filter { it.downloadable }
    .mapNotNull { issue ->
        when (issue.kind) {
            TranslationPresetModelIssueKind.LOCAL_LLM_MISSING ->
                issue.llmModelKind?.displayName
            TranslationPresetModelIssueKind.PADDLE_MISSING ->
                issue.paddleModelVersion?.let(paddleModelLabel)
            TranslationPresetModelIssueKind.MANGA_OCR_MISSING ->
                mangaOcrModelLabel
            TranslationPresetModelIssueKind.ORIENTATION_MISSING ->
                orientationModelLabel
            TranslationPresetModelIssueKind.LOCAL_LLM_UNSUPPORTED ->
                null
        }
    }
    .distinct()
    .toList()

internal fun translationPresetOtherDownloadHintVisible(
    issues: List<TranslationPresetModelIssue>,
    downloadState: TranslationPresetModelDownloadState,
): Boolean = downloadState == TranslationPresetModelDownloadState.BLOCKED_BY_OTHER_DOWNLOAD &&
    issues.any { it.downloadable }

internal fun isCloudOcrEngineForUpscaleWarning(engine: OcrEngineKind): Boolean = when (engine) {
    OcrEngineKind.BAIDU,
    OcrEngineKind.TENCENT,
    OcrEngineKind.YOUDAO,
    OcrEngineKind.PADDLE_AI_STUDIO -> true
    OcrEngineKind.ML_KIT_AUTO,
    OcrEngineKind.ML_KIT_LATIN,
    OcrEngineKind.ML_KIT_DEVANAGARI,
    OcrEngineKind.ML_KIT_JAPANESE,
    OcrEngineKind.ML_KIT_KOREAN,
    OcrEngineKind.ML_KIT_CHINESE,
    OcrEngineKind.UMI_OCR,
    OcrEngineKind.LUNA_OCR,
    OcrEngineKind.PADDLE_ONNX,
    OcrEngineKind.MANGA_OCR_JA,
    OcrEngineKind.BABERU_OCR -> false
}

internal fun cloudOcrUpscaleWarningVisible(
    engine: OcrEngineKind,
    upscale2x: Boolean,
): Boolean = upscale2x && isCloudOcrEngineForUpscaleWarning(engine)

internal fun missingOpenAiFallbackFields(
    baseUrl: String,
    apiKey: String,
    model: String,
): List<OpenAiFallbackField> = buildList {
    if (baseUrl.isBlank()) add(OpenAiFallbackField.BASE_URL)
    if (apiKey.isBlank()) add(OpenAiFallbackField.API_KEY)
    if (model.isBlank()) add(OpenAiFallbackField.MODEL)
}

@Composable
private fun CustomThemeEditor(
    bg: Int, onBgChange: (Int) -> Unit,
    fg: Int, onFgChange: (Int) -> Unit,
    border: Int, onBorderChange: (Int) -> Unit,
    borderW: Float, onBorderWChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VisualColorPickerRow(stringResource(R.string.settings_custom_color_bg), bg, onBgChange)
        VisualColorPickerRow(stringResource(R.string.settings_custom_color_fg), fg, onFgChange)
        VisualColorPickerRow(stringResource(R.string.settings_custom_color_border), border, onBorderChange)
        Text(stringResource(R.string.settings_custom_color_border_w_format, borderW.toInt()), style = MaterialTheme.typography.labelLarge)
        Slider(value = borderW, onValueChange = onBorderWChange, valueRange = 0f..6f, steps = 5)
    }
}

@Composable
private fun VisualColorPickerRow(label: String, argb: Int, onChange: (Int) -> Unit) {
    var pickerOpen by remember { mutableStateOf(false) }
    var draft by remember(argb, pickerOpen) { mutableStateOf(VisualColorPickerState.fromArgb(argb)) }
    val chooseColorLabel = stringResource(R.string.settings_color_choose)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(role = Role.Button) { pickerOpen = true }
            .padding(horizontal = 4.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                chooseColorLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(Color(argb), RoundedCornerShape(4.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
        )
        Icon(
            imageVector = Icons.Default.Palette,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 8.dp)
                .size(24.dp),
        )
    }

    if (pickerOpen) {
        VisualColorPickerDialog(
            label = label,
            state = draft,
            onStateChange = { draft = it.normalized() },
            onDismiss = { pickerOpen = false },
            onApply = {
                onChange(draft.toArgb())
                pickerOpen = false
            },
        )
    }
}

@Composable
private fun VisualColorPickerDialog(
    label: String,
    state: VisualColorPickerState,
    onStateChange: (VisualColorPickerState) -> Unit,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
) {
    val previewArgb = state.toArgb()
    val opacityLabel = stringResource(R.string.settings_color_opacity)
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp),
        ) {
            val dialogBounds = visualColorDialogBounds(maxWidth.value, maxHeight.value)
            Surface(
                shape = RoundedCornerShape(8.dp),
                tonalElevation = 6.dp,
                modifier = Modifier
                    .width(dialogBounds.widthDp.dp)
                    .heightIn(max = dialogBounds.maxHeightDp.dp),
            ) {
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(
                            start = 24.dp,
                            top = 20.dp,
                            end = 24.dp,
                            bottom = 12.dp,
                        ),
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .background(Color(previewArgb), RoundedCornerShape(4.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp))
                        )
                        SaturationValuePicker(
                            state = state,
                            label = stringResource(R.string.settings_color_visual_area),
                            stateText = stringResource(
                                R.string.settings_color_visual_state_format,
                                (state.saturation * 100f).roundToInt(),
                                (state.value * 100f).roundToInt(),
                            ),
                            increaseSaturationLabel = stringResource(R.string.settings_color_saturation_increase),
                            decreaseSaturationLabel = stringResource(R.string.settings_color_saturation_decrease),
                            increaseValueLabel = stringResource(R.string.settings_color_brightness_increase),
                            decreaseValueLabel = stringResource(R.string.settings_color_brightness_decrease),
                            onChange = onStateChange,
                        )
                        Text(
                            stringResource(R.string.settings_color_hue),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        VisualHueSlider(
                            hue = state.hue,
                            label = stringResource(R.string.settings_color_hue),
                            onChange = { onStateChange(state.copy(hue = it).normalized()) },
                        )
                        Text(
                            stringResource(
                                R.string.settings_color_opacity_format,
                                (state.alpha * 100f).roundToInt(),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Slider(
                            value = state.alpha,
                            onValueChange = { onStateChange(state.copy(alpha = it).normalized()) },
                            valueRange = 0f..1f,
                            modifier = Modifier.semantics {
                                contentDescription = opacityLabel
                            },
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.settings_color_cancel))
                        }
                        TextButton(onClick = onApply) {
                            Text(stringResource(R.string.settings_color_apply))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SaturationValuePicker(
    state: VisualColorPickerState,
    label: String,
    stateText: String,
    increaseSaturationLabel: String,
    decreaseSaturationLabel: String,
    increaseValueLabel: String,
    decreaseValueLabel: String,
    onChange: (VisualColorPickerState) -> Unit,
) {
    val hueArgb = android.graphics.Color.HSVToColor(floatArrayOf(state.hue, 1f, 1f))
    val selectorArgb = android.graphics.Color.HSVToColor(
        floatArrayOf(state.hue, state.saturation, state.value)
    )
    fun updatePosition(x: Float, y: Float, width: Float, height: Float) {
        val selection = saturationValueFromPosition(x, y, width, height)
        onChange(
            state.copy(
                saturation = selection.saturation,
                value = selection.value,
            )
        )
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.45f)
            .clip(RoundedCornerShape(4.dp))
            .pointerInput(state.hue, state.alpha) {
                detectTapGestures { offset ->
                    updatePosition(
                        offset.x,
                        offset.y,
                        size.width.toFloat(),
                        size.height.toFloat(),
                    )
                }
            }
            .pointerInput(state.hue, state.alpha) {
                detectDragGestures(
                    onDragStart = { offset ->
                        updatePosition(
                            offset.x,
                            offset.y,
                            size.width.toFloat(),
                            size.height.toFloat(),
                        )
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        updatePosition(
                            change.position.x,
                            change.position.y,
                            size.width.toFloat(),
                            size.height.toFloat(),
                        )
                    },
                )
            }
            .semantics {
                contentDescription = label
                stateDescription = stateText
                customActions = listOf(
                    CustomAccessibilityAction(increaseSaturationLabel) {
                        onChange(state.copy(saturation = state.saturation + 0.05f).normalized())
                        true
                    },
                    CustomAccessibilityAction(decreaseSaturationLabel) {
                        onChange(state.copy(saturation = state.saturation - 0.05f).normalized())
                        true
                    },
                    CustomAccessibilityAction(increaseValueLabel) {
                        onChange(state.copy(value = state.value + 0.05f).normalized())
                        true
                    },
                    CustomAccessibilityAction(decreaseValueLabel) {
                        onChange(state.copy(value = state.value - 0.05f).normalized())
                        true
                    },
                )
            }
    ) {
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(Color.White, Color(hueArgb))
            )
        )
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, Color.Black)
            )
        )
        val center = Offset(
            x = state.saturation * size.width,
            y = (1f - state.value) * size.height,
        )
        drawCircle(Color.Black, radius = 11.dp.toPx(), center = center)
        drawCircle(Color.White, radius = 8.dp.toPx(), center = center)
        drawCircle(Color(selectorArgb), radius = 5.dp.toPx(), center = center)
    }
}

@Composable
private fun VisualHueSlider(
    hue: Float,
    label: String,
    onChange: (Float) -> Unit,
) {
    val hueColors = listOf(
        Color(0xFFFF0000),
        Color(0xFFFFFF00),
        Color(0xFF00FF00),
        Color(0xFF00FFFF),
        Color(0xFF0000FF),
        Color(0xFFFF00FF),
        Color(0xFFFF0000),
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
        ) {
            drawRect(brush = Brush.horizontalGradient(hueColors))
        }
        Slider(
            value = hue,
            onValueChange = onChange,
            valueRange = 0f..VisualColorPickerState.MAX_HUE,
            colors = SliderDefaults.colors(
                thumbColor = Color(
                    android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
                ),
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaddleSection(
    status: String,
    downloading: Boolean,
    modelReady: Boolean,
    modelVersion: com.gameocr.app.data.PaddleModelVersion,
    onModelVersionChange: (com.gameocr.app.data.PaddleModelVersion) -> Unit,
    onDownload: () -> Unit,
    onImport: (List<android.net.Uri>) -> Unit,
    onDelete: () -> Unit
) {
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> if (uris.isNotEmpty()) onImport(uris) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 模型版本下拉选择
        var versionExpanded by remember { mutableStateOf(false) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.settings_paddle_model_version_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(modifier = Modifier.padding(start = 6.dp)) {
                OutlinedCard(
                    onClick = { versionExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            stringResource(modelVersion.displayNameRes),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = versionExpanded)
                    }
                }
                DropdownMenu(
                    expanded = versionExpanded,
                    onDismissRequest = { versionExpanded = false }
                ) {
                    com.gameocr.app.data.PaddleModelVersion.entries.forEach { ver ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(stringResource(ver.displayNameRes), fontWeight = FontWeight.SemiBold)
                                    Text(
                                        stringResource(ver.descRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                onModelVersionChange(ver)
                                versionExpanded = false
                            },
                            contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                        )
                    }
                }
            }
        }
        OcrSupportedLanguagesButton(
            modelName = stringResource(modelVersion.displayNameRes),
            languages = OcrLanguageList(modelVersion.languageCount, modelVersion.supportedLanguagesRes),
        )
        // 状态行
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (downloading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Box(modifier = Modifier.size(8.dp))
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                enabled = downloadableModelDownloadEnabled(
                    downloading = downloading,
                    modelReady = modelReady,
                ),
                onClick = onDownload,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(
                    if (downloading) R.string.settings_paddle_btn_processing else R.string.settings_paddle_btn_auto_download
                ))
            }
            OutlinedButton(
                enabled = downloadableModelImportEnabled(downloading, modelReady),
                onClick = { importLauncher.launch("*/*") },
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.settings_paddle_btn_local_import)) }
        }

        var showDeleteConfirm by remember { mutableStateOf(false) }
        OutlinedButton(
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.settings_paddle_btn_delete)) }
        if (showDeleteConfirm) {
            CatalystAlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.settings_model_delete_confirm_title)) },
                text = { Text(stringResource(R.string.settings_model_delete_confirm_message)) },
                confirmButton = {
                    DestructiveTextButton(
                        label = stringResource(R.string.settings_model_delete_confirm_yes),
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        },
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.settings_model_delete_confirm_no))
                    }
                }
            )
        }
    }
}

internal data class OcrLanguageList(
    val count: Int,
    @androidx.annotation.StringRes val namesRes: Int,
)

@Composable
private fun OcrSupportedLanguagesButton(
    modelName: String,
    languages: OcrLanguageList,
) {
    var showDialog by remember(modelName) { mutableStateOf(false) }
    TextButton(onClick = { showDialog = true }) {
        Text(stringResource(R.string.settings_paddle_supported_languages_button, languages.count))
    }
    if (showDialog) {
        CatalystAlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.settings_paddle_supported_languages_title, modelName)) },
            text = { Text(stringResource(languages.namesRes)) },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(R.string.common_close))
                }
            },
        )
    }
}

@Composable
internal fun MangaOcrSection(
    status: String,
    downloading: Boolean,
    modelReady: Boolean,
    /** Ready, but the optional faster-decoding file is missing: download and import fetch only it. */
    upgradeAvailable: Boolean,
    onDownload: () -> Unit,
    onImport: (List<android.net.Uri>) -> Unit,
    onDelete: () -> Unit,
    modelName: String = stringResource(R.string.settings_manga_ocr_model_name),
    supportedLanguages: OcrLanguageList? = null,
) {
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> if (uris.isNotEmpty()) onImport(uris) }
    // An upgrade reuses the missing-model actions: the installer skips files already installed.
    val actionsModelReady = modelReady && !upgradeAvailable

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ModelVersionRow(modelName)
        if (supportedLanguages != null) {
            OcrSupportedLanguagesButton(modelName, supportedLanguages)
        }
        // 模型描述已合并到 OCR 引擎选择那段 settings_ocr_intro 的 bullet 列表里；此处不再重复显示。

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (downloading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Box(modifier = Modifier.size(8.dp))
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                enabled = downloadableModelDownloadEnabled(
                    downloading = downloading,
                    modelReady = actionsModelReady,
                ),
                onClick = onDownload,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(
                    when {
                        downloading -> R.string.settings_manga_ocr_btn_processing
                        upgradeAvailable -> R.string.settings_manga_ocr_btn_download_faster
                        else -> R.string.settings_manga_ocr_btn_auto_download
                    }
                ))
            }
            OutlinedButton(
                enabled = downloadableModelImportEnabled(downloading, actionsModelReady),
                onClick = { importLauncher.launch("*/*") },
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.settings_manga_ocr_btn_local_import)) }
        }

        var showDeleteConfirm by remember { mutableStateOf(false) }
        OutlinedButton(
            enabled = !downloading,
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.settings_manga_ocr_btn_delete)) }
        if (showDeleteConfirm) {
            CatalystAlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.settings_model_delete_confirm_title)) },
                text = { Text(stringResource(R.string.settings_model_delete_confirm_message)) },
                confirmButton = {
                    DestructiveTextButton(
                        label = stringResource(R.string.settings_model_delete_confirm_yes),
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        },
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.settings_model_delete_confirm_no))
                    }
                }
            )
        }
    }
}

/**
 * 弧菜单按钮顺序编辑器。Compose 原生拖拽排序：
 * - 被拖项 zIndex 升层，graphicsLayer.translationY 跟手；
 * - 非拖项按 (draggedIdx, targetIdx) 计算「让位偏移」，animateFloatAsState 平滑过渡，
 *   targetIdx = draggedIdx + round(dragOffsetY / slotHeightPx)；
 * - 落位用相同 round 公式，保证落点与视觉一致。
 */
@Composable
private fun OrientationModelSection(
    status: String,
    downloading: Boolean,
    modelReady: Boolean,
    onDownload: () -> Unit,
    onImport: (List<android.net.Uri>) -> Unit,
    onDelete: () -> Unit
) {
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> if (uris.isNotEmpty()) onImport(uris) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.settings_orientation_model_name),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            stringResource(R.string.settings_orientation_model_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (downloading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Box(modifier = Modifier.size(8.dp))
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                enabled = downloadableModelDownloadEnabled(
                    downloading = downloading,
                    modelReady = modelReady,
                ),
                onClick = onDownload,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    stringResource(
                        if (downloading) {
                            R.string.settings_orientation_model_btn_processing
                        } else {
                            R.string.settings_orientation_model_btn_auto_download
                        }
                    )
                )
            }
            OutlinedButton(
                enabled = downloadableModelImportEnabled(downloading, modelReady),
                onClick = { importLauncher.launch("*/*") },
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.settings_orientation_model_btn_local_import)) }
        }
        var showDeleteConfirm by remember { mutableStateOf(false) }
        OutlinedButton(
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.settings_orientation_model_btn_delete)) }
        if (showDeleteConfirm) {
            CatalystAlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.settings_model_delete_confirm_title)) },
                text = { Text(stringResource(R.string.settings_model_delete_confirm_message)) },
                confirmButton = {
                    DestructiveTextButton(
                        label = stringResource(R.string.settings_model_delete_confirm_yes),
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        },
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.settings_model_delete_confirm_no))
                    }
                }
            )
        }
    }
}

@Composable
private fun ArcMenuOrderEditor(
    order: List<MenuItemId>,
    currentSkill: com.gameocr.app.data.FloatingSkill,
    onReorder: (List<MenuItemId>) -> Unit
) {
    val itemHeight = 56.dp
    val itemSpacing = 6.dp
    // 一个槽 = item + 行间距，落位 / 让位都按这个步长算
    val slotHeightPx = with(LocalDensity.current) { (itemHeight + itemSpacing).toPx() }
    var draggedIdx by remember { mutableStateOf(-1) }
    var dragOffsetY by remember { mutableStateOf(0f) }

    val targetIdx = if (draggedIdx < 0) -1
        else (draggedIdx + (dragOffsetY / slotHeightPx).roundToInt())
            .coerceIn(0, order.size - 1)

    Column(modifier = Modifier.fillMaxWidth()) {
        order.forEachIndexed { idx, id ->
            val isDragged = idx == draggedIdx
            // 让位规则：拖动项 idx → 目标 targetIdx，途经的项整体向反方向挪 1 个 slot
            val displacementPx = when {
                draggedIdx < 0 || isDragged -> 0f
                // 向下拖：原本在拖动项下方、且 ≤ targetIdx 的项要往上让一格
                draggedIdx < idx && idx <= targetIdx -> -slotHeightPx
                // 向上拖：原本在拖动项上方、且 ≥ targetIdx 的项要往下让一格
                draggedIdx > idx && idx >= targetIdx -> slotHeightPx
                else -> 0f
            }
            val animatedDisplacement by animateFloatAsState(
                targetValue = displacementPx,
                label = "arc_menu_displace_$idx"
            )
            val translation = if (isDragged) dragOffsetY else animatedDisplacement
            val bgColor = if (isDragged) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    // 被拖项浮到最上层，避免后绘制的 Row 把它盖住
                    .zIndex(if (isDragged) 1f else 0f)
                    .graphicsLayer { translationY = translation }
                    .background(bgColor, shape = RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp)
                    .pointerInput(order, idx) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggedIdx = idx
                                dragOffsetY = 0f
                            },
                            onDrag = { _, drag ->
                                dragOffsetY += drag.y
                            },
                            onDragEnd = {
                                val slots = (dragOffsetY / slotHeightPx).roundToInt()
                                val target = (idx + slots).coerceIn(0, order.size - 1)
                                if (target != idx) {
                                    val next = order.toMutableList().apply {
                                        val moved = removeAt(idx)
                                        add(target, moved)
                                    }
                                    onReorder(next)
                                }
                                draggedIdx = -1
                                dragOffsetY = 0f
                            },
                            onDragCancel = {
                                draggedIdx = -1
                                dragOffsetY = 0f
                            }
                        )
                    }
            ) {
                // 左侧：三横杠拖动手柄（自绘 vector），明示「这一行可拖动」
                Icon(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_drag_handle),
                    contentDescription = stringResource(R.string.settings_arc_menu_drag_handle),
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box(modifier = Modifier.width(12.dp))
                // 中间：菜单项真实图标
                Icon(
                    painter = androidx.compose.ui.res.painterResource(menuItemIconRes(id, currentSkill)),
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
                Box(modifier = Modifier.width(12.dp))
                Text(
                    menuItemLabel(id, currentSkill),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
            }
            Box(modifier = Modifier.height(itemSpacing))
        }
    }
}

internal class SelectionSettingsDraft {
    var skipFreeTextTranslation by mutableStateOf(false)
    var translationSwitchButtonEnabled by mutableStateOf(false)
    var bubbleZoomEnabled by mutableStateOf(false)
        private set
    var translationBlockInteractionMode by mutableStateOf(TranslationBlockInteractionMode.COPY_BUTTON)
        private set

    fun applyBlockOptionsTo(settings: Settings): Settings = settings.copy(
        skipFreeTextTranslation = skipFreeTextTranslation,
        translationSwitchButtonEnabled = translationSwitchButtonEnabled,
        bubbleZoomEnabled = bubbleZoomEnabled,
        translationBlockInteractionMode = translationBlockInteractionMode,
    )

    fun selectBubbleZoom(enabled: Boolean) {
        bubbleZoomEnabled = enabled
        if (enabled) translationBlockInteractionMode = TranslationBlockInteractionMode.COPY_BUTTON
    }

    fun selectBlockInteraction(mode: TranslationBlockInteractionMode) {
        translationBlockInteractionMode = mode
        if (mode == TranslationBlockInteractionMode.OPEN_COPY_PANEL) bubbleZoomEnabled = false
    }

    var captureRegionBorderEnabled by mutableStateOf(true)
    var captureRegionHideOnCapture by mutableStateOf(true)
    var captureRegionAdjustmentEnabled by mutableStateOf(false)
    var wordSelectPreciseAdjust by mutableStateOf(true)
    var wordSelectCardMode by mutableStateOf(true)
    var wordSelectExtractOnly by mutableStateOf(false)
    var wordSelectRememberRegion by mutableStateOf(false)

    fun load(settings: Settings) {
        skipFreeTextTranslation = settings.skipFreeTextTranslation
        translationSwitchButtonEnabled = settings.translationSwitchButtonEnabled
        bubbleZoomEnabled = settings.bubbleZoomEnabled
        translationBlockInteractionMode = settings.translationBlockInteractionMode
        captureRegionBorderEnabled = settings.captureRegionBorderEnabled
        captureRegionHideOnCapture = settings.captureRegionHideOnCapture
        captureRegionAdjustmentEnabled = settings.captureRegionAdjustmentEnabled
        wordSelectPreciseAdjust = settings.wordSelectPreciseAdjust
        wordSelectCardMode = settings.wordSelectCardMode
        wordSelectExtractOnly = settings.wordSelectExtractOnly
        wordSelectRememberRegion = settings.wordSelectRememberRegion
    }
}

private class PendingModelDownload(
    val modelLabel: String,
    val warning: ModelDownloadNetworkWarning,
    val onConfirmed: () -> Unit,
)

internal fun modelDownloadNetworkWarningMessageRes(
    warning: ModelDownloadNetworkWarning,
): Int = when (warning) {
    ModelDownloadNetworkWarning.CELLULAR ->
        R.string.settings_model_download_network_warning_cellular_format
    ModelDownloadNetworkWarning.UNKNOWN ->
        R.string.settings_model_download_network_warning_unknown_format
}

@Composable
private fun menuItemLabel(id: MenuItemId, currentSkill: FloatingSkill): String {
    val targetSkill = MenuItemRegistry.targetSkill(id, currentSkill)
    return if (targetSkill != null) {
        if (targetSkill == FloatingSkill.LOOP) {
            stringResource(R.string.settings_arc_menu_item_loop)
        } else {
            val targetSkillName = stringResource(MenuItemRegistry.presentation(id, currentSkill).labelRes)
            stringResource(R.string.settings_arc_menu_item_skill_format, targetSkillName)
        }
    } else when (id) {
        MenuItemId.REGION -> stringResource(R.string.settings_arc_menu_item_region)
        MenuItemId.LANGUAGE_PAIR -> stringResource(R.string.settings_arc_menu_item_language_pair)
        MenuItemId.PRESET_SWITCH -> stringResource(R.string.settings_arc_menu_item_preset)
        MenuItemId.SETTINGS -> stringResource(R.string.settings_arc_menu_item_settings)
        MenuItemId.HOME -> stringResource(R.string.settings_arc_menu_item_home)
        else -> error("Mode slot $id must have a target skill")
    }
}

private fun menuItemIconRes(id: MenuItemId, currentSkill: FloatingSkill): Int =
    MenuItemRegistry.presentation(id, currentSkill).iconRes

/**
 * 端侧 LLM 翻译 Section。结构与 [PaddleSection] / [MangaOcrSection] 1:1 对应：
 * 模型名 → 描述 → 状态行 → 主按钮对（下载 / 本地导入）→ 镜像 URL → 删除按钮。
 * 与 OCR 两个 Section 唯一差异：不再单独印 "powered by" / license 文案——许可信息走关于页统一展示。
 */
@Composable
private fun LocalLlmSection(
    currentKindLabel: String,
    deviceCapable: Boolean,
    modelReady: Boolean,
    status: String,
    downloading: Boolean,
    onDownload: () -> Unit,
    onImport: (List<android.net.Uri>) -> Unit,
    onDelete: () -> Unit
) {
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> if (uris.isNotEmpty()) onImport(uris) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.llm_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                currentKindLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        Text(
            stringResource(R.string.llm_section_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!deviceCapable) {
            Text(
                stringResource(R.string.err_llm_device_unsupported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (downloading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
                Box(modifier = Modifier.size(8.dp))
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
        }

        // 下载源选择（含自定义 URL）放在「网络」section 内，跨 OCR / 翻译共用；此处不再重复展示。
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                enabled = localLlmDownloadEnabled(
                    downloading = downloading,
                    deviceCapable = deviceCapable,
                    modelReady = modelReady,
                ),
                onClick = onDownload,
                modifier = Modifier.weight(1f)
            ) {
                Text(stringResource(
                    if (downloading) R.string.settings_paddle_btn_processing else R.string.llm_download_button
                ))
            }
            OutlinedButton(
                enabled = downloadableModelImportEnabled(downloading, modelReady),
                onClick = { importLauncher.launch("*/*") },
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.settings_paddle_btn_local_import)) }
        }

        var showDeleteConfirm by remember { mutableStateOf(false) }
        OutlinedButton(
            onClick = { showDeleteConfirm = true },
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.llm_delete_button)) }
        if (showDeleteConfirm) {
            CatalystAlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                title = { Text(stringResource(R.string.settings_model_delete_confirm_title)) },
                text = { Text(stringResource(R.string.settings_model_delete_confirm_message)) },
                confirmButton = {
                    DestructiveTextButton(
                        label = stringResource(R.string.settings_model_delete_confirm_yes),
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        },
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text(stringResource(R.string.settings_model_delete_confirm_no))
                    }
                }
            )
        }
    }
}

internal fun checkingPlaceholderIfUnresolved(currentStatus: String, checkingPlaceholder: String): String =
    currentStatus.ifBlank { checkingPlaceholder }

private fun modelNetworkTargetLabel(target: ModelDownloadNetworkTarget): Int = when (target) {
    ModelDownloadNetworkTarget.LOCAL_LLM -> R.string.settings_model_network_target_llm
    ModelDownloadNetworkTarget.PADDLE_OCR -> R.string.settings_model_network_target_paddle
    ModelDownloadNetworkTarget.MANGA_OCR -> R.string.settings_model_network_target_manga
    ModelDownloadNetworkTarget.BABERU_OCR -> R.string.settings_baberu_ocr_name
    ModelDownloadNetworkTarget.ORIENTATION -> R.string.settings_model_network_target_orientation
    ModelDownloadNetworkTarget.ASR -> R.string.settings_asr_title
}

private fun modelNetworkFailureMessage(
    context: Context,
    result: ModelDownloadNetworkProbeResult,
): String {
    val reasonRes = when (result.failureKind) {
        ModelDownloadNetworkFailureKind.NO_NETWORK -> R.string.settings_model_network_failure_no_network
        ModelDownloadNetworkFailureKind.DNS -> R.string.settings_model_network_failure_dns
        ModelDownloadNetworkFailureKind.TLS -> R.string.settings_model_network_failure_tls
        ModelDownloadNetworkFailureKind.TIMEOUT -> R.string.settings_model_network_failure_timeout
        ModelDownloadNetworkFailureKind.CONNECTION -> R.string.settings_model_network_failure_connection
        ModelDownloadNetworkFailureKind.HTTP -> R.string.settings_model_network_failure_http
        ModelDownloadNetworkFailureKind.INVALID_SOURCE -> R.string.settings_model_network_failure_invalid_source
        ModelDownloadNetworkFailureKind.UNKNOWN,
        null -> R.string.settings_model_network_failure_unknown
    }
    val reason = context.getString(reasonRes)
    return buildString {
        append(reason)
        result.httpCode?.let { append(" HTTP ").append(it) }
        if (result.host.isNotBlank()) append(" ").append(result.host)
        if (result.detail.isNotBlank() && result.httpCode == null) {
            append(" ").append(result.detail)
        }
    }
}

internal fun localLlmDownloadEnabled(
    downloading: Boolean,
    deviceCapable: Boolean,
    modelReady: Boolean,
): Boolean = !downloading && deviceCapable && !modelReady

internal fun downloadableModelDownloadEnabled(
    downloading: Boolean,
    modelReady: Boolean,
): Boolean = !downloading && !modelReady

internal fun downloadableModelImportEnabled(
    downloading: Boolean,
    modelReady: Boolean,
): Boolean = !downloading && !modelReady

@Composable
private fun LlmMirrorRadioRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onSelect)
    ) {
        androidx.compose.material3.RadioButton(
            selected = selected,
            onClick = onSelect,
            enabled = enabled
        )
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 4.dp))
    }
}
