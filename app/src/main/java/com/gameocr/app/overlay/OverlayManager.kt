package com.gameocr.app.overlay

import kotlin.math.roundToInt
import android.graphics.drawable.LayerDrawable

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spannable
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.WindowCompat
import com.gameocr.app.R
import com.gameocr.app.data.BorderStyle
import com.gameocr.app.data.FloatingWindowContentMode
import com.gameocr.app.data.OverlayPlacement
import com.gameocr.app.data.OverlayStyleMode
import com.gameocr.app.data.OverlayTextStyle
import com.gameocr.app.data.OverlayTheme
import com.gameocr.app.data.Settings
import com.gameocr.app.data.SettingsRepository
import com.gameocr.app.data.effectiveOverlayRenderSettings
import com.gameocr.app.data.adaptiveOverlayActive
import com.gameocr.app.data.TranslationBlockInteractionMode
import com.gameocr.app.ocr.OcrPerfTrace
import com.gameocr.app.ocr.measure
import com.gameocr.app.ocr.BubbleClusterer.IntRect
import com.gameocr.app.ocr.inferSourceLayoutOrientation
import com.gameocr.app.ocr.TextBlock
import com.gameocr.app.ocr.TextOrientation
import com.gameocr.app.ocr.ShapeAwareBubblePatch
import com.gameocr.app.translate.FloatingWordLookupOutcome
import com.gameocr.app.util.VerticalDiagnosticLog
import com.gameocr.app.util.RuntimePerformanceSnapshot
import com.gameocr.app.util.RuntimePerformanceValueFormatter
import com.gameocr.app.util.physicalDisplaySize
import kotlin.math.ceil
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

internal fun performPlaybackOverlayDismiss(
    stopPlayback: () -> Unit,
    clearOverlay: () -> Unit,
): Result<Unit> {
    val stopResult = runCatching(stopPlayback)
    clearOverlay()
    return stopResult
}

/**
 * 译文叠加渲染。
 * - [showFullScreen]：可拖拽 / 可缩放的悬浮窗口（[DraggableOverlayWindow]），列出所有原文 → 译文；
 *   流式翻译走 [prepareFloatingWindow] + [updateFloatingWindowText]，逐段填入。
 * - [showBlocks]：按每段文本的 boundingBox 紧贴原文下方贴一行译文。
 * - [showLoadingHint]：点击瞬间立刻显示，给用户反馈，避免几秒空窗。
 */
class OverlayManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val ioScope: CoroutineScope,
    /** [anchorOnScreen] is the tapped block in screen pixels; the panel opens beside it when present. */
    private val onTranslationBlockDetailRequested: (
        source: String,
        translation: String,
        anchorOnScreen: Rect?,
    ) -> Unit = { _, _, _ -> },
    private val onTranslationCorrectionRequested: (TranslationCorrectionRequest) -> Unit = {},
    private val onFloatingWindowDismissed: () -> Unit = {},
    private val onFloatingWordLookupRequested: suspend (String) -> FloatingWordLookupOutcome = { word ->
        FloatingWordLookupOutcome(word, null, null, null)
    },
    private val onFloatingWordDetailsRequested: (FloatingWordLookupOutcome) -> Unit = {},
    private val coordinateDiagnosticReporter: (() -> (String) -> Unit)? = null,
    @Volatile var textSizeSp: Int = 14,
    @Volatile var alpha: Float = 0.85f,
    @Volatile var regionOffset: android.graphics.Point = android.graphics.Point(0, 0),
    @Volatile var placement: OverlayPlacement = OverlayPlacement.BELOW,
    @Volatile var overlayStyleMode: OverlayStyleMode = OverlayStyleMode.FIXED,
    @Volatile var offsetX: Int = 0,
    @Volatile var offsetY: Int = 0,
    @Volatile var theme: OverlayTheme = OverlayTheme.CLASSIC_DARK,
    @Volatile var customBg: Int = 0xE6000000.toInt(),
    @Volatile var customFg: Int = 0xFFFFFFFF.toInt(),
    @Volatile var customBorder: Int = 0,
    @Volatile var customBorderWidthDp: Int = 0,
    /** 允许译文换行。关闭后强制单行（可能横向溢出原文宽度）。 */
    @Volatile var allowWrap: Boolean = true,
    @Volatile var dictionaryTapLookupEnabled: Boolean = true,
    /** 启用碰撞检测：限制译文不挤进相邻原文的 box。关闭后只受屏幕边界约束。 */
    @Volatile var avoidCollision: Boolean = true,
    /** 悬浮窗口内容形态。CaptureService 在 applyOverlayConfig 时同步。 */
    @Volatile var floatingWindowContentMode: FloatingWindowContentMode =
        FloatingWindowContentMode.SRC_AND_DST,
    @Volatile var translationBlockInteractionMode: TranslationBlockInteractionMode =
        TranslationBlockInteractionMode.COPY_BUTTON,
    /** Shows the translation / original / close pill on block results. CaptureService syncs it. */
    @Volatile var translationSwitchButtonEnabled: Boolean = false,
    @Volatile var translationBlockSelectionSpeechAction: TtsPlaybackAction? = null,
    @Volatile var floatingWordSpeechAction: TtsPlaybackAction? = null,
    /** CUSTOM 主题的边框样式（仅 CUSTOM 主题生效）。CaptureService 同步。 */
    @Volatile var customBorderStyle: BorderStyle = BorderStyle.SOLID,
    @Volatile var overlayTypeface: Typeface? = null,
    @Volatile var overlayTextStyle: OverlayTextStyle = OverlayTextStyle(),
    /** Floating window only; never the adaptive block overrides held in the fields above. */
    @Volatile var floatingAppearance: FloatingWindowAppearance = FloatingWindowAppearance(),
    @Volatile var ocrDebugRedBoxActive: Boolean = false,
    @Volatile var ocrDebugShowSourceText: Boolean = true,
    @Volatile var ocrDebugShowTranslation: Boolean = false,
    @Volatile var performanceOverlayEnabled: Boolean = false,
    private val bitmapTargetSize: android.util.Size? = null,
) {

    private val wm by lazy { context.getSystemService(Context.WINDOW_SERVICE) as WindowManager }

    internal fun applyBlockRenderSettings(settings: Settings, typeface: Typeface?) {
        val effective = settings.effectiveOverlayRenderSettings()
        overlayStyleMode = if (adaptiveOverlayActive(settings.overlayStyleMode, settings.renderMode)) {
            OverlayStyleMode.ADAPTIVE
        } else OverlayStyleMode.FIXED
        textSizeSp = effective.overlayTextSizeSp
        alpha = effective.overlayAlpha
        placement = effective.overlayPlacement
        offsetX = effective.overlayOffsetX
        offsetY = effective.overlayOffsetY
        theme = effective.overlayTheme
        customBg = settings.customBgColor
        customFg = settings.customFgColor
        customBorder = settings.customBorderColor
        customBorderWidthDp = settings.customBorderWidth
        customBorderStyle = settings.customBorderStyle
        allowWrap = effective.overlayAllowWrap
        avoidCollision = effective.overlayAvoidCollision
        overlayTypeface = typeface
        overlayTextStyle = effective.overlayTextStyle.normalized()
    }

    /** Draw the same block views and patches without creating an Android overlay window. */
    internal fun drawBlocksToBitmap(
        source: Bitmap,
        blocks: List<Pair<TextBlock, String>>,
        orientation: TextOrientation,
        adaptiveStyles: List<AdaptiveOverlayStyle>,
        followBlockOrientations: Boolean,
        pixelMaskPatchPipelineEnabled: Boolean,
        patches: List<ShapeAwareBubblePatch>,
        backgroundPatches: List<ShapeAwareBubblePatch> = emptyList(),
    ): Bitmap {
        check(bitmapTargetSize == android.util.Size(source.width, source.height))
        val output = requireNotNull(source.copy(Bitmap.Config.ARGB_8888, true))
        try {
            showBlocks(blocks.map { (block, _) ->
                block to if (pixelMaskPatchPipelineEnabled) block.text else "…"
            }, orientation, adaptiveStyles = adaptiveStyles,
                followBlockOrientations = followBlockOrientations,
                pixelMaskPatchPipelineEnabled = pixelMaskPatchPipelineEnabled,
                recognizedSourcePending = pixelMaskPatchPipelineEnabled)
            if (pixelMaskPatchPipelineEnabled) {
                showShapeAwareBubblePatches(backgroundPatches, blocks.indices.toSet())
            }
            val root = blocksView ?: return output
            val widthSpec = View.MeasureSpec.makeMeasureSpec(source.width, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(source.height, View.MeasureSpec.EXACTLY)
            fun drawUntilLaidOut() {
                // Text fitting may request another layout after its first measured/drawn viewport.
                repeat(3) {
                    root.measure(widthSpec, heightSpec)
                    root.layout(0, 0, source.width, source.height)
                    val canvas = android.graphics.Canvas(output)
                    canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
                    canvas.drawBitmap(source, 0f, 0f, null)
                    val layer = canvas.saveLayerAlpha(0f, 0f, source.width.toFloat(), source.height.toFloat(),
                        (root.alpha * 255).roundToInt())
                    root.draw(canvas)
                    canvas.restoreToCount(layer)
                    if (!root.isLayoutRequested) return
                }
            }
            drawUntilLaidOut()
            blocks.forEachIndexed { index, (_, text) ->
                updateBlockText(index, text, AdaptiveTextLayoutPhase.FINAL)
            }
            if (pixelMaskPatchPipelineEnabled) showShapeAwareBubblePatches(patches, blocks.indices.toSet())
            drawUntilLaidOut()
            return output
        } catch (error: Throwable) {
            output.recycle()
            throw error
        } finally {
            clearBlockResults()
        }
    }

    fun updateDictionaryTapLookupEnabled(enabled: Boolean) {
        dictionaryTapLookupEnabled = enabled
        if (!enabled) cancelFloatingWordLookup(dismissPreview = true)
    }
    private var blocksView: View? = null
    private var blocksDialog: Dialog? = null
    private var loadingView: View? = null
    private var errorView: View? = null
    private var countdownView: View? = null
    private var performanceView: StyledTranslationTextView? = null
    private var performanceLayoutParams: WindowManager.LayoutParams? = null
    private var performanceCaptureHidden: Boolean = false
    private var latestPerformanceSnapshot = RuntimePerformanceSnapshot()
    // 译文 View 缓存：横排走 TextView，竖排走 VerticalTextView。updateBlockText 会按实际类型分支 setText
    private val blockViews = mutableMapOf<Int, View>()
    private var translationSwitchView: TranslationSwitchButtonView? = null
    /** Views hidden while the original is shown, with the visibility to restore. */
    private val originalModeHiddenViews = mutableMapOf<View, Int>()
    private var originalModeRootBackground: Drawable? = null
    private val blockContents = mutableMapOf<Int, TranslationBlockContent>()
    private val blockStreamingUpdateCounts = mutableMapOf<Int, Int>()
    private val blockFrameUpdateCoalescers =
        mutableMapOf<Int, LatestFrameUpdateCoalescer<PendingOverlayTextUpdate>>()
    private val bubblePatchViews = mutableListOf<ImageView>()
    private val bubblePatchBitmaps = mutableListOf<Bitmap>()
    private val bubblePatchHiddenBlockIndices = mutableSetOf<Int>()
    private val bubblePatchFallbackBlockIndices = mutableSetOf<Int>()
    private val blockPixelMaskFallbackBackgrounds = mutableMapOf<Int, Drawable>()
    private var blocksDiagnosticId: Long? = null

    private data class TranslationBlockContent(
        var source: String,
        var translation: String,
    )

    internal fun setPerformanceOverlayEnabled(
        enabled: Boolean,
        snapshot: RuntimePerformanceSnapshot = latestPerformanceSnapshot,
    ) {
        performanceOverlayEnabled = enabled
        latestPerformanceSnapshot = snapshot
        if (enabled && !performanceCaptureHidden) {
            showOrUpdatePerformanceOverlay()
        } else {
            dismissPerformanceOverlay()
        }
    }

    internal fun updatePerformanceOverlay(snapshot: RuntimePerformanceSnapshot) {
        latestPerformanceSnapshot = snapshot
        if (performanceOverlayEnabled && !performanceCaptureHidden) {
            showOrUpdatePerformanceOverlay()
        }
    }

    internal fun setPerformanceOverlayHiddenForCapture(hidden: Boolean) {
        performanceCaptureHidden = hidden
        if (hidden) {
            performanceView?.visibility = View.INVISIBLE
        } else if (performanceOverlayEnabled) {
            showOrUpdatePerformanceOverlay()
            performanceView?.visibility = View.VISIBLE
        }
    }

    private fun showOrUpdatePerformanceOverlay() {
        val density = context.resources.displayMetrics.density
        val view = performanceView ?: createPerformanceOverlayView(density) ?: return
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp.toFloat())
        view.setTextColor(themeFgColor())
        view.background = themeBg()
        view.alpha = alpha
        view.applyOverlayTextStyle(overlayTextStyle, overlayTypeface)
        view.text = buildString {
            append(context.getString(R.string.performance_overlay_title))
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_ocr,
                    RuntimePerformanceValueFormatter.duration(latestPerformanceSnapshot.ocrElapsedMs),
                )
            )
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_init,
                    RuntimePerformanceValueFormatter.duration(latestPerformanceSnapshot.translationInitMs),
                )
            )
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_prefill,
                    RuntimePerformanceValueFormatter.duration(latestPerformanceSnapshot.translationPrefillMs),
                    RuntimePerformanceValueFormatter.estimatedTokensPerSecond(
                        latestPerformanceSnapshot.translationPrefillTokensPerSecond
                    ),
                    RuntimePerformanceValueFormatter.estimatedTokens(
                        latestPerformanceSnapshot.translationInputTokens
                    ),
                )
            )
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_decode,
                    RuntimePerformanceValueFormatter.duration(latestPerformanceSnapshot.translationDecodeMs),
                    RuntimePerformanceValueFormatter.tokensPerSecond(
                        latestPerformanceSnapshot.translationDecodeTokensPerSecond
                    ),
                    RuntimePerformanceValueFormatter.tokens(
                        latestPerformanceSnapshot.translationOutputTokens
                    ),
                )
            )
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_total,
                    RuntimePerformanceValueFormatter.duration(
                        latestPerformanceSnapshot.translationInferenceTotalMs
                    ),
                )
            )
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_memory,
                    RuntimePerformanceValueFormatter.memory(latestPerformanceSnapshot.memoryMb),
                )
            )
            append('\n')
            append(
                context.getString(
                    R.string.performance_overlay_cpu,
                    latestPerformanceSnapshot.cpuCoreUsage?.let { cores ->
                        context.getString(
                            R.string.performance_overlay_cpu_cores_value,
                            RuntimePerformanceValueFormatter.cpuCores(cores),
                        )
                    } ?: "—",
                )
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createPerformanceOverlayView(density: Float): StyledTranslationTextView? {
        val created = StyledTranslationTextView(context).apply {
            includeFontPadding = false
            setPadding(
                (12 * density).toInt(),
                (10 * density).toInt(),
                (12 * density).toInt(),
                (10 * density).toInt(),
            )
            isClickable = true
            isFocusable = false
        }
        val params = newLayoutParams().apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            x = (12 * density).toInt()
            y = (48 * density).toInt()
        }
        configurePerformanceOverlayDrag(created)
        return runCatching {
            wm.addView(created, params)
            performanceView = created
            performanceLayoutParams = params
            created
        }.onFailure {
            Timber.w(it, "Failed to show performance overlay")
        }.getOrNull()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun configurePerformanceOverlayDrag(view: View) {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        view.setOnTouchListener { _, event ->
            val params = performanceLayoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val screen = physicalDisplaySize(context)
                    val position = PerformanceOverlayDragPolicy.resolve(
                        startX = startX,
                        startY = startY,
                        deltaX = event.rawX - downRawX,
                        deltaY = event.rawY - downRawY,
                        overlayWidth = view.width,
                        overlayHeight = view.height,
                        screenWidth = screen.width,
                        screenHeight = screen.height,
                    )
                    params.x = position.x
                    params.y = position.y
                    runCatching { wm.updateViewLayout(view, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                else -> false
            }
        }
    }

    private fun keepPerformanceOverlayOnScreen() {
        val view = performanceView ?: return
        val params = performanceLayoutParams ?: return
        val screen = physicalDisplaySize(context)
        val position = PerformanceOverlayDragPolicy.resolve(
            startX = params.x,
            startY = params.y,
            deltaX = 0f,
            deltaY = 0f,
            overlayWidth = view.width,
            overlayHeight = view.height,
            screenWidth = screen.width,
            screenHeight = screen.height,
        )
        params.x = position.x
        params.y = position.y
        runCatching { wm.updateViewLayout(view, params) }
    }

    /** Same-type overlay windows are stacked by add order, so re-add after a translation window is created. */
    private fun raisePerformanceOverlayAboveTranslation() {
        if (!performanceOverlayEnabled || performanceCaptureHidden) return
        val view = performanceView ?: return
        val params = performanceLayoutParams ?: return
        if (!view.isAttachedToWindow) return
        if (runCatching { wm.removeViewImmediate(view) }.isFailure) return
        runCatching { wm.addView(view, params) }
            .onFailure {
                performanceView = null
                performanceLayoutParams = null
                Timber.w(it, "Failed to raise performance overlay")
            }
    }

    private fun dismissPerformanceOverlay() {
        performanceView?.let { view -> runCatching { wm.removeView(view) } }
        performanceView = null
        performanceLayoutParams = null
    }

    private data class PendingOverlayTextUpdate(
        val text: String,
        val phase: AdaptiveTextLayoutPhase,
    )

    private data class OcrDebugBlockState(
        val source: String,
        val showSource: Boolean,
        val showTranslation: Boolean,
    )

    /** 悬浮窗口（[com.gameocr.app.data.RenderMode.FLOATING_WINDOW]）外壳。lazy 创建。 */
    private val floatingWindowIdleTimer by lazy {
        val handler = Handler(Looper.getMainLooper())
        FloatingWindowIdleTimer(
            schedule = { action, delayMs -> handler.postDelayed(action, delayMs) },
            cancel = handler::removeCallbacks,
            onTimeout = ::closeIdleFloatingWindow,
        )
    }
    private val floatingWindow: DraggableOverlayWindow by lazy {
        DraggableOverlayWindow(
            context, settingsRepository, ioScope,
            onTouchActive = { floatingWindowIdleTimer.setTouching(it) },
            onUserInteraction = { floatingWindowIdleTimer.onActivity() },
        )
    }
    /** 悬浮窗口唯一的连续文本宿主；流式更新会整体重建其 Spannable 内容。 */
    private var floatingContentView: StyledTranslationTextView? = null
    private val floatingStreamingUpdateCounts = mutableMapOf<Int, Int>()
    private val floatingFrameUpdateCoalescers =
        mutableMapOf<Int, LatestFrameUpdateCoalescer<PendingOverlayTextUpdate>>()
    private val floatingPendingIndexes = mutableSetOf<Int>()
    /** 上一次悬浮窗口内容（用户改配色保存时重建内容，立即生效）。Pair = (src, dst)。 */
    private var lastFloatingPairs: MutableList<Pair<String, String>>? = null
    /** 上一次是流式还是整批显示。重建 content 时保留原渲染阶段。 */
    private var lastFloatingStreaming: Boolean = false
    private var floatingWindowAutoHidden = false
    /** Record ids in display order while speech owns the floating window; null otherwise. */
    private var floatingSpeechRecordIds: List<Long>? = null
    private var floatingSpeechSourceOnly = false
    private var floatingWordLookupJob: Job? = null
    private var floatingWordRequestId: Long = 0L
    private var floatingWordHighlight: FloatingWordHighlight? = null

    private data class FloatingWordHighlight(
        val textView: TextView,
        val text: Spannable,
        val span: BackgroundColorSpan,
    )

    private val overlayType: Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
    } else {
        @Suppress("DEPRECATION")
        WindowManager.LayoutParams.TYPE_PHONE
    }

    /**
     * 即时反馈：显示一个旋转 ProgressBar（图标，OCR 抓不到 → 避免 loading 文字被翻译）。
     * 透明圆底，浮在屏幕顶部中央。后续译文出来后会被替换。
     */
    fun showLoadingHint(): Boolean {
        clearLoading()
        val density = context.resources.displayMetrics.density
        val size = (40 * density).toInt()
        val pad = (8 * density).toInt()
        val container = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = 999f
                setColor(0xC0000000.toInt())
            }
            setPadding(pad, pad, pad, pad)
        }
        val pb = android.widget.ProgressBar(context).apply {
            // indeterminate 默认转圈
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(0xFFFFFFFF.toInt())
        }
        val pbLp = FrameLayout.LayoutParams(size, size)
        container.addView(pb, pbLp)

        val params = newLayoutParams().apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (24 * density).toInt()
        }
        return runCatching {
            wm.addView(container, params)
            loadingView = container
        }.onFailure {
            Timber.w(it, "Failed to show loading overlay")
        }.isSuccess
    }

    /** 关闭 loading 圈。captureOnce 失败 / 帧差跳过等"没有译文要显示"的路径里调用，避免一直转圈。 */
    fun dismissLoading() {
        loadingView?.let { runCatching { wm.removeView(it) } }
        loadingView = null
    }

    private fun clearLoading() = dismissLoading()

    /**
     * 错误悬浮提示。国产 ROM（HyperOS / MIUI）对后台 Service 的 Toast 会静默丢弃，
     * 用户只看到 loading 圈转一下就消失，必须翻日志才知道失败原因。
     * 这里用 [TYPE_APPLICATION_OVERLAY] 悬浮窗显示一段红底文字，自动定时关闭；
     * 与 [showLoadingHint] 同链路，全屏游戏沉浸模式下也能可靠显示。
     */
    fun showErrorHint(message: String, durationMs: Long = 4500L) {
        runCatching { errorView?.let { wm.removeView(it) } }
        errorView = null

        val density = context.resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (12 * density).toInt()
        val maxW = (context.resources.displayMetrics.widthPixels * 0.92f).toInt()

        val tv = TextView(context).apply {
            text = message
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 4
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = maxW
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = 12f
                setColor(0xF0B71C1C.toInt())
            }
            setPadding(padH, padV, padH, padV)
            addView(tv)
        }

        val params = newLayoutParams().apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            // 屏幕下方 1/4 处，避开 loading 圈（顶部）与导航栏
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (96 * density).toInt()
        }
        runCatching { wm.addView(container, params) }
        errorView = container

        // 用户点击立即关闭
        container.setOnClickListener {
            if (errorView === container) {
                runCatching { wm.removeView(container) }
                errorView = null
            }
        }
        // 定时自动关闭
        container.postDelayed({
            if (errorView === container) {
                runCatching { wm.removeView(container) }
                errorView = null
            }
        }, durationMs)
    }

    fun dismissError() {
        errorView?.let { runCatching { wm.removeView(it) } }
        errorView = null
    }

    /**
     * 循环模式启动倒计时圆圈。屏幕正中显示灰底白字大圆圈（3 → 2 → 1），圆下方一行小字提示。
     *
     * **关键约束**：MediaProjection 会把所有 system overlay 一起截到画面里——若倒计时圆圈
     * 还在屏幕上时执行 `captureOnce()`，OCR 会把"3 自动翻译开启中"这类文字翻译出来贴回屏幕。
     * 所以 [onFinish] 必须在 `wm.removeView` **之后** + 一个小的 VSYNC 缓冲后才回调，调用方
     * 在 `onFinish` 里启动第一次截屏即可保证画面干净。
     *
     * 重复调用会先取消上一个倒计时。
     */
    fun showStartCountdown(seconds: Int = 3, hintText: String, onFinish: () -> Unit) {
        cancelStartCountdown()

        val density = context.resources.displayMetrics.density
        val circleSize = (140 * density).toInt()
        val gapDp = (12 * density).toInt()

        val countText = TextView(context).apply {
            text = seconds.toString()
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val circle = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE6303030.toInt())
            }
            addView(
                countText,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        val hintTv = TextView(context).apply {
            text = hintText
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        container.addView(circle, LinearLayout.LayoutParams(circleSize, circleSize))
        container.addView(
            hintTv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = gapDp }
        )

        val params = newLayoutParams().apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.CENTER
        }
        runCatching { wm.addView(container, params) }
        countdownView = container

        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        fun tick(left: Int) {
            if (countdownView !== container) return // 已被 cancelStartCountdown
            if (left <= 0) {
                runCatching { wm.removeView(container) }
                if (countdownView === container) countdownView = null
                // 给 WindowManager ~3 帧时间让圆圈真正从屏幕消失，再放调用方进 captureOnce
                handler.postDelayed({ onFinish() }, 80L)
                return
            }
            countText.text = left.toString()
            handler.postDelayed({ tick(left - 1) }, 1000L)
        }
        tick(seconds)
    }

    /** 倒计时未结束时调用：移除圆圈，**不** 触发 onFinish（适合「用户中途又切回 OFF」的场景）。 */
    fun cancelStartCountdown() {
        countdownView?.let { runCatching { wm.removeView(it) } }
        countdownView = null
    }

    /**
     * 中性悬浮提示，跟 [showErrorHint] 同链路但深灰底色，用于循环开 / 关等非错误反馈。
     * 国产 ROM 对后台 Service 的 [android.widget.Toast.makeText] 会静默丢弃，这里用悬浮窗替代。
     */
    fun showInfoHint(message: String, durationMs: Long = 1800L, maxLines: Int = 2) {
        runCatching { errorView?.let { wm.removeView(it) } }
        errorView = null

        val density = context.resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (10 * density).toInt()
        val maxW = (context.resources.displayMetrics.widthPixels * 0.92f).toInt()

        val tv = TextView(context).apply {
            text = message
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            this.maxLines = maxLines.coerceAtLeast(1)
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = maxW
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = 12f
                setColor(0xE6303030.toInt()) // 深灰半透明（区别于 error 的红色）
            }
            setPadding(padH, padV, padH, padV)
            addView(tv)
        }

        val params = newLayoutParams().apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (96 * density).toInt()
        }
        runCatching { wm.addView(container, params) }
        errorView = container

        container.setOnClickListener {
            if (errorView === container) {
                runCatching { wm.removeView(container) }
                errorView = null
            }
        }
        container.postDelayed({
            if (errorView === container) {
                runCatching { wm.removeView(container) }
                errorView = null
            }
        }, durationMs)
    }

    /**
     * 悬浮窗口模式（[com.gameocr.app.data.RenderMode.FLOATING_WINDOW]）：一次性整批渲染。
     * 批模式翻译（如 DeepL）走这条；流模式走 [prepareFloatingWindow] + [updateFloatingWindowText]。
     */
    fun showFullScreen(pairs: List<Pair<String, String>>) {
        floatingSpeechRecordIds = null
        floatingSpeechSourceOnly = false
        clearBlockResults()
        if (pairs.isEmpty()) {
            clearFloatingWindow()
            return
        }
        floatingStreamingUpdateCounts.clear()
        floatingPendingIndexes.clear()
        VerticalDiagnosticLog.i("overlay showFullScreen pairs=${pairs.size} textSizeSp=${floatingAppearance.textSizeSp} mode=$floatingWindowContentMode")
        pairs.forEachIndexed { index, (src, dst) ->
            VerticalDiagnosticLog.i(
                "overlay showFullScreen #${index + 1} src=${src.toDiagText()} dst=${dst.toDiagText()}"
            )
        }
        lastFloatingPairs = pairs.toMutableList()
        lastFloatingStreaming = false
        showFloatingTranslationContent(pairs, streaming = false)
    }

    /**
     * 流式翻译启动：先把所有原文铺到窗口里，每段译文用占位 "…"，等 [updateFloatingWindowText]
     * 逐段填入。等价于 [showBlocks] 之于 BLOCKS 模式，但内容渲染在悬浮窗里。
     */
    fun prepareFloatingWindow(sources: List<String>) {
        floatingSpeechRecordIds = null
        floatingSpeechSourceOnly = false
        clearBlockResults()
        if (sources.isEmpty()) {
            clearFloatingWindow()
            return
        }
        floatingStreamingUpdateCounts.clear()
        floatingPendingIndexes.clear()
        floatingPendingIndexes.addAll(sources.indices)
        VerticalDiagnosticLog.i("overlay prepareFloatingWindow sources=${sources.size} textSizeSp=${floatingAppearance.textSizeSp} mode=$floatingWindowContentMode")
        sources.forEachIndexed { index, source ->
            VerticalDiagnosticLog.i("overlay prepareFloatingWindow #${index + 1} src=${source.toDiagText()}")
        }
        val placeholder = sources.map { it to "…" }
        lastFloatingPairs = placeholder.toMutableList()
        lastFloatingStreaming = true
        showFloatingTranslationContent(placeholder, streaming = true)
    }

    private fun showFloatingTranslationContent(pairs: List<Pair<String, String>>, streaming: Boolean) {
        floatingWindowAutoHidden = false
        floatingWindow.applySettings()
        val content = buildFloatingContent(pairs, streaming)
        if (floatingWindow.isShown()) {
            floatingWindow.setContent(content)
        } else {
            floatingWindow.show(content, onDismiss = ::handleFloatingWindowUserDismiss)
        }
        val shown = floatingWindow.isShown()
        floatingWindowIdleTimer.setVisible(shown)
        if (shown) raisePerformanceOverlayAboveTranslation()
    }

    /** 流式：更新第 [index] 段译文。需先调过 [prepareFloatingWindow]。 */
    internal fun updateFloatingWindowText(
        index: Int,
        text: String,
        phase: AdaptiveTextLayoutPhase = AdaptiveTextLayoutPhase.FINAL,
        isTranslation: Boolean = true,
    ) {
        val pairs = lastFloatingPairs ?: return
        val previous = pairs.getOrNull(index) ?: return
        pairs[index] = previous.first to text
        val hasTranslation = isTranslation && text.isNotBlank()
        if (floatingWindowAutoHidden) {
            if (!hasTranslation) {
                if (phase == AdaptiveTextLayoutPhase.FINAL) {
                    floatingPendingIndexes.remove(index)
                    if (floatingPendingIndexes.isEmpty()) clearFloatingWindow()
                }
                return
            }
            showFloatingTranslationContent(pairs, streaming = lastFloatingStreaming)
        }
        if (hasTranslation) floatingWindowIdleTimer.onActivity()
        if (phase == AdaptiveTextLayoutPhase.STREAMING) {
            floatingStreamingUpdateCounts[index] = (floatingStreamingUpdateCounts[index] ?: 0) + 1
            val target = floatingContentView ?: return
            val coalescer = floatingFrameUpdateCoalescers.getOrPut(index) {
                LatestFrameUpdateCoalescer(
                    scheduleFrame = { target.postOnAnimation(it) },
                    publish = { update -> applyFloatingWindowText(index, update) },
                )
            }
            coalescer.submit(PendingOverlayTextUpdate(text, phase))
            return
        }
        val streamingUpdates = floatingStreamingUpdateCounts.remove(index) ?: 0
        floatingPendingIndexes.remove(index)
        val coalescer = floatingFrameUpdateCoalescers.remove(index)
        coalescer?.discardPending()
        val stats = coalescer?.stats() ?: FrameUpdateStats(0, 0)
        VerticalDiagnosticLog.i(
            "overlay updateFloatingWindowText block#${index + 1} phase=${phase.name} " +
                "streamingUpdates=$streamingUpdates renderedUpdates=${stats.published} " +
                "coalescedUpdates=${stats.coalesced} " + text.toDiagText()
        )
        applyFloatingWindowText(index, PendingOverlayTextUpdate(text, phase))
    }

    /** 仅悬浮窗口模式有效：是否当前可见。 */
    fun isFloatingWindowShown(): Boolean = floatingWindow.isShown()

    /** 当前悬浮窗口在屏幕坐标系中的边界；用于循环截图后遮蔽自身内容。 */
    fun currentFloatingWindowBounds(): android.graphics.Rect? = floatingWindow.currentBounds()

    /** 循环截图前临时停止/恢复悬浮窗口绘制，不销毁常驻窗口及其内容。 */
    fun setFloatingWindowHiddenForCapture(hidden: Boolean): Boolean =
        floatingWindow.setHiddenForCapture(hidden)

    /** Read-only: observing the source must never toggle the displayed translation. */
    internal fun observationExclusionRects(): List<Rect> = buildList {
        // The host covers the display but is transparent between text/repair patches.
        // Exclude its actual children, never the full-screen transparent host.
        (blocksView as? FrameLayout)?.let { root ->
            for (i in 0 until root.childCount) root.getChildAt(i).observationBounds()?.let(::add)
        }
        listOfNotNull(loadingView, errorView, countdownView, performanceView).forEach { view ->
            view.observationBounds()?.let(::add)
        }
        addAll(floatingWindow.observationExclusionRects())
    }

    /**
     * 重新加载 DraggableOverlayWindow 字段：在 applyOverlayConfig 时由外部调用，确保
     * 已显示的窗口跟着主题 / contentMode 变化。
     */
    /**
     * **线程约束：必须在主线程调用**。内部会改 rootView.background / setContent，View 系统只
     * 接受主线程操作。调用方（CaptureService.applyOverlayConfig）记得 mainScope.launch 包一层。
     */
    fun syncFloatingWindowFromSettings(
        settings: Settings,
        syncLockedState: Boolean,
    ) {
        floatingWindow.applyFromSettings(settings, syncLockedState)
        floatingWindowIdleTimer.setTimeoutSeconds(settings.floatingWindowAutoCloseSeconds)
        // 配色 / 字号 / 内容模式变了 → 重建内容，让用户在 Settings 改完立即看到效果。
        // 不在显示中或者从没渲染过则不动。
        val pairs = lastFloatingPairs ?: return
        if (!floatingWindow.isShown()) return
        val content = buildFloatingContent(pairs, streaming = lastFloatingStreaming)
        floatingWindow.setContent(content)
        if (floatingSpeechRecordIds != null) followSpeechRecords(content)
    }

    /**
     * Speech records in the existing floating window, oldest first, with the current appearance
     * settings. While speech owns the window the text is replaced in place: the window follows
     * new records when the reader is at the bottom, and otherwise keeps the record being read at
     * the same height, including when a record above it receives its translation.
     */
    internal fun showSpeechRecords(records: List<com.gameocr.app.asr.SpeechDisplayRecord>) {
        if (records.isNotEmpty()) {
            floatingWindowIdleTimer.setVisible(false)
            floatingWindowAutoHidden = false
        }
        val sourceOnly = records.isNotEmpty() && records.all { it.transcriptionOnly }
        val pairs = records.map { it.source to it.translation }
        val ids = records.map { it.id }
        val target = floatingContentView
        val scroll = floatingWindow.contentScrollView()
        val previousIds = floatingSpeechRecordIds
        val previousPairs = lastFloatingPairs
        if (previousIds != null && previousPairs != null && target != null && scroll != null && floatingWindow.isShown()) {
            if (pairs.isEmpty()) {
                clearFloatingWindow()
                return
            }
            val anchor = captureSpeechAnchor(scroll, target, previousIds, previousPairs)
            lastFloatingPairs = pairs.toMutableList()
            floatingSpeechRecordIds = ids
            floatingSpeechSourceOnly = sourceOnly
            target.adaptiveTextLayoutPhase = AdaptiveTextLayoutPhase.FINAL
            target.text = buildFloatingWindowText(pairs)
            floatingWindow.refreshSelectableTextViews()
            if (anchor == null) followSpeechRecords(target) else restoreSpeechAnchor(scroll, target, ids, pairs, anchor)
            return
        }
        if (pairs.isEmpty()) return
        clearBlockResults()
        floatingStreamingUpdateCounts.clear()
        floatingPendingIndexes.clear()
        lastFloatingPairs = pairs.toMutableList()
        lastFloatingStreaming = false
        floatingSpeechRecordIds = ids
        floatingSpeechSourceOnly = sourceOnly
        floatingWindow.applySettings()
        val content = buildFloatingContent(pairs, streaming = false)
        if (floatingWindow.isShown()) {
            floatingWindow.setContent(content)
        } else {
            floatingWindow.show(content, onDismiss = ::handleFloatingWindowUserDismiss)
        }
        if (floatingWindow.isShown()) raisePerformanceOverlayAboveTranslation()
        followSpeechRecords(content)
    }

    private data class SpeechScrollAnchor(val recordId: Long, val offsetPx: Int)

    /** Null when the reader is at the bottom, meaning the window should follow new records. */
    private fun captureSpeechAnchor(
        scroll: android.widget.ScrollView,
        text: TextView,
        ids: List<Long>,
        pairs: List<Pair<String, String>>,
    ): SpeechScrollAnchor? {
        val contentHeight = scroll.getChildAt(0)?.height ?: return null
        val slop = (SPEECH_BOTTOM_SLOP_DP * context.resources.displayMetrics.density).toInt()
        if (SpeechScrollPolicy.isAtBottom(scroll.scrollY, scroll.height, contentHeight, slop)) return null
        val layout = text.layout ?: return null
        if (ids.isEmpty()) return null
        val yInText = (scroll.scrollY - text.top - text.totalPaddingTop).coerceAtLeast(0)
        val starts = floatingWindowPairStartOffsets(pairs, floatingWindowContentMode, floatingSpeechSourceOnly)
        val charOffset = layout.getLineStart(layout.getLineForVertical(yInText))
        val index = SpeechScrollPolicy.recordIndexAt(starts, charOffset).coerceIn(ids.indices)
        val recordTop = layout.getLineTop(layout.getLineForOffset(starts[index].coerceAtLeast(0)))
        return SpeechScrollAnchor(ids[index], yInText - recordTop)
    }

    /** Applied after the new text is laid out and before it is drawn, so nothing visibly jumps. */
    private fun restoreSpeechAnchor(
        scroll: android.widget.ScrollView,
        text: TextView,
        ids: List<Long>,
        pairs: List<Pair<String, String>>,
        anchor: SpeechScrollAnchor,
    ) {
        androidx.core.view.OneShotPreDrawListener.add(text) {
            val layout = text.layout ?: return@add
            val (index, offset) = SpeechScrollPolicy.resolveAnchor(ids, anchor.recordId, anchor.offsetPx) ?: return@add
            val start = floatingWindowPairStartOffsets(pairs, floatingWindowContentMode, floatingSpeechSourceOnly)[index].coerceAtLeast(0)
            val top = layout.getLineTop(layout.getLineForOffset(start))
            scroll.scrollTo(0, text.top + text.totalPaddingTop + top + offset)
        }
    }

    private fun followSpeechRecords(content: View) {
        val scroll = floatingWindow.contentScrollView() ?: return
        androidx.core.view.OneShotPreDrawListener.add(content) {
            val contentHeight = scroll.getChildAt(0)?.height ?: return@add
            scroll.scrollTo(0, (contentHeight - scroll.height).coerceAtLeast(0))
        }
    }

    /** 重置悬浮窗口位置/大小到默认（居中 + 默认尺寸）；UI 上的"恢复默认"按钮回调到这里。 */
    fun resetFloatingWindow() {
        floatingWindow.resetToDefault()
    }

    /** 屏幕方向变化时被 CaptureService.onConfigurationChanged 调用——按比例重算悬浮窗位置。 */
    fun onConfigurationChanged() {
        val dm = context.resources.displayMetrics
        VerticalDiagnosticLog.i(
            "${blocksDiagnosticId.toDiagPrefix()}overlay configurationChanged " +
                "screen=${dm.widthPixels}x${dm.heightPixels} activeBlocks=${blockViews.size}"
        )
        floatingWindow.onConfigurationChanged()
        translationSwitchView?.refreshTheme()
        keepPerformanceOverlayOnScreen()
    }

    /**
     * 构造悬浮窗口内容 View（不含外壳——外壳由 DraggableOverlayWindow 提供）。
     * 按 [floatingWindowContentMode] 分支：
     *  - SRC_AND_DST：每段「・原文」+「译文」上下两行
     *  - DST_ONLY：只显示译文，段间用分隔线
     */
    private fun buildFloatingContent(
        pairs: List<Pair<String, String>>,
        streaming: Boolean
    ): View {
        floatingFrameUpdateCoalescers.values.forEach { it.discardPending() }
        floatingFrameUpdateCoalescers.clear()
        val density = context.resources.displayMetrics.density
        val appearance = floatingAppearance
        val contentView = StyledTranslationTextView(context).apply {
            text = buildFloatingWindowText(pairs)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, appearance.textSizeSp.toFloat())
            setTextColor(themeFgColor(appearance.theme))
            applyOverlayTextStyle(appearance.textStyle, overlayTypeface)
            val padH = (16 * density).toInt()
            val padV = (12 * density).toInt()
            setPadding(padH, padV, padH, padV)
            adaptiveTextLayoutPhase = if (streaming) {
                AdaptiveTextLayoutPhase.STREAMING
            } else {
                AdaptiveTextLayoutPhase.FINAL
            }
        }
        floatingContentView = contentView
        floatingWindow.configureSelectableText(contentView,
            isContentSelectable = {
                hasSelectableFloatingWindowContent(
                    lastFloatingPairs ?: pairs,
                    floatingWindowContentMode,
                    sourceOnly = floatingSpeechSourceOnly,
                )
            },
            speechLabel = context.getString(R.string.word_card_speak_selection),
            selectionSpeechAction = {
                translationBlockSelectionSpeechAction?.onStart
            },
            correctionLabel = context.getString(R.string.translation_correction_action),
            selectionCorrectionAction = {
                val currentPairs = lastFloatingPairs ?: pairs.toMutableList()
                val index = floatingWindowTranslationIndexForSelection(
                    pairs = currentPairs,
                    mode = floatingWindowContentMode,
                    sourceOnly = floatingSpeechSourceOnly,
                    selectionStart = contentView.selectionStart,
                    selectionEnd = contentView.selectionEnd,
                )
                index?.let { pairIndex ->
                    currentPairs.getOrNull(pairIndex)
                        ?.takeIf {
                            isTranslationCorrectionActionAvailable(
                                isFinal = pairIndex !in floatingPendingIndexes,
                                source = it.first,
                                translation = it.second,
                            )
                        }
                        ?.let { (source, translation) ->
                            {
                                onTranslationCorrectionRequested(
                                    TranslationCorrectionRequest(source, translation)
                                )
                            }
                        }
                }
            },
        )
        configureFloatingEnglishWordTap(contentView)
        return contentView
    }

    @Suppress("ClickableViewAccessibility")
    private fun configureFloatingEnglishWordTap(textView: TextView) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
        var downX = 0f
        var downY = 0f
        var downAtMs = 0L
        var moved = false
        textView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    downAtMs = event.eventTime
                    moved = false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        moved = true
                    }
                }

                MotionEvent.ACTION_UP -> {
                    if (!dictionaryTapLookupEnabled) {
                        cancelFloatingWordLookup(dismissPreview = true)
                        return@setOnTouchListener false
                    }
                    val deliberateTap = !moved &&
                        event.eventTime - downAtMs < longPressTimeout &&
                        textView.selectionStart == textView.selectionEnd
                    if (deliberateTap) {
                        val hit = floatingWordHitAt(textView, event.x, event.y)
                        if (hit == null) {
                            cancelFloatingWordLookup(dismissPreview = true)
                        } else {
                            val anchor = floatingWordAnchor(textView, hit) ?: return@setOnTouchListener false
                            showFloatingWordHighlight(textView, hit)
                            startFloatingWordLookup(hit.word, anchor)
                        }
                    }
                }

                MotionEvent.ACTION_CANCEL -> moved = true
            }
            // Preserve TextView's native scrolling, selection and long-press action mode.
            false
        }
    }

    private fun floatingWordHitAt(
        textView: TextView,
        x: Float,
        y: Float,
    ): FloatingEnglishWordHit? {
        val layout = textView.layout ?: return null
        val localY = y - textView.totalPaddingTop + textView.scrollY
        if (localY < 0f || localY > layout.height.toFloat()) return null
        val line = layout.getLineForVertical(localY.toInt())
        val localX = x - textView.totalPaddingLeft + textView.scrollX
        val tolerance = 2f * context.resources.displayMetrics.density
        val lineLeft = minOf(layout.getLineLeft(line), layout.getLineRight(line)) - tolerance
        val lineRight = maxOf(layout.getLineLeft(line), layout.getLineRight(line)) + tolerance
        if (localX !in lineLeft..lineRight) return null
        val offset = textView.getOffsetForPosition(x, y)
        return floatingEnglishWordAt(textView.text, offset)
    }

    private fun floatingWordAnchor(
        textView: TextView,
        hit: FloatingEnglishWordHit,
    ): Rect? {
        val layout = textView.layout ?: return null
        val line = layout.getLineForOffset(hit.start.coerceIn(0, textView.text.length))
        val start = maxOf(hit.start, layout.getLineStart(line))
        val end = minOf(hit.end, layout.getLineEnd(line))
        if (start >= end) return null
        val startX = layout.getPrimaryHorizontal(start)
        val endX = layout.getPrimaryHorizontal(end)
        val location = IntArray(2)
        textView.getLocationInWindow(location)
        val contentLeft = location[0] + textView.totalPaddingLeft - textView.scrollX
        val contentTop = location[1] + textView.totalPaddingTop - textView.scrollY
        return Rect(
            contentLeft + minOf(startX, endX).toInt(),
            contentTop + layout.getLineTop(line),
            contentLeft + maxOf(startX, endX).toInt(),
            contentTop + layout.getLineBottom(line),
        )
    }

    private fun startFloatingWordLookup(word: String, anchorInWindow: Rect) {
        cancelFloatingWordLookup(dismissPreview = false)
        val requestId = ++floatingWordRequestId
        showFloatingWordPreview(
            anchorInWindow = anchorInWindow,
            outcome = FloatingWordLookupOutcome(word, null, null, null),
            loading = true,
        )
        floatingWordLookupJob = ioScope.launch {
            val outcome = try {
                onFloatingWordLookupRequested(word)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                FloatingWordLookupOutcome(word, null, null, error)
            }
            withContext(Dispatchers.Main.immediate) {
                if (requestId != floatingWordRequestId || !floatingWindow.isShown()) return@withContext
                showFloatingWordPreview(anchorInWindow, outcome, loading = false)
            }
        }
    }

    private fun showFloatingWordHighlight(
        textView: TextView,
        hit: FloatingEnglishWordHit,
    ) {
        clearFloatingWordHighlight()
        val spannable = (textView.text as? Spannable) ?: SpannableStringBuilder(textView.text).also {
            textView.text = it
        }
        val start = hit.start.coerceIn(0, spannable.length)
        val end = hit.end.coerceIn(start, spannable.length)
        if (start == end) return
        val accent = TRANSLATION_ACTION_ACCENT_COLOR
        val span = BackgroundColorSpan(translationActionMarkerColor(accent))
        spannable.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        floatingWordHighlight = FloatingWordHighlight(textView, spannable, span)
    }

    private fun clearFloatingWordHighlight() {
        val highlight = floatingWordHighlight ?: return
        floatingWordHighlight = null
        highlight.text.removeSpan(highlight.span)
        highlight.textView.invalidate()
    }

    private fun showFloatingWordPreview(
        anchorInWindow: Rect,
        outcome: FloatingWordLookupOutcome,
        loading: Boolean,
    ) {
        val preview = floatingWordPreviewContent(
            word = outcome.word,
            translation = outcome.translation,
            wordResult = outcome.wordResult,
            loading = loading,
            failed = outcome.error != null,
            loadingLabel = context.getString(R.string.word_card_loading),
            failedLabel = context.getString(R.string.floating_word_lookup_failed),
            notFoundLabel = context.getString(R.string.floating_word_lookup_not_found),
        )
        val speech = floatingWordSpeechAction
        floatingWindow.showWordPreview(
            anchorInWindow = anchorInWindow,
            content = preview,
            onSpeak = speech?.let { { it.onToggle(outcome.word) } },
            onOpenDetails = outcome.takeIf {
                shouldShowFloatingWordDetailsAction(
                    loading = loading,
                    hasDetails = it.hasDetails,
                )
            }?.let {
                { onFloatingWordDetailsRequested(it) }
            },
            textSizeSp = floatingAppearance.textSizeSp.toFloat(),
            textStyle = floatingAppearance.textStyle,
            typeface = overlayTypeface,
            accentColor = TRANSLATION_ACTION_ACCENT_COLOR,
            onPreviewDismissed = ::clearFloatingWordHighlight,
        )
    }

    private fun cancelFloatingWordLookup(dismissPreview: Boolean) {
        floatingWordRequestId += 1L
        floatingWordLookupJob?.cancel()
        floatingWordLookupJob = null
        if (dismissPreview) {
            floatingWindow.dismissWordPreview()
            clearFloatingWordHighlight()
        }
    }

    private fun buildFloatingWindowText(pairs: List<Pair<String, String>>): CharSequence {
        return styledFloatingWindowText(
            pairs = pairs,
            mode = floatingWindowContentMode,
            textSizeSp = floatingAppearance.textSizeSp.toFloat(),
            foregroundColor = themeFgColor(floatingAppearance.theme),
            mutedColor = themeFgMutedColor(floatingAppearance.theme),
            sourceOnly = floatingSpeechSourceOnly,
        )
    }

    private fun DraggableOverlayWindow.applySettings() {
        theme = floatingAppearance.theme
        alpha = floatingAppearance.alpha
        customBg = this@OverlayManager.customBg
        customFg = this@OverlayManager.customFg
        customBorder = this@OverlayManager.customBorder
        customBorderWidthDp = this@OverlayManager.customBorderWidthDp
    }

    internal fun showBlocks(
        blocks: List<Pair<TextBlock, String>>,
        orientation: TextOrientation = TextOrientation.HORIZONTAL_LTR,
        diagnosticId: Long? = null,
        adaptiveStyles: List<AdaptiveOverlayStyle> = emptyList(),
        followBlockOrientations: Boolean = false,
        pixelMaskPatchPipelineEnabled: Boolean = false,
        recognizedSourcePending: Boolean = false,
        bubbleZoomFrame: BubbleZoomFrame? = null,
        perfTrace: OcrPerfTrace? = null,
    ) {
        perfTrace.measure("display.waiting.clearPrevious") {
            clearBlockResults()
            if (bitmapTargetSize == null) clearFloatingWindow()
        }
        if (blocks.isEmpty()) return
        blocksDiagnosticId = diagnosticId
        if (ocrDebugRedBoxActive) {
            showOcrDebugBlocks(blocks, diagnosticId)
            return
        }
        val diagPrefix = diagnosticId.toDiagPrefix()

        val root = if (bubbleZoomFrame != null && bitmapTargetSize == null) {
            BubbleZoomLayout(context, bubbleZoomFrame)
        } else {
            FrameLayout(context)
        }
        root.apply {
            this.alpha = if (overlayStyleMode == OverlayStyleMode.ADAPTIVE) 1f else this@OverlayManager.alpha
        }
        val dm = context.resources.displayMetrics
        val physicalSize = physicalDisplaySize(context)
        val screenW = bitmapTargetSize?.width ?: physicalSize.width
        val screenH = bitmapTargetSize?.height ?: physicalSize.height
        val interactionPlan = translationBlockInteractionPlan(
            translationBlockInteractionMode,
        )
        val defaultIsVertical = orientation == TextOrientation.VERTICAL_RTL ||
            orientation == TextOrientation.VERTICAL_LTR
        val defaultLeftToRight = orientation == TextOrientation.VERTICAL_LTR
        VerticalDiagnosticLog.i(
            "${diagPrefix}overlay showBlocks count=${blocks.size} orientation=$orientation vertical=$defaultIsVertical " +
                "leftToRight=$defaultLeftToRight followBlockOrientations=$followBlockOrientations " +
                "screen=${screenW}x${screenH} resources=${dm.widthPixels}x${dm.heightPixels} " +
                "textSizeSp=$textSizeSp " +
                "alpha=$alpha placement=$placement offset=(${offsetX},${offsetY}) " +
                "regionOffset=(${regionOffset.x},${regionOffset.y}) allowWrap=$allowWrap " +
                "avoidCollision=$avoidCollision theme=$theme styleMode=$overlayStyleMode"
        )
        // 估算每行像素高度（行间距系数 1.3，跟 setLineSpacing 一致）
        val lineHeightPx = (
            textSizeSp * dm.density * 1.3f * overlayTextStyle.lineSpacingMultiplier
        ).toInt().coerceAtLeast(16)
        val verticalTextPaddingHorizontalPx = 8
        val verticalMinReadableSlotWidthPx = (
            ceil(
                TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_SP,
                    textSizeSp.toFloat(),
                    dm
                ) * 1.15f
            ).toInt() + verticalTextPaddingHorizontalPx * 2
        ).coerceAtLeast(1)

        // 所有 bounding box 一份用于碰撞检测（不影响 blocks 原始顺序，流式 updateBlockText 仍按 idx 找）
        val allBoxes = blocks.map { it.first.boundingBox }
        val allOverlayRects = allBoxes.map {
            OverlayIntRect(
                left = it.left + regionOffset.x + offsetX,
                top = it.top + regionOffset.y + offsetY,
                right = it.right + regionOffset.x + offsetX,
                bottom = it.bottom + regionOffset.y + offsetY
            )
        }.toMutableList()
        val sourceEraseLayers = mutableListOf<Drawable>()

        blocks.forEachIndexed { idx, (block, dst) ->
            val blockStartedNs = if (perfTrace == null) 0L else OcrPerfTrace.now()
            val b: Rect = block.boundingBox
            val presentationRotation = ((block.presentationRotationDegrees % 360) + 360) % 360
            val presentationQuarterTurn = presentationRotation == 90 || presentationRotation == 270
            val blockOrientation = resolveOverlayBlockOrientation(
                pageOrientation = orientation,
                blockOrientation = block.layoutOrientation,
                followRecognition = followBlockOrientations,
            )
            val isVertical = blockOrientation == TextOrientation.VERTICAL_RTL ||
                blockOrientation == TextOrientation.VERTICAL_LTR
            val leftToRight = blockOrientation == TextOrientation.VERTICAL_LTR
            val adaptiveStyle = if (overlayStyleMode == OverlayStyleMode.ADAPTIVE) {
                adaptiveStyles.getOrNull(idx)
            } else {
                null
            }
            val blockTextSizeSp = adaptiveStyle?.maxTextSizeSp ?: textSizeSp.toFloat()
            // Only a verified bubble mask may supply more space in the manga pipeline.
            // Ordinary adaptive labels can still expand into free screen space.
            val constrainAdaptiveBounds = adaptiveStyle != null && pixelMaskPatchPipelineEnabled
            val wrapBlockText = allowWrap || constrainAdaptiveBounds
            val blockForeground = adaptiveStyle?.foregroundColor ?: themeFgColor()
            val adaptiveRenderPlan = when {
                overlayStyleMode == OverlayStyleMode.ADAPTIVE && pixelMaskPatchPipelineEnabled ->
                    AdaptiveRegionRenderPolicy.resolve(
                        granularity = block.regionGranularity,
                        foregroundColor = blockForeground,
                        pixelMaskPatchPipelineEnabled = true,
                    )
                adaptiveStyle != null -> AdaptiveRegionRenderPolicy.resolve(
                    granularity = block.regionGranularity,
                    foregroundColor = blockForeground,
                    pixelMaskPatchPipelineEnabled = false,
                )
                else -> null
            }
            val blockTextStyle = adaptiveRenderPlan?.textStyle ?: overlayTextStyle
            val blockBackground: Drawable? = when (adaptiveRenderPlan?.backgroundMode) {
                AdaptiveRegionBackgroundMode.ERASE_SOURCE -> {
                    val original = allOverlayRects[idx]
                    val eraseRects = translationSourceEraseRects(
                        block = original,
                        sourceBoxes = block.sourceBoxes.map { source ->
                            OverlayIntRect(
                                source.left + regionOffset.x + offsetX, source.top + regionOffset.y + offsetY,
                                source.right + regionOffset.x + offsetX, source.bottom + regionOffset.y + offsetY,
                            )
                        },
                        neighbors = allOverlayRects.filterIndexed { other, _ -> other != idx },
                        screenWidth = screenW,
                        screenHeight = screenH,
                    )
                    sourceEraseLayers += AdaptiveEraseDrawable(requireNotNull(adaptiveStyle).backgroundColor, eraseRects)
                    VerticalDiagnosticLog.i("${diagPrefix}adaptive erase block#${idx + 1} anchor=source-screen rects=$eraseRects")
                    null
                }
                AdaptiveRegionBackgroundMode.TRANSPARENT -> null
                null -> themeBg()
            }
            if (adaptiveStyle != null && pixelMaskPatchPipelineEnabled) {
                blockPixelMaskFallbackBackgrounds[idx] = adaptiveFallbackBg(adaptiveStyle, block)
            }
            blockContents[idx] = TranslationBlockContent(block.text, dst)
            val baseLeft = (b.left + regionOffset.x + offsetX).coerceAtLeast(0)
            val overlayRect = allOverlayRects[idx]
            val rotatedLayout = if (presentationRotation != 0) {
                OverlayPresentationGeometry.layout(overlayRect, presentationRotation)
            } else null
            val origW = (b.right - b.left).coerceAtLeast(0)
            val origH = (b.bottom - b.top).coerceAtLeast(0)
            val logicalW = if (presentationQuarterTurn) origH else origW
            val logicalH = if (presentationQuarterTurn) origW else origH
            val sourceOrientation = block.layoutOrientation?.takeUnless { it == TextOrientation.UNKNOWN }
                ?: inferSourceLayoutOrientation(
                    sourceBoxes = block.sourceBoxes.map { source ->
                        if (presentationQuarterTurn) IntRect(0, 0, source.height(), source.width())
                        else IntRect(0, 0, source.width(), source.height())
                    },
                    blockBounds = IntRect(0, 0, logicalW, logicalH),
                    ambiguousFallback = TextOrientation.HORIZONTAL_LTR,
                )
            val sourceIsVertical = sourceOrientation == TextOrientation.VERTICAL_RTL ||
                sourceOrientation == TextOrientation.VERTICAL_LTR
            val sourceGlyphHeightPx = translationSourceGlyphHeight(
                block.sourceBoxes.map { source ->
                    if (sourceIsVertical != presentationQuarterTurn) source.width() else source.height()
                },
                if (sourceIsVertical) logicalW else logicalH,
                sourceGlyphCount = if (constrainAdaptiveBounds && sourceIsVertical)
                    block.text.codePoints().filter { !Character.isWhitespace(it) }.count().toInt() else 0,
                sourceLineLengthsPx = if (constrainAdaptiveBounds && sourceIsVertical) block.sourceBoxes.map {
                    if (presentationQuarterTurn) it.width() else it.height()
                }.ifEmpty { listOf(logicalH) } else emptyList(),
                maximumHeightPx = if (constrainAdaptiveBounds)
                    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, ADAPTIVE_MAX_TEXT_SIZE_SP.toFloat(), dm)
                else Float.POSITIVE_INFINITY,
            )
            val adaptiveSize = adaptiveStyle?.let { adaptiveOverlaySize(logicalW, logicalH) }
            VerticalDiagnosticLog.i(
                "${diagPrefix}overlay block#${idx + 1} pageOrientation=$orientation " +
                    "blockOrientation=$blockOrientation box=${b.toDiagString()} " +
                    "screenBox=${overlayRect.toDiagString()} orig=${origW}x${origH} " +
                    "src=${block.text.toDiagText()} dst=${dst.toDiagText()} " +
                    (adaptiveStyle?.let {
                        val estimate = it.textSizeEstimate
                        "adaptiveBg=#${it.backgroundColor.toUInt().toString(16)} " +
                            "adaptiveFg=#${it.foregroundColor.toUInt().toString(16)} " +
                            "adaptiveMaxSp=${String.format(java.util.Locale.US, "%.1f", it.maxTextSizeSp)} " +
                            "textSizeSource=${estimate.source.name} " +
                            "sourceMedianPx=${estimate.sourceLineMedianPx?.let { value ->
                                String.format(java.util.Locale.US, "%.1f", value)
                            } ?: "none"} " +
                            "glyphs=${estimate.sourceGlyphCount} " +
                            "scaledDensity=${String.format(java.util.Locale.US, "%.2f", estimate.scaledDensity)} " +
                            "sourceBoxes=${block.sourceBoxes.size} " +
                            "regionGranularity=${block.regionGranularity.name} " +
                            "pixelMaskPipeline=$pixelMaskPatchPipelineEnabled " +
                            "renderBackground=${adaptiveRenderPlan?.backgroundMode?.name} " +
                            "eraseMode=${when (adaptiveRenderPlan?.backgroundMode) {
                                AdaptiveRegionBackgroundMode.TRANSPARENT -> "none"
                                else -> if (block.sourceBoxes.isEmpty()) "full" else "source_boxes"
                            }} " +
                            "exactSize=${adaptiveSize?.width}x${adaptiveSize?.height} " +
                            "confidence=${String.format(java.util.Locale.US, "%.2f", it.confidence)} " +
                            "fallback=${it.fallbackReason.name}"
                    } ?: "adaptive=none")
            )

            // 四方向碰撞检测：用矩形相交判断"水平重叠"，比"中心距离 < origW"准得多
            // （短原文 + 长译文的场景，中心距离误判会漏掉下方实际相撞的 box）。
            val verticalTolerance = (origH * 1.5).toInt().coerceAtLeast(30)

            // 右邻：同一行内（top 接近）、左边比本块右
            val rightNeighborLeft = if (avoidCollision) {
                allBoxes.asSequence()
                    .filter { it !== b }
                    .filter { kotlin.math.abs(it.top - b.top) <= verticalTolerance }
                    .filter { it.left > b.right - 10 }
                    .minOfOrNull { it.left }
                    ?: screenW
            } else screenW

            val collisionMaxW = (rightNeighborLeft + regionOffset.x + offsetX - baseLeft - 8)
                .coerceAtLeast(origW.coerceAtLeast(120))
            val finalMaxW = minOf(collisionMaxW, screenW - baseLeft - 8).coerceAtLeast(120)

            // 译文展开后的水平范围（OCR 坐标系，取 finalMaxW 作为上限，保守估算最坏情况）
            val textRightOcr = (baseLeft + finalMaxW - regionOffset.x - offsetX).coerceAtMost(screenW)
            val textLeftOcr = b.left  // 译文起点对齐原文左边

            val baseTop = when (placement) {
                OverlayPlacement.BELOW -> b.bottom + regionOffset.y + 2 + offsetY
                OverlayPlacement.OVERLAP -> b.top + regionOffset.y + offsetY
                OverlayPlacement.ABOVE -> b.top + regionOffset.y - (textSizeSp * 3).toInt() - 4 + offsetY
            }
            val resolvedBaseTop = adaptiveSize?.let { b.top + regionOffset.y + offsetY } ?: baseTop

            // 下邻：水平有矩形相交 + top 在本块下方。比"中心距离"准。
            val belowNeighborTop = if (avoidCollision) {
                allBoxes.asSequence()
                    .filter { it !== b }
                    .filter { it.right > textLeftOcr && it.left < textRightOcr }  // 水平 overlap
                    .filter { it.top > b.bottom - 4 }
                    .minOfOrNull { it.top }
                    ?: screenH
            } else screenH

            val overlayGapPx = (8 * dm.density).toInt().coerceAtLeast(8)
            val belowBoundaryScreen = if (belowNeighborTop >= screenH) {
                screenH
            } else {
                belowNeighborTop + regionOffset.y + offsetY
            }
            val aboveBoundaryScreen = if (avoidCollision) {
                allBoxes.asSequence().filter { it !== b }
                    .filter { it.right > b.left && it.left < b.right && it.bottom <= b.top }
                    .maxOfOrNull { it.bottom + regionOffset.y + offsetY + overlayGapPx } ?: 0
            } else 0
            val horizontalAvailableHeightPx = when (placement) {
                OverlayPlacement.ABOVE -> {
                    b.top + regionOffset.y + offsetY - resolvedBaseTop - overlayGapPx
                }
                OverlayPlacement.BELOW,
                OverlayPlacement.OVERLAP -> belowBoundaryScreen - resolvedBaseTop - overlayGapPx
            }.coerceAtLeast(lineHeightPx)

            var verticalSlotForLayout: VerticalOverlaySlot? = null
            var verticalHeightForLayout = FrameLayout.LayoutParams.WRAP_CONTENT
            val view: View = if (isVertical) {
                val slot = adaptiveSize?.let {
                    val left = overlayRect.left.coerceIn(0, screenW - 1)
                    val right = overlayRect.right.coerceIn(left + 1, screenW)
                    VerticalOverlaySlot(left = left, right = right)
                } ?: verticalOverlaySlot(
                    rect = overlayRect,
                    allRects = allOverlayRects,
                    screenWidth = screenW,
                    rightToLeft = !leftToRight,
                    minGapPx = (8 * dm.density).toInt().coerceAtLeast(8),
                    minReadableWidthPx = verticalMinReadableSlotWidthPx
                )
                val verticalHeightPx = adaptiveSize?.height ?: origH
                    .coerceAtLeast(lineHeightPx * 2 + 8)
                    .coerceAtLeast(1)
                verticalSlotForLayout = slot
                verticalHeightForLayout = verticalHeightPx
                Timber.tag("Overlay").i(
                    "vertical block #%d box=(%d,%d,%d,%d) slot=(%d,%d) slotW=%d minW=%d h=%d",
                    idx + 1,
                    overlayRect.left,
                    overlayRect.top,
                    overlayRect.right,
                    overlayRect.bottom,
                    slot.left,
                    slot.right,
                    slot.width,
                    verticalMinReadableSlotWidthPx,
                    verticalHeightPx
                )
                VerticalDiagnosticLog.i(
                    "${diagPrefix}overlay vertical block#${idx + 1} slot=${slot.toDiagString()} " +
                        "slotW=${slot.width} minW=$verticalMinReadableSlotWidthPx " +
                        "height=$verticalHeightPx leftToRight=$leftToRight " +
                        "normalizedDst=${normalizeVerticalOverlayText(dst).toDiagText()}"
                )
                // 竖排（tategaki）走 VerticalTextView：逐字纵向画，列从右往左换。
                // 强制 OVERLAP 语义——竖排里 BELOW/ABOVE 没意义（日漫气泡是固定的，译文
                // 覆盖原文位置）；用户即使选了 BELOW/ABOVE，竖排也按 OVERLAP 处理。
                VerticalTextView(context).apply verticalView@ {
                    this.text = dst
                    this.leftToRight = leftToRight
                    this.typeface = overlayTypeface
                    applyTextStyle(blockTextStyle)
                    this.background = blockBackground
                    setTextColor(blockForeground)
                    setTextSizeSp(blockTextSizeSp)
                    if (adaptiveStyle != null) {
                        minimumReadableTextSizeSp = ADAPTIVE_MIN_TEXT_SIZE_SP.toFloat()
                        minimumReadableTextSizeRatio = 0f
                        adaptiveTextFitEnabled = true
                        adaptiveBoundsConstrained = constrainAdaptiveBounds
                        adaptiveMaximumTextSizeSp = ADAPTIVE_MAX_TEXT_SIZE_SP.toFloat()
                        adaptiveSourceGlyphHeightPx = sourceGlyphHeightPx
                        adaptiveTextLayoutPhase = resolveInitialAdaptiveTextLayoutPhase(
                            text = dst,
                            requestedPhase = if (recognizedSourcePending) {
                                AdaptiveTextLayoutPhase.PLACEHOLDER
                            } else {
                                null
                            },
                        )
                        onAdaptiveTextFitResolved = { snapshot ->
                            val expanded = !constrainAdaptiveBounds && presentationRotation == 0 && expandAdaptiveVerticalViewport(
                                view = this@verticalView,
                                blockIndex = idx,
                                sourceRect = overlayRect,
                                allRects = allOverlayRects,
                                screenWidth = screenW,
                                rightToLeft = !leftToRight,
                                minGapPx = (8 * dm.density).toInt().coerceAtLeast(8),
                                snapshot = snapshot,
                                diagPrefix = diagPrefix,
                            )
                            if (!expanded) {
                                logAdaptiveVerticalTextSize(
                                    diagPrefix = diagPrefix,
                                    blockIndex = idx,
                                    style = adaptiveStyle,
                                    snapshot = snapshot,
                                )
                            }
                        }
                    }
                    // 竖排高度由 LayoutParams 固定到原文 box；Drawer 会按 boundsH 自动换列。
                    minimumHeight = verticalHeightPx
                    if (adaptiveStyle != null) {
                        setPadding(0, 0, 0, 0)
                    } else {
                        setPadding(verticalTextPaddingHorizontalPx, 4, verticalTextPaddingHorizontalPx, 4)
                    }
                }
            } else {
                val horizontalRightToLeft = blockOrientation == TextOrientation.HORIZONTAL_RTL
                StyledTranslationTextView(context).apply horizontalView@ {
                    perfTrace?.let { setLayoutPerfTrace(it, idx) }
                    this.horizontalRightToLeft = horizontalRightToLeft
                    reflowOcrParagraph = adaptiveStyle != null && wrapBlockText &&
                        reflowsHorizontalOcrParagraph(block.text, block.sourceBoxes.size)
                    val displayText = horizontalTranslationDisplayText(
                        dst, reflowOcrParagraph && !recognizedSourcePending,
                    )
                    if (reflowOcrParagraph && !recognizedSourcePending) {
                        VerticalDiagnosticLog.i(
                            "${diagPrefix}overlay horizontal paragraph block#${idx + 1} " +
                                "sourceLines=${block.sourceBoxes.size} display=${displayText.toDiagText()}",
                        )
                    }
                    text = if (horizontalRightToLeft) horizontalRtlDisplayText(displayText) else displayText
                    // RLO keeps logical paragraph order but lets Android reorder each wrapped line.
                    textDirection = if (horizontalRightToLeft) {
                        View.TEXT_DIRECTION_RTL
                    } else {
                        View.TEXT_DIRECTION_LTR
                    }
                    gravity = if (horizontalRightToLeft) {
                        Gravity.END
                    } else {
                        Gravity.START
                    }
                    background = blockBackground
                    setTextColor(blockForeground)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, blockTextSizeSp)
                    applyOverlayTextStyle(
                        style = blockTextStyle,
                        baseTypeface = overlayTypeface,
                        baseLineSpacingMultiplier = 1.05f
                    )
                    if (adaptiveStyle != null && wrapBlockText) {
                        if(constrainAdaptiveBounds) gravity = Gravity.CENTER
                        adaptiveTextFitEnabled = true
                        adaptiveBoundsConstrained = constrainAdaptiveBounds
                        adaptiveTextLayoutPhase = resolveInitialAdaptiveTextLayoutPhase(
                            text = dst,
                            requestedPhase = if (recognizedSourcePending) {
                                AdaptiveTextLayoutPhase.PLACEHOLDER
                            } else {
                                null
                            },
                        )
                        configureAdaptiveGlyphHeight(
                            sourceGlyphHeightPx,
                            (logicalH / sourceGlyphHeightPx).roundToInt().coerceAtLeast(1),
                        )
                        onAdaptiveTextLayoutResolved = { snapshot ->
                            val expanded = !constrainAdaptiveBounds && presentationRotation == 0 && expandAdaptiveHorizontalViewport(
                                view = this@horizontalView,
                                blockIndex = idx,
                                topPx = resolvedBaseTop.coerceAtLeast(0),
                                screenHeight = screenH,
                                lowerBoundaryPx = belowBoundaryScreen,
                                upperBoundaryPx = aboveBoundaryScreen,
                                sourceHeightPx = logicalH,
                                gapPx = overlayGapPx,
                                snapshot = snapshot,
                                diagPrefix = diagPrefix,
                                allRects = allOverlayRects,
                            )
                            if (!expanded) {
                                setAdaptiveOverflowScrolling(snapshot.overflow)
                                logAdaptiveHorizontalTextSize(
                                    diagPrefix = diagPrefix,
                                    blockIndex = idx,
                                    style = adaptiveStyle,
                                    snapshot = snapshot,
                                )
                            }
                        }
                    }
                    if (horizontalRightToLeft) {
                        gravity = (gravity and Gravity.VERTICAL_GRAVITY_MASK) or Gravity.END
                        textAlignment = View.TEXT_ALIGNMENT_GRAVITY
                    }
                    if (wrapBlockText) {
                        setSingleLine(false)
                        // Use the actual vertical slot. A fixed line cap leaves most of a tall
                        // merged OVERLAP box empty while TextView scrolls inside its first rows.
                        maxLines = horizontalOverlayMaxLines(
                            allowWrap = true,
                            adaptiveTextFitEnabled = adaptiveStyle != null,
                            availableHeightPx = horizontalAvailableHeightPx,
                            estimatedLineHeightPx = lineHeightPx,
                        )
                        ellipsize = null
                    } else {
                        // 强制单行模式：长译文不再显示"…"截断，改用 MARQUEE 跑马灯——文本超
                        // 出可视区域时自动横向滚动，能看到完整内容；短文本则像普通 TextView。
                        // marquee 需要 view 拿到 focus 或 isSelected=true 才会启动；overlay 窗
                        // 口拿不到 focus（我们设的 FLAG_NOT_FOCUSABLE），所以靠 isSelected。
                        setSingleLine(true)
                        maxLines = horizontalOverlayMaxLines(
                            allowWrap = false,
                            adaptiveTextFitEnabled = adaptiveStyle != null,
                            availableHeightPx = horizontalAvailableHeightPx,
                            estimatedLineHeightPx = lineHeightPx,
                        )
                        ellipsize = android.text.TextUtils.TruncateAt.MARQUEE
                        marqueeRepeatLimit = -1
                        isSelected = true
                        isFocusable = true
                        isFocusableInTouchMode = true
                    }
                    isHorizontalFadingEdgeEnabled = false
                    // 智能 maxWidth：受 (相邻块左边界, 屏幕右边) 双重约束
                    maxWidth = if (presentationQuarterTurn) {
                        logicalW.coerceAtLeast(1)
                    } else {
                        minOf(collisionMaxW, screenW - baseLeft - 8).coerceAtLeast(120)
                    }
                    if (adaptiveStyle != null) {
                        setPadding(0, 0, 0, 0)
                    } else if (placement == OverlayPlacement.OVERLAP) {
                        minWidth = logicalW
                        minHeight = logicalH
                        setPadding(8, 4, 8, 4)
                    }
                }
            }
            if (presentationRotation != 0) {
                view.pivotX = 0f
                view.pivotY = 0f
                view.rotation = presentationRotation.toFloat()
            }

            // 竖排位置：强制 OVERLAP。RTL 时把 View 右边缘锚到原文 box 右边缘，让新增列向左展开；
            // LTR 时把左边缘锚到原文 box 左边缘。横排走原 placement 逻辑。
            val finalLeft: Int
            val finalTop: Int
            val finalRight: Int
            if (presentationRotation != 0) {
                finalLeft = requireNotNull(rotatedLayout).left
                finalRight = 0
                finalTop = rotatedLayout.top
            } else if (isVertical) {
                finalLeft = (b.left + regionOffset.x + offsetX).coerceAtLeast(0)
                finalRight = (b.right + regionOffset.x + offsetX).coerceIn(0, screenW)
                finalTop = (b.top + regionOffset.y + offsetY).coerceAtLeast(0)
            } else {
                finalLeft = baseLeft
                finalRight = 0
                finalTop = resolvedBaseTop.coerceAtLeast(0)
            }
            val lp = FrameLayout.LayoutParams(
                if (presentationRotation != 0) {
                    requireNotNull(rotatedLayout).width
                } else if (adaptiveSize != null) {
                    adaptiveSize.width
                } else if (isVertical) {
                    verticalSlotForLayout?.width ?: FrameLayout.LayoutParams.WRAP_CONTENT
                } else {
                    FrameLayout.LayoutParams.WRAP_CONTENT
                },
                if (presentationRotation != 0) {
                    requireNotNull(rotatedLayout).height
                } else if (adaptiveSize != null) {
                    adaptiveSize.height
                } else if (isVertical) {
                    verticalHeightForLayout.coerceAtLeast(1)
                } else {
                    FrameLayout.LayoutParams.WRAP_CONTENT
                }
            ).apply {
                topMargin = finalTop
                if (presentationRotation != 0) {
                    leftMargin = finalLeft
                } else if (isVertical && !leftToRight) {
                    gravity = Gravity.TOP or Gravity.RIGHT
                    rightMargin = (screenW - (verticalSlotForLayout?.right ?: finalRight)).coerceAtLeast(0)
                } else if (isVertical) {
                    leftMargin = verticalSlotForLayout?.left ?: finalLeft
                } else {
                    leftMargin = finalLeft
                }
            }
            VerticalDiagnosticLog.i(
                "${diagPrefix}overlay layout block#${idx + 1} left=${lp.leftMargin} top=${lp.topMargin} " +
                    "rightMargin=${lp.rightMargin} width=${lp.width} height=${lp.height} gravity=${lp.gravity} " +
                    "baseTop=$baseTop resolvedBaseTop=$resolvedBaseTop " +
                    "finalMaxW=$finalMaxW belowNeighborTop=$belowNeighborTop"
            )
            root.addView(view, lp)
            blockViews[idx] = view
            if (root is BubbleZoomLayout) {
                root.registerTextBlock(view, Rect(b).apply { offset(regionOffset.x, regionOffset.y) })
            }
            if (bitmapTargetSize == null) configureTranslationBlockView(idx, view, interactionPlan)
            if (bitmapTargetSize == null) view.post {
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                VerticalDiagnosticLog.i(
                    "${diagPrefix}overlay measured block#${idx + 1} " +
                        "screenPos=(${location[0]},${location[1]}) measured=${view.width}x${view.height}"
                )
            }
            perfTrace?.record("display.waiting.block[$idx]", blockStartedNs)
        }
        if (sourceEraseLayers.isNotEmpty()) root.background = LayerDrawable(sourceEraseLayers.toTypedArray())
        if (bitmapTargetSize != null) {
            blocksView = root
            return
        }
        root.setOnClickListener { clear() }
        if (translationSwitchButtonEnabled) attachTranslationSwitch(root, screenW, screenH)

        val params = newLayoutParams(focusable = interactionPlan.windowFocusable)
        val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cutoutModeLogLabel(params.layoutInDisplayCutoutMode)
        } else {
            cutoutModeLogLabel(null)
        }
        val host = if (interactionPlan.useDecorViewActionModeHost) "dialog" else "window-manager"
        VerticalDiagnosticLog.i(
            "${diagPrefix}overlay window add host=$host screen=${screenW}x$screenH type=${params.type} " +
                "flags=0x${params.flags.toString(16)} cutoutMode=$cutoutMode"
        )
        val addResult = perfTrace.measure("display.waiting.attachWindow") {
            if (interactionPlan.useDecorViewActionModeHost) {
                showBlocksInActionModeDialog(root, params)
            } else {
                runCatching { wm.addView(root, params) }
            }
        }
        addResult
            .onSuccess { VerticalDiagnosticLog.i("${diagPrefix}overlay window added host=$host") }
            .onFailure { VerticalDiagnosticLog.w(it, "${diagPrefix}overlay window add failed host=$host") }
        reportBlockWindowGeometry(root, params, diagnosticId, "translation/$host", addResult)
        blocksView = root
        if (addResult.isSuccess) raisePerformanceOverlayAboveTranslation()
    }

    private fun showBlocksInActionModeDialog(
        root: View,
        params: WindowManager.LayoutParams,
    ): Result<Unit> {
        var pendingDialog: Dialog? = null
        return runCatching {
            val dialog = Dialog(context, R.style.Theme_GameOcr_Transparent)
                .also { pendingDialog = it }
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
            dialog.setContentView(root)
            val window = requireNotNull(dialog.window) { "Overlay dialog window is unavailable" }
            window.setType(params.type)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window.setDimAmount(0f)
            window.clearFlags(
                WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            )
            window.addFlags(
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            )
            window.attributes = window.attributes.apply {
                width = params.width
                height = params.height
                gravity = params.gravity
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = params.layoutInDisplayCutoutMode
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    fitInsetsTypes = params.fitInsetsTypes
                    fitInsetsSides = params.fitInsetsSides
                }
            }
            window.decorView.setBackgroundColor(Color.TRANSPARENT)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            dialog.show()
            window.setLayout(params.width, params.height)
            blocksDialog = dialog
        }.onFailure {
            runCatching { pendingDialog?.dismiss() }
        }
    }

    private fun showOcrDebugBlocks(
        blocks: List<Pair<TextBlock, String>>,
        diagnosticId: Long?,
    ) {
        val root = FrameLayout(context)
        val dm = context.resources.displayMetrics
        val physicalSize = physicalDisplaySize(context)
        val screenW = physicalSize.width
        val screenH = physicalSize.height
        val strokePx = (2f * dm.density).toInt().coerceAtLeast(2)
        val paddingPx = (3f * dm.density).toInt().coerceAtLeast(2)
        val red = 0xFFFF2020.toInt()

        blocks.forEachIndexed { index, (block, translation) ->
            val box = block.boundingBox
            val left = (box.left + regionOffset.x).coerceIn(0, screenW)
            val top = (box.top + regionOffset.y).coerceIn(0, screenH)
            val right = (box.right + regionOffset.x).coerceIn(0, screenW)
            val bottom = (box.bottom + regionOffset.y).coerceIn(0, screenH)
            val state = OcrDebugBlockState(
                source = block.text,
                showSource = ocrDebugShowSourceText,
                showTranslation = ocrDebugShowTranslation,
            )
            val label = debugBoxLabel(state, translation)
            val view = TextView(context).apply {
                text = label
                tag = state
                contentDescription = label.ifBlank { context.getString(R.string.ocr_debug_box_only) }
                setTextColor(red)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 8
                setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
                background = GradientDrawable().apply {
                    setColor(0x00000000)
                    setStroke(strokePx, red)
                }
            }
            root.addView(
                view,
                FrameLayout.LayoutParams(
                    (right - left).coerceAtLeast(1),
                    (bottom - top).coerceAtLeast(1),
                ).apply {
                    leftMargin = left
                    topMargin = top
                },
            )
            blockViews[index] = view
        }
        root.setOnClickListener { clear() }
        val params = newLayoutParams()
        val addResult = runCatching { wm.addView(root, params) }
            .onSuccess { raisePerformanceOverlayAboveTranslation() }
            .onFailure { Timber.w(it, "Failed to show OCR debug boxes") }
        reportBlockWindowGeometry(root, params, diagnosticId, "ocr-red-box", addResult)
        blocksView = root
        VerticalDiagnosticLog.i(
            "${diagnosticId.toDiagPrefix()}overlay OCR debug boxes count=${blocks.size} " +
                "source=$ocrDebugShowSourceText translation=$ocrDebugShowTranslation"
        )
    }

    private fun reportBlockWindowGeometry(
        root: FrameLayout,
        params: WindowManager.LayoutParams,
        diagnosticId: Long?,
        host: String,
        addResult: Result<Unit>,
    ) {
        val report = coordinateDiagnosticReporter?.invoke() ?: return
        val prefix = "CoordinateDiag ${diagnosticId.toDiagPrefix()}overlay host=$host"
        val request = "requested=${params.width}x${params.height} position=(${params.x},${params.y}) " +
            "type=${params.type} flags=0x${params.flags.toString(16)} gravity=${params.gravity} " +
            "regionOrigin=(${regionOffset.x},${regionOffset.y}) textOffset=($offsetX,$offsetY)"
        if (addResult.isFailure) {
            report("$prefix $request addFailed=${addResult.exceptionOrNull()?.javaClass?.simpleName}")
            return
        }
        androidx.core.view.OneShotPreDrawListener.add(root) {
            val geometry = runCatching { describeOverlayWindowGeometry(root) }
                .getOrElse { "geometryUnavailable=${it.javaClass.simpleName}" }
            report("$prefix $request $geometry")
        }
    }

    private fun debugBoxLabel(state: OcrDebugBlockState, translation: String): String =
        OcrDebugBoxLabelFormatter.format(
            source = state.source,
            translation = translation,
            showSource = state.showSource,
            showTranslation = state.showTranslation,
            sourceLabel = context.getString(R.string.ocr_debug_source_label),
            translationLabel = context.getString(R.string.ocr_debug_translation_label),
        )

    private fun configureTranslationBlockView(
        index: Int,
        view: View,
        plan: TranslationBlockInteractionPlan,
    ) {
        view.isClickable = true
        val nativeSelectionEnabled = plan.enableNativeTextSelection && view is TextView
        if (nativeSelectionEnabled) {
            (view as TextView).apply {
                setTextIsSelectable(true)
                if (plan.enableSelectedTextSpeech) {
                    enableSelectionSpeech(
                        label = context.getString(R.string.word_card_speak_selection),
                        isEnabled = { translationBlockSelectionSpeechAction != null },
                        correctionLabel = context.getString(R.string.translation_correction_action),
                        correctionAction = {
                            blockContents[index]
                                ?.takeIf {
                                    isTranslationCorrectionActionAvailable(
                                        isFinal = index !in blockStreamingUpdateCounts,
                                        source = it.source,
                                        translation = it.translation,
                                    )
                                }
                                ?.let { content ->
                                    {
                                        onTranslationCorrectionRequested(
                                            TranslationCorrectionRequest(
                                                observedSource = content.source,
                                                translation = content.translation,
                                            )
                                        )
                                    }
                                }
                        },
                        onSpeak = { selectedText ->
                            translationBlockSelectionSpeechAction?.onStart?.invoke(selectedText)
                        },
                    )
                }
                isFocusableInTouchMode = true
                setOnTouchListener { touchedView, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            val hadFocus = touchedView.hasFocus()
                            val focusReady = hadFocus || touchedView.requestFocus()
                            VerticalDiagnosticLog.i(
                                "${blocksDiagnosticId.toDiagPrefix()}overlay selection block#${index + 1} down " +
                                    "windowFocus=${touchedView.hasWindowFocus()} hadFocus=$hadFocus " +
                                    "focusReady=$focusReady selectable=$isTextSelectable " +
                                    "movement=${movementMethod?.javaClass?.simpleName ?: "none"}"
                            )
                        }

                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            VerticalDiagnosticLog.i(
                                "${blocksDiagnosticId.toDiagPrefix()}overlay selection block#${index + 1} " +
                                    "${if (event.actionMasked == MotionEvent.ACTION_UP) "up" else "cancel"} " +
                                    "windowFocus=${touchedView.hasWindowFocus()} focus=${touchedView.hasFocus()} " +
                                    "selection=($selectionStart,$selectionEnd)"
                            )
                        }
                    }
                    false
                }
            }
        } else {
            view.isFocusable = false
            view.isFocusableInTouchMode = false
            view.isLongClickable = false
            view.setOnLongClickListener(null)
        }
        updateTranslationBlockActionState(index)
        configureTranslationBlockCopyGesture(view, listOf(index), nativeSelectionEnabled)
    }

    private fun configureTranslationBlockCopyGesture(view: View, indices: Collection<Int>, nativeSelectionAvailable: Boolean) {
        when (translationBlockCopyGesture(translationBlockInteractionMode, nativeSelectionAvailable)) {
            TranslationBlockCopyGesture.TAP_PANEL -> {
                view.setOnLongClickListener(null)
                view.isLongClickable = false
                view.setOnClickListener { requestTranslationBlockDetail(indices, view) }
            }
            TranslationBlockCopyGesture.NATIVE_SELECTION -> view.setOnClickListener { clear() }
            TranslationBlockCopyGesture.LONG_PRESS_PANEL -> {
                view.setOnClickListener { clear() }
                view.setOnLongClickListener {
                    requestTranslationBlockDetail(indices, view)
                    true
                }
            }
        }
    }

    /** Opens the source card for one block, or for every block a shape-aware bubble patch replaced. */
    private fun requestTranslationBlockDetail(indices: Collection<Int>, anchor: View) {
        val contents = indices.mapNotNull(blockContents::get)
            .filter { isTranslationBlockTextActionable(it.translation) }
        if (contents.isEmpty()) return
        val location = IntArray(2)
        anchor.getLocationOnScreen(location)
        onTranslationBlockDetailRequested(
            contents.joinToString("\n") { it.source },
            contents.joinToString("\n") { it.translation },
            Rect(location[0], location[1], location[0] + anchor.width, location[1] + anchor.height),
        )
    }

    private fun updateTranslationBlockActionState(index: Int) {
        val content = blockContents[index] ?: return
        val actionable = isTranslationBlockTextActionable(content.translation)
        val blockView = blockViews[index]
        if (blockView?.isClickable == true) {
            blockView.contentDescription = if (actionable) {
                if (translationBlockInteractionMode == TranslationBlockInteractionMode.OPEN_COPY_PANEL) {
                    context.getString(
                        R.string.translation_block_open_panel_accessibility,
                        content.translation,
                    )
                } else {
                    context.getString(
                        R.string.translation_block_direct_accessibility,
                        content.translation,
                    )
                }
            } else {
                content.translation
            }
        }
    }

    fun applyTranslationCorrection(draft: TranslationCorrectionDraft) {
        blockContents.forEach { (index, content) ->
            if (content.source == draft.observedSource) {
                content.source = draft.correctedSource
                updateBlockText(index, draft.correctedTranslation)
            }
        }
        val pairs = lastFloatingPairs ?: return
        var changed = false
        pairs.indices.forEach { index ->
            val (source, _) = pairs[index]
            if (source == draft.observedSource) {
                pairs[index] = draft.correctedSource to draft.correctedTranslation
                floatingPendingIndexes.remove(index)
                changed = true
            }
        }
        if (changed && floatingWindow.isShown()) {
            floatingWindow.setContent(
                buildFloatingContent(pairs, streaming = false)
            )
            lastFloatingStreaming = false
        }
    }

    private fun applyFloatingWindowText(index: Int, update: PendingOverlayTextUpdate) {
        val target = floatingContentView ?: return
        val pairs = lastFloatingPairs ?: return
        target.adaptiveTextLayoutPhase = update.phase
        target.text = buildFloatingWindowText(pairs)
        floatingWindow.refreshSelectableTextViews()
    }

    private fun expandAdaptiveVerticalViewport(
        view: VerticalTextView,
        blockIndex: Int,
        sourceRect: OverlayIntRect,
        allRects: List<OverlayIntRect>,
        screenWidth: Int,
        rightToLeft: Boolean,
        minGapPx: Int,
        snapshot: AdaptiveVerticalTextFitSnapshot,
        diagPrefix: String,
    ): Boolean {
        if (snapshot.phase != AdaptiveTextLayoutPhase.FINAL) return false
        val layout = view.layoutParams as? FrameLayout.LayoutParams ?: return false
        val currentWidth = layout.width.takeIf { it > 0 } ?: view.width.coerceAtLeast(1)
        val target = adaptiveVerticalOverflowSlot(
            rect = sourceRect,
            allRects = allRects,
            screenWidth = screenWidth,
            rightToLeft = rightToLeft,
            minGapPx = minGapPx,
            requiredWidthPx = maxOf(snapshot.requiredWidthPx, snapshot.targetRequiredWidthPx),
        )
        if (target.width <= currentWidth) return false

        layout.width = target.width
        view.adaptiveBackgroundOffsetXPx = sourceRect.left - target.left
        if (rightToLeft) {
            layout.gravity = Gravity.TOP or Gravity.RIGHT
            layout.leftMargin = 0
            layout.rightMargin = (screenWidth - target.right).coerceAtLeast(0)
        } else {
            layout.gravity = Gravity.TOP or Gravity.LEFT
            layout.leftMargin = target.left
            layout.rightMargin = 0
        }
        view.layoutParams = layout
        VerticalDiagnosticLog.i(
            "${diagPrefix}adaptive expand block#${blockIndex + 1} axis=V " +
                "fromW=$currentWidth targetSlot=${target.toDiagString()} targetW=${target.width} " +
                "requiredW=${snapshot.requiredWidthPx} constrained=${target.width < snapshot.requiredWidthPx}"
        )
        return true
    }

    private fun expandAdaptiveHorizontalViewport(
        view: StyledTranslationTextView,
        blockIndex: Int,
        topPx: Int,
        screenHeight: Int,
        lowerBoundaryPx: Int,
        upperBoundaryPx: Int,
        sourceHeightPx: Int,
        gapPx: Int,
        snapshot: AdaptiveHorizontalTextLayoutSnapshot,
        diagPrefix: String,
        allRects: MutableList<OverlayIntRect>,
    ): Boolean {
        if (snapshot.phase == AdaptiveTextLayoutPhase.PLACEHOLDER) return false
        val layout = view.layoutParams as? FrameLayout.LayoutParams ?: return false
        val currentHeight = layout.height.takeIf { it > 0 } ?: view.height.coerceAtLeast(1)
        val currentRect = OverlayIntRect(layout.leftMargin, layout.topMargin,
            layout.leftMargin + view.width, layout.topMargin + currentHeight)
        val horizontal = translationHorizontalViewport(
            source = currentRect,
            others = allRects.filterIndexed { index, _ -> index != blockIndex },
            screenWidthPx = physicalDisplaySize(context).width,
            requiredWidthPx = snapshot.targetLayoutWidthPx + view.compoundPaddingLeft + view.compoundPaddingRight,
            gapPx = gapPx,
        )
        if (horizontal.width > view.width) {
            val originalLeft = allRects[blockIndex].left + view.adaptiveBackgroundOffsetXPx
            layout.width = horizontal.width
            layout.leftMargin = horizontal.left
            view.maxWidth = horizontal.width
            view.adaptiveBackgroundOffsetXPx = originalLeft - horizontal.left
            allRects[blockIndex] = horizontal
            view.layoutParams = layout
            VerticalDiagnosticLog.i("${diagPrefix}adaptive expand block#${blockIndex + 1} axis=H-width " +
                "fromW=${view.width} targetW=${horizontal.width} targetLeft=${horizontal.left} requiredW=${snapshot.targetLayoutWidthPx}")
            return true // Remeasure at the new width before deciding whether to add a line.
        }
        val target = translationTargetViewport(
            sourceTopPx = topPx,
            sourceHeightPx = sourceHeightPx,
            targetLayoutHeightPx = snapshot.targetLayoutHeightPx + view.paddingTop + view.paddingBottom,
            screenHeightPx = screenHeight,
            lowerBoundaryPx = lowerBoundaryPx,
            upperBoundaryPx = upperBoundaryPx,
            gapPx = gapPx,
        )
        if (target.heightPx == currentHeight && target.topPx == layout.topMargin) return false

        layout.height = target.heightPx
        layout.topMargin = target.topPx
        view.adaptiveBackgroundOffsetYPx = topPx - target.topPx
        view.layoutParams = layout
        allRects[blockIndex] = OverlayIntRect(layout.leftMargin, target.topPx,
            layout.leftMargin + view.width, target.topPx + target.heightPx)
        VerticalDiagnosticLog.i(
            "${diagPrefix}adaptive expand block#${blockIndex + 1} axis=H " +
                "fromH=$currentHeight targetH=${target.heightPx} targetTop=${target.topPx} requiredContentH=${snapshot.targetLayoutHeightPx} " +
                "boundary=$lowerBoundaryPx constrained=${target.heightPx < snapshot.targetLayoutHeightPx}"
        )
        return true
    }

    private fun logAdaptiveHorizontalTextSize(
        diagPrefix: String,
        blockIndex: Int,
        style: AdaptiveOverlayStyle,
        snapshot: AdaptiveHorizontalTextLayoutSnapshot,
    ) {
        val density = style.textSizeEstimate.scaledDensity.takeIf { it > 0f }
            ?: (context.resources.displayMetrics.density * context.resources.configuration.fontScale)
                .coerceAtLeast(1f)
        val finalSp = snapshot.finalTextSizePx / density
        val autoSizeMaxSp = snapshot.autoSizeMaxTextSizePx
            .takeIf { it > 0 }
            ?.let { it / density }
        val overflowReasons = snapshot.overflowReasons
            .joinToString(separator = ",") { it.name }
            .ifEmpty { "none" }
        val heightFillRatio = if (snapshot.contentHeightPx > 0) {
            snapshot.layoutHeightPx.toFloat() / snapshot.contentHeightPx
        } else {
            0f
        }
        VerticalDiagnosticLog.i(
            "${diagPrefix}adaptive textSize block#${blockIndex + 1} axis=H " +
                "phase=${snapshot.phase.name} " +
                "source=${style.textSizeEstimate.source.name} " +
                "sourceEstimateSp=${String.format(java.util.Locale.US, "%.1f", style.maxTextSizeSp)} " +
                "autoRangeSp=${autoSizeMaxSp?.let {
                    "${String.format(java.util.Locale.US, "%.1f", snapshot.autoSizeMinTextSizePx / density)}..${String.format(java.util.Locale.US, "%.1f", it)}"
                } ?: "off"} " +
                "finalSp=${String.format(java.util.Locale.US, "%.1f", finalSp)} " +
                "textLength=${snapshot.textLength} measured=${snapshot.measuredWidthPx}x${snapshot.measuredHeightPx} " +
                "position=${snapshot.leftPx},${snapshot.topPx} " +
                "viewport=${snapshot.contentWidthPx}x${snapshot.contentHeightPx} " +
                "layoutH=${snapshot.layoutHeightPx} lines=${snapshot.lineCount} " +
                "targetLayoutH=${snapshot.targetLayoutHeightPx} " +
                "targetLayoutW=${snapshot.targetLayoutWidthPx} " +
                "heightFill=${String.format(java.util.Locale.US, "%.2f", heightFillRatio)} " +
                "visibleEnd=${snapshot.visibleTextEnd} ellipsized=${snapshot.ellipsized} " +
                "overflow=${snapshot.overflow} overflowReasons=$overflowReasons"
        )
    }

    private fun logAdaptiveVerticalTextSize(
        diagPrefix: String,
        blockIndex: Int,
        style: AdaptiveOverlayStyle,
        snapshot: AdaptiveVerticalTextFitSnapshot,
    ) {
        val density = style.textSizeEstimate.scaledDensity.takeIf { it > 0f }
            ?: (context.resources.displayMetrics.density * context.resources.configuration.fontScale)
                .coerceAtLeast(1f)
        val fillRatio = if (snapshot.contentWidthPx > 0) {
            snapshot.requiredWidthPx.toFloat() / snapshot.contentWidthPx
        } else {
            0f
        }
        VerticalDiagnosticLog.i(
            "${diagPrefix}adaptive textSize block#${blockIndex + 1} axis=V " +
                "phase=${snapshot.phase.name} " +
                "source=${style.textSizeEstimate.source.name} " +
                "sourceEstimateSp=${String.format(java.util.Locale.US, "%.1f", style.maxTextSizeSp)} " +
                "rangeSp=${String.format(java.util.Locale.US, "%.1f", snapshot.minTextSizePx / density)}.." +
                "${String.format(java.util.Locale.US, "%.1f", snapshot.maxTextSizePx / density)} " +
                "startSp=${String.format(java.util.Locale.US, "%.1f", snapshot.initialTextSizePx / density)} " +
                "finalSp=${String.format(java.util.Locale.US, "%.1f", snapshot.finalTextSizePx / density)} " +
                "textLength=${snapshot.textLength} probes=${snapshot.probes} " +
                "requiredW=${snapshot.requiredWidthPx} viewport=${snapshot.contentWidthPx}x${snapshot.contentHeightPx} " +
                "widthFill=${String.format(java.util.Locale.US, "%.2f", fillRatio)} " +
                "nextSizeFits=${snapshot.nextSizeFits?.toString() ?: "n/a"} " +
                "overflow=${snapshot.overflow}"
        )
    }

    internal fun updateBlockText(
        index: Int,
        text: String,
        phase: AdaptiveTextLayoutPhase = AdaptiveTextLayoutPhase.FINAL,
    ) {
        blockContents[index]?.translation = text
        val target = blockViews[index]
        if (phase == AdaptiveTextLayoutPhase.STREAMING) {
            blockStreamingUpdateCounts[index] = (blockStreamingUpdateCounts[index] ?: 0) + 1
            target ?: return
            val coalescer = blockFrameUpdateCoalescers.getOrPut(index) {
                LatestFrameUpdateCoalescer(
                    scheduleFrame = { target.postOnAnimation(it) },
                    publish = { update -> applyBlockText(index, update) },
                )
            }
            coalescer.submit(PendingOverlayTextUpdate(text, phase))
            return
        }
        val streamingUpdates = blockStreamingUpdateCounts.remove(index) ?: 0
        val coalescer = blockFrameUpdateCoalescers.remove(index)
        coalescer?.discardPending()
        val stats = coalescer?.stats() ?: FrameUpdateStats(0, 0)
        VerticalDiagnosticLog.i(
            "${blocksDiagnosticId.toDiagPrefix()}overlay updateBlockText block#${index + 1} " +
                "phase=${phase.name} streamingUpdates=$streamingUpdates " +
                "renderedUpdates=${stats.published} coalescedUpdates=${stats.coalesced} " +
                "view=${target?.javaClass?.simpleName ?: "missing"} " +
                text.toDiagText()
        )
        applyBlockText(index, PendingOverlayTextUpdate(text, phase))
    }

    /**
     * Replaces successfully repaired adaptive blocks with transparent, shape-aware bitmap patches.
     *
     * Patch bounds use capture coordinates, so only [regionOffset] is applied. User text offsets
     * must not move the repaired pixels away from the source glyphs they cover.
     */
    internal fun showShapeAwareBubblePatches(
        patches: List<ShapeAwareBubblePatch>,
        fallbackBlockIndices: Set<Int> = emptySet(),
        diagnosticId: Long? = null,
        perfTrace: OcrPerfTrace? = null,
    ): Int {
        val root = blocksView as? FrameLayout ?: return 0
        if (overlayStyleMode != OverlayStyleMode.ADAPTIVE) return 0

        perfTrace.measure("display.waiting.clearPatches") { clearBubblePatches(restoreFallback = true) }
        val diagPrefix = diagnosticId.toDiagPrefix()
        var displayed = 0
        val displayedPatchBlockIndices = linkedSetOf<Int>()
        patches.forEachIndexed { index, patch ->
            val node = "display.waiting.patch[$index]"
            val patchStartedNs = if (perfTrace == null) 0L else OcrPerfTrace.now()
            val displayBounds = patch.displayBounds()
            val displayWidth = displayBounds.width.coerceAtLeast(1)
            val displayHeight = displayBounds.height.coerceAtLeast(1)
            val sourceBitmap = runCatching {
                perfTrace.measure("$node.createBitmap") {
                    Bitmap.createBitmap(
                        patch.pixels,
                        patch.bounds.width,
                        patch.bounds.height,
                        Bitmap.Config.ARGB_8888,
                    )
                }
            }.getOrElse { error ->
                VerticalDiagnosticLog.w(
                    error,
                    "${diagPrefix}shape patch bitmap allocation failed model=${patch.modelBubbleIndex}",
                )
                return@forEachIndexed
            }
            val displayBitmap = if (
                sourceBitmap.width == displayWidth && sourceBitmap.height == displayHeight
            ) {
                sourceBitmap
            } else {
                runCatching {
                    perfTrace.measure("$node.scaleBitmap") {
                        Bitmap.createScaledBitmap(sourceBitmap, displayWidth, displayHeight, true)
                    }
                }.getOrElse { error ->
                    sourceBitmap.recycle()
                    VerticalDiagnosticLog.w(
                        error,
                        "${diagPrefix}shape patch scaling failed model=${patch.modelBubbleIndex}",
                    )
                    return@forEachIndexed
                }.also {
                    sourceBitmap.recycle()
                }
            }
            val view = ImageView(context).apply {
                setImageBitmap(displayBitmap)
                scaleType = ImageView.ScaleType.FIT_XY
                isFocusable = false
                if (patch.replacesBlockViews) {
                    // The patch hides its block views, so it inherits their configured gesture.
                    val blockIndices = patch.blockIndices
                    configureTranslationBlockCopyGesture(this, blockIndices, nativeSelectionAvailable = false)
                    contentDescription = blockIndices.mapNotNull(blockContents::get)
                        .joinToString("\n") { it.translation }
                } else {
                    isClickable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            }
            val layoutParams = FrameLayout.LayoutParams(displayWidth, displayHeight).apply {
                leftMargin = displayBounds.left + regionOffset.x
                topMargin = displayBounds.top + regionOffset.y
            }
            val added = runCatching {
                perfTrace.measure("$node.attachView") {
                    if (patch.replacesBlockViews) {
                        root.addView(view, layoutParams)
                    } else {
                        root.addView(view, 0, layoutParams)
                    }
                }
            }.onFailure { error ->
                view.setImageDrawable(null)
                displayBitmap.recycle()
                VerticalDiagnosticLog.w(
                    error,
                    "${diagPrefix}shape patch view add failed model=${patch.modelBubbleIndex}",
                )
            }.isSuccess
            if (!added) return@forEachIndexed

            bubblePatchViews += view
            bubblePatchBitmaps += displayBitmap
            if (patch.replacesBlockViews) {
                bubblePatchHiddenBlockIndices += patch.blockIndices
            }
            displayedPatchBlockIndices += patch.blockIndices
            displayed += 1
            VerticalDiagnosticLog.i(
                "${diagPrefix}adaptive patch displayed role=${patch.role.name} " +
                    "model=${patch.modelBubbleIndex ?: "none"} " +
                    "source=${patch.bounds.width}x${patch.bounds.height} " +
                    "display=${displayWidth}x${displayHeight} " +
                    "screen=(${layoutParams.leftMargin},${layoutParams.topMargin}) " +
                    "scale=${patch.coordinateScale} blocks=${patch.blockIndices}",
            )
            perfTrace?.record(node, patchStartedNs)
        }
        bubblePatchHiddenBlockIndices.forEach { index ->
            blockViews[index]?.visibility = View.INVISIBLE
        }
        val unresolvedBlockIndices = AdaptivePatchFallbackPolicy.unresolvedBlockIndices(
            translatedBlockIndices = fallbackBlockIndices,
            displayedPatchBlockIndices = displayedPatchBlockIndices,
        )
        unresolvedBlockIndices.forEach { index ->
            val view = blockViews[index] ?: return@forEach
            val fallbackBackground = blockPixelMaskFallbackBackgrounds[index] ?: return@forEach
            view.background = fallbackBackground
            bubblePatchFallbackBlockIndices += index
        }
        val missingFallbackBlockIndices = unresolvedBlockIndices - bubblePatchFallbackBlockIndices
        blockViews.forEach { (index, view) ->
            if (index !in bubblePatchHiddenBlockIndices) view.bringToFront()
        }
        translationSwitchView?.let { switch ->
            // Patches can land while the original is shown; keep them hidden and the pill on top.
            if (switch.showingOriginal) hideTranslationLayer(root, switch)
            switch.bringToFront()
        }
        VerticalDiagnosticLog.i(
            "${diagPrefix}adaptive patch coverage translated=${fallbackBlockIndices.size} " +
                "covered=${displayedPatchBlockIndices.sorted()} " +
                "fallbackRequested=${unresolvedBlockIndices.sorted()} " +
                "fallbackApplied=${bubblePatchFallbackBlockIndices.sorted()} " +
                "fallbackMissing=${missingFallbackBlockIndices.sorted()}",
        )
        return displayed
    }

    private fun applyBlockText(index: Int, update: PendingOverlayTextUpdate) {
        val text = update.text
        val phase = update.phase
        when (val v = blockViews[index]) {
            is TextView -> {
                val debugState = v.tag as? OcrDebugBlockState
                if (debugState != null) {
                    val label = debugBoxLabel(debugState, text)
                    v.text = label
                    v.contentDescription = label.ifBlank { context.getString(R.string.ocr_debug_box_only) }
                } else {
                    if (v is StyledTranslationTextView) {
                        v.adaptiveTextLayoutPhase = phase
                    }
                    val displayText = horizontalTranslationDisplayText(
                        text, v is StyledTranslationTextView && v.reflowOcrParagraph &&
                            phase != AdaptiveTextLayoutPhase.PLACEHOLDER,
                    )
                    if (v is StyledTranslationTextView && v.reflowOcrParagraph &&
                        phase == AdaptiveTextLayoutPhase.FINAL) {
                        VerticalDiagnosticLog.i(
                            "${blocksDiagnosticId.toDiagPrefix()}overlay horizontal paragraph " +
                                "block#${index + 1} display=${displayText.toDiagText()}",
                        )
                    }
                    v.text = if (v is StyledTranslationTextView && v.horizontalRightToLeft) {
                        horizontalRtlDisplayText(displayText)
                    } else {
                        displayText
                    }
                }
            }
            is VerticalTextView -> {
                v.adaptiveTextLayoutPhase = phase
                v.text = text
            }
            else -> { /* 找不到 view 静默忽略，避免清屏 race condition 抛 NPE */ }
        }
        updateTranslationBlockActionState(index)
    }

    private fun attachTranslationSwitch(root: FrameLayout, screenW: Int, screenH: Int) {
        val switch = TranslationSwitchButtonView(
            context = context,
            initialDock = TranslationSwitchDockPrefs.load(context),
            onShowOriginalChanged = { original -> setShowingOriginal(original) },
            onDocked = { dock -> TranslationSwitchDockPrefs.save(context, dock) },
        )
        switch.placeIn(screenW, screenH)
        root.addView(switch)
        translationSwitchView = switch
    }

    /** Flips block results between the translation and the untouched screen without re-running OCR. */
    private fun setShowingOriginal(original: Boolean) {
        val root = blocksView as? FrameLayout ?: return
        val switch = translationSwitchView ?: return
        (root as? BubbleZoomLayout)?.dismissZoom()
        if (original) {
            hideTranslationLayer(root, switch)
        } else {
            originalModeHiddenViews.forEach { (view, visibility) -> view.visibility = visibility }
            originalModeHiddenViews.clear()
            // Blocks covered by a shape-aware patch stay hidden behind it.
            bubblePatchHiddenBlockIndices.forEach { index -> blockViews[index]?.visibility = View.INVISIBLE }
            if (root.background == null) root.background = originalModeRootBackground
            originalModeRootBackground = null
        }
    }

    private fun hideTranslationLayer(root: FrameLayout, switch: View) {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child === switch || child.visibility != View.VISIBLE) continue
            originalModeHiddenViews[child] = child.visibility
            child.visibility = View.INVISIBLE
        }
        // Source-erase layers paint over the original text, so they go too.
        if (root.background != null) {
            originalModeRootBackground = root.background
            root.background = null
        }
    }

    /** 贴字框必须手动关闭后循环才能继续；常驻悬浮窗口不属于阻塞结果。 */
    fun hasBlockingLoopResult(): Boolean =
        blocksView != null && blockViews.isNotEmpty()

    private fun handleFloatingWindowUserDismiss() {
        performPlaybackOverlayDismiss(
            stopPlayback = onFloatingWindowDismissed,
            clearOverlay = ::clear,
        ).onFailure { error ->
            Timber.w(error, "Failed to stop TTS when floating window was dismissed")
        }
    }

    private fun clearBlocksAndLoading() {
        clearLoading()
        clearBlockResults()
    }

    private fun clearBlockResults() {
        dismissError()
        clearBubblePatches(restoreFallback = false)
        val dialog = blocksDialog
        blocksDialog = null
        if (dialog != null) {
            runCatching { dialog.dismiss() }
        } else if (bitmapTargetSize == null) {
            blocksView?.let { runCatching { wm.removeView(it) } }
        }
        blocksView = null
        translationSwitchView = null
        originalModeHiddenViews.clear()
        originalModeRootBackground = null
        blockViews.clear()
        blockContents.clear()
        blockPixelMaskFallbackBackgrounds.clear()
        blockStreamingUpdateCounts.clear()
        blockFrameUpdateCoalescers.values.forEach { it.discardPending() }
        blockFrameUpdateCoalescers.clear()
        blocksDiagnosticId = null
    }

    private fun clearBubblePatches(restoreFallback: Boolean) {
        bubblePatchViews.forEach { view ->
            view.setImageDrawable(null)
            (view.parent as? FrameLayout)?.removeView(view)
        }
        bubblePatchViews.clear()
        bubblePatchBitmaps.forEach { bitmap ->
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        bubblePatchBitmaps.clear()
        if (restoreFallback) {
            bubblePatchHiddenBlockIndices.forEach { index ->
                blockViews[index]?.visibility = View.VISIBLE
            }
            bubblePatchFallbackBlockIndices.forEach { index ->
                blockViews[index]?.background = null
            }
        }
        bubblePatchHiddenBlockIndices.clear()
        bubblePatchFallbackBlockIndices.clear()
    }

    private fun clearFloatingWindow() {
        floatingSpeechRecordIds = null
        floatingSpeechSourceOnly = false
        floatingWindowAutoHidden = false
        hideFloatingWindowView()
        floatingPendingIndexes.clear()
        lastFloatingPairs = null
    }

    private fun closeIdleFloatingWindow() {
        if (floatingPendingIndexes.isEmpty()) {
            clearFloatingWindow()
        } else {
            // Retain the pending batch so a later translation can reopen the window.
            floatingWindowAutoHidden = true
            hideFloatingWindowView()
        }
    }

    private fun hideFloatingWindowView() {
        floatingWindowIdleTimer.setVisible(false)
        cancelFloatingWordLookup(dismissPreview = true)
        floatingWindow.hide()
        floatingContentView = null
        floatingStreamingUpdateCounts.clear()
        floatingFrameUpdateCoalescers.values.forEach { it.discardPending() }
        floatingFrameUpdateCoalescers.clear()
    }

    fun clear() {
        clearBlocksAndLoading()
        clearFloatingWindow()
    }

    /** Clears transient capture chrome while allowing a persistent floating result to stay put. */
    fun clearForCapture(preserveFloatingWindow: Boolean) {
        clearBlocksAndLoading()
        if (!preserveFloatingWindow) clearFloatingWindow()
        setPerformanceOverlayHiddenForCapture(hidden = true)
    }

    /**
     * 构造 overlay 通用 LayoutParams。关键：
     * - LAYOUT_NO_LIMITS + LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS 让坐标系跟物理屏幕 (0,0) 对齐，
     *   避免横屏 cutout / status bar inset 把整体推右导致译文偏右。
     * - NOT_FOCUSABLE / NOT_TOUCH_MODAL 让 overlay 不抢焦点。
     */
    private fun newLayoutParams(focusable: Boolean = false): WindowManager.LayoutParams {
        val physicalSize = physicalDisplaySize(context)
        return WindowManager.LayoutParams(
            physicalSize.width,
            physicalSize.height,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE),
            // 历史教训：曾经加过 FLAG_SECURE 阻止 MediaProjection 截到自己的 overlay，理论上
            // SurfaceFlinger 只单独排除该层但物理屏正常。可惜 MIUI / HyperOS 的反盗版逻辑
            // 看到屏幕上有 FLAG_SECURE 层就直接拒绝整张 MediaProjection 输出，Shizuku
            // screencap 也 exit=1。代价远大于自循环防护，已撤回。BLOCKS 模式自循环靠
            // [hasBlockingLoopResult] 阻塞下一帧；悬浮窗口则只在截图瞬间临时停止绘制。
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            // 把 cutout / system bar 也算进 layout 区域，确保 overlay (0,0) = 物理屏幕 (0,0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            // 设置 fitInsetsTypes = 0，告诉系统这个 window 不要让出任何 system inset
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                fitInsetsSides = 0
            }
        }
    }

    private fun String.toDiagText(): String =
        "len=$length text=\"${VerticalDiagnosticLog.text(this)}\""

    private fun Rect.toDiagString(): String =
        "($left,$top,$right,$bottom)"

    private fun OverlayIntRect.toDiagString(): String =
        "($left,$top,$right,$bottom)"

    private fun VerticalOverlaySlot.toDiagString(): String =
        "($left,$right)"

    private fun Long?.toDiagPrefix(): String = this?.let { "capture#$it " } ?: ""

    private fun themeFgColor(forTheme: OverlayTheme = theme): Int = when (forTheme) {
        OverlayTheme.CLASSIC_DARK -> 0xFFFFFFFF.toInt()
        OverlayTheme.AMBER_GOLD -> 0xFFFFD27F.toInt()
        OverlayTheme.PAPER_LIGHT -> 0xFF3E2A1F.toInt()
        OverlayTheme.FROST_GLASS -> 0xFFE0F2FE.toInt()
        OverlayTheme.CUSTOM -> customFg
    }

    private fun themeFgMutedColor(forTheme: OverlayTheme = theme): Int = when (forTheme) {
        OverlayTheme.CLASSIC_DARK -> 0xFFB0BEC5.toInt()
        OverlayTheme.AMBER_GOLD -> 0xFFB68850.toInt()
        OverlayTheme.PAPER_LIGHT -> 0xFF8B6F47.toInt()
        OverlayTheme.FROST_GLASS -> 0xFF94A3B8.toInt()
        OverlayTheme.CUSTOM -> (customFg and 0xFFFFFF) or 0x99000000.toInt()
    }

    private fun themeBg(): GradientDrawable = GradientDrawable().apply {
        cornerRadius = 8f
        setColor(when (theme) {
            OverlayTheme.CLASSIC_DARK -> 0xE6000000.toInt()
            OverlayTheme.AMBER_GOLD -> 0xF0241608.toInt()
            OverlayTheme.PAPER_LIGHT -> 0xF0F5EFE0.toInt()
            OverlayTheme.FROST_GLASS -> 0xCC1E293B.toInt()
            OverlayTheme.CUSTOM -> customBg
        })
        val density = context.resources.displayMetrics.density
        when (theme) {
            OverlayTheme.AMBER_GOLD -> setStroke(2, 0xFFB8860B.toInt())
            OverlayTheme.PAPER_LIGHT -> setStroke(1, 0xFFB68850.toInt())
            OverlayTheme.FROST_GLASS -> setStroke(1, 0xFF60A5FA.toInt())
            OverlayTheme.CUSTOM -> if (customBorderWidthDp > 0) {
                val px = (customBorderWidthDp * density).toInt()
                // BLOCKS 模式的 box 用 GradientDrawable，只支持 SOLID/DASHED/DOTTED；
                // DOUBLE/GROOVE 需要 LayerDrawable，在小 box 上视觉混乱，统一回退到 SOLID。
                // 完整 5 种样式仅在 FLOATING_WINDOW 模式（DraggableOverlayWindow.shellBackground）生效。
                when (customBorderStyle) {
                    BorderStyle.DASHED -> setStroke(px, customBorder, 8f * density, 5f * density)
                    BorderStyle.DOTTED -> setStroke(px, customBorder, 2f * density, 3f * density)
                    else -> setStroke(px, customBorder)
                }
            }
            else -> { /* CLASSIC_DARK: 无边 */ }
        }
    }

    private fun adaptiveBg(style: AdaptiveOverlayStyle, block: TextBlock): Drawable {
        val bounds = block.boundingBox
        val eraseRects = adaptiveEraseRects(
            block = OverlayIntRect(bounds.left, bounds.top, bounds.right, bounds.bottom),
            sourceBoxes = block.sourceBoxes.map { source ->
                OverlayIntRect(source.left, source.top, source.right, source.bottom)
            },
        )
        return AdaptiveEraseDrawable(
            style.backgroundColor,
            OverlayPresentationGeometry.captureLocalRectsToView(
                eraseRects, bounds.width(), bounds.height(), block.presentationRotationDegrees,
            ),
        )
    }

    private fun adaptiveFallbackBg(style: AdaptiveOverlayStyle, block: TextBlock): Drawable {
        val bounds = block.boundingBox
        return AdaptiveEraseDrawable(
            style.backgroundColor,
            OverlayPresentationGeometry.captureLocalRectsToView(
                adaptiveFallbackEraseRects(
                    OverlayIntRect(bounds.left, bounds.top, bounds.right, bounds.bottom),
                ),
                bounds.width(), bounds.height(), block.presentationRotationDegrees,
            ),
        )
    }
}

internal fun cutoutModeLogLabel(mode: Int?): String = mode?.toString() ?: "unsupported"

/** Within this distance of the end the reader counts as at the bottom and follows new speech. */
private const val SPEECH_BOTTOM_SLOP_DP = 24

/** Selected-button fill on the translation switch pill for every theme except Amber gold. */
