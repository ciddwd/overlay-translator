package com.gameocr.app.capture

/** Keep the last drawable coordinate basis across transient zero-size layouts. */
internal class RegionPickerViewport {
    var width: Int = 0
        private set
    var height: Int = 0
        private set

    fun resize(region: CaptureRegion?, newWidth: Int, newHeight: Int, minSidePx: Int): CaptureRegion? {
        if (newWidth <= 0 || newHeight <= 0) return region
        val selection = RegionPickerViewportPolicy.resizeSelection(
            region, width, height, newWidth, newHeight, minSidePx,
        )
        width = newWidth
        height = newHeight
        return selection
    }
}

internal object RegionPickerViewportPolicy {
    enum class DragKind { NONE, MOVE, NW, NE, SW, SE, N, S, W, E }

    fun dragSelection(
        anchor: CaptureRegion,
        kind: DragKind,
        dx: Int,
        dy: Int,
        width: Int,
        height: Int,
        minSidePx: Int,
    ): CaptureRegion? {
        if (kind == DragKind.NONE || anchor.left < 0 || anchor.top < 0 ||
            anchor.right > width || anchor.bottom > height || !anchor.isValid()) return null
        if (kind == DragKind.MOVE) return movedCaptureRegion(anchor, dx, dy, width, height)

        // A newly drawn selection can be smaller than 40dp. Keep its opposite edge fixed
        // without forcing it to grow on the first move or creating an empty drag range.
        val minWidth = minSidePx.coerceIn(1, anchor.width)
        val minHeight = minSidePx.coerceIn(1, anchor.height)
        var (left, top, right, bottom) = anchor
        when (kind) {
            DragKind.W, DragKind.NW, DragKind.SW -> left += dx.coerceIn(-left, anchor.width - minWidth)
            DragKind.E, DragKind.NE, DragKind.SE -> right += dx.coerceIn(minWidth - anchor.width, width - right)
            else -> Unit
        }
        when (kind) {
            DragKind.N, DragKind.NW, DragKind.NE -> top += dy.coerceIn(-top, anchor.height - minHeight)
            DragKind.S, DragKind.SW, DragKind.SE -> bottom += dy.coerceIn(minHeight - anchor.height, height - bottom)
            else -> Unit
        }
        return CaptureRegion(left, top, right, bottom)
    }

    /** Shrink both margins equally when the selection toolbar nearly fills the viewport. */
    fun toolbarLeft(centerX: Int, parentWidth: Int, toolbarWidth: Int, safeMargin: Int): Int {
        val space = (parentWidth - toolbarWidth).coerceAtLeast(0)
        val margin = minOf(safeMargin, space / 2)
        return (centerX - toolbarWidth / 2).coerceIn(margin, space - margin)
    }

    /** Keep an uncommitted selection in the same relative screen area after the viewport changes. */
    fun resizeSelection(
        region: CaptureRegion?,
        oldWidth: Int,
        oldHeight: Int,
        newWidth: Int,
        newHeight: Int,
        minSidePx: Int,
    ): CaptureRegion? {
        if (region == null || newWidth <= 0 || newHeight <= 0 ||
            region.right <= region.left || region.bottom <= region.top) return null

        fun scaled(value: Int, oldExtent: Int, newExtent: Int): Int =
            if (oldExtent > 0) (value.toDouble() * newExtent / oldExtent).toInt() else value

        val minWidth = minSidePx.coerceIn(1, newWidth)
        val minHeight = minSidePx.coerceIn(1, newHeight)
        val left = scaled(region.left, oldWidth, newWidth).coerceIn(0, newWidth - minWidth)
        val top = scaled(region.top, oldHeight, newHeight).coerceIn(0, newHeight - minHeight)
        return CaptureRegion(
            left = left,
            top = top,
            right = scaled(region.right, oldWidth, newWidth).coerceIn(left + minWidth, newWidth),
            bottom = scaled(region.bottom, oldHeight, newHeight).coerceIn(top + minHeight, newHeight),
        )
    }
}
