package com.gameocr.app.ocr

import java.io.RandomAccessFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BaberuOcrModelInstallerTest {
    @get:Rule val temp = TemporaryFolder()

    private fun model(name: String, bytes: Long) {
        RandomAccessFile(temp.root.resolve(name), "rw").use { it.setLength(bytes) }
    }

    private fun shared() {
        model("decoder_prefill_int8.onnx", 35_133_596)
        model("decoder_step_int8.onnx", 34_715_466)
        model("vocab.json", 130_761)
    }

    private fun installed() = BaberuOcrModelInstaller.inspect(temp.root)

    @Test fun legacyRemainsUsableUntilUpgradeCompletes() {
        shared()
        assertNull(installed())
        model("vision_int4.onnx", 52_293_486)
        model("vision_int8.onnx", 4096)
        assertEquals("vision_int4.onnx", installed()?.vision)
        assertTrue(installed()!!.upgradeAvailable)
        assertEquals(122_273_309L, installed()?.totalBytes)
        model("vision_int8.onnx", 89_440_239)
        assertEquals("vision_int8.onnx", installed()?.vision)
        assertEquals(211_713_548L, installed()?.totalBytes)
        assertFalse(installed()!!.upgradeAvailable)
    }

    @Test fun freshInt8NeedsAllSharedFilesButNoInt4() {
        assertEquals(
            "https://huggingface.co/ciddwd/baberu-ocr-v1.2-vision-int8-pc/resolve/bbb2d06aa3f8e69d758dffa573668ed308e36235/vision_int8.onnx",
            BaberuOcrModelInstaller.downloadProbeUrl,
        )
        model("vision_int8.onnx", 89_440_239)
        assertNull(installed())
        shared()
        assertEquals("vision_int8.onnx", installed()?.vision)
        assertEquals(159_420_062L, installed()?.totalBytes)
        model("decoder_step_int8.onnx", 12)
        assertNull(installed())
    }
}
