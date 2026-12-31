package com.gameocr.app.overlay

internal data class BubbleZoomScale(val target: Float, val actual: Float)

/** A full-width caption cannot fit enlarged. Keep the tapped portion in view. */
internal fun textZoomRange(start: Int, end: Int, tap: Int, available: Int): IntRange {
    val span = end - start
    if (span < available) return start until end
    val size = (available / 2).coerceAtLeast(1)
    val first = (tap - size / 2).coerceIn(start, end - size)
    return first until first + size
}

internal fun calculateBubbleZoomScale(
    bubbleWidth: Int,
    bubbleHeight: Int,
    availableWidth: Int,
    availableHeight: Int,
): BubbleZoomScale? {
    if (bubbleWidth <= 0 || bubbleHeight <= 0) return null

    val shortSide = minOf(availableWidth, availableHeight)
    val isSmall = maxOf(bubbleWidth, bubbleHeight) * 5L <= shortSide
    val target = if (isSmall) 3f else 2f
    val actual = minOf(target, availableWidth.toFloat() / bubbleWidth, availableHeight.toFloat() / bubbleHeight)
    return if (actual > 1f) BubbleZoomScale(target, actual) else null
}
