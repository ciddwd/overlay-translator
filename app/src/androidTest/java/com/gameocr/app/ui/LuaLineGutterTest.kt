package com.gameocr.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LuaLineGutterTest {
    @Test
    fun numbersTrackEditorBaselinesIncludingBlankAndTrailingLines() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val script = (1..16).joinToString("\n") { line ->
            when (line) {
                4 -> "local out = " + "1234567890".repeat(80)
                5, 16 -> ""
                8 -> "-- 中文 한글"
                else -> "return $line"
            }
        }
        for (scale in listOf(0.85f, 1f, 1.5f, 2f)) {
            val density = Density(3f, scale)
            val measurer = TextMeasurer(createFontFamilyResolver(context), density, LayoutDirection.Ltr)
            val layout = measurer.measure(AnnotatedString(script), style = LuaCodeStyle, softWrap = false)
            assertEquals(16, layout.lineCount)
            val gutter = LuaLineGutter(density)
            assertTrue(gutter.width(1000) > gutter.width(16))
            val width = with(density) { gutter.width(16).roundToPx() }
            val bitmap = Bitmap.createBitmap(width, layout.size.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            gutter.draw(canvas, layout, 0f, width.toFloat(), null, Color.Red, Color.White)
            for (index in 0 until layout.lineCount) {
                val top = layout.getLineTop(index).roundToInt()
                val bottom = layout.getLineBottom(index).roundToInt()
                val inkBottom = (top until bottom).lastOrNull { y ->
                    (0 until width).any { x -> bitmap.getPixel(x, y) != 0 }
                } ?: error("Missing number on line ${index + 1} at scale $scale")
                assertTrue("Baseline drift on line ${index + 1} at scale $scale",
                    abs(inkBottom + 1 - layout.getLineBaseline(index)) <= 3f)
            }
            gutter.draw(canvas, layout, 0f, width.toFloat(), 12, Color.Red, Color.White)
            for (y in 0 until bitmap.height) {
                val expected = y >= layout.getLineTop(11) && y < layout.getLineBottom(11)
                assertEquals("Highlight at y=$y, scale=$scale", expected, bitmap.getPixel(0, y) == Color.Red.toArgb())
            }
            bitmap.recycle()
        }
    }
}
