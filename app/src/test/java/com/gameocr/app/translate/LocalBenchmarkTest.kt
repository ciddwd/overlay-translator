package com.gameocr.app.translate

import com.gameocr.app.llm.LocalModelConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LocalBenchmarkTest {
    @Test fun benchmarkMarkerIsRequestScoped() {
        val original = LocalModelConfig()
        val benchmark = original.copy(isBenchmark = true)
        assertTrue(benchmark.copy(generationThreads = 2).normalized().isBenchmark)
        assertFalse(original.isBenchmark)
        assertEquals(Json.encodeToString(original), Json.encodeToString(benchmark))
        assertEquals(original.fingerprint(), benchmark.fingerprint())
    }

    @Test fun coversThreadPairsAndRespectsAvailableProcessors() {
        val config = LocalModelConfig()
        assertEquals(setOf(2 to 6, 4 to 6, 6 to 6, 4 to 4, 4 to 8),
            benchmarkThreads(8, config).map { it.generationThreads to it.promptThreads }.toSet())
        for (cores in 1..8) {
            val choices = benchmarkThreads(cores, config)
            assertEquals(choices.distinct(), choices)
            assertTrue(choices.all { it.generationThreads in 1..cores && it.promptThreads in 1..cores })
        }
        assertEquals(benchmarkThreads(8, config), benchmarkThreads(8, config.copy(gpuLayers = -1)))
    }
}
