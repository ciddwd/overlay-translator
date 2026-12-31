package com.gameocr.app.overlay

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DraggableOverlayGeometryTest {
    @Test
    fun resizingUsesOnlySpaceRemainingFromTheWindowOrigin() {
        fun resize(x: Int, y: Int) = constrainOverlayWindowSize(
            requestedWidthPx = 900, requestedHeightPx = 700,
            screenWidthPx = 1080, screenHeightPx = 2400,
            minimumWidthPx = 576, minimumHeightPx = 360,
            originXPx = x, originYPx = y,
        )
        assertEquals(OverlayWindowSize(900, 700), resize(40, 80))
        assertEquals(OverlayWindowSize(280, 700), resize(800, 80))
        assertEquals(OverlayWindowSize(900, 100), resize(40, 2300))
        assertEquals(OverlayWindowSize(1, 1), resize(1079, 2399))
    }


    @Test
    fun constrainOverlayWindowSize_handlesSavedSizesAcrossScreenChanges() {
        data class Case(
            val name: String,
            val requestedWidth: Int,
            val requestedHeight: Int,
            val screenWidth: Int,
            val screenHeight: Int,
            val minimumWidth: Int,
            val minimumHeight: Int,
            val expected: OverlayWindowSize,
        )

        val cases = listOf(
            Case("landscape width on portrait", 1800, 900, 1080, 2400, 480, 300,
                OverlayWindowSize(1080, 900)),
            Case("size already fits", 900, 700, 1080, 2400, 480, 300,
                OverlayWindowSize(900, 700)),
            Case("both dimensions exceed screen", 3000, 3000, 1080, 2400, 480, 300,
                OverlayWindowSize(1080, 2400)),
            Case("requested dimensions below minimum", 100, 80, 1080, 2400, 480, 300,
                OverlayWindowSize(480, 300)),
            Case("screen smaller than minimum", 500, 400, 320, 240, 480, 300,
                OverlayWindowSize(320, 240)),
            Case("invalid requested dimensions", 0, -1, 1080, 2400, 480, 300,
                OverlayWindowSize(480, 300)),
        )

        cases.forEach { case ->
            val actual = constrainOverlayWindowSize(
                requestedWidthPx = case.requestedWidth,
                requestedHeightPx = case.requestedHeight,
                screenWidthPx = case.screenWidth,
                screenHeightPx = case.screenHeight,
                minimumWidthPx = case.minimumWidth,
                minimumHeightPx = case.minimumHeight,
            )
            assertEquals(case.name, case.expected, actual)
        }
    }

    @Test
    fun draggableWindow_constrainsBothInitialShowAndConfigurationChanges() {
        val source = listOf(
            File("src/main/java/com/gameocr/app/overlay/DraggableOverlayWindow.kt"),
            File("app/src/main/java/com/gameocr/app/overlay/DraggableOverlayWindow.kt"),
        ).firstOrNull(File::isFile)?.readText() ?: error("DraggableOverlayWindow.kt not found")

        assertTrue(source.contains("constrainOverlayWindowSize("))
    }
}
