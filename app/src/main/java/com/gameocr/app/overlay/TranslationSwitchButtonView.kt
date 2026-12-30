package com.gameocr.app.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import com.gameocr.app.R
import com.gameocr.app.data.ThemeModePrefs
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Floating pill on block results: show translation or show original.
 *
 * Lives inside the full-screen block overlay root. Dragging moves it; on release it snaps to the
 * nearest screen edge, lying flat when docked to the top or bottom edge.
 */
@SuppressLint("ViewConstructor")
internal class TranslationSwitchButtonView(
    context: Context,
    initialDock: TranslationSwitchDock,
    private val onShowOriginalChanged: (Boolean) -> Unit,
    private val onDocked: (TranslationSwitchDock) -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val translationButton = pillButton(
        R.drawable.ic_overlay_switch_translation,
        R.string.overlay_switch_show_translation,
    ) { setShowingOriginal(false, notify = true) }
    private val originalButton = pillButton(
        R.drawable.ic_overlay_switch_original,
        R.string.overlay_switch_show_original,
    ) { setShowingOriginal(true, notify = true) }
    private lateinit var palette: FloatingPanelColors

    var dock: TranslationSwitchDock = initialDock
        private set
    var showingOriginal: Boolean = false
        private set

    private var downRawX = 0f
    private var downRawY = 0f
    private var downLeft = 0
    private var downTop = 0
    private var dragging = false

    init {
        // Keep translation and original in the same order in RTL locales.
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER
        val padding = dp(PILL_PADDING_DP)
        setPadding(padding, padding, padding, padding)
        elevation = dp(6).toFloat()
        addView(translationButton)
        addView(originalButton)
        applyOrientation()
        refreshTheme()
        ThemeModePrefs.observe(this, ::refreshTheme)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshTheme()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshTheme()
    }

    fun refreshTheme() {
        val next = FloatingPanelPalette.colors(context)
        if (::palette.isInitialized && palette == next) return
        palette = next
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(PILL_THICKNESS_DP) / 2f
            setColor(palette.surface)
            setStroke(dp(1), palette.border)
        }
        refreshSelection()
    }

    /** Pill size for the current orientation; used to place it before the first layout pass. */
    fun pillWidth(): Int = if (dock.horizontal) pillLength() else dp(PILL_THICKNESS_DP)

    fun pillHeight(): Int = if (dock.horizontal) dp(PILL_THICKNESS_DP) else pillLength()

    /** Places the pill at [dock] inside a parent of the given size. */
    fun placeIn(parentWidth: Int, parentHeight: Int) {
        val position = TranslationSwitchDockPolicy.position(
            dock = dock,
            buttonWidth = pillWidth(),
            buttonHeight = pillHeight(),
            screenWidth = parentWidth,
            screenHeight = parentHeight,
            marginPx = dp(EDGE_MARGIN_DP),
        )
        val params = (layoutParams as? FrameLayout.LayoutParams)
            ?: FrameLayout.LayoutParams(pillWidth(), pillHeight())
        params.width = pillWidth()
        params.height = pillHeight()
        // Absolute LEFT, not START: margins are physical screen coordinates even in RTL locales.
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.leftMargin = position.left
        params.topMargin = position.top
        layoutParams = params
    }

    fun setShowingOriginal(original: Boolean, notify: Boolean) {
        if (showingOriginal == original) return
        showingOriginal = original
        refreshSelection()
        if (notify) onShowOriginalChanged(original)
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startGesture(event)
            MotionEvent.ACTION_MOVE -> if (!dragging && pastSlop(event)) dragging = true
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startGesture(event)
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && pastSlop(event)) dragging = true
                if (dragging) moveBy(event.rawX - downRawX, event.rawY - downRawY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) snapToEdge()
                dragging = false
            }
        }
        // Swallow touches on the pill so they never reach the overlay root, which closes results.
        return true
    }

    private fun startGesture(event: MotionEvent) {
        downRawX = event.rawX
        downRawY = event.rawY
        val params = layoutParams as? FrameLayout.LayoutParams
        downLeft = params?.leftMargin ?: left
        downTop = params?.topMargin ?: top
        dragging = false
    }

    private fun pastSlop(event: MotionEvent): Boolean =
        abs(event.rawX - downRawX) > touchSlop || abs(event.rawY - downRawY) > touchSlop

    private fun moveBy(dx: Float, dy: Float) {
        val params = layoutParams as? FrameLayout.LayoutParams ?: return
        val parentView = parent as? View ?: return
        params.leftMargin = (downLeft + dx.roundToInt()).coerceIn(0, (parentView.width - width).coerceAtLeast(0))
        params.topMargin = (downTop + dy.roundToInt()).coerceIn(0, (parentView.height - height).coerceAtLeast(0))
        layoutParams = params
    }

    private fun snapToEdge() {
        val parentView = parent as? View ?: return
        val params = layoutParams as? FrameLayout.LayoutParams ?: return
        val next = TranslationSwitchDockPolicy.snap(
            centerX = params.leftMargin + width / 2f,
            centerY = params.topMargin + height / 2f,
            screenWidth = parentView.width,
            screenHeight = parentView.height,
        )
        dock = next
        applyOrientation()
        placeIn(parentView.width, parentView.height)
        onDocked(next)
    }

    private fun applyOrientation() {
        orientation = if (dock.horizontal) HORIZONTAL else VERTICAL
    }

    private fun refreshSelection() {
        styleButton(translationButton, selected = !showingOriginal)
        styleButton(originalButton, selected = showingOriginal)
    }

    private fun styleButton(button: ImageButton, selected: Boolean) {
        button.isSelected = selected
        val surface = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (selected) palette.selectedSurface else palette.actionSurface)
        }
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(android.graphics.Color.WHITE)
        }
        button.background = RippleDrawable(
            ColorStateList.valueOf((palette.text and 0x00FFFFFF) or 0x1F000000), surface, mask,
        )
        button.imageTintList = ColorStateList.valueOf(if (selected) palette.selectedText else palette.secondaryText)
    }

    private fun pillButton(iconRes: Int, labelRes: Int, onClick: () -> Unit): ImageButton =
        ImageButton(context).apply {
            setImageResource(iconRes)
            contentDescription = context.getString(labelRes)
            scaleType = android.widget.ImageView.ScaleType.CENTER
            setPadding(0, 0, 0, 0)
            layoutParams = LayoutParams(dp(BUTTON_SIZE_DP), dp(BUTTON_SIZE_DP))
            setOnClickListener { onClick() }
        }

    private fun pillLength(): Int =
        dp(PILL_PADDING_DP) * 2 + dp(BUTTON_SIZE_DP) * 2

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private companion object {
        const val BUTTON_SIZE_DP = 44
        const val PILL_PADDING_DP = 4
        const val PILL_THICKNESS_DP = BUTTON_SIZE_DP + PILL_PADDING_DP * 2
        const val EDGE_MARGIN_DP = 8
    }
}
