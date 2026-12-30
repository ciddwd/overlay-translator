package com.gameocr.app.overlay

import com.gameocr.app.ui.theme.ThemeMode
import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class FloatingPanelPaletteTest {
    @Test
    fun explicitAppThemeOverridesTheSystemAndUnknownModesFollowIt() {
        val light = FloatingPanelPalette.colors(ThemeMode.LIGHT, systemDark = false)
        val dark = FloatingPanelPalette.colors(ThemeMode.DARK, systemDark = true)
        assertEquals(0xFFFFFFFF.toInt(), light.surface)
        assertEquals(0xFF0F172A.toInt(), dark.surface)
        assertNotEquals(light, dark)
        for (systemDark in listOf(false, true)) {
            assertEquals(light, FloatingPanelPalette.colors(ThemeMode.LIGHT, systemDark))
            assertEquals(dark, FloatingPanelPalette.colors(ThemeMode.DARK, systemDark))
            for (mode in listOf(ThemeMode.FOLLOW_SYSTEM, -1, 99)) {
                assertEquals("mode=$mode systemDark=$systemDark", if (systemDark) dark else light,
                    FloatingPanelPalette.colors(mode, systemDark))
            }
        }
    }

    @Test
    fun selectedAndUnselectedControlsHaveOpaqueSurfacesAndContrastingIcons() {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val colors = FloatingPanelPalette.colors(mode, systemDark = false)
            listOf(colors.surface, colors.actionSurface, colors.selectedSurface, colors.text,
                colors.secondaryText, colors.selectedText, colors.border).forEach {
                assertEquals("mode=$mode color=${it.toUInt().toString(16)}", 255, it ushr 24)
            }
            assertNotEquals(colors.actionSurface, colors.selectedSurface)
            assertTrue("mode=$mode selected icon", contrast(colors.selectedText, colors.selectedSurface) >= 4.5)
            assertTrue("mode=$mode unselected icon", contrast(colors.secondaryText, colors.actionSurface) >= 4.5)
        }
    }

    private fun contrast(foreground: Int, background: Int): Double {
        fun luminance(color: Int): Double {
            fun channel(shift: Int): Double {
                val value = (color ushr shift and 255) / 255.0
                return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        val a = luminance(foreground)
        val b = luminance(background)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }
}
