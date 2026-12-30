package com.gameocr.app.ocr

import com.gameocr.app.ocr.BubbleClusterer.IntRect
import kotlin.math.abs

/** Detects adjacent stacks of horizontal line boxes bridged by a bad detector crop. */
internal object CompoundBubbleColumns {
    data class Line(val index: Int, val bounds: IntRect, val needsRecognition: Boolean = false)
    data class Column(val center: Int, val lines: List<Line>)

    fun find(boxes: List<IntRect>, split: (IntRect, Int, Int) -> Pair<IntRect, IntRect>?): List<List<Column>> {
        if (boxes.size < 5) return emptyList()
        val heights = boxes.map { it.height }.filter { it > 0 }.sorted()
        val height = heights.getOrNull(heights.size / 2)?.coerceAtLeast(1) ?: return emptyList()
        val rows = boxes.indices.filter { boxes[it].height in height / 2..height * 2 && boxes[it].width >= boxes[it].height }
        val bands = mutableListOf<MutableList<Int>>()
        var bandBottom = 0
        for (index in rows.sortedBy { boxes[it].top }) {
            val box = boxes[index]
            if (bands.isEmpty() || box.top - bandBottom > height) {
                bands.add(mutableListOf())
                bandBottom = box.bottom
            }
            bands.last().add(index)
            bandBottom = maxOf(bandBottom, box.bottom)
        }
        return bands.mapNotNull { band -> columnsInBand(boxes, band, height, split) }
    }

    private fun columnsInBand(
        boxes: List<IntRect>, band: List<Int>, height: Int,
        split: (IntRect, Int, Int) -> Pair<IntRect, IntRect>?,
    ): List<Column>? {
        val anchors = mutableListOf<MutableList<IntRect>>()
        for (box in band.map(boxes::get).filter { it.width <= height * 4 }.sortedBy { it.centerX() }) {
            val stack = anchors.lastOrNull()
            if (stack == null || box.centerX() - stack.first().centerX() > height * 1.25f) {
                anchors.add(mutableListOf(box))
            } else {
                stack.add(box)
            }
        }
        val centers = anchors.filter { it.size >= 2 && it.maxOf(IntRect::top) - it.minOf(IntRect::top) >= height }
            .map { stack -> stack.map { it.centerX() }.sorted().let { it[it.size / 2] } }
        if (centers.size !in 2..5 || centers.zipWithNext().any { (left, right) -> right - left < height * 2.5f }) {
            return null
        }
        val lines = List(centers.size) { mutableListOf<Line>() }
        val linked = BooleanArray(centers.size - 1)
        for (index in band) {
            val box = boxes[index]
            val crossed = centers.indices.filter { centers[it] in box.left + height / 3..box.right - height / 3 }
            when (crossed.size) {
                0, 1 -> {
                    val lane = crossed.firstOrNull() ?: centers.indices.minBy { abs(centers[it] - box.centerX()) }
                    if (abs(centers[lane] - box.centerX()) <= height * 1.5f) lines[lane].add(Line(index, box))
                }
                2 -> {
                    val (left, right) = crossed
                    val (first, second) = split(box, centers[left], centers[right]) ?: return null
                    linked[left] = true
                    lines[left].add(Line(index, first, true))
                    lines[right].add(Line(index, second, true))
                }
                else -> return null
            }
        }
        if (linked.none { it } || lines.any { it.size < 2 }) return null
        // A nearby third stack belongs to this band only when all of its lines have peers
        // in the same vertical span. Panel gutters keep unrelated stacks in separate bands.
        val top = lines.maxOf { column -> column.minOf { it.bounds.top } }
        val bottom = lines.minOf { column -> column.maxOf { it.bounds.bottom } }
        if (bottom - top < height * 2) return null
        return centers.zip(lines) { center, members -> Column(center, members.sortedBy { it.bounds.top }) }
    }

    /** Find the widest clear gutter near the expected cut inside the bridged line. */
    fun splitLine(box: IntRect, leftCenter: Int, rightCenter: Int, luminance: IntArray): Pair<IntRect, IntRect>? {
        if (luminance.size != box.width * box.height || box.width < 3 || box.height < 1) return null
        val clear = BooleanArray(box.width) { x ->
            (0 until box.height).all { y -> luminance[y * box.width + x] >= 224 }
        }
        val gap = rightCenter - leftCenter
        val from = (leftCenter - box.left + gap / 4).coerceAtLeast(1)
        val until = (rightCenter - box.left - gap / 4).coerceAtMost(box.width - 1)
        var bestStart = 0
        var bestLength = 0
        var x = from
        while (x < until) {
            if (!clear[x]) { x++; continue }
            val start = x
            while (x < until && clear[x]) x++
            if (x - start > bestLength) {
                bestStart = start
                bestLength = x - start
            }
        }
        if (bestLength < maxOf(2, box.height / 8)) return null
        val cut = bestStart + bestLength / 2
        fun crop(start: Int, end: Int): IntRect? {
            val first = (start until end).firstOrNull { !clear[it] } ?: return null
            val last = (end - 1 downTo start).first { !clear[it] }
            if (last - first + 1 < box.height / 2) return null
            val padding = maxOf(1, box.height / 8)
            return IntRect(box.left + maxOf(start, first - padding), box.top,
                box.left + minOf(end, last + 1 + padding), box.bottom)
        }
        return (crop(0, cut) ?: return null) to (crop(cut, box.width) ?: return null)
    }

    private fun IntRect.centerX(): Int = left + width / 2
}
