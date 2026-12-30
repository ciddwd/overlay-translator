package com.gameocr.app.ocr

import kotlin.math.sqrt

/** Visits the exact union of the integer disks around one connected stroke. */
internal class StrokeDiskCoverage(private val width: Int, private val height: Int) {
    private var differences = IntArray(0)
    private val extents = mutableMapOf<Int, IntArray>()

    fun forEachCoveredPixel(
        centers: IntArray,
        count: Int,
        bounds: BubbleClusterer.IntRect,
        radius: Int,
        visit: (Int) -> Unit,
    ) {
        val left = (bounds.left - radius).coerceAtLeast(0)
        val top = (bounds.top - radius).coerceAtLeast(0)
        val right = (bounds.right + radius).coerceAtMost(width)
        val bottom = (bounds.bottom + radius).coerceAtMost(height)
        val stride = right - left + 1 // One extra column closes a run at the right edge.
        val size = stride * (bottom - top)
        if (differences.size < size) differences = IntArray(size)
        val horizontalReach = extents.getOrPut(radius) {
            IntArray(radius + 1) { dy -> sqrt((radius * radius - dy * dy).toDouble()).toInt() }
        }
        for (position in 0 until count) {
            val center = centers[position]
            val x = center % width
            val y = center / width
            for (row in maxOf(top, y - radius) until minOf(bottom, y + radius + 1)) {
                val reach = horizontalReach[kotlin.math.abs(row - y)]
                val offset = (row - top) * stride - left
                differences[offset + maxOf(left, x - reach)]++
                differences[offset + minOf(right, x + reach + 1)]--
            }
        }
        for (row in top until bottom) {
            val rowIndex = row * width
            val rowStart = (row - top) * stride
            var covered = 0
            for (column in 0 until stride - 1) {
                val index = rowStart + column
                covered += differences[index]
                differences[index] = 0
                if (covered > 0) visit(rowIndex + left + column)
            }
            differences[rowStart + stride - 1] = 0
        }
    }
}
