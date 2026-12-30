package com.gameocr.app.ocr

import com.gameocr.app.ocr.BubbleClusterer.IntRect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StrokeDiskCoverageTest {
    @Test
    fun scanlineUnionMatchesPerPixelDisksAcrossCropEdgesAndScratchReuse() {
        val width = 31
        val height = 23
        val coverage = StrokeDiskCoverage(width, height)
        val random = java.util.Random(63L)
        val cases = listOf(
            intArrayOf(0),
            intArrayOf(width * height - 1, width * height - 2, width * (height - 2) - 1),
            IntArray(20) { width * 8 + 5 + it },
            IntArray(94) { random.nextInt(width * height) },
            IntArray(65) { i -> (6 + i / 8) * width + 8 + i % 8 },
        )
        for (radius in listOf(1, 11, 0, 3, 20, 2)) {
            cases.forEach { centers ->
                val expected = BooleanArray(width * height)
                centers.forEach { center ->
                    val x = center % width
                    val y = center / width
                    for (dy in -radius..radius) for (dx in -radius..radius) {
                        if (dx * dx + dy * dy > radius * radius) continue
                        if (x + dx in 0 until width && y + dy in 0 until height) {
                            expected[(y + dy) * width + x + dx] = true
                        }
                    }
                }
                val bounds = IntRect(
                    centers.minOf { it % width }, centers.minOf { it / width },
                    centers.maxOf { it % width } + 1, centers.maxOf { it / width } + 1,
                )
                val actual = BooleanArray(width * height)
                coverage.forEachCoveredPixel(centers, centers.size, bounds, radius) { index ->
                    assertFalse("radius=$radius index=$index visited twice", actual[index])
                    actual[index] = true
                }
                assertArrayEquals("radius=$radius centers=${centers.size}", expected, actual)
            }
        }
    }

    @Test
    fun cachedColorFeaturesKeepThresholdEdgesAndUnsignedLuminance() {
        val colors = intArrayOf(0xff000000.toInt(), 0xff181800.toInt(), 0xff191900.toInt(),
            0xff808080.toInt(), 0xffffffff.toInt(), 0x0000ff00)
        val analysis = TextRepairPixelAnalysis(colors)
        assertArrayEquals(booleanArrayOf(true, true, false, true, true, false), analysis.grayscale)
        assertArrayEquals(intArrayOf(0, 21, 22, 128, 255, 149),
            IntArray(colors.size) { analysis.luminance[it].toInt() and 255 })
    }
}
