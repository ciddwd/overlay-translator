package com.gameocr.app.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.gameocr.app.R
import com.gameocr.app.data.appString
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber

internal typealias BaberuCropRecognition = suspend (crop: Bitmap, cropIndex: Int) -> String

@Singleton
class BaberuOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val installer: BaberuOcrModelInstaller,
) {
    private val lock = Mutex()
    private var reader: BaberuReader? = null

    internal suspend fun deleteModels() = withContext(Dispatchers.IO) {
        lock.withLock {
            reader?.close()
            reader = null
            installer.deleteFiles()
        }
    }

    // Keep the reader alive for the page, and defer loading it until there is a crop to read.
    internal suspend fun <T> withCropRecognition(block: suspend (BaberuCropRecognition) -> T): T {
        val page = SystemClock.elapsedRealtimeNanos()
        return lock.withLock {
            val acquired = SystemClock.elapsedRealtimeNanos()
            val files = installer.checkInstalled()
                ?: error(context.appString(R.string.settings_baberu_ocr_missing))
            // An upgrade can finish while a page is being read. Switch only between pages.
            if (reader?.visionName != files.vision) {
                reader?.close()
                reader = null
            }
            val ready = SystemClock.elapsedRealtimeNanos()
            Timber.tag("BaberuOCR").i(
                "page=%d waitUs=%d installCheckUs=%d warm=%b",
                page, (acquired - page) / 1000, (ready - acquired) / 1000, reader != null,
            )
            block { crop, index ->
                val activeReader = reader ?: run {
                    val startedAt = SystemClock.elapsedRealtime()
                    BaberuReader.open(files).also {
                        reader = it
                        Timber.tag("BaberuOCR").i("Model load elapsedMs=%d", SystemClock.elapsedRealtime() - startedAt)
                    }
                }
                activeReader.read(crop, page, index)
            }
        }
    }
}
/** Baberu v1.2 uses three ONNX graphs and a character-level greedy decoder. */
internal class BaberuReader private constructor(
    private val env: OrtEnvironment,
    val visionName: String,
    private val vision: OrtSession,
    private val prefill: OrtSession,
    private val step: OrtSession,
    private val vocabulary: List<String>,
) : AutoCloseable {
    suspend fun read(crop: Bitmap, page: Long, cropIndex: Int): String {
        currentCoroutineContext().ensureActive()
        val startNs = SystemClock.elapsedRealtimeNanos()
        val visionStart: Long
        val visionEnd: Long
        val prefillStart: Long
        val prefillEnd: Long
        val (result, firstPosition) = OnnxTensor.createTensor(
            env, FloatBuffer.wrap(preprocess(crop)), longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong()),
        ).use { pixels ->
            val visionInputs = mapOf("pixel_values" to pixels)
            visionStart = SystemClock.elapsedRealtimeNanos()
            vision.run(visionInputs).use { encoded ->
                visionEnd = SystemClock.elapsedRealtimeNanos()
                currentCoroutineContext().ensureActive()
                val embeddings = encoded[0] as OnnxTensor
                val position = (embeddings.info as TensorInfo).shape[1] + 1
                tokenTensor(BOS.toLong()).use { bos ->
                    val inputs = mapOf("vision_embeds" to embeddings, "input_ids" to bos)
                    prefillStart = SystemClock.elapsedRealtimeNanos()
                    val initial = prefill.run(inputs)
                    prefillEnd = SystemClock.elapsedRealtimeNanos()
                    initial to position
                }
            }
        }

        var current = result
        var position = firstPosition
        val decoder = BaberuGreedyDecoder(vocabulary)
        var logitsNs = 0L
        var pickNs = 0L
        var stepNs = 0L
        var steps = 0
        var stop = "limit"
        try {
            for (index in 0 until MAX_TOKENS) {
                currentCoroutineContext().ensureActive()
                val logitsStart = SystemClock.elapsedRealtimeNanos()
                val logits = (current[0] as OnnxTensor).floatBuffer
                val pickStart = SystemClock.elapsedRealtimeNanos()
                logitsNs += pickStart - logitsStart
                val start = logits.limit() - decoder.vocabularySize
                val token = decoder.pick { logits.get(start + it) }
                pickNs += SystemClock.elapsedRealtimeNanos() - pickStart
                if (token == EOS) {
                    stop = "eos"
                    break
                }
                decoder.accept(token)
                if (index == MAX_TOKENS - 1) break
                val next = tokenTensor(token.toLong()).use { input ->
                    tokenTensor(position++).use { positionIds ->
                        val inputs = mutableMapOf("input_ids" to input, "position_ids" to positionIds)
                        cacheInputs.forEachIndexed { i, name -> inputs[name] = current[i + 1] as OnnxTensor }
                        val stepStart = SystemClock.elapsedRealtimeNanos()
                        step.run(inputs).also {
                            stepNs += SystemClock.elapsedRealtimeNanos() - stepStart
                            steps++
                        }
                    }
                }
                current.close()
                current = next
            }
        } finally {
            current.close()
        }
        val text = decoder.text()
        val elapsed = SystemClock.elapsedRealtimeNanos() - startNs
        val prep = visionStart - startNs
        val visionNs = visionEnd - visionStart
        val prefillNs = prefillEnd - prefillStart
        val other = elapsed - prep - visionNs - prefillNs - stepNs - logitsNs - pickNs
        Timber.tag("BaberuOCR").i(
            "Crop recognized elapsedMs=%d chars=%d page=%d crop=%d size=%dx%d " +
                "vision=%s visionStartUs=%d visionThreads=%d prefillThreads=%d stepThreads=%d " +
                "prepUs=%d visionUs=%d prefillUs=%d stepUs=%d logitsUs=%d pickUs=%d otherUs=%d steps=%d stop=%s",
            elapsed / 1_000_000, text.length, page, cropIndex, crop.width, crop.height,
            visionName, (visionStart - page) / 1000, VISION_THREADS, PREFILL_THREADS, STEP_THREADS,
            prep / 1000, visionNs / 1000, prefillNs / 1000, stepNs / 1000, logitsNs / 1000,
            pickNs / 1000, other / 1000, steps, stop,
        )
        return text
    }

    private fun tokenTensor(token: Long): OnnxTensor =
        OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(token)), longArrayOf(1, 1))

    override fun close() {
        step.close()
        prefill.close()
        vision.close()
    }

    companion object {
        private const val SIDE = 224
        private const val VISION_THREADS = 6
        private const val PREFILL_THREADS = 4
        private const val STEP_THREADS = 2
        private const val BOS = 1
        private const val EOS = 2
        private const val MAX_TOKENS = 256
        private val cacheInputs = listOf("k", "v").flatMap { key -> List(6) { "past_$key$it" } }

        fun open(files: BaberuOcrModelInstaller.Installed): BaberuReader {
            val directory = files.directory
            val vocabulary = Json.decodeFromString<List<String>>(
                File(directory, BaberuOcrModelInstaller.VOCAB).readText(),
            )
            require(vocabulary.isNotEmpty()) { "Baberu OCR vocabulary is empty" }
            val env = OrtEnvironment.getEnvironment()
            val sessions = arrayListOf<OrtSession>()
            try {
                fun openSession(name: String, threads: Int): OrtSession =
                    OrtSession.SessionOptions().use { options ->
                        options.setIntraOpNumThreads(threads)
                        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                        env.createSession(File(directory, name).absolutePath, options).also { sessions += it }
                    }
                val vision = openSession(files.vision, VISION_THREADS)
                val prefill = openSession(BaberuOcrModelInstaller.PREFILL, PREFILL_THREADS)
                val step = openSession(BaberuOcrModelInstaller.STEP, STEP_THREADS)
                return BaberuReader(env, files.vision, vision, prefill, step, vocabulary)
            } catch (error: Throwable) {
                sessions.asReversed().forEach { runCatching { it.close() } }
                throw error
            }
        }

        private fun preprocess(crop: Bitmap): FloatArray {
            val scaled = Bitmap.createScaledBitmap(crop, SIDE, SIDE, true)
            val size = SIDE * SIDE
            val pixels = IntArray(size)
            try {
                scaled.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
            } finally {
                if (scaled !== crop) scaled.recycle()
            }
            val input = FloatArray(size * 3)
            for ((i, color) in pixels.withIndex()) {
                input[i] = (((color shr 16) and 255) / 255f - 0.485f) / 0.229f
                input[size + i] = (((color shr 8) and 255) / 255f - 0.456f) / 0.224f
                input[2 * size + i] = ((color and 255) / 255f - 0.406f) / 0.225f
            }
            return input
        }
    }
}

internal class BaberuGreedyDecoder(private val vocabulary: List<String>) {
    val vocabularySize = vocabulary.size + 4
    private val seen = BooleanArray(vocabularySize).apply { this[1] = true }
    private val output = StringBuilder()
    private var last = 0
    private var run = 0

    fun pick(score: (Int) -> Float): Int {
        val cappedToken = last.takeIf { it >= 4 && run >= runCap(vocabulary[it - 4]) }
        var best = 0
        var bestScore = Float.NEGATIVE_INFINITY
        for (id in 0 until vocabularySize) {
            if (id == cappedToken) continue
            val value = score(id)
            val adjusted = when {
                !seen[id] -> value
                value < 0f -> value * 1.2f
                else -> value / 1.2f
            }
            if (adjusted > bestScore) {
                best = id
                bestScore = adjusted
            }
        }
        return best
    }

    fun accept(token: Int) {
        seen[token] = true
        run = if (token == last) run + 1 else 1
        last = token
        if (token >= 4) output.append(vocabulary[token - 4])
    }

    fun text(): String = output.toString()

    private fun runCap(symbol: String): Int {
        if (symbol.codePointCount(0, symbol.length) != 1 || symbol in "ーｰ〜~") return 16
        val code = symbol.codePointAt(0)
        return if (Character.isLetter(code) || Character.getType(code) in
            Character.DECIMAL_DIGIT_NUMBER.toInt()..Character.OTHER_NUMBER.toInt()
        ) 12 else 16
    }
}
