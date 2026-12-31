package com.gameocr.app.ocr

import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt

/** Converts BubblePop's NHWC logits into the existing manga pipeline's pixel masks. */
internal object BubbleSegmentationPostprocessor {
    data class Letterbox(
        val sourceWidth: Int,
        val sourceHeight: Int,
        val inputWidth: Int,
        val inputHeight: Int,
        val scaledWidth: Int,
        val scaledHeight: Int,
        val padLeft: Int,
        val padTop: Int,
    ) {
        companion object {
            fun create(sourceWidth: Int, sourceHeight: Int, inputWidth: Int, inputHeight: Int): Letterbox {
                require(sourceWidth > 0 && sourceHeight > 0 && inputWidth > 0 && inputHeight > 0)
                val scale = minOf(inputWidth.toDouble() / sourceWidth, inputHeight.toDouble() / sourceHeight)
                val scaledWidth = (sourceWidth * scale).roundToInt().coerceIn(1, inputWidth)
                val scaledHeight = (sourceHeight * scale).roundToInt().coerceIn(1, inputHeight)
                return Letterbox(
                    sourceWidth, sourceHeight, inputWidth, inputHeight, scaledWidth, scaledHeight,
                    (inputWidth - scaledWidth) / 2, (inputHeight - scaledHeight) / 2,
                )
            }
        }
    }

    data class Detection(
        val confidence: Float,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    /** A cropped mask in source-image pixels with half-open bounds. */
    data class InstanceMask(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
        val pixels: BooleanArray,
    ) {
        init {
            require(width >= 0 && height >= 0)
            require(pixels.size == width * height)
        }

        val right: Int get() = left + width
        val bottom: Int get() = top + height

        fun contains(x: Int, y: Int): Boolean =
            x in left until right && y in top until bottom && pixels[(y - top) * width + x - left]
    }

    data class Result(
        val detections: List<Detection>,
        val instanceMasks: List<InstanceMask>,
    )

    fun process(logits: FloatBuffer, box: Letterbox): Result {
        require(logits.remaining() == box.inputWidth * box.inputHeight * CHANNELS)
        val width = box.scaledWidth
        val height = box.scaledHeight
        val labels = IntArray(width * height)
        val queue = IntArray(labels.size)
        val sourcePerX = box.sourceWidth.toDouble() / width
        val sourcePerY = box.sourceHeight.toDouble() / height
        val detections = mutableListOf<Detection>()
        val masks = mutableListOf<InstanceMask>()
        val logitsStart = logits.position()
        var label = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                val offset = logitsStart + ((y + box.padTop) * box.inputWidth + x + box.padLeft) * CHANNELS
                if (logits[offset] >= 0f) labels[index] = UNVISITED
            }
        }
        for (seed in labels.indices) {
            if (labels[seed] != UNVISITED) continue
            label++
            var count = 1
            var head = 0
            queue[0] = seed
            labels[seed] = label
            var left = width
            var top = height
            var right = 0
            var bottom = 0
            var confidenceSum = 0.0
            while (head < count) {
                val index = queue[head++]
                val x = index % width
                val y = index / width
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x + 1)
                bottom = maxOf(bottom, y + 1)
                val offset = logitsStart + ((y + box.padTop) * box.inputWidth + x + box.padLeft) * CHANNELS
                confidenceSum += sigmoid(logits[offset]) + sigmoid(logits[offset + CONFIDENCE_CHANNEL])
                for (ny in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
                    val row = ny * width
                    for (nx in maxOf(0, x - 1)..minOf(width - 1, x + 1)) {
                        val neighbor = row + nx
                        if (labels[neighbor] != UNVISITED) continue
                        labels[neighbor] = label
                        queue[count++] = neighbor
                    }
                }
            }
            val confidence = (confidenceSum / (2 * count)).toFloat()
            if (!confidence.isFinite() || confidence < MIN_SCORE ||
                count * sourcePerX * sourcePerY < MIN_SOURCE_AREA
            ) continue

            val sourceLeft = floor(left * sourcePerX).toInt()
            val sourceTop = floor(top * sourcePerY).toInt()
            val sourceRight = ceil(right * sourcePerX).toInt().coerceAtMost(box.sourceWidth)
            val sourceBottom = ceil(bottom * sourcePerY).toInt().coerceAtMost(box.sourceHeight)
            val maskWidth = sourceRight - sourceLeft
            val maskHeight = sourceBottom - sourceTop
            val pixels = BooleanArray(maskWidth * maskHeight)
            val columns = IntArray(maskWidth) { x -> ((sourceLeft + x + 0.5) / sourcePerX).toInt() }
            for (y in 0 until maskHeight) {
                val modelY = ((sourceTop + y + 0.5) / sourcePerY).toInt()
                val row = modelY * width
                for (x in 0 until maskWidth) {
                    pixels[y * maskWidth + x] = labels[row + columns[x]] == label
                }
            }
            if (pixels.none { it }) continue
            masks += InstanceMask(sourceLeft, sourceTop, maskWidth, maskHeight, pixels)
            detections += Detection(confidence, sourceLeft.toFloat(), sourceTop.toFloat(),
                sourceRight.toFloat(), sourceBottom.toFloat())
        }
        return Result(detections, masks)
    }

    private fun sigmoid(logit: Float): Double = 1.0 / (1.0 + exp(-logit.toDouble()))

    private const val CHANNELS = 3
    private const val CONFIDENCE_CHANNEL = 2
    private const val UNVISITED = -1
    private const val MIN_SCORE = 0.60f
    private const val MIN_SOURCE_AREA = 60
}
