package com.gameocr.app.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.gameocr.app.BuildConfig
import com.gameocr.app.R
import com.gameocr.app.ocr.BubblePopEngine
import com.gameocr.app.ocr.BubbleSegmentationPostprocessor.InstanceMask
import com.gameocr.app.ocr.MangaMaskDebugAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.floor

internal class BubbleZoomFrame(
    val source: Bitmap,
    val touchBounds: Rect,
    val segmentation: BubblePopEngine.Output?,
)

internal class BubbleZoomLayout(
    context: Context,
    private val frame: BubbleZoomFrame,
) : FrameLayout(context) {
    private var detectionJob: Job? = null
    private var zoomMasks: List<InstanceMask>? = null
    private var zoom: EnlargedBubbleView? = null
    private var takingSnapshot = false
    private data class ZoomTarget(val bounds: Rect, val mask: InstanceMask? = null)
    private val textBlocks = mutableListOf<Pair<View, Rect>>()
    private var downTarget: ZoomTarget? = null

    fun registerTextBlock(view: View, original: Rect) {
        textBlocks.add(view to original)
    }
    private var downX = 0f
    private var downY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (zoomMasks != null) return
        detectionJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                val detection = frame.segmentation
                    ?: BubblePopEngine.segment(context.applicationContext, frame.source)
                zoomMasks = withContext(Dispatchers.Default) {
                    detection.instanceMasks.indices.sortedByDescending { detection.detections[it].confidence }
                        .map { MangaMaskDebugAnalyzer.maskWithEnclosedHolesFilled(detection.instanceMasks[it]) }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.w(error, "Bubble zoom detection failed")
            }
        }
    }

    override fun onDetachedFromWindow() {
        detectionJob?.cancel()
        dismissZoom()
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (zoom != null) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                downTarget = if (hitsSwitch(event.x, event.y)) null else findTarget(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> if (moved(event)) downTarget = null
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> downTarget = null
            MotionEvent.ACTION_UP -> {
                val target = downTarget
                downTarget = null
                if (target != null && !moved(event) &&
                    event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout() &&
                    contains(target, event.x, event.y)
                ) {
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    val popup = createZoom(target)
                    if (popup != null) {
                        zoom = popup
                        addView(popup, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                        popup.open()
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun moved(event: MotionEvent): Boolean {
        val dx = event.x - downX
        val dy = event.y - downY
        return dx * dx + dy * dy > touchSlop * touchSlop
    }

    private fun hitsSwitch(x: Float, y: Float): Boolean {
        val bounds = Rect()
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child is TranslationSwitchButtonView && child.visibility == VISIBLE) {
                child.getHitRect(bounds)
                return bounds.contains(x.toInt(), y.toInt())
            }
        }
        return false
    }

    private fun findTarget(x: Float, y: Float): ZoomTarget? {
        val px = floor(x).toInt()
        val py = floor(y).toInt()
        if (!frame.touchBounds.contains(px, py)) return null
        zoomMasks?.firstOrNull { it.contains(px, py) }?.let {
            return ZoomTarget(Rect(it.left, it.top, it.right, it.bottom), it)
        }
        val original = (0 until childCount).any {
            (getChildAt(it) as? TranslationSwitchButtonView)?.showingOriginal == true
        }
        // Use final layout geometry after wrapping, rotation and collision avoidance.
        val hit = Rect()
        for ((view, source) in textBlocks.asReversed()) {
            if (original) hit.set(source) else {
                if (view.visibility != VISIBLE || view.alpha == 0f) continue
                view.getHitRect(hit)
            }
            if (hit.contains(px, py)) return ZoomTarget(hit)
        }
        return null
    }

    private fun contains(target: ZoomTarget, x: Float, y: Float): Boolean {
        val pixelX = floor(x).toInt()
        val pixelY = floor(y).toInt()
        return frame.touchBounds.contains(pixelX, pixelY) &&
            (target.mask?.contains(pixelX, pixelY) ?: target.bounds.contains(pixelX, pixelY))
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (takingSnapshot && child is TranslationSwitchButtonView) return false
        return super.drawChild(canvas, child, drawingTime)
    }

    fun dismissZoom() {
        zoom?.let {
            it.stop()
            removeView(it)
        }
        zoom = null
    }

    private fun createZoom(target: ZoomTarget): EnlargedBubbleView? {
        val mask = target.mask
        val source = Rect(target.bounds)
        if (mask == null) {
            val padding = (4 * resources.displayMetrics.density).toInt()
            source.inset(-padding, -padding)
            if (!source.intersect(frame.touchBounds) ||
                !source.intersect(0, 0, frame.source.width, frame.source.height)) return null
        }
        val visible = Rect()
        if (!getLocalVisibleRect(visible)) return null
        ViewCompat.getRootWindowInsets(this)?.let { insets ->
            val safeArea = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            if (!visible.intersect(safeArea.left, safeArea.top, width - safeArea.right, height - safeArea.bottom)) {
                return null
            }
        }
        val margin = (16 * resources.displayMetrics.density).toInt()
        visible.inset(margin, margin)
        if (visible.isEmpty) return null
        if (mask == null) {
            val x = textZoomRange(source.left, source.right, downX.toInt(), visible.width())
            val y = textZoomRange(source.top, source.bottom, downY.toInt(), visible.height())
            source.set(x.first, y.first, x.last + 1, y.last + 1)
        }
        val start = RectF(source)
        val zoomScale = calculateBubbleZoomScale(source.width(), source.height(), visible.width(), visible.height())
            ?: return null
        val scale = zoomScale.actual
        val targetWidth = start.width() * scale
        val targetHeight = start.height() * scale
        val left = (start.centerX() - targetWidth / 2).coerceIn(visible.left.toFloat(),
            (visible.right - targetWidth).coerceAtLeast(visible.left.toFloat()))
        val top = (start.centerY() - targetHeight / 2).coerceIn(visible.top.toFloat(),
            (visible.bottom - targetHeight).coerceAtLeast(visible.top.toFloat()))
        val end = RectF(left, top, left + targetWidth, top + targetHeight)

        val cutout = Bitmap.createBitmap(source.width(), source.height(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cutout)
        val crop = Rect(0, 0, source.width(), source.height())
        canvas.drawBitmap(frame.source, source, crop, null)
        canvas.save()
        canvas.translate(-start.left, -start.top)
        canvas.saveLayerAlpha(start, (alpha * 255).toInt())
        takingSnapshot = true
        try {
            draw(canvas)
        } finally {
            takingSnapshot = false
            canvas.restore()
            canvas.restore()
        }

        if (mask != null) {
            val maskPixels = IntArray(mask.pixels.size) { if (mask.pixels[it]) Color.WHITE else Color.TRANSPARENT }
            val maskBitmap = Bitmap.createBitmap(maskPixels, mask.width, mask.height, Bitmap.Config.ARGB_8888)
            try {
                val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
                canvas.drawBitmap(maskBitmap, null, crop, paint)
            } finally {
                maskBitmap.recycle()
            }
        }
        if (BuildConfig.DEV_BUILD) {
            Timber.tag("BubbleZoom").d(
                "%s %dx%d, available %dx%d, target %.2fx, actual %.2fx",
                if (mask == null) "Text" else "Bubble", source.width(), source.height(),
                visible.width(), visible.height(), zoomScale.target, scale,
            )
        }
        return EnlargedBubbleView(context, cutout, start, end, ::dismissZoom)
    }
}

private class EnlargedBubbleView(
    context: Context,
    private val image: Bitmap,
    private val start: RectF,
    private val end: RectF,
    private val onClosed: () -> Unit,
) : View(context) {
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private var closing = false

    init {
        elevation = 64 * resources.displayMetrics.density
        contentDescription = context.getString(R.string.bubble_zoom_close)
        setOnClickListener {
            if (!closing) {
                closing = true
                animateTo(0f)
            }
        }
    }

    fun open() = animateTo(1f)

    fun stop() {
        animator?.removeAllListeners()
        animator?.cancel()
        animator = null
    }

    private fun animateTo(target: Float) {
        stop()
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = 240L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
                if (closing && it.animatedFraction >= 1f) post {
                    if (isAttachedToWindow) onClosed()
                }
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.argb((96 * progress).toInt(), 0, 0, 0))
        destination.set(
            start.left + (end.left - start.left) * progress,
            start.top + (end.top - start.top) * progress,
            start.right + (end.right - start.right) * progress,
            start.bottom + (end.bottom - start.bottom) * progress,
        )
        canvas.drawBitmap(image, null, destination, bitmapPaint)
    }
}
