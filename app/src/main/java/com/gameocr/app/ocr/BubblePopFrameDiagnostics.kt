package com.gameocr.app.ocr

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/** Temporary Debug-only export of the first frame whose OCR blocks are all rejected. */
internal object BubblePopFrameDiagnostics {
    private const val FILE_NAME = "bubblepop-frame.zip"
    private val exportClaimed = AtomicBoolean()

    val needsCapture: Boolean get() = !exportClaimed.get()

    fun export(
        context: Context,
        bitmap: Bitmap,
        blocks: List<TextBlock>,
        baseline: List<TextBlock>?,
        output: BubblePopEngine.Output,
    ) {
        val tensors = output.diagnosticTensors ?: return
        if (!exportClaimed.compareAndSet(false, true)) return
        try {
            val destination = File(context.cacheDir, FILE_NAME)
            val temporary = File.createTempFile("bubblepop-frame-", ".tmp", context.cacheDir)
            try {
                ZipOutputStream(temporary.outputStream().buffered()).use { zip ->
                    zip.putNextEntry(ZipEntry("source.png"))
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip)) { "Unable to encode source frame" }
                    zip.closeEntry()
                    zip.writeEntry("image.f32", encodeFloats(tensors.input))
                    zip.writeEntry("logits-native.f32", encodeFloats(tensors.decodedLogits))
                    val masks = JSONArray()
                    output.instanceMasks.forEachIndexed { index, mask ->
                        val name = "mask-${index + 1}.u8"
                        zip.writeEntry(name, ByteArray(mask.pixels.size) { if (mask.pixels[it]) 1 else 0 })
                        masks.put(JSONObject().put("file", name)
                            .put("bounds", JSONArray(listOf(mask.left, mask.top, mask.right, mask.bottom))))
                    }
                    val ocr = JSONArray()
                    blocks.forEachIndexed { index, block ->
                        val boxes = JSONArray()
                        block.sourceBoxesOrBoundingBox().forEach {
                            boxes.put(JSONArray(listOf(it.left, it.top, it.right, it.bottom)))
                        }
                        ocr.put(JSONObject().put("boxes", boxes)
                            .put("baseline", baseline?.get(index)?.regionGranularity?.name ?: JSONObject.NULL)
                            .put("classification", block.regionGranularity.name))
                    }
                    val box = tensors.letterbox
                    val metadata = JSONObject()
                        .put("sourceSize", JSONArray(listOf(box.sourceWidth, box.sourceHeight)))
                        .put("scaledSize", JSONArray(listOf(box.scaledWidth, box.scaledHeight)))
                        .put("paddingLeftTop", JSONArray(listOf(box.padLeft, box.padTop)))
                        .put("inputShape", JSONArray(tensors.inputShape.toList()))
                        .put("outputShape", JSONArray(tensors.outputShape.toList()))
                        .put("outputType", tensors.outputType.name)
                        .put("byteOrder", "little-endian")
                        .put("maskEncoding", "row-major uint8, 0 or 1")
                        .put("boundsConvention", "left,top,right,bottom; right and bottom exclusive")
                        .put("minBubbleCoverage", SEGMENTATION_MIN_BUBBLE_COVERAGE)
                        .put("ocr", ocr)
                        .put("masks", masks)
                    zip.writeEntry("metadata.json", metadata.toString(2).toByteArray(Charsets.UTF_8))
                }
                Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } finally {
                temporary.delete()
            }
            Timber.tag("BubbleCoverage").i("Wrote BubblePop frame diagnostic to cache/%s", FILE_NAME)
        } catch (error: Exception) {
            exportClaimed.set(false)
            Timber.tag("BubbleCoverage").w(error, "Unable to export BubblePop frame diagnostic")
        }
    }

    private fun encodeFloats(values: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(values.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        buffer.asFloatBuffer().put(values)
        return buffer.array()
    }

    private fun ZipOutputStream.writeEntry(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }
}
