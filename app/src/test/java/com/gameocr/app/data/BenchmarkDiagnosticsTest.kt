package com.gameocr.app.data

import com.gameocr.app.llm.LocalModelConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkDiagnosticsTest {
    @Test fun respectsDismissalAndLegacyThreadPairs() {
        val automatic = LocalModelConfig()
        assertTrue(BenchmarkDiagnostics.shouldSuggest(false, automatic))
        assertFalse(BenchmarkDiagnostics.shouldSuggest(true, automatic))
        assertFalse(BenchmarkDiagnostics.shouldSuggest(false, automatic.copy(generationThreads = 4, promptThreads = 6)))
    }

    @Test fun excludesNewerMeasurementsFromHistoricalCrashes() {
        val result = "applied TG=4 PP=6 medianMs=694"
        assertEquals("", BenchmarkDiagnostics.entry("test", 101L, result, 100L))
        assertEquals("", BenchmarkDiagnostics.entry("test", 0L, null, 100L))
        assertEquals("test: $result (at=99)\n", BenchmarkDiagnostics.entry("test", 99L, result, 100L))
    }
}
