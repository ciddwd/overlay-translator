package com.gameocr.app.ocr

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Half
import com.gameocr.app.util.CpuThreadPolicy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Runs the bundled BubblePop ONNX model with FP32 operators on Android. */
internal object BubblePopEngine {
    data class DiagnosticTensors(
        val letterbox: BubbleSegmentationPostprocessor.Letterbox,
        val inputShape: LongArray,
        val input: FloatArray,
        val outputShape: LongArray,
        val outputType: OnnxJavaType,
        val decodedLogits: FloatArray,
    )

    data class Output(
        val width: Int,
        val height: Int,
        val detections: List<BubbleSegmentationPostprocessor.Detection>,
        val instanceMasks: List<BubbleSegmentationPostprocessor.InstanceMask>,
        val sessionPrepareMs: Long,
        val preprocessMs: Long,
        val inputTensorMs: Long,
        val inferenceMs: Long,
        val outputReadMs: Long,
        val postprocessMs: Long,
        val totalMs: Long,
        val diagnosticTensors: DiagnosticTensors? = null,
    ) {
        val mask: BooleanArray by lazy {
            val union = BooleanArray(width * height)
            for (instance in instanceMasks) {
                for (y in instance.top until instance.bottom) {
                    for (x in instance.left until instance.right) {
                        if (instance.contains(x, y)) union[y * width + x] = true
                    }
                }
            }
            union
        }
    }

    private val inferenceLock = Mutex()
    private var session: OrtSession? = null
    // Preserve the validated input samples while running the model itself entirely in FP32.
    @Suppress("HalfFloat") // Lint misidentifies the explicit FP16 round trip as widening (b/595850439).
    private val normalizedGray = FloatArray(256) { Half.toFloat(Half.toHalf((it / 255f - 0.449f) / 0.226f)) }
    private val pixelScratch = IntArray(WIDTH * HEIGHT)
    private val inputBuffer = ByteBuffer.allocateDirect(WIDTH * HEIGHT * Float.SIZE_BYTES)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    suspend fun segment(
        context: Context,
        bitmap: Bitmap,
        captureDiagnostics: Boolean = false,
    ): Output = withContext(Dispatchers.Default) {
        inferenceLock.withLock { runInference(context, bitmap, captureDiagnostics) }
    }

    private fun runInference(context: Context, bitmap: Bitmap, captureDiagnostics: Boolean): Output {
        val started = SystemClock.elapsedRealtime()
        val environment = OrtEnvironment.getEnvironment()
        val activeSession = session ?: createSession(context, environment).also { session = it }
        val sessionReady = SystemClock.elapsedRealtime()
        val letterbox = BubbleSegmentationPostprocessor.Letterbox.create(bitmap.width, bitmap.height, WIDTH, HEIGHT)
        fillInput(bitmap, letterbox, inputBuffer)
        val inputReady = SystemClock.elapsedRealtime()
        val shape = longArrayOf(1, HEIGHT.toLong(), WIDTH.toLong(), 1)
        val diagnosticInput = if (captureDiagnostics) {
            inputBuffer.duplicate().let { buffer -> FloatArray(buffer.remaining()).also { buffer.get(it) } }
        } else null
        OnnxTensor.createTensor(environment, inputBuffer, shape).use { input ->
            val inferenceStarted = SystemClock.elapsedRealtime()
            activeSession.run(mapOf("image" to input)).use { result ->
                val inferenceFinished = SystemClock.elapsedRealtime()
                val tensor = requireNotNull(result.get("logits").orElse(null) as? OnnxTensor)
                val logits = checkNotNull(tensor.floatBuffer) { "BubblePop logits tensor is not floating point" }
                val outputRead = SystemClock.elapsedRealtime()
                val processed = BubbleSegmentationPostprocessor.process(logits, letterbox)
                val finished = SystemClock.elapsedRealtime()
                return Output(
                    width = bitmap.width,
                    height = bitmap.height,
                    detections = processed.detections,
                    instanceMasks = processed.instanceMasks,
                    sessionPrepareMs = sessionReady - started,
                    preprocessMs = inputReady - sessionReady,
                    inputTensorMs = inferenceStarted - inputReady,
                    inferenceMs = inferenceFinished - inferenceStarted,
                    outputReadMs = outputRead - inferenceFinished,
                    postprocessMs = finished - outputRead,
                    totalMs = finished - started,
                    diagnosticTensors = diagnosticInput?.let { inputValues ->
                        captureTensors(letterbox, shape, inputValues, tensor, logits)
                    },
                )
            }
        }
    }

    private fun captureTensors(
        letterbox: BubbleSegmentationPostprocessor.Letterbox,
        inputShape: LongArray,
        input: FloatArray,
        tensor: OnnxTensor,
        logits: FloatBuffer,
    ): DiagnosticTensors? = try {
        val outputType = tensor.info.type
        val decodedLogits = logits.duplicate().let { buffer -> FloatArray(buffer.remaining()).also { buffer.get(it) } }
        DiagnosticTensors(letterbox, inputShape, input, tensor.info.shape, outputType, decodedLogits)
    } catch (error: Exception) {
        Timber.tag("BubbleCoverage").w(error, "Unable to capture BubblePop tensors")
        null
    }

    private fun createSession(context: Context, environment: OrtEnvironment): OrtSession {
        val model = context.assets.open(MODEL_ASSET).use { it.readBytes() }
        val threads = CpuThreadPolicy.select(CpuThreadPolicy.availableProcessors())
        return OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(threads)
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            environment.createSession(model, options).also {
                Timber.i("BubblePop FP32 ready: bytes=%d ortThreads=%d", model.size, threads)
            }
        }
    }

    private fun fillInput(bitmap: Bitmap, box: BubbleSegmentationPostprocessor.Letterbox, output: FloatBuffer) {
        val width = box.scaledWidth
        val height = box.scaledHeight
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        try {
            scaled.getPixels(pixelScratch, 0, width, 0, 0, width, height)
            for (y in 0 until HEIGHT) {
                val sourceY = y - box.padTop
                for (x in 0 until WIDTH) {
                    val sourceX = x - box.padLeft
                    val gray = if (sourceY in 0 until height && sourceX in 0 until width) {
                        val pixel = pixelScratch[sourceY * width + sourceX]
                        val red = (pixel ushr 16) and 255
                        val green = (pixel ushr 8) and 255
                        val blue = pixel and 255
                        (299 * red + 587 * green + 114 * blue + 500) / 1000
                    } else {
                        255
                    }
                    output.put(normalizedGray[gray])
                }
            }
            output.rewind()
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private const val MODEL_ASSET = "models/bubblepop/model_fp32.onnx"
    private const val WIDTH = 768
    private const val HEIGHT = 1024
}
