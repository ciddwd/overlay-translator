package com.gameocr.app.ocr

internal object MangaThreadPolicy {
    fun candidates(encoder: Int) = listOf(encoder, 4, 2).filter { it <= encoder }.distinct()

    // Prefer the default when the difference is small enough to be scheduling noise.
    fun best(encoder: Int, medians: Map<Int, Long>): Int {
        val baseline = medians.getValue(encoder)
        val fastest = medians.minBy { it.value }
        return if (fastest.value < baseline * 0.95) fastest.key else encoder
    }
}
