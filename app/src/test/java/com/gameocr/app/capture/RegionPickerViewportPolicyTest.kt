package com.gameocr.app.capture

import com.gameocr.app.capture.RegionPickerViewportPolicy.DragKind
import org.junit.Assert.*
import org.junit.Test

class RegionPickerViewportPolicyTest {
    @Test fun smallSelectionsAtEveryScreenEdgeCanExpandWithoutJumping() {
        fun drag(anchor: CaptureRegion, kind: DragKind, dx: Int, dy: Int) =
            RegionPickerViewportPolicy.dragSelection(anchor, kind, dx, dy, 1080, 2400, 144)

        // Each fixed edge is closer than 40dp (144px) to its corresponding screen edge.
        for (kind in listOf(DragKind.NW, DragKind.NE, DragKind.SW, DragKind.SE,
                DragKind.N, DragKind.S, DragKind.W, DragKind.E)) {
            val west = kind in listOf(DragKind.W, DragKind.NW, DragKind.SW)
            val east = kind in listOf(DragKind.E, DragKind.NE, DragKind.SE)
            val north = kind in listOf(DragKind.N, DragKind.NW, DragKind.NE)
            val south = kind in listOf(DragKind.S, DragKind.SW, DragKind.SE)
            val left = if (east) 960 else 60
            val top = if (south) 2280 else 60
            val anchor = CaptureRegion(left, top, left + 60, top + 60)
            val dx = if (west) -500 else 500
            val dy = if (north) -500 else 500
            assertEquals(kind.name, anchor, drag(anchor, kind, 0, 0))
            assertEquals(kind.name, anchor, drag(anchor, kind, -dx, -dy))
            assertEquals(kind.name, CaptureRegion(
                if (west) 0 else anchor.left, if (north) 0 else anchor.top,
                if (east) 1080 else anchor.right, if (south) 2400 else anchor.bottom,
            ), drag(anchor, kind, dx, dy))
        }
    }

    @Test fun draggingPreservesTheMinimumOnEachAxisAndIgnoresStaleBounds() {
        val anchor = CaptureRegion(60, 90, 120, 390)
        fun drag(kind: DragKind, width: Int = 1080) =
            RegionPickerViewportPolicy.dragSelection(anchor, kind, 2000, 3000, width, 2400, 144)
        assertEquals(CaptureRegion(60, 246, 120, 390), drag(DragKind.NW))
        assertEquals(CaptureRegion(1020, 2100, 1080, 2400), drag(DragKind.MOVE))
        assertNull(drag(DragKind.NONE))
        assertNull(drag(DragKind.SE, width = 100))
        assertNull(drag(DragKind.MOVE, width = 0))
    }

    @Test fun toolbarSharesTheRemainingSpaceOnHighDensityScreens() {
        // vivo V2403A: 16dp = 57px, but only 57px remain for both margins.
        for (centerX in 0..1080) {
            val left = RegionPickerViewportPolicy.toolbarLeft(centerX, 1080, 1023, 57)
            assertTrue("centerX=$centerX, left=$left", left in 28..29)
        }
    }

    @Test fun toolbarStaysInBoundsAndPreservesNormalMargins() {
        for (parentWidth in listOf(320, 720, 1080, 2400)) {
            for (toolbarWidth in 1..(parentWidth + 100)) {
                val space = parentWidth - toolbarWidth
                for (centerX in listOf(0, parentWidth / 2, parentWidth)) {
                    val left = RegionPickerViewportPolicy.toolbarLeft(centerX, parentWidth, toolbarWidth, 57)
                    when {
                        space <= 0 -> assertEquals(0, left)
                        space < 114 -> assertTrue(kotlin.math.abs(left - (space - left)) <= 1)
                        else -> assertEquals((centerX - toolbarWidth / 2).coerceIn(57, space - 57), left)
                    }
                }
            }
        }
    }

    @Test fun differentResolutionsAndAspectRatiosKeepTheSelectionProportional_tableDriven() {
        data class Case(val oldW: Int, val oldH: Int, val newW: Int, val newH: Int,
                        val region: CaptureRegion, val expected: CaptureRegion)
        listOf(
            Case(1080, 2400, 2400, 1080, CaptureRegion(108, 240, 972, 2160), CaptureRegion(240, 108, 2160, 972)),
            Case(1080, 2400, 720, 1600, CaptureRegion(108, 240, 972, 2160), CaptureRegion(72, 160, 648, 1440)),
            Case(720, 1600, 1440, 3200, CaptureRegion(72, 160, 648, 1440), CaptureRegion(144, 320, 1296, 2880)),
            Case(2560, 1600, 1600, 2560, CaptureRegion(256, 160, 2304, 1440), CaptureRegion(160, 256, 1440, 2304)),
            Case(1080, 2520, 2200, 1800, CaptureRegion(108, 252, 972, 2268), CaptureRegion(220, 180, 1980, 1620)),
            Case(2200, 1800, 1080, 2520, CaptureRegion(220, 180, 1980, 1620), CaptureRegion(108, 252, 972, 2268)),
            Case(1000, 2000, 981, 2055, CaptureRegion(100, 400, 900, 1600), CaptureRegion(98, 411, 882, 1644)),
        ).forEach { case ->
            val viewport = RegionPickerViewport()
            assertEquals(case.region, viewport.resize(case.region, case.oldW, case.oldH, 40))
            assertEquals(case.toString(), case.expected,
                viewport.resize(case.region, case.newW, case.newH, 40))
        }
    }

    @Test fun transientInvalidLayoutsDoNotDestroyTheLastSelectionCoordinateBasis_tableDriven() {
        for ((width, height) in listOf(0 to 0, 0 to 2400, 1080 to 0, -1 to 2400)) {
            val viewport = RegionPickerViewport()
            val initial = CaptureRegion(108, 240, 972, 2160)
            var region = viewport.resize(initial, 1080, 2400, 40)
            assertEquals(initial, region)
            region = viewport.resize(region, width, height, 40)
            assertEquals(initial, region)
            assertEquals(1080, viewport.width)
            assertEquals(2400, viewport.height)
            assertEquals(CaptureRegion(72, 160, 648, 1440), viewport.resize(region, 720, 1600, 40))
        }
    }

    @Test fun viewportTracksSizeWithNoSelectionAndResetDoesNotRestoreAnOldRect() {
        val viewport = RegionPickerViewport()
        assertNull(viewport.resize(null, 1080, 2400, 40))
        assertNull(viewport.resize(null, 2400, 1080, 40))
        assertEquals(CaptureRegion(72, 160, 648, 1440),
            viewport.resize(CaptureRegion(240, 108, 2160, 972), 720, 1600, 40))
        assertNull(viewport.resize(null, 1440, 3200, 40))
        assertNull(viewport.resize(null, 720, 1600, 40))
    }

    @Test fun selectionFollowsBothRotationDirectionsAndInitialLayout_tableDriven() {
        data class Case(val oldW: Int, val oldH: Int, val newW: Int, val newH: Int,
                        val region: CaptureRegion, val expected: CaptureRegion)
        listOf(
            Case(1000, 2000, 2000, 1000, CaptureRegion(100, 400, 900, 1600), CaptureRegion(200, 200, 1800, 800)),
            Case(2000, 1000, 1000, 2000, CaptureRegion(200, 200, 1800, 800), CaptureRegion(100, 400, 900, 1600)),
            Case(1000, 2000, 1000, 2000, CaptureRegion(100, 400, 900, 1600), CaptureRegion(100, 400, 900, 1600)),
            Case(0, 0, 1000, 2000, CaptureRegion(100, 400, 900, 1600), CaptureRegion(100, 400, 900, 1600)),
            Case(1000, 2000, 2000, 1000, CaptureRegion(0, 0, 1000, 2000), CaptureRegion(0, 0, 2000, 1000)),
        ).forEach { case ->
            assertEquals(case.toString(), case.expected, RegionPickerViewportPolicy.resizeSelection(
                case.region, case.oldW, case.oldH, case.newW, case.newH, 40))
        }
    }

    @Test fun edgesSmallWindowsAndOversizedSavedSelectionsRemainInsideTheViewport_tableDriven() {
        val regions = listOf(CaptureRegion(-200, -100, 1200, 2400), CaptureRegion(990, 1990, 1000, 2000),
            CaptureRegion(9000, 9000, 9500, 9500), CaptureRegion(10, 20, 100, 200))
        for ((width, height) in listOf(2000 to 1000, 1000 to 2000, 20 to 30, 1 to 1)) {
            for (region in regions) {
                val result = requireNotNull(RegionPickerViewportPolicy.resizeSelection(region, 1000, 2000, width, height, 40))
                assertTrue(result.toString(), result.left >= 0 && result.top >= 0)
                assertTrue(result.toString(), result.right <= width && result.bottom <= height)
                assertTrue(result.width >= minOf(40, width))
                assertTrue(result.height >= minOf(40, height))
            }
        }
    }

    @Test fun missingSelectionAndInvalidGeometryDoNotCreateASelection_tableDriven() {
        for (region in listOf(null, CaptureRegion(10, 10, 10, 30), CaptureRegion(50, 50, 10, 10))) {
            assertNull(RegionPickerViewportPolicy.resizeSelection(region, 1000, 2000, 2000, 1000, 40))
        }
        for ((width, height) in listOf(0 to 1000, 2000 to 0, -1 to 1000)) {
            assertNull(RegionPickerViewportPolicy.resizeSelection(CaptureRegion(10, 10, 100, 100), 1000, 2000, width, height, 40))
        }
    }

    @Test fun repeatedRotationKeepsTheUncommittedSelectionAndDoesNotMutateTheInput() {
        val original = CaptureRegion(100, 400, 900, 1600)
        var current = original
        repeat(4) {
            current = requireNotNull(RegionPickerViewportPolicy.resizeSelection(current, 1000, 2000, 2000, 1000, 40))
            current = requireNotNull(RegionPickerViewportPolicy.resizeSelection(current, 2000, 1000, 1000, 2000, 40))
        }
        assertEquals(original, current)
        assertEquals(CaptureRegion(100, 400, 900, 1600), original)
    }
}
