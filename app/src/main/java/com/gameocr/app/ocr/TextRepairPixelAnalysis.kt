package com.gameocr.app.ocr

/** Color attributes of one unchanged source crop, shared by both ink recovery paths. */
internal class TextRepairPixelAnalysis(source: IntArray) {
    val grayscale: BooleanArray by lazy(LazyThreadSafetyMode.NONE) {
        BooleanArray(source.size) { index ->
            val color = source[index]
            val red = color ushr 16 and 255
            val green = color ushr 8 and 255
            val blue = color and 255
            maxOf(red, green, blue) - minOf(red, green, blue) <= 24
        }
    }

    val luminance: ByteArray by lazy(LazyThreadSafetyMode.NONE) {
        ByteArray(source.size) { index ->
            val color = source[index]
            (((color ushr 16 and 255) * 299 + (color ushr 8 and 255) * 587 +
                (color and 255) * 114) / 1000).toByte()
        }
    }
}
