package com.gameocr.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import com.gameocr.app.GameOcrApp
import com.gameocr.app.gallery.GalleryImportPolicy
import com.gameocr.app.gallery.GalleryImportSource
import com.gameocr.app.gallery.GalleryTranslationWorkPolicy
import com.gameocr.app.data.AppLocalePrefs
import com.gameocr.app.data.ThemeModePrefs
import com.gameocr.app.onboarding.OnboardingPrefs
import com.gameocr.app.onboarding.OnboardingScreen
import com.gameocr.app.onboarding.FloatingTourRerunPolicy
import com.gameocr.app.overlay.FloatingMenuTourPrefs
import com.gameocr.app.service.CaptureService
import com.gameocr.app.service.CaptureServiceState
import com.gameocr.app.ui.theme.GameOcrTheme
import com.gameocr.app.ui.theme.LocalThemeMode
import com.gameocr.app.ui.theme.ThemeModeController
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val routeRequest = mutableStateOf<String?>(null)
    private val galleryShareRequest = mutableStateOf(GalleryShareRequest())
    private var galleryShareRequestId = 0L

    companion object {
        const val EXTRA_START_ROUTE: String = "com.gameocr.app.extra.START_ROUTE"
        const val ROUTE_SETTINGS: String = "Settings"
    }

    /**
     * 在 Activity 的 baseContext 被设置之前，用持久化的 locale 包装它。
     * 重写在 [onCreate] 之前就被调用，确保整个 Activity 生命周期内 Resources 用对的 locale。
     */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocalePrefs.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        acceptLaunchIntent(intent)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            // 主题模式：从 prefs 初始化；切换后通过 CompositionLocal 透传到 GameOcrTheme，
            // 无需重建 Activity 即可瞬时生效。
            var themeMode by remember { mutableIntStateOf(ThemeModePrefs.read(context)) }
            val controller = ThemeModeController(
                mode = themeMode,
                setMode = { newMode ->
                    themeMode = newMode
                    ThemeModePrefs.write(context, newMode)
                }
            )
            CompositionLocalProvider(LocalThemeMode provides controller) {
                GameOcrTheme(themeMode = themeMode) {
                    AppRoot(routeRequest, galleryShareRequest)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptLaunchIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as GameOcrApp).logRepository.pruneRuntimeLogs()
    }

    private fun acceptLaunchIntent(intent: Intent?) {
        val sharedUris = sharedGalleryImageUris(intent)
        if (sharedUris.isNotEmpty()) {
            galleryShareRequestId += 1
            galleryShareRequest.value = GalleryShareRequest(
                id = galleryShareRequestId,
                uris = sharedUris,
            )
            routeRequest.value = Route.GalleryConfirm.name
        } else {
            routeRequest.value = intent?.getStringExtra(EXTRA_START_ROUTE)
        }
    }
}

private data class GalleryShareRequest(
    val id: Long = 0,
    val uris: List<String> = emptyList(),
)

private fun sharedGalleryImageUris(intent: Intent?): List<String> {
    intent ?: return emptyList()
    val singleUri = IntentCompat.getParcelableExtra(
        intent,
        Intent.EXTRA_STREAM,
        Uri::class.java,
    )?.toString()
    val multipleUris = IntentCompat.getParcelableArrayListExtra(
        intent,
        Intent.EXTRA_STREAM,
        Uri::class.java,
    ).orEmpty().map(Uri::toString)
    return GalleryTranslationWorkPolicy.sharedImageSelection(
        action = intent.action,
        mimeType = intent.type,
        singleUri = singleUri,
        multipleUris = multipleUris,
    )
}

private enum class Route {
    Main,
    Onboarding,
    Settings,
    ModelManagement,
    Glossary,
    TextProcessing,
    DictionaryLibrary,
    Logs,
    LegalNotices,
    GalleryConfirm,
    GalleryTasks,
    GalleryTaskDetail,
    GalleryAlbums,
}

@Composable
private fun AppRoot(
    routeRequest: State<String?>,
    galleryShareRequest: State<GalleryShareRequest>,
) {
    val context = LocalContext.current
    var onboardingFirstRun by rememberSaveable {
        mutableStateOf(!OnboardingPrefs.isCompleted(context))
    }
    var initialCaptureSetupPending by rememberSaveable {
        mutableStateOf(OnboardingPrefs.isCaptureSetupPending(context))
    }
    var onboardingOpenedFromHelp by rememberSaveable {
        mutableStateOf(false)
    }
    // 用 rememberSaveable：语言切换会触发系统 recreate Activity，route 须跨重建保留。
    var routeName by rememberSaveable {
        mutableStateOf(
            routeRequest.value ?: if (onboardingFirstRun) {
                Route.Onboarding.name
            } else {
                Route.Main.name
            }
        )
    }
    val settingsListState = rememberLazyListState()
    var settingsInitialSection by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedGalleryUris by rememberSaveable {
        mutableStateOf(galleryShareRequest.value.uris)
    }
    var selectedGalleryTaskId by rememberSaveable { mutableStateOf("") }
    // 新建任务的来源（手选、相册或文件夹），序列化保存以跨重建保留；空表示手选/分享。
    var gallerySourceJson by rememberSaveable { mutableStateOf("") }
    var galleryAlbumsBackRoute by rememberSaveable { mutableStateOf(Route.Main.name) }
    val gallerySource = GalleryImportPolicy.decode(gallerySourceJson)
    val startGalleryImport: (GalleryImportSource, List<String>) -> Unit = { source, uris ->
        gallerySourceJson = GalleryImportPolicy.encode(source)
        selectedGalleryUris = uris
        routeName = Route.GalleryConfirm.name
    }
    var mainCarouselPageIndex by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(routeRequest.value) {
        val requested = routeRequest.value ?: return@LaunchedEffect
        if (Route.entries.any { it.name == requested }) {
            routeName = requested
        }
    }
    LaunchedEffect(galleryShareRequest.value.id) {
        val sharedUris = galleryShareRequest.value.uris
        if (sharedUris.isNotEmpty()) {
            gallerySourceJson = ""
            selectedGalleryUris = sharedUris
            routeName = Route.GalleryConfirm.name
        }
    }
    val route = Route.valueOf(routeName)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when (route) {
            Route.Main -> MainScreen(
                initialCaptureSetupPending = initialCaptureSetupPending,
                onInitialCaptureSetupFinished = {
                    OnboardingPrefs.markCaptureSetupCompleted(context)
                    initialCaptureSetupPending = false
                },
                onOpenSettings = { routeName = Route.Settings.name },
                onOpenPresetSettings = {
                    settingsInitialSection = SETTINGS_SECTION_PRESETS
                    routeName = Route.Settings.name
                },
                onOpenLogs = { routeName = Route.Logs.name },
                onOpenLegalNotices = { routeName = Route.LegalNotices.name },
                onOpenOnboarding = {
                    val decision = FloatingTourRerunPolicy.onHelpOpened()
                    if (decision.resetCompletion) {
                        FloatingMenuTourPrefs.reset(context)
                    }
                    onboardingOpenedFromHelp = true
                    onboardingFirstRun = false
                    routeName = Route.Onboarding.name
                },
                onGalleryImport = startGalleryImport,
                onOpenGalleryAlbums = {
                    galleryAlbumsBackRoute = Route.Main.name
                    routeName = Route.GalleryAlbums.name
                },
                onOpenGalleryTasks = { routeName = Route.GalleryTasks.name },
                onOpenGalleryTask = { taskId ->
                    selectedGalleryTaskId = taskId
                    routeName = Route.GalleryTaskDetail.name
                },
                initialCarouselPageIndex = mainCarouselPageIndex,
                onCarouselPageChanged = { mainCarouselPageIndex = it },
            )
            Route.Onboarding -> OnboardingScreen(
                firstRun = onboardingFirstRun,
                onFinished = {
                    val decision = FloatingTourRerunPolicy.onOnboardingExit(
                        openedFromHelp = onboardingOpenedFromHelp,
                        completed = true,
                        captureServiceRunning = CaptureServiceState.running.value,
                    )
                    OnboardingPrefs.markCompleted(context)
                    onboardingFirstRun = false
                    onboardingOpenedFromHelp = false
                    routeName = Route.Main.name
                    if (decision.notifyRunningService) {
                        context.startService(
                            CaptureService.runFloatingTourIntent(context)
                        )
                    }
                },
                onSkipped = {
                    OnboardingPrefs.markCompleted(context)
                    onboardingFirstRun = false
                    onboardingOpenedFromHelp = false
                    routeName = Route.Main.name
                },
            )
            Route.Settings -> SettingsScreen(
                onBack = { routeName = Route.Main.name },
                onOpenGlossary = { routeName = Route.Glossary.name },
                onOpenTextProcessing = { routeName = Route.TextProcessing.name },
                onOpenDictionaryLibrary = { routeName = Route.DictionaryLibrary.name },
                listState = settingsListState,
                initialSectionKey = settingsInitialSection,
                onInitialSectionHandled = { settingsInitialSection = null },
            )
            Route.Glossary -> GlossaryScreen(onBack = { routeName = Route.Settings.name })
            Route.TextProcessing -> TextProcessingScreen(onBack = { routeName = Route.Settings.name })
            Route.ModelManagement -> ModelManagementScreen(onBack = { routeName = Route.Settings.name })
            Route.DictionaryLibrary -> DictionaryLibraryScreen(
                onBack = { routeName = Route.Settings.name }
            )
            Route.Logs -> LogScreen(onBack = { routeName = Route.Main.name })
            Route.LegalNotices -> LegalNoticesScreen(onBack = { routeName = Route.Main.name })
            Route.GalleryConfirm -> GalleryTranslationConfirmScreen(
                selectedUris = selectedGalleryUris,
                onSelectionChanged = { selectedGalleryUris = it },
                onBack = {
                    selectedGalleryUris = emptyList()
                    gallerySourceJson = ""
                    routeName = Route.Main.name
                },
                onCreated = { taskId ->
                    selectedGalleryUris = emptyList()
                    gallerySourceJson = ""
                    selectedGalleryTaskId = taskId
                    routeName = Route.GalleryTaskDetail.name
                },
                source = gallerySource,
                onSourceChanged = { gallerySourceJson = GalleryImportPolicy.encode(it) },
                onOpenAlbums = {
                    galleryAlbumsBackRoute = Route.GalleryConfirm.name
                    routeName = Route.GalleryAlbums.name
                },
            )
            Route.GalleryTasks -> GalleryTranslationTasksScreen(
                onBack = { routeName = Route.Main.name },
                onImport = startGalleryImport,
                onOpenAlbums = {
                    galleryAlbumsBackRoute = Route.GalleryTasks.name
                    routeName = Route.GalleryAlbums.name
                },
                onOpenTask = { taskId ->
                    selectedGalleryTaskId = taskId
                    routeName = Route.GalleryTaskDetail.name
                },
            )
            Route.GalleryTaskDetail -> GalleryTranslationTaskDetailScreen(
                taskId = selectedGalleryTaskId,
                onBack = { routeName = Route.GalleryTasks.name },
                onDeleted = {
                    selectedGalleryTaskId = ""
                    routeName = Route.GalleryTasks.name
                },
            )
            Route.GalleryAlbums -> GalleryAlbumPickerScreen(
                onBack = { routeName = galleryAlbumsBackRoute },
                onSelected = startGalleryImport,
            )
        }
    }
}
