package com.gameocr.app.overlay

import com.gameocr.app.overlay.LiquidFloatingContainer.DockSide
import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingButtonPositionTest {
    @Test fun resizeKeepsDockedEdgeAndVerticalCenter() {
        // 72 dp to 40 dp on a 1440 px display at 3.5x density.
        val small = floatingButtonPosition(1113, 579, 327, 352, 182, 196,
            1440, 3200, 0, DockSide.RIGHT, 300..2700)
        assertEquals(1258 to 657, small)
        assertEquals(1113 to 579, floatingButtonPosition(small.first, small.second, 182, 196, 327, 352,
            1440, 3200, 0, DockSide.RIGHT, 300..2700))
    }

    @Test fun resizeHonorsInsetFreeCenterAndScreenBounds() {
        fun resize(x: Int, y: Int, side: DockSide) = floatingButtonPosition(
            x, y, 182, 196, 254, 274, 1440, 3200, 12, side, 0..3200)
        assertEquals(12 to 461, resize(12, 500, DockSide.LEFT))
        assertEquals(1174 to 461, resize(1246, 500, DockSide.RIGHT))
        assertEquals(364 to 461, resize(400, 500, DockSide.NONE))
        assertEquals(1186 to 2926, resize(1258, 3004, DockSide.NONE))
    }

    @Test fun rightEdgeSurvivesRotationAndRepeatedCallbacks() {
        val landscape = floatingButtonX(1258, 3200, 182, 0, DockSide.RIGHT)
        assertEquals(3018, landscape)
        assertEquals(landscape, floatingButtonX(landscape, 3200, 182, 0, DockSide.RIGHT))
        assertEquals(1258, floatingButtonX(landscape, 1440, 182, 0, DockSide.RIGHT))
    }

    @Test fun honorsMarginsAndDoesNotDockFreeButtons() {
        assertEquals(12, floatingButtonX(12, 3200, 182, 12, DockSide.LEFT))
        assertEquals(3006, floatingButtonX(1246, 3200, 182, 12, DockSide.RIGHT))
        assertEquals(1258, floatingButtonX(1258, 3200, 182, 0, DockSide.NONE))
        assertEquals(1258, floatingButtonX(3018, 1440, 182, 0, DockSide.NONE))
        assertEquals(0, floatingButtonX(100, 120, 182, 12, DockSide.RIGHT))
    }
}
