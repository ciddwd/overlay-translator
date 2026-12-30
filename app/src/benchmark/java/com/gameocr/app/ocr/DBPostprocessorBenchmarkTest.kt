package com.gameocr.app.ocr

import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Times [DBPostprocessor.extractQuads] on real DBNet probability maps. Skipped unless
 * PADDLE_PROBMAP_DIR names a folder of `.bin` maps: int32 LE height, int32 LE width, then
 * float32 LE values row by row.
 */
class DBPostprocessorBenchmarkTest {
    @Test fun extractQuadsOnRealProbabilityMaps() {
        val dir = System.getenv("PADDLE_PROBMAP_DIR")?.let(::File)
        assumeTrue("PADDLE_PROBMAP_DIR not set", dir?.isDirectory == true)
        val maps = dir!!.listFiles { file -> file.extension == "bin" }!!.sortedBy { it.name }
        val iterations = System.getenv("PADDLE_BENCH_ITERATIONS")?.toIntOrNull() ?: 30
        println("map\tsize\tquads\tnoSplitMs\tsplitMs")
        maps.forEach { file ->
            val map = readMap(file)
            val noSplit = medianMs(iterations) { extract(map, null) }
            val split = medianMs(iterations) { extract(map) { _, _, _ -> true } }
            println(
                String.format(
                    Locale.US, "%s\t%dx%d\t%d\t%.2f\t%.2f",
                    file.nameWithoutExtension, map[0].size, map.size, extract(map, null).size, noSplit, split,
                ),
            )
        }
    }

    private fun extract(map: Array<FloatArray>, validator: ((Float, Int, Int) -> Boolean)?) =
        DBPostprocessor.extractQuads(
            probMap = map,
            scaleX = 1f,
            scaleY = 1f,
            binThresh = 0.3f,
            scoreThresh = 0.6f,
            unclipRatio = 1.6f,
            columnCutValidator = validator,
        )

    private fun medianMs(iterations: Int, block: () -> Unit): Double {
        repeat(WARMUP) { block() }
        val samples = DoubleArray(iterations) {
            val start = System.nanoTime()
            block()
            (System.nanoTime() - start) / 1_000_000.0
        }
        samples.sort()
        return samples[samples.size / 2]
    }

    private fun readMap(file: File): Array<FloatArray> = DataInputStream(file.inputStream().buffered()).use { input ->
        val header = ByteArray(8).also(input::readFully)
        val dims = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val height = dims.int
        val width = dims.int
        val bytes = ByteArray(height * width * 4).also(input::readFully)
        val values = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        Array(height) { FloatArray(width).also { row -> values.get(row) } }
    }

    private companion object {
        const val WARMUP = 10
    }
}

class MangaMaskBenchmarkTest {
    @Test fun measureLargeMask() {
        val fixture = MangaTextMaskEquivalenceTest()
        val expected = fixture.largeMaskHash()
        repeat(2) { fixture.largeMaskHash() }
        val samples = List(7) {
            kotlin.system.measureNanoTime {
                org.junit.Assert.assertEquals(expected, fixture.largeMaskHash())
            } / 1_000_000.0
        }.sorted()
        println("MASK_BENCH medianMs=${samples[samples.size / 2]} samples=$samples")
    }
}
