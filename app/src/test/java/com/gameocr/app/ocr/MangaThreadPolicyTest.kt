package com.gameocr.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class MangaThreadPolicyTest {
    @Test fun boundsTrialsToDevice() {
        assertEquals(listOf(6, 4, 2), MangaThreadPolicy.candidates(6))
        assertEquals(listOf(4, 2), MangaThreadPolicy.candidates(4))
        assertEquals(listOf(2), MangaThreadPolicy.candidates(2))
        assertEquals(listOf(1), MangaThreadPolicy.candidates(1))
    }

    @Test fun onlySwitchesForMeaningfulImprovement() {
        assertEquals(4, MangaThreadPolicy.best(6, mapOf(6 to 738L, 4 to 697L, 2 to 831L)))
        assertEquals(6, MangaThreadPolicy.best(6, mapOf(6 to 700L, 4 to 685L)))
        assertEquals(2, MangaThreadPolicy.best(4, mapOf(4 to 900L, 2 to 800L)))
    }
}
