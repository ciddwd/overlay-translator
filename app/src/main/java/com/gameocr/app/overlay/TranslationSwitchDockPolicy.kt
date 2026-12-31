package com.gameocr.app.overlay

import android.content.Context
import kotlin.math.roundToInt

internal enum class TranslationSwitchDockEdge { LEFT, RIGHT, TOP, BOTTOM }

/** Where the translation switch button rests: an edge plus a 0..1 position along that edge. */
internal data class TranslationSwitchDock(
    val edge: TranslationSwitchDockEdge,
    val fraction: Float,
) {
    /** Docked to the top or bottom edge, the button lies flat so it covers less text. */
    val horizontal: Boolean
        get() = edge == TranslationSwitchDockEdge.TOP || edge == TranslationSwitchDockEdge.BOTTOM
}

internal data class TranslationSwitchPosition(val left: Int, val top: Int)

internal object TranslationSwitchDockPolicy {
    val DEFAULT = TranslationSwitchDock(TranslationSwitchDockEdge.RIGHT, 0.45f)

    /** Snaps a dropped button, given by its center, to the nearest screen edge. */
    fun snap(centerX: Float, centerY: Float, screenWidth: Int, screenHeight: Int): TranslationSwitchDock {
        if (screenWidth <= 0 || screenHeight <= 0) return DEFAULT
        val x = centerX.coerceIn(0f, screenWidth.toFloat())
        val y = centerY.coerceIn(0f, screenHeight.toFloat())
        val distances = listOf(
            TranslationSwitchDockEdge.LEFT to x,
            TranslationSwitchDockEdge.RIGHT to screenWidth - x,
            TranslationSwitchDockEdge.TOP to y,
            TranslationSwitchDockEdge.BOTTOM to screenHeight - y,
        )
        val edge = distances.minBy { it.second }.first
        val fraction = when (edge) {
            TranslationSwitchDockEdge.LEFT, TranslationSwitchDockEdge.RIGHT -> y / screenHeight
            TranslationSwitchDockEdge.TOP, TranslationSwitchDockEdge.BOTTOM -> x / screenWidth
        }
        return TranslationSwitchDock(edge, fraction.coerceIn(0f, 1f))
    }

    /** Top-left corner for a button of the given size resting at [dock], kept fully on screen. */
    fun position(
        dock: TranslationSwitchDock,
        buttonWidth: Int,
        buttonHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        marginPx: Int,
    ): TranslationSwitchPosition {
        fun far(length: Int, size: Int): Int = maxOf(marginPx, length - size - marginPx)
        fun along(length: Int, size: Int): Int =
            (dock.fraction * length - size / 2f).roundToInt().coerceIn(marginPx, far(length, size))
        return when (dock.edge) {
            TranslationSwitchDockEdge.LEFT ->
                TranslationSwitchPosition(marginPx, along(screenHeight, buttonHeight))
            TranslationSwitchDockEdge.RIGHT ->
                TranslationSwitchPosition(far(screenWidth, buttonWidth), along(screenHeight, buttonHeight))
            TranslationSwitchDockEdge.TOP ->
                TranslationSwitchPosition(along(screenWidth, buttonWidth), marginPx)
            TranslationSwitchDockEdge.BOTTOM ->
                TranslationSwitchPosition(along(screenWidth, buttonWidth), far(screenHeight, buttonHeight))
        }
    }
}

/** Remembers where the user last docked the translation switch button. */
internal object TranslationSwitchDockPrefs {
    private const val PREFS_NAME = "translation_switch_button"
    private const val KEY_EDGE = "dock_edge"
    private const val KEY_FRACTION = "dock_fraction"

    fun load(context: Context): TranslationSwitchDock {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val edge = runCatching {
            TranslationSwitchDockEdge.valueOf(prefs.getString(KEY_EDGE, null).orEmpty())
        }.getOrNull() ?: return TranslationSwitchDockPolicy.DEFAULT
        val fraction = prefs.getFloat(KEY_FRACTION, TranslationSwitchDockPolicy.DEFAULT.fraction)
        return TranslationSwitchDock(edge, fraction.coerceIn(0f, 1f))
    }

    fun save(context: Context, dock: TranslationSwitchDock) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EDGE, dock.edge.name)
            .putFloat(KEY_FRACTION, dock.fraction)
            .apply()
    }
}
