package com.gameocr.app.overlay

import com.gameocr.app.overlay.LiquidFloatingContainer.DockSide

/** Keep the visual center on free axes and use the new window extent on docked edges. */
internal fun floatingButtonPosition(
    x: Int, y: Int, oldWidth: Int, oldHeight: Int, width: Int, height: Int,
    screenWidth: Int, screenHeight: Int, inset: Int, side: DockSide, yRange: IntRange,
): Pair<Int, Int> {
    val centeredX = x + oldWidth / 2 - width / 2
    val centeredY = y + oldHeight / 2 - height / 2
    return floatingButtonX(centeredX, screenWidth, width, inset, side) to
        centeredY.coerceIn(yRange).coerceIn(0, (screenHeight - height).coerceAtLeast(0))
}

/** Reuse the selected edge even when the old X now falls on the other half of the display. */
internal fun floatingButtonX(x: Int, screenWidth: Int, buttonWidth: Int, inset: Int, side: DockSide): Int {
    val maxX = (screenWidth - buttonWidth).coerceAtLeast(0)
    val margin = inset.coerceIn(0, maxX)
    return when (side) {
        DockSide.LEFT -> margin
        DockSide.RIGHT -> maxX - margin
        DockSide.NONE -> x.coerceIn(0, maxX)
    }
}
