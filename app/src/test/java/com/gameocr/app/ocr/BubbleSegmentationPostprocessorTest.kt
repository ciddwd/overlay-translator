package com.gameocr.app.ocr

import java.nio.FloatBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleSegmentationPostprocessorTest {
    @Test
    fun zoomMaskFillsTextHolesAndKeepsExteriorNotches() {
        val rows = listOf("..###..", ".#####.", "##...##", "##...##", ".##.##.", "..###..")
        val raw = BubbleSegmentationPostprocessor.InstanceMask(
            10, 20, rows.first().length, rows.size,
            rows.joinToString("").map { it == '#' }.toBooleanArray(),
        )

        val zoom = MangaMaskDebugAnalyzer.maskWithEnclosedHolesFilled(raw)

        assertFalse(raw.contains(13, 22))
        assertTrue(zoom.contains(13, 22))
        assertTrue(zoom.contains(13, 24))
        assertFalse(zoom.contains(10, 20))
        assertFalse(zoom.contains(11, 25))
    }

    @Test
    fun removesLetterboxPaddingAndMapsEightConnectedMasksToSourcePixels() {
        val box = BubbleSegmentationPostprocessor.Letterbox.create(80, 40, 16, 16)
        val logits = backgroundLogits()
        paint(logits, 0..15, 0..3) // Top padding.
        paint(logits, 2..3, 5..6)
        paint(logits, 4..5, 7..8) // Diagonal contact with the first patch.
        paint(logits, 11..12, 7..8)
        paint(logits, 15..15, 9..9) // Too small in source pixels.

        val result = BubbleSegmentationPostprocessor.process(FloatBuffer.wrap(logits), box)

        assertEquals(2, result.instanceMasks.size)
        assertEquals(2, result.detections.size)
        val joined = result.instanceMasks[0]
        assertEquals(10, joined.left)
        assertEquals(5, joined.top)
        assertTrue(joined.contains(10, 5))
        assertTrue(joined.contains(29, 24))
        assertFalse(joined.contains(29, 5))
        assertTrue(result.instanceMasks[1].contains(55, 15))
    }

    @Test
    fun confidenceLogitFiltersRegionsAndBoundaryChannelDoesNotCreateMasks() {
        val box = BubbleSegmentationPostprocessor.Letterbox.create(80, 80, 16, 16)
        val logits = backgroundLogits()
        paint(logits, 0..3, 0..3, confidence = -8f)
        for (index in 0 until 16 * 16) logits[index * 3 + 1] = 8f

        val result = BubbleSegmentationPostprocessor.process(FloatBuffer.wrap(logits), box)

        assertTrue(result.instanceMasks.isEmpty())
    }

    private fun backgroundLogits() = FloatArray(16 * 16 * 3) { -8f }

    private fun paint(logits: FloatArray, xs: IntRange, ys: IntRange, confidence: Float = 8f) {
        for (y in ys) {
            for (x in xs) {
                val offset = (y * 16 + x) * 3
                logits[offset] = 8f
                logits[offset + 2] = confidence
            }
        }
    }
}
