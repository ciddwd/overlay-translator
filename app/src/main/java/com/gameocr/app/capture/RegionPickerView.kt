package com.gameocr.app.capture

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import com.gameocr.app.capture.RegionPickerViewportPolicy.DragKind
import kotlin.math.ceil

/**
 * 双阶段截屏区域选择：
 *
 * **阶段 1 [Mode.DRAWING]** —— 屏幕一片暗，提示用户拖动新建框。手指按下 → 移动 → 抬起得到初始框，自动切到阶段 2。
 *
 * **阶段 2 [Mode.ADJUSTING]** —— 围着已有的框显示 4 角 + 4 边共 8 个 handle；用户可：
 *   - 拖任一 handle 微调单边 / 单角；
 *   - 在框内拖动整体移动；
 *   - 在框外双击 / 通过外部"重画"按钮回到 [Mode.DRAWING]。
 *
 * 浮层 ✓ / ✗ / ↩ 按钮由 [RegionPickerActivity] 在 FrameLayout 上方添加，本 View 只负责画框与
 * touch state machine。回调：
 *   - [onConfirmRequested]: 当前框可用，请保存
 *   - [onCancel]: 用户放弃
 *
 * 进入时若调用方传了 [initial]，直接以阶段 2 起步并把 initial 当作当前框；否则进阶段 1。
 */
class RegionPickerView(
    context: Context,
    private val initial: Rect?,
    private val onCancel: () -> Unit,
    /** "双击 = 选择整屏" 触发时调用。语义跟主屏「清除选框」一致：清掉 captureRegion 让下次截屏走整屏，
     *  而不是画一个铺满屏幕的 rect 让用户再按 ✓。null 时退化为旧行为（设 rect=全屏 + 等用户确认）。 */
    private val onClearAllRequested: (() -> Unit)? = null,
    /** 松手即翻译：DRAWING 阶段手指抬起后跳过 ADJUSTING，直接回调 [onDrawingComplete]。 */
    val skipAdjustment: Boolean = false,
) : View(context) {

    /** rect 变化时通知调用方（浮层按钮用它做跟随定位）。null 表示当前没有有效框。 */
    var onRectChanged: ((Rect?) -> Unit)? = null

    /** [skipAdjustment] 为 true 时，DRAWING 阶段松手触发此回调代替进入 ADJUSTING。 */
    var onDrawingComplete: ((Rect) -> Unit)? = null

    enum class Mode { DRAWING, ADJUSTING }

    private data class Handle(val kind: DragKind, val x: Float, val y: Float)

    private val mask = Paint().apply {
        color = 0x99000000.toInt()
        style = Paint.Style.FILL
    }
    private val rectStroke = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        isAntiAlias = true
    }
    private val clearInside = Paint().apply {
        color = Color.TRANSPARENT
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val handleFill = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    private val handleBorder = Paint().apply {
        color = 0xFF1976D2.toInt() // Material primary blue, 跟暗色遮罩对比清晰
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        isAntiAlias = true
    }
    private val tipPaint = Paint().apply {
        color = Color.WHITE
        textSize = sp(14f)
        isAntiAlias = true
    }
    private val sizePaint = Paint().apply {
        color = Color.WHITE
        textSize = sp(12f)
        isAntiAlias = true
    }
    private val sizeBg = Paint().apply {
        color = 0xAA000000.toInt()
        style = Paint.Style.FILL
    }

    private val handleRadius = dp(8f)
    private val handleHitRadius = dp(28f) // 触摸命中半径，比绘制半径大确保好按
    private val minSide = dp(40f).toInt()

    private var mode: Mode = if (initial != null) Mode.ADJUSTING else Mode.DRAWING
    private var rect: Rect? = initial?.let { Rect(it) }

    // DRAWING 阶段临时坐标
    private var dragStartX = 0f
    private var dragStartY = 0f

    // ADJUSTING 阶段拖动状态
    private var dragKind: DragKind = DragKind.NONE
    private var dragAnchor: CaptureRegion? = null
    private var dragDownX = 0f
    private var dragDownY = 0f
    private var lastTapTime = 0L
    private var waitForNewTouch = false
    private val viewport = RegionPickerViewport()

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null) // PorterDuff.CLEAR 需要 software layer
        isClickable = true
        isFocusable = true
    }

    /** 当前框（可能为 null，比如阶段 1 还没拉过）。 */
    fun currentRect(): Rect? = rect?.let { Rect(it) }

    fun currentMode(): Mode = mode

    /** 由浮层按钮调用：清空当前框，回到阶段 1。 */
    fun resetToDrawing() {
        rect = null
        mode = Mode.DRAWING
        dragKind = DragKind.NONE
        dragAnchor = null
        invalidate()
        onRectChanged?.invoke(rect?.let { Rect(it) })
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val sizeChanged = viewport.width > 0 && viewport.height > 0 &&
            (w != viewport.width || h != viewport.height)
        val selection = rect?.takeIf { mode == Mode.ADJUSTING || (it.width() >= 20 && it.height() >= 20) }
        rect = viewport.resize(
            selection?.let { CaptureRegion(it.left, it.top, it.right, it.bottom) },
            w, h, minSide,
        )?.let { Rect(it.left, it.top, it.right, it.bottom) }
        mode = if (rect == null) Mode.DRAWING else Mode.ADJUSTING
        dragKind = DragKind.NONE
        dragAnchor = null
        lastTapTime = 0L
        if (sizeChanged) waitForNewTouch = true
        onRectChanged?.invoke(currentRect())
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), mask)

        val r = rect
        if (r != null && r.width() > 0 && r.height() > 0) {
            canvas.drawRect(r, clearInside)
            canvas.drawRect(r, rectStroke)

            if (mode == Mode.ADJUSTING) {
                drawHandles(canvas, r)
                drawSizeLabel(canvas, r)
            }
        } else {
            // 阶段 1 提示
            val tip = context.getString(com.gameocr.app.R.string.region_picker_hint_drawing)
            canvas.drawText(tip, dp(20f), dp(64f), tipPaint)
        }
    }

    private fun drawHandles(canvas: Canvas, r: Rect) {
        for ((_, cx, cy) in handles(r)) {
            canvas.drawCircle(cx, cy, handleRadius, handleFill)
            canvas.drawCircle(cx, cy, handleRadius, handleBorder)
        }
    }

    private fun drawSizeLabel(canvas: Canvas, r: Rect) {
        val label = "${r.width()} × ${r.height()}"
        val padding = dp(6f).toInt()
        val metrics = sizePaint.fontMetrics
        val textHeight = ceil(metrics.descent - metrics.ascent).toInt()
        val labelWidth = ceil(sizePaint.measureText(label)).toInt() + padding * 2
        val labelHeight = textHeight + padding * 2
        val placement = RegionSizeLabelPlacementPolicy.place(
            selection = RegionSizeLabelRect(r.left, r.top, r.right, r.bottom),
            viewportWidth = width,
            viewportHeight = height,
            labelWidth = labelWidth,
            labelHeight = labelHeight,
            gap = ceil(handleRadius + dp(3f)).toInt(),
            margin = dp(4f).toInt(),
        ) ?: return
        canvas.drawRect(
            placement.left.toFloat(),
            placement.top.toFloat(),
            placement.right.toFloat(),
            placement.bottom.toFloat(),
            sizeBg,
        )
        val baseline = placement.top + padding - metrics.ascent
        canvas.drawText(label, (placement.left + padding).toFloat(), baseline, sizePaint)
    }

    private fun handles(r: Rect): List<Handle> {
        val cx = (r.left + r.right) / 2f
        val cy = (r.top + r.bottom) / 2f
        return listOf(
            Handle(DragKind.NW, r.left.toFloat(), r.top.toFloat()),
            Handle(DragKind.NE, r.right.toFloat(), r.top.toFloat()),
            Handle(DragKind.SW, r.left.toFloat(), r.bottom.toFloat()),
            Handle(DragKind.SE, r.right.toFloat(), r.bottom.toFloat()),
            Handle(DragKind.N, cx, r.top.toFloat()),
            Handle(DragKind.S, cx, r.bottom.toFloat()),
            Handle(DragKind.W, r.left.toFloat(), cy),
            Handle(DragKind.E, r.right.toFloat(), cy),
        )
    }

    /** 小选框的把手热区会重叠，优先选择离手指最近的把手，等距时角优先。 */
    private fun hitTest(x: Float, y: Float): DragKind {
        val r = rect ?: return DragKind.NONE
        val nearest = handles(r).filter {
            kotlin.math.abs(x - it.x) <= handleHitRadius && kotlin.math.abs(y - it.y) <= handleHitRadius
        }.minByOrNull {
            val dx = x - it.x
            val dy = y - it.y
            dx * dx + dy * dy
        }
        return nearest?.kind ?: if (r.contains(x.toInt(), y.toInt())) DragKind.MOVE else DragKind.NONE
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (waitForNewTouch) {
            if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
            waitForNewTouch = false
        }
        return when (mode) {
            Mode.DRAWING -> onTouchDrawing(event)
            Mode.ADJUSTING -> onTouchAdjusting(event)
        }
    }

    private fun onTouchDrawing(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartX = event.x
                dragStartY = event.y
                rect = Rect(event.x.toInt(), event.y.toInt(), event.x.toInt(), event.y.toInt())
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                rect = makeRect(dragStartX, dragStartY, event.x, event.y)
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                val r = rect
                if (r == null || r.width() < 20 || r.height() < 20) {
                    // 点击：双击 = 选择整屏。语义跟主屏「清除选框」一致——清掉 captureRegion 走整屏，
                    // 不画一个铺满屏幕的 rect 等用户确认。无回调时退化为旧行为。
                    val now = System.currentTimeMillis()
                    if (now - lastTapTime < 300) {
                        lastTapTime = 0
                        val handler = onClearAllRequested
                        if (handler != null) {
                            handler.invoke()
                        } else {
                            rect = Rect(0, 0, width, height)
                            mode = Mode.ADJUSTING
                            invalidate()
                        }
                    } else {
                        lastTapTime = now
                        rect = null
                        invalidate()
                    }
                } else {
                    if (skipAdjustment) {
                        onDrawingComplete?.invoke(Rect(r))
                    } else {
                        mode = Mode.ADJUSTING
                        invalidate()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                rect = null
                invalidate()
            }
        }
        return true
    }

    private fun onTouchAdjusting(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragKind = hitTest(event.x, event.y)
                dragDownX = event.x
                dragDownY = event.y
                dragAnchor = rect?.let { CaptureRegion(it.left, it.top, it.right, it.bottom) }
                if (dragKind == DragKind.NONE) {
                    // 框外按下：双击重画
                    val now = System.currentTimeMillis()
                    if (now - lastTapTime < 300) {
                        resetToDrawing()
                        lastTapTime = 0
                    } else {
                        lastTapTime = now
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                applyDrag(event.x, event.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragKind = DragKind.NONE
                dragAnchor = null
            }
        }
        return true
    }

    private fun applyDrag(x: Float, y: Float) {
        val anchor = dragAnchor ?: return
        val r = rect ?: return
        val dx = (x - dragDownX).toInt()
        val dy = (y - dragDownY).toInt()

        val next = RegionPickerViewportPolicy.dragSelection(
            anchor, dragKind, dx, dy, width, height, minSide,
        ) ?: return
        r.set(next.left, next.top, next.right, next.bottom)
        invalidate()
        onRectChanged?.invoke(rect?.let { Rect(it) })
    }

    private fun makeRect(sx: Float, sy: Float, ex: Float, ey: Float): Rect {
        val l = minOf(sx, ex).toInt().coerceAtLeast(0)
        val t = minOf(sy, ey).toInt().coerceAtLeast(0)
        val r = maxOf(sx, ex).toInt().coerceAtMost(width)
        val b = maxOf(sy, ey).toInt().coerceAtMost(height)
        return Rect(l, t, r, b)
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    /** 让 Activity 浮层"取消"按钮触达底层 onCancel 回调。 */
    fun requestCancel() = onCancel()
}
