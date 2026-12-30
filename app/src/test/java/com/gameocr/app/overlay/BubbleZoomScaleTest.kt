package com.gameocr.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class BubbleZoomScaleTest {
    @Test fun textZoomKeepsShortBlocksAndFollowsTapsOnOversizedCaptions() {
        assertEquals(30 until 140, textZoomRange(30, 140, 90, 300))
        assertEquals(30 until 180, textZoomRange(30, 330, 30, 300))
        assertEquals(155 until 305, textZoomRange(30, 430, 230, 300))
        assertEquals(280 until 430, textZoomRange(30, 430, 429, 300))
    }

    @Test
    fun selectsScaleFromBothDimensionsAndFitsTheAvailableArea() {
        data class Case(val name: String, val width: Int, val height: Int, val expected: BubbleZoomScale?)

        listOf(
            Case("small", 100, 150, BubbleZoomScale(3f, 3f)),
            Case("exactly 20 percent of the short side", 180, 180, BubbleZoomScale(3f, 3f)),
            Case("too wide for 3x", 181, 150, BubbleZoomScale(2f, 2f)),
            Case("too tall for 3x", 100, 181, BubbleZoomScale(2f, 2f)),
            Case("regular", 300, 500, BubbleZoomScale(2f, 2f)),
            Case("wide bubble limited by available width", 600, 150, BubbleZoomScale(2f, 1.5f)),
            Case("tall bubble limited by available height", 100, 1200, BubbleZoomScale(2f, 1.5f)),
            Case("no room to enlarge", 900, 150, null),
            Case("empty bubble", 0, 150, null),
        ).forEach { case ->
            assertEquals(case.name, case.expected, calculateBubbleZoomScale(case.width, case.height, 900, 1800))
        }
    }

    @Test
    fun shortSideKeepsTheSameSizeThresholdInPortraitAndLandscape() {
        listOf(1328 to 2941, 2941 to 1328).forEach { (width, height) ->
            assertEquals(BubbleZoomScale(3f, 3f), calculateBubbleZoomScale(129, 229, width, height))
            assertEquals(BubbleZoomScale(2f, 2f), calculateBubbleZoomScale(223, 407, width, height))
            assertEquals(BubbleZoomScale(2f, 2f), calculateBubbleZoomScale(261, 369, width, height))
        }
    }
}
