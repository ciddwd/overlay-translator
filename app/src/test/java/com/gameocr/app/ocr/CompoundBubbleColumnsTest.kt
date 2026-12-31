package com.gameocr.app.ocr

import com.gameocr.app.ocr.BubbleClusterer.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompoundBubbleColumnsTest {
    @Test
    fun `recovers three stacks from the device line boxes only with a clear gutter`() {
        val lines = listOf(
            IntRect(1193, 1737, 1262, 1772), IntRect(891, 1744, 956, 1778),
            IntRect(1062, 1771, 1116, 1804), IntRect(1183, 1773, 1272, 1809),
            IntRect(881, 1780, 966, 1816), IntRect(1010, 1811, 1181, 1841),
            IntRect(1181, 1812, 1257, 1841), IntRect(898, 1818, 949, 1851),
            IntRect(1058, 1847, 1303, 1878), IntRect(882, 1848, 965, 1893),
            IntRect(1003, 1884, 1268, 1915), IntRect(871, 1890, 976, 1926),
            IntRect(1053, 1922, 1129, 1951), IntRect(1187, 1920, 1259, 1955),
        )
        val result = CompoundBubbleColumns.find(lines) { box, left, right ->
            val cut = (left + right) / 2
            box.copy(right = cut) to box.copy(left = cut)
        }.single()

        assertEquals(listOf(5, 5, 6), result.map { it.lines.size })
        assertEquals(listOf(8, 10), result.flatMap { it.lines }.filter { it.needsRecognition }
            .map { it.index }.distinct())
        assertTrue(CompoundBubbleColumns.find(lines) { _, _, _ -> null }.isEmpty())
    }

    @Test
    fun `split follows a white gutter and rejects a region without a gutter`() {
        val box = IntRect(100, 200, 250, 230)
        val pixels = IntArray(box.width * box.height) { index ->
            val x = index % box.width
            if (x in 5..65 || x in 93..141) 32 else 250
        }
        val split = CompoundBubbleColumns.splitLine(box, 138, 215, pixels)

        assertEquals(IntRect(102, 200, 169, 230) to IntRect(190, 200, 245, 230), split)
        assertNull(CompoundBubbleColumns.splitLine(box, 138, 215, IntArray(pixels.size) { 32 }))
    }
}
