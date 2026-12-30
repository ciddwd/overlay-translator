package com.gameocr.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationSwitchDockPolicyTest {
    private val screenW = 1080
    private val screenH = 2400

    @Test
    fun snap_picksNearestEdgeAndKeepsPositionAlongIt_tableDriven() {
        data class Case(
            val name: String,
            val x: Float,
            val y: Float,
            val edge: TranslationSwitchDockEdge,
            val fraction: Float,
        )

        listOf(
            Case("near right middle", 1000f, 1200f, TranslationSwitchDockEdge.RIGHT, 0.5f),
            Case("near left upper", 40f, 600f, TranslationSwitchDockEdge.LEFT, 0.25f),
            Case("near top", 540f, 30f, TranslationSwitchDockEdge.TOP, 0.5f),
            Case("near bottom", 270f, 2380f, TranslationSwitchDockEdge.BOTTOM, 0.25f),
            Case("dragged past the right edge clamps", 2000f, 1200f, TranslationSwitchDockEdge.RIGHT, 0.5f),
            Case("dragged above the screen clamps", 540f, -50f, TranslationSwitchDockEdge.TOP, 0.5f),
        ).forEach { case ->
            val dock = TranslationSwitchDockPolicy.snap(case.x, case.y, screenW, screenH)
            assertEquals(case.name, case.edge, dock.edge)
            assertEquals(case.name, case.fraction, dock.fraction, 0.001f)
        }
    }

    @Test
    fun snap_withUnknownScreenSize_fallsBackToDefault() {
        assertEquals(TranslationSwitchDockPolicy.DEFAULT, TranslationSwitchDockPolicy.snap(10f, 10f, 0, 0))
    }

    @Test
    fun position_staysOnScreenAndHugsTheEdge_tableDriven() {
        data class Case(
            val name: String,
            val dock: TranslationSwitchDock,
            val width: Int,
            val height: Int,
            val expected: TranslationSwitchPosition,
        )
        val margin = 16

        listOf(
            Case(
                "right edge centred on fraction",
                TranslationSwitchDock(TranslationSwitchDockEdge.RIGHT, 0.5f), 104, 294,
                TranslationSwitchPosition(1080 - 104 - margin, 1200 - 147),
            ),
            Case(
                "left edge near top is clamped below margin",
                TranslationSwitchDock(TranslationSwitchDockEdge.LEFT, 0f), 104, 294,
                TranslationSwitchPosition(margin, margin),
            ),
            Case(
                "bottom edge lies flat and clamps at far end",
                TranslationSwitchDock(TranslationSwitchDockEdge.BOTTOM, 1f), 294, 104,
                TranslationSwitchPosition(1080 - 294 - margin, 2400 - 104 - margin),
            ),
            Case(
                "top edge",
                TranslationSwitchDock(TranslationSwitchDockEdge.TOP, 0.5f), 294, 104,
                TranslationSwitchPosition(540 - 147, margin),
            ),
        ).forEach { case ->
            val position = TranslationSwitchDockPolicy.position(
                case.dock, case.width, case.height, screenW, screenH, margin,
            )
            assertEquals(case.name, case.expected, position)
        }
    }

    @Test
    fun dock_liesFlatOnlyOnTopAndBottomEdges() {
        TranslationSwitchDockEdge.entries.forEach { edge ->
            val expected = edge == TranslationSwitchDockEdge.TOP || edge == TranslationSwitchDockEdge.BOTTOM
            assertEquals(edge.name, expected, TranslationSwitchDock(edge, 0.5f).horizontal)
        }
    }
}
