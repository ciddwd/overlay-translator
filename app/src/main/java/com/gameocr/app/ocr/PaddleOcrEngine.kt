package com.gameocr.app.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.os.SystemClock
import com.gameocr.app.data.appString
import com.gameocr.app.R
import com.gameocr.app.data.OcrEngineKind
import com.gameocr.app.data.PaddleDetectionProfile
import com.gameocr.app.data.PaddleModelVersion
import com.gameocr.app.data.Settings
import com.gameocr.app.data.adaptiveOverlayActive
import com.gameocr.app.data.paddleDetectionThresholds
import com.gameocr.app.util.CpuThreadPolicy
import com.gameocr.app.util.InferenceTiming
import com.gameocr.app.util.ReusableDirectBufferPool
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

internal enum class PaddleCropOrientation {
    ORIGINAL,
    ROTATED_90,
}

internal data class PaddleSessionReadinessDecision(
    val invalidateLoadedSessions: Boolean,
    val reuseLoadedSessions: Boolean,
)

internal fun paddleSessionReadinessDecision(
    requestedVersion: PaddleModelVersion,
    loadedVersion: PaddleModelVersion?,
    detSessionReady: Boolean,
    recSessionReady: Boolean,
): PaddleSessionReadinessDecision {
    val versionChanged = loadedVersion != requestedVersion
    return PaddleSessionReadinessDecision(
        invalidateLoadedSessions = versionChanged,
        reuseLoadedSessions = !versionChanged && detSessionReady && recSessionReady,
    )
}

internal data class PaddleRecognitionResizePlan(
    val naturalWidth: Int,
    val targetWidth: Int,
    val capped: Boolean,
)

internal object PaddleRecognitionSizing {
    const val TARGET_HEIGHT = 48
    const val MIN_WIDTH = 8
    const val OFFICIAL_BASE_WIDTH = 320

    /**
     * The official PP-OCRv5 mobile and PP-OCRv6 tiny/small/medium inference
     * configurations all declare recognition dynamic shapes up to width 3200.
     */
    const val MAX_DYNAMIC_WIDTH = 3200

    /**
     * PaddleX `OCRReisizeNormImg.resize_norm_img` with `max_wh_ratio = max(320/48, w/h)`:
     * the padded width is `int(48 * max_wh_ratio)`, the content width is `ceil(48 * w/h)`
     * bounded by that padded width, and anything wider than 3200 is squeezed to 3200.
     */
    fun plan(cropWidth: Int, cropHeight: Int): PaddleRecognitionResizePlan {
        require(cropWidth > 0) { "cropWidth must be positive" }
        require(cropHeight > 0) { "cropHeight must be positive" }

        val whRatio = cropWidth / cropHeight.toDouble()
        val maxWhRatio = maxOf(OFFICIAL_BASE_WIDTH / TARGET_HEIGHT.toDouble(), whRatio)
        val paddedWidth = (TARGET_HEIGHT * maxWhRatio).toInt()
        val naturalWidth = minOf(kotlin.math.ceil(TARGET_HEIGHT * whRatio).toInt(), paddedWidth)
            .coerceAtLeast(MIN_WIDTH)
        val targetWidth = if (paddedWidth > MAX_DYNAMIC_WIDTH) MAX_DYNAMIC_WIDTH else naturalWidth
        return PaddleRecognitionResizePlan(
            naturalWidth = naturalWidth,
            targetWidth = targetWidth,
            capped = paddedWidth > MAX_DYNAMIC_WIDTH,
        )
    }

    /**
     * Every official PP-OCR recognizer right-pads each line to at least 3x48x320 with normalized
     * zeros; a batch is then padded to its widest member (PaddleX `ToBatch`).
     */
    fun tensorWidth(contentWidth: Int): Int {
        require(contentWidth in MIN_WIDTH..MAX_DYNAMIC_WIDTH) {
            "contentWidth must be within the supported recognition range"
        }
        return contentWidth.coerceAtLeast(OFFICIAL_BASE_WIDTH)
    }
}

internal fun paddleVerticalCropRotationDegrees(width: Int, height: Int): Float? =
    if (height > width * 1.5f) -90f else null

internal data class PaddleRecognitionCandidate(
    val text: String,
    val score: Float,
    val orientation: PaddleCropOrientation,
    val targetWidth: Int = 0,
    val naturalWidth: Int = targetWidth,
    val widthCapped: Boolean = false,
    val ctcSteps: Int = 0,
    val numClasses: Int = 0,
    val nonBlankSteps: Int = 0,
    val outOfRangeIdx: Int = 0,
    val emittedChars: Int = text.count { !it.isWhitespace() },
    val elapsedMs: Long = 0L,
)

internal data class PaddleRecognizedText(
    val text: String,
    val confidence: Float,
)

internal data class PaddleMangaLineRecognition(
    val memberIndex: Int,
    val text: String,
    val confidence: Float,
    val modelVersion: String,
)

internal fun paddleRecognizedText(candidate: PaddleRecognitionCandidate?): PaddleRecognizedText =
    PaddleRecognizedText(
        text = candidate?.text.orEmpty(),
        confidence = candidate?.score?.coerceIn(0f, 1f) ?: 0f,
    )

internal data class PaddleProbMapStats(
    val width: Int,
    val height: Int,
    val min: Float,
    val max: Float,
    val mean: Float,
    val aboveBinThresh: Int,
    val aboveScoreThresh: Int,
) {
    val pixels: Int get() = width * height
    val aboveBinRatio: Float get() = if (pixels == 0) 0f else aboveBinThresh.toFloat() / pixels
    val aboveScoreRatio: Float get() = if (pixels == 0) 0f else aboveScoreThresh.toFloat() / pixels

    fun toLogString(): String =
        "probMap=${width}x$height min=${min.fmt3()} max=${max.fmt3()} mean=${mean.fmt3()} " +
            "aboveBin=$aboveBinThresh/${aboveBinRatio.fmt3()} aboveScore=$aboveScoreThresh/${aboveScoreRatio.fmt3()}"
}

internal data class PaddleLogTextStats(
    val length: Int,
    val nonWhitespace: Int,
    val cjk: Int,
    val ascii: Int,
    val punctuation: Int,
    val whitespace: Int,
    val sample: String,
) {
    fun toLogString(): String =
        "len=$length nonWs=$nonWhitespace cjk=$cjk ascii=$ascii punct=$punctuation ws=$whitespace sample=\"$sample\""
}

internal fun paddleProbMapStats(
    probMap: Array<FloatArray>,
    binThresh: Float,
    scoreThresh: Float,
): PaddleProbMapStats {
    val height = probMap.size
    val width = probMap.firstOrNull()?.size ?: 0
    if (height == 0 || width == 0) {
        return PaddleProbMapStats(width = width, height = height, min = 0f, max = 0f, mean = 0f, aboveBinThresh = 0, aboveScoreThresh = 0)
    }
    var min = Float.POSITIVE_INFINITY
    var max = Float.NEGATIVE_INFINITY
    var sum = 0.0
    var count = 0
    var aboveBin = 0
    var aboveScore = 0
    for (row in probMap) {
        for (value in row) {
            if (value < min) min = value
            if (value > max) max = value
            if (value >= binThresh) aboveBin++
            if (value >= scoreThresh) aboveScore++
            sum += value
            count++
        }
    }
    return PaddleProbMapStats(
        width = width,
        height = height,
        min = min,
        max = max,
        mean = if (count == 0) 0f else (sum / count).toFloat(),
        aboveBinThresh = aboveBin,
        aboveScoreThresh = aboveScore,
    )
}

internal fun paddleLogTextStats(text: String, maxSampleChars: Int = 160): PaddleLogTextStats {
    var cjk = 0
    var ascii = 0
    var punctuation = 0
    var whitespace = 0
    text.forEach { ch ->
        when {
            ch.isWhitespace() -> whitespace++
            ch.isCjkForOcrLog() -> cjk++
            ch.code in 0x20..0x7E -> ascii++
        }
        if (ch.isPunctuationForOcrLog()) punctuation++
    }
    return PaddleLogTextStats(
        length = text.length,
        nonWhitespace = text.length - whitespace,
        cjk = cjk,
        ascii = ascii,
        punctuation = punctuation,
        whitespace = whitespace,
        sample = text.forPaddleOcrLog(maxSampleChars),
    )
}

internal fun parsePaddleYamlCharacterDict(lines: List<String>): List<String> {
    val result = mutableListOf<String>()
    var inDict = false
    for (line in lines) {
        val trimmed = line.trimEnd('\r', '\n')
        if (trimmed.trimStart() == "character_dict:") {
            inDict = true
            continue
        }
        if (inDict) {
            val match = Regex("^\\s*-\\s+(.+)$").matchEntire(trimmed)
            if (match != null) {
                result.add(parseYamlScalar(match.groupValues[1].trim(' ', '\t')))
            } else if (trimmed.isNotBlank() && !trimmed.trimStart().startsWith("#")) {
                break
            }
        }
    }
    return result
}

/**
 * YAML 1.1 scalar semantics as emitted by PyYAML: single-quoted scalars only escape `'` as `''`;
 * backslash escapes exist only in double-quoted scalars; plain scalars are literal.
 */
private fun parseYamlScalar(raw: String): String {
    if (raw.length >= 2 && raw.startsWith("'") && raw.endsWith("'")) {
        return raw.substring(1, raw.length - 1).replace("''", "'")
    }
    if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
        return unescapeYamlDoubleQuoted(raw.substring(1, raw.length - 1))
    }
    return raw
}

private fun unescapeYamlDoubleQuoted(body: String): String {
    val out = StringBuilder(body.length)
    var i = 0
    while (i < body.length) {
        val c = body[i]
        if (c != '\\' || i + 1 >= body.length) {
            out.append(c)
            i++
            continue
        }
        val escape = body[i + 1]
        val hexLength = when (escape) {
            'x' -> 2
            'u' -> 4
            'U' -> 8
            else -> 0
        }
        if (hexLength > 0) {
            val codePoint = body.substring(i + 2, minOf(body.length, i + 2 + hexLength))
                .takeIf { it.length == hexLength }
                ?.toIntOrNull(16)
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                out.appendCodePoint(codePoint)
                i += 2 + hexLength
            } else {
                out.append(c)
                i++
            }
            continue
        }
        val replacement = when (escape) {
            '0' -> "\u0000"
            'a' -> "\u0007"
            'b' -> "\b"
            't', '\t' -> "\t"
            'n' -> "\n"
            'v' -> "\u000B"
            'f' -> "\u000C"
            'r' -> "\r"
            'e' -> "\u001B"
            ' ' -> " "
            '"' -> "\""
            '/' -> "/"
            '\\' -> "\\"
            'N' -> "\u0085"
            '_' -> " "
            'L' -> " "
            'P' -> " "
            else -> null
        }
        if (replacement != null) {
            out.append(replacement)
            i += 2
        } else {
            out.append(c)
            i++
        }
    }
    return out.toString()
}

internal fun String.forPaddleOcrLog(maxChars: Int = 160): String {
    val normalized = replace("\r", "\\r").replace("\n", "\\n")
    return if (normalized.length <= maxChars) normalized else normalized.take(maxChars) + "..."
}

private fun Char.isCjkForOcrLog(): Boolean =
    code in 0x3400..0x4DBF ||
        code in 0x4E00..0x9FFF ||
        code in 0xF900..0xFAFF ||
        code in 0x3040..0x30FF ||
        code in 0xAC00..0xD7AF

private fun Char.isPunctuationForOcrLog(): Boolean {
    val type = Character.getType(this).toInt()
    return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
        type == Character.DASH_PUNCTUATION.toInt() ||
        type == Character.START_PUNCTUATION.toInt() ||
        type == Character.END_PUNCTUATION.toInt() ||
        type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
        type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
        type == Character.OTHER_PUNCTUATION.toInt()
}

private fun Float.fmt3(): String = String.format(Locale.US, "%.3f", this)

private fun Rect.toPaddleLogString(): String =
    "($left,$top,$right,$bottom ${width()}x${height()})"

private fun DBPostprocessor.Quad.toPaddleLogString(): String {
    val angle = kotlin.math.atan2(p1.y - p0.y, p1.x - p0.x) * 180f / kotlin.math.PI.toFloat()
    val bounds = axisAlignedBounds()
    return "center=(${centerX.fmt3()},${centerY.fmt3()}) size=${width.fmt3()}x${height.fmt3()} " +
        "angle=${angle.fmt3()} bounds=(${bounds[0]},${bounds[1]},${bounds[2]},${bounds[3]}) " +
        "p0=(${p0.x.fmt3()},${p0.y.fmt3()}) p1=(${p1.x.fmt3()},${p1.y.fmt3()}) " +
        "p2=(${p2.x.fmt3()},${p2.y.fmt3()}) p3=(${p3.x.fmt3()},${p3.y.fmt3()})"
}

private fun PaddleRecognitionCandidate.toPaddleLogString(): String =
    "orientation=${orientation.name} score=${score.fmt3()} quality=${paddleRecognitionQuality(this).fmt3()} " +
        "naturalW=$naturalWidth targetW=$targetWidth capped=$widthCapped " +
        "elapsed=${elapsedMs}ms ctcSteps=$ctcSteps classes=$numClasses " +
        "nonBlank=$nonBlankSteps emitted=$emittedChars outOfRange=$outOfRangeIdx " +
        "textStats=${paddleLogTextStats(text).toLogString()} text='${text.forPaddleOcrLog()}'"

internal fun choosePaddleRecognitionCandidate(
    candidates: List<PaddleRecognitionCandidate>,
): PaddleRecognitionCandidate? = candidates.maxWithOrNull(
    compareBy<PaddleRecognitionCandidate> { paddleRecognitionQuality(it) }
        .thenBy { it.text.count { ch -> !ch.isWhitespace() } }
        .thenBy { it.score }
        .thenBy { if (it.orientation == PaddleCropOrientation.ORIGINAL) 1 else 0 }
)

internal fun paddleRecognitionQuality(candidate: PaddleRecognitionCandidate): Float {
    val nonSpaceChars = candidate.text.count { !it.isWhitespace() }
    if (nonSpaceChars == 0) return -1f
    val usefulChars = candidate.text.count { !it.isWhitespace() && it.isLetterOrDigit() }
    val usefulRatio = usefulChars.toFloat() / nonSpaceChars
    return candidate.score.coerceIn(0f, 1f) +
        nonSpaceChars.coerceAtMost(20) * 0.06f +
        usefulRatio * 0.15f
}

/**
 * PaddleOCR PP-OCRv5/v6 端侧识别。基于 ONNX Runtime Android，不需要打包 native .so。
 *
 * 支持两个模型版本（通过 [PaddleModelVersion] 切换）：
 * - V5_MOBILE: PP-OCRv5 mobile（官方 det + rec + inference.yml 字典）
 * - V6_TINY: PP-OCRv6 tiny（det + rec + inference.yml 内嵌字典）
 *
 * 数据流：
 * Bitmap → detect (DBNet) → boundingBox 列表 → 对每个 box 裁剪 + 仿射归一 → CRNN → CTC decode → 文本
 */
@Singleton
class PaddleOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelInstaller: PaddleModelInstaller,
    private val settingsRepository: com.gameocr.app.data.SettingsRepository,
    private val logRepository: com.gameocr.app.data.LogRepository,
    private val shapeAwareSessionStore: ShapeAwareBubbleSessionStore,
) : OcrEngine {

    private data class PreparedRecognitionCrop(
        val boxIndex: Int,
        val crop: Bitmap,
        val orientation: PaddleCropOrientation,
        val resizePlan: PaddleRecognitionResizePlan,
        /** The clamped, refitted quad the crop pixels were warped from (null for probe crops). */
        val cropQuad: DBPostprocessor.Quad? = null,
    )

    private val initLock = Mutex()
    private var env: OrtEnvironment? = null
    private var detSession: OrtSession? = null
    private var recSession: OrtSession? = null
    private var keys: List<String> = emptyList()
    /** 当前已加载的模型版本。版本切换时 invalidate session 强制重新加载。 */
    private var loadedVersion: PaddleModelVersion? = null
    private val runCounter = AtomicLong(0L)
    private val detectCallCounter = AtomicLong(0L)
    private val detInputBufferPool = ReusableDirectBufferPool(
        maxRetainedFloatBuffers = 2,
        maxRetainedLongBuffers = 0,
    )
    private val recInputBufferPool = ReusableDirectBufferPool(
        maxRetainedFloatBuffers = 2,
        maxRetainedLongBuffers = 0,
    )
    private val availableProcessors by lazy { CpuThreadPolicy.availableProcessors() }
    private val ortThreads by lazy { CpuThreadPolicy.select(availableProcessors) }

    /** Cuts the next batch's crops while ONNX Runtime recognizes the current one; idles out. */
    private val cropExecutor = ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS, LinkedBlockingQueue()) { task ->
        Thread(task, "paddle-rec-crops").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    override suspend fun recognize(bitmap: Bitmap, kind: OcrEngineKind): List<TextBlock> {
        return recognize(bitmap, kind, settingsRepository.get())
    }

    override suspend fun recognize(
        bitmap: Bitmap,
        kind: OcrEngineKind,
        settings: Settings,
    ): List<TextBlock> {
        return recognizeTraced(bitmap, settings, OcrPerfTrace.start())
    }

    internal suspend fun recognizeTraced(
        bitmap: Bitmap,
        settings: Settings,
        trace: OcrPerfTrace?,
    ): List<TextBlock> = trace.measure("paddle") {
        val runId = runCounter.incrementAndGet()
        trace.measure("paddle.ensureReady") { ensureReady(settings.paddleModelVersion) }
        val maskFrameDecision = trace.measure("paddle.framePolicy") {
            MangaShapeAwareFramePolicy.decide(
                shapeAwareRenderingEnabled = adaptiveOverlayActive(
                    settings.overlayStyleMode,
                    settings.renderMode,
                ),
                developerOptionsEnabled = settings.developerOptionsEnabled,
                screenshotSavingEnabled = settings.ocrScreenshotSavingEnabled,
                bubbleDetectorAvailable = MangaBubbleDetectionDebugEngine.isInstalled(context),
                localSegmentationModelAvailable = true,
            )
        }
        val detection = settings.paddleDetectionThresholds(settings.paddleModelVersion)
        val dispatchNs = OcrPerfTrace.now()
        withContext(Dispatchers.Default) {
            trace?.record("paddle.dispatch", dispatchNs)
            runFull(
                bitmap = bitmap,
                binThresh = detection.binThresh,
                scoreThresh = detection.boxThresh,
                unclipRatio = detection.unclipRatio,
                profile = settings.paddleDetectionProfile,
                maskFrameDecision = maskFrameDecision,
                regroupDetectedBubbles = settings.mergeAdjacentBlocks,
                trace = trace,
                runId = runId,
            )
        }
    }

    suspend fun ensureReady() {
        ensureReady(settingsRepository.get().paddleModelVersion)
    }

    /** Reuse recognition only: no detector pass and no replacement of the current mask session. */
    internal suspend fun probeHalfTurn(
        bitmap: Bitmap,
        blocks: List<TextBlock>,
        version: PaddleModelVersion,
        trace: OcrPerfTrace? = null,
    ): OrientationResult? {
        val candidates = blocks.asSequence().flatMap { it.sourceBoxesOrBoundingBox().asSequence() }
            .map { Rect(it.left.coerceIn(0, bitmap.width), it.top.coerceIn(0, bitmap.height),
                it.right.coerceIn(0, bitmap.width), it.bottom.coerceIn(0, bitmap.height)) }
            .filter { OcrHalfTurnPolicy.isCandidate(it.width(), it.height()) }
            .distinctBy { listOf(it.left, it.top, it.right, it.bottom) }
            .sortedByDescending { it.width().toLong() * it.height() }
            .take(OcrHalfTurnPolicy.MAX_LINES).toList()
        if (candidates.size < 2) return null
        ensureReady(version)
        return withContext(Dispatchers.Default) {
            initLock.withLock {
                if (loadedVersion != version) return@withLock null
                val session = recSession ?: return@withLock null
                val e = env ?: return@withLock null
                val runId = runCounter.incrementAndGet()
                val started = SystemClock.elapsedRealtime()
                val pairs = candidates.mapIndexed { index, rect ->
                    val crop = Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width(), rect.height())
                    var opposite: Bitmap? = null
                    try {
                        val oppositeCrop = Bitmap.createBitmap(crop, 0, 0, crop.width, crop.height,
                            Matrix().apply { postRotate(180f) }, true)
                        opposite = oppositeCrop
                        val prepared = listOf(crop, oppositeCrop).mapIndexed { turn, image ->
                            PreparedRecognitionCrop(index * 2 + turn, image, PaddleCropOrientation.ORIGINAL,
                                PaddleRecognitionSizing.plan(image.width, image.height))
                        }
                        val node = "page.halfTurnProbe.batch[$index]"
                        val readings = trace.measure(node) {
                            recognizeCropBatch(prepared, session, e, runId, index, trace, node)
                        }
                        Timber.i("PaddleOCR direction-probe run#%d pair[%d] box=%s current=%.3f opposite=%.3f",
                            runId, index, rect, readings[0].score, readings[1].score)
                        HalfTurnReadingPair(HalfTurnReading(readings[0].text, readings[0].score),
                            HalfTurnReading(readings[1].text, readings[1].score))
                    } finally {
                        opposite?.takeIf { it !== crop }?.recycle()
                        if (crop !== bitmap) crop.recycle()
                    }
                }
                OcrHalfTurnPolicy.decide(pairs).also { result ->
                    Timber.i("PaddleOCR direction-probe result angle=%s conf=%.3f pairs=%d elapsed=%dms",
                        result?.rawAngle?.toString() ?: "unknown", result?.confidence ?: 0f,
                        pairs.size, SystemClock.elapsedRealtime() - started)
                }
            }
        }
    }

    internal suspend fun ensureReady(version: PaddleModelVersion) = initLock.withLock {
        val initStart = System.currentTimeMillis()
        Timber.i(
            "PaddleOCR ensureReady requested version=%s loaded=%s detSession=%s recSession=%s",
            version.name,
            loadedVersion?.name ?: "null",
            detSession != null,
            recSession != null,
        )
        // 版本切换时释放旧 session，强制重新加载
        val readiness = paddleSessionReadinessDecision(
            requestedVersion = version,
            loadedVersion = loadedVersion,
            detSessionReady = detSession != null,
            recSessionReady = recSession != null,
        )
        if (readiness.invalidateLoadedSessions) {
            Timber.i("PaddleOCR switching model version from %s to %s", loadedVersion?.name ?: "null", version.name)
            runCatching { detSession?.close() }
            runCatching { recSession?.close() }
            detSession = null
            recSession = null
            loadedVersion = null
        }
        if (readiness.reuseLoadedSessions) {
            Timber.i("PaddleOCR ensureReady reuse version=%s keys=%d", version.name, keys.size)
            return@withLock
        }
        val files = modelInstaller.checkInstalled(version)
        if (files == null) {
            Timber.w("PaddleOCR model not ready version=%s", version.name)
            throw ModelNotReadyException(context.appString(R.string.err_paddle_not_ready))
        }
        Timber.i(
            "PaddleOCR model files version=%s total=%dB det=%s(%dB) rec=%s(%dB) keys=%s(%dB)",
            version.name,
            files.totalBytes,
            files.det.absolutePath,
            files.det.length(),
            files.rec.absolutePath,
            files.rec.length(),
            files.keys.absolutePath,
            files.keys.length(),
        )
        val fingerprintStartedAt = System.currentTimeMillis()
        Timber.i(
            "PaddleOCR model fingerprint version=%s detSha256=%s recSha256=%s keysSha256=%s elapsed=%dms",
            version.name,
            files.det.sha256(),
            files.rec.sha256(),
            files.keys.sha256(),
            System.currentTimeMillis() - fingerprintStartedAt,
        )
        val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
        val sessionOptions = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(ortThreads)
        }
        detSession = e.createSession(files.det.absolutePath, sessionOptions)
        recSession = e.createSession(files.rec.absolutePath, sessionOptions)
        // PaddlePaddle 官方字典内嵌在 inference.yml 的 character_dict 字段。
        keys = if (files.keys.name.endsWith(".yml") || files.keys.name.endsWith(".yaml")) {
            parseYamlDict(files.keys)
        } else {
            files.keys.readLines()
                .map { it.trim('\r', '\n', ' ', '\t') }
                .filter { it.isNotEmpty() }
        }
        loadedVersion = version
        Timber.i(
            "PaddleOCR ready version=%s elapsed=%dms det=%dKB rec=%dKB keys=%d " +
                "availableProcessors=%d ortThreads=%d firstKey='%s' lastKey='%s'",
            version.name,
            System.currentTimeMillis() - initStart,
            files.det.length() / 1024,
            files.rec.length() / 1024,
            keys.size,
            availableProcessors,
            ortThreads,
            keys.firstOrNull().orEmpty().forPaddleOcrLog(40),
            keys.lastOrNull().orEmpty().forPaddleOcrLog(40),
        )
    }

    /**
     * 解析 PaddleOCR 官方 inference.yml 中内嵌的 character_dict。
     * YAML 格式：在 `character_dict:` 之后每行以 `  - ` 开头的都是一个字符。
     * 简单行解析，不引入 YAML 库依赖。
     */
    private fun parseYamlDict(file: File): List<String> {
        val result = parsePaddleYamlCharacterDict(file.readLines())
        Timber.i("Parsed YAML dict: %d characters", result.size)
        return result
    }

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().buffered().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }

    private suspend fun runFull(
        bitmap: Bitmap,
        binThresh: Float = DET_PROB_THRESH,
        scoreThresh: Float = DET_BOX_SCORE_THRESH,
        unclipRatio: Float = DET_UNCLIP_RATIO,
        profile: PaddleDetectionProfile = PaddleDetectionProfile.FAST,
        maskFrameDecision: MangaShapeAwareFramePolicy.Decision,
        regroupDetectedBubbles: Boolean,
        trace: OcrPerfTrace?,
        runId: Long,
    ): List<TextBlock> = coroutineScope {
        val ver = loadedVersion?.name ?: "?"
        val t0 = OcrPerfTrace.now()
        Timber.i(
            "PaddleOCR run#%d begin version=%s profile=%s bitmap=%dx%d probThresh=%.3f boxScoreThresh=%.3f unclip=%.3f detLimit=%d mangaTiling=%s recH=%d recMaxW=%d keys=%d",
            runId,
            ver,
            profile.name,
            bitmap.width,
            bitmap.height,
            binThresh,
            scoreThresh,
            unclipRatio,
            profile.maxSideLen,
            profile.enableMangaTiling,
            PaddleRecognitionSizing.TARGET_HEIGHT,
            PaddleRecognitionSizing.MAX_DYNAMIC_WIDTH,
            keys.size,
        )
        val probabilityMask = trace.measure("paddle.det.allocateMask") {
            if (maskFrameDecision.analyzeFrame) {
                MangaProbabilityMaskAccumulator(bitmap.width, bitmap.height)
            } else {
                null
            }
        }
        val quads = trace.measure("paddle.det.calls") {
            detectQuadsForRecognition(
                bitmap = bitmap,
                binThresh = binThresh,
                scoreThresh = scoreThresh,
                unclipRatio = unclipRatio,
                profile = profile,
                runId = runId,
                probabilityMask = probabilityMask,
                trace = trace,
            )
        }
        val sorted = trace.measure("paddle.det.sort") {
            quads.sortedWith(compareBy({ it.centerY }, { it.centerX }))
        }
        val detEndNs = OcrPerfTrace.now()
        val tDet = InferenceTiming.elapsedUs(t0, detEndNs) / 1_000
        val detLogNs = OcrPerfTrace.now()
        Timber.i(
            "PaddleOCR run#%d det done version=%s elapsed=%dms quads=%d bitmap=%dx%d",
            runId,
            ver,
            tDet,
            quads.size,
            bitmap.width,
            bitmap.height,
        )
        trace?.record("paddle.between.detLog", detLogNs)
        // Both branches read the captured bitmap and the same sorted quads. The child
        // owns only preparation; publication stays with the results from this frame.
        val maskPreparation = probabilityMask?.let { accumulator ->
            async(Dispatchers.Default) {
                val maskStartedNs = OcrPerfTrace.now()
                val report = trace.measure("paddle.between.shapeAware") {
                    prepareShapeAwareFrame(bitmap, sorted, accumulator, maskFrameDecision, trace)
                }
                PreparedShapeAwareFrame(report, PaddleOcrStageWindow(maskStartedNs, OcrPerfTrace.now()))
            }
        }
        if (quads.isEmpty()) {
            if (maskPreparation != null) trace.measure("paddle.maskJoin") { maskPreparation.await() }
            Timber.i(
                "PaddleOCR run#%d summary version=%s profile=%s no quads total=%dms",
                runId,
                ver,
                profile.name,
                InferenceTiming.elapsedUs(t0, OcrPerfTrace.now()) / 1_000,
            )
            trace?.record("paddle.run", t0, detail = "run=$runId noQuads=true")
            return@coroutineScope emptyList()
        }
        trace.measure("paddle.between.quadLogging") {
            sorted.forEachIndexed { i, quad ->
                Timber.i("PaddleOCR run#%d quad[%d] %s", runId, i, quad.toPaddleLogString())
            }
        }
        val tRecStart = OcrPerfTrace.now()
        val recognizedByIndex = trace.measure("paddle.rec.lines") {
            recognizeQuads(
                src = bitmap,
                indexedQuads = sorted.mapIndexed { index, quad -> index to quad },
                runId = runId,
                trace = trace,
                node = "paddle.rec.lines",
            )
        }
        val indexedResults = trace.measure("paddle.rec.acceptResults") {
            sorted.mapIndexedNotNull { i, quad ->
                val recognition = paddleRecognizedText(recognizedByIndex[i])
                val text = recognition.text.trim()
                val bounds = quad.axisAlignedBounds()
                val rect = Rect(
                    bounds[0].coerceAtLeast(0),
                    bounds[1].coerceAtLeast(0),
                    bounds[2].coerceAtMost(bitmap.width),
                    bounds[3].coerceAtMost(bitmap.height)
                )
                Timber.i(
                    "PaddleOCR run#%d result[%d] rect=%s recScore=%.3f textStats=%s text='%s'",
                    runId,
                    i,
                    rect.toPaddleLogString(),
                    recognition.confidence,
                    paddleLogTextStats(text).toLogString(),
                    text.forPaddleOcrLog(),
                )
                if (!PaddleRecognitionAcceptancePolicy.accepts(text, recognition.confidence)) {
                    Timber.i("PaddleOCR run#%d result[%d] rejected recognition score=%.3f minimum=%.3f empty=%s rect=%s", runId, i,
                        recognition.confidence, PaddleRecognitionAcceptancePolicy.MINIMUM_SCORE, text.isEmpty(), rect.toPaddleLogString())
                    null
                } else {
                    i to TextBlock(
                        text = text,
                        boundingBox = rect,
                        confidence = recognition.confidence,
                        recognizedLanguage = "auto",
                        sourceBoxes = listOf(Rect(rect)),
                    )
                }
            }
        }
        val joinStartedNs = OcrPerfTrace.now()
        val preparedFrame = if (maskPreparation != null) {
            trace.measure("paddle.maskJoin") { maskPreparation.await() }
        } else null
        val joinFinishedNs = if (maskPreparation != null) OcrPerfTrace.now() else joinStartedNs
        val shapeAwareReport = preparedFrame?.report

        // Keep original member indices for bubble assignment. Rejecting a line must not renumber
        // the detector/mask relationship, nor let whole-bubble repair erase that line later.
        trace.measure("paddle.rec.publishMask") {
            val acceptedIndices = indexedResults.mapTo(hashSetOf()) { it.first }
            shapeAwareReport?.delayedMaskInput?.let { input ->
                val scaleX = input.width.toFloat() / bitmap.width
                val scaleY = input.height.toFloat() / bitmap.height
                val protected = sorted.mapIndexedNotNull { index, quad ->
                    if (index in acceptedIndices) null else {
                        val b = quad.axisAlignedBounds()
                        BubbleClusterer.IntRect(
                            kotlin.math.floor(b[0] * scaleX).toInt().coerceAtLeast(0),
                            kotlin.math.floor(b[1] * scaleY).toInt().coerceAtLeast(0),
                            kotlin.math.ceil(b[2] * scaleX).toInt().coerceAtMost(input.width),
                            kotlin.math.ceil(b[3] * scaleY).toInt().coerceAtMost(input.height),
                        )
                    }
                }
                shapeAwareSessionStore.publish(input.copy(protectedSourceBounds = protected))
            }
        }
        val rawResults = indexedResults.map { it.second }
        val compound = trace.measure("paddle.rec.compound") {
            if (regroupDetectedBubbles && maskFrameDecision.analyzeFrame) {
                recognizeCompoundBubbleColumns(bitmap, rawResults, runId, trace)
            } else emptyList()
        }
        val replaced = compound.flatMapTo(hashSetOf()) { it.first }
        val remaining = indexedResults.filterIndexed { index, _ -> index !in replaced }
        val memberDetectionIndices =
            shapeAwareReport?.detectorGuidedMasks?.memberDetectionIndices
        val results = trace.measure("paddle.rec.bubbleRegroup") {
            if (
                regroupDetectedBubbles &&
                memberDetectionIndices != null &&
                memberDetectionIndices.size == sorted.size
            ) {
                BubbleTextBlockRegrouper.regroup(
                    blocks = remaining.map { it.second },
                    bubbleByBlock = remaining.map { (memberIndex, _) -> memberDetectionIndices[memberIndex] },
                ).also { regrouped ->
                    Timber.i(
                        "PaddleOCR run#%d detector bubble regroup %d -> %d blocks matchedLines=%d",
                        runId,
                        remaining.size,
                        regrouped.size,
                        remaining.count { (memberIndex, _) ->
                            memberDetectionIndices[memberIndex] != null
                        },
                    )
                }
            } else {
                remaining.map { it.second }
            }
        }
        val resultsWithColumns = if (compound.isEmpty()) results else {
            (results + compound.flatMap { it.second }).sortedBy { it.boundingBox.top }
        }
        val runEndNs = OcrPerfTrace.now()
        val lineStage = PaddleOcrStageWindow(tRecStart, joinStartedNs)
        val recUs = lineStage.durationUs + InferenceTiming.elapsedUs(joinFinishedNs, runEndNs)
        val tRec = recUs / 1_000
        val tTotal = InferenceTiming.elapsedUs(t0, runEndNs) / 1_000
        trace?.record("paddle.run", t0, runEndNs, "run=$runId version=$ver profile=$profile " +
            "detUs=${InferenceTiming.elapsedUs(t0, detEndNs)} " +
            "betweenUs=${InferenceTiming.elapsedUs(detEndNs, tRecStart)} recUs=$recUs " +
            "maskPrepUs=${preparedFrame?.timing?.durationUs ?: 0L} " +
            "maskOverlapUs=${preparedFrame?.timing?.overlapUs(lineStage) ?: 0L} " +
            "maskWaitUs=${InferenceTiming.elapsedUs(joinStartedNs, joinFinishedNs)} quads=${quads.size}")
        val summaryStartNs = OcrPerfTrace.now()
        val joined = resultsWithColumns.joinToString(" | ") { it.text.forPaddleOcrLog(80) }
        Timber.i(
            "PaddleOCR run#%d summary version=%s profile=%s det=%dms rec=%dms total=%dms quads=%d kept=%d dropped=%d joined='%s'",
            runId,
            ver,
            profile.name,
            tDet,
            tRec,
            tTotal,
            quads.size,
            resultsWithColumns.size,
            quads.size - indexedResults.size,
            joined,
        )
        if (logRepository.verboseEnabled) {
            logRepository.info(
                com.gameocr.app.data.LogRepository.Category.OCR,
                "[%s/%s] det=%dms rec=%dms total=%dms %d quads→%d results %dx%d".format(
                    ver,
                    profile.name,
                    tDet,
                    tRec,
                    tTotal,
                    quads.size,
                    resultsWithColumns.size,
                    bitmap.width,
                    bitmap.height,
                ),
            )
        }
        trace?.record("paddle.summaryLog", summaryStartNs)
        resultsWithColumns
    }

    private data class PreparedShapeAwareFrame(
        val report: MangaMaskDebugReport?,
        val timing: PaddleOcrStageWindow,
    )

    private suspend fun prepareShapeAwareFrame(
        bitmap: Bitmap,
        sorted: List<DBPostprocessor.Quad>,
        probabilityMask: MangaProbabilityMaskAccumulator,
        decision: MangaShapeAwareFramePolicy.Decision,
        trace: OcrPerfTrace?,
    ): MangaMaskDebugReport? {
        val rects = trace.measure("paddle.between.shapeAware.bounds") {
            sorted.map { quad ->
                val bounds = quad.axisAlignedBounds()
                BubbleClusterer.IntRect(
                    left = bounds[0].coerceIn(0, bitmap.width),
                    top = bounds[1].coerceIn(0, bitmap.height),
                    right = bounds[2].coerceIn(0, bitmap.width),
                    bottom = bounds[3].coerceIn(0, bitmap.height),
                )
            }
        }
        val bubbles = trace.measure("paddle.between.shapeAware.cluster") {
            BubbleClusterer.cluster(rects = rects, imgW = bitmap.width, imgH = bitmap.height, gap = 0, pad = 0)
        }
        return runCatching {
            val mask = trace.measure("paddle.between.shapeAware.snapshot") { probabilityMask.snapshot() }
            dumpMangaMaskDebugSet(
                context = context,
                bitmap = bitmap,
                quads = sorted,
                bubbles = bubbles,
                probabilityTextMask = mask,
                bubbleClusterGap = 0,
                cropPaddingPx = 0,
                analyzeFrame = decision.analyzeFrame,
                createDelayedSession = decision.createDelayedSession,
                useDetectorGuidedPatches = decision.useDetectorGuidedPatches,
                runBoxDetector = decision.runBoxDetector,
                runLegacySegmentation = decision.runLegacySegmentation,
                trace = trace,
            )
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            Timber.w(error, "Unable to prepare shape-aware Paddle frame")
            null
        }
    }

    private fun recognizeCompoundBubbleColumns(
        bitmap: Bitmap,
        blocks: List<TextBlock>,
        runId: Long,
        trace: OcrPerfTrace?,
    ): List<Pair<Set<Int>, List<TextBlock>>> {
        fun luminance(bounds: BubbleClusterer.IntRect): IntArray {
            val pixels = IntArray(bounds.width * bounds.height)
            bitmap.getPixels(pixels, 0, bounds.width, bounds.left, bounds.top, bounds.width, bounds.height)
            for (i in pixels.indices) {
                val color = pixels[i]
                pixels[i] = (((color ushr 16 and 255) * 77) + ((color ushr 8 and 255) * 150) +
                    ((color and 255) * 29)) ushr 8
            }
            return pixels
        }
        val bounds = blocks.map { it.boundingBox.let { b -> BubbleClusterer.IntRect(b.left, b.top, b.right, b.bottom) } }
        val groups = trace.measure("paddle.rec.compound.findColumns") {
            CompoundBubbleColumns.find(bounds) { box, left, right ->
                CompoundBubbleColumns.splitLine(box, left, right, luminance(box))
            }
        }
        return groups.mapIndexedNotNull { groupId, columns ->
            val connected = trace.measure("paddle.rec.compound[$groupId].connectivity") {
                columns.zipWithNext().all { (left, right) ->
                    val top = maxOf(left.lines.first().bounds.top, right.lines.first().bounds.top)
                    val bottom = minOf(left.lines.last().bounds.bottom, right.lines.last().bounds.bottom)
                    val corridor = BubbleClusterer.IntRect(left.center, top, right.center, bottom)
                    val pixels = luminance(corridor)
                    (0 until corridor.height).any { y ->
                        (0 until corridor.width).all { x -> pixels[y * corridor.width + x] >= 224 }
                    }
                }
            }
            if (!connected) return@mapIndexedNotNull null
            val reruns = columns.flatMap { column -> column.lines.filter { it.needsRecognition } }
            val rereadNode = "paddle.rec.compound[$groupId].reread"
            val rereadNs = OcrPerfTrace.now()
            val readings = recognizeQuads(bitmap, reruns.mapIndexed { index, line ->
                val b = line.bounds
                index to DBPostprocessor.Quad(
                    paddlePointF(b.left.toFloat(), b.top.toFloat()), paddlePointF(b.right.toFloat(), b.top.toFloat()),
                    paddlePointF(b.right.toFloat(), b.bottom.toFloat()), paddlePointF(b.left.toFloat(), b.bottom.toFloat()),
                )
            }, runId, trace, rereadNode)
            trace?.record(rereadNode, rereadNs, detail = "crops=${reruns.size}")
            val recovered = reruns.mapIndexed { index, line ->
                val result = paddleRecognizedText(readings[index])
                val text = result.text.trim()
                if (!PaddleRecognitionAcceptancePolicy.accepts(text, result.confidence)) return@mapIndexedNotNull null
                line to blocks[line.index].copy(text = text, confidence = result.confidence)
            }.toMap()
            val output = columns.mapIndexed { index, column ->
                val members = column.lines.map { recovered[it] ?: blocks[it.index] }
                val sources = column.lines.map { it.bounds.let { b -> Rect(b.left, b.top, b.right, b.bottom) } }
                val leftLimit = columns.getOrNull(index - 1)?.let { (it.center + column.center) / 2 } ?: 0
                val rightLimit = columns.getOrNull(index + 1)?.let { (it.center + column.center) / 2 } ?: bitmap.width
                val text = buildString {
                    members.forEach { member ->
                        if (isNotEmpty() && last() != '-') append(' ')
                        append(member.text.trim())
                    }
                }
                members.first().copy(
                    text = text,
                    boundingBox = Rect(maxOf(leftLimit, sources.minOf { it.left }), sources.minOf { it.top },
                        minOf(rightLimit, sources.maxOf { it.right }), sources.maxOf { it.bottom }),
                    confidence = members.minOf { it.confidence },
                    layoutOrientation = TextOrientation.HORIZONTAL_LTR,
                    sourceBoxes = sources,
                    regionGranularity = TextRegionGranularity.PARAGRAPH,
                    compoundBubbleId = groupId,
                )
            }
            Timber.i("PaddleOCR run#%d compound bubble regroup columns=%d splitLines=%d",
                runId, output.size, reruns.map { it.index }.distinct().size)
            columns.flatMapTo(hashSetOf()) { column -> column.lines.map { it.index } } to output
        }
    }

    private fun detectQuadsForRecognition(
        bitmap: Bitmap,
        binThresh: Float,
        scoreThresh: Float,
        unclipRatio: Float,
        profile: PaddleDetectionProfile,
        runId: Long,
        probabilityMask: MangaProbabilityMaskAccumulator? = null,
        trace: OcrPerfTrace?,
    ): List<DBPostprocessor.Quad> {
        val skipFullPass = MangaOcrTiling.shouldSkipFullPass(bitmap.width, bitmap.height, profile)
        val base = if (skipFullPass) emptyList() else detectQuads(
            bitmap = bitmap,
            binThresh = binThresh,
            scoreThresh = scoreThresh,
            unclipRatio = unclipRatio,
            profile = profile,
            runId = runId,
            passLabel = "full",
            perfTrace = trace,
            retainSupport = loadedVersion == PaddleModelVersion.V5_KOREAN,
            splitTextColumns = loadedVersion == PaddleModelVersion.V6_SMALL,
            probabilityMapObserver = probabilityMask?.let { accumulator ->
                { map, scaleX, scaleY ->
                    accumulator.merge(
                        probabilityMap = map,
                        scaleX = scaleX,
                        scaleY = scaleY,
                        offsetX = 0,
                        offsetY = 0,
                        threshold = binThresh,
                    )
                }
            },
        )
        if (!MangaOcrTiling.shouldUseTiles(bitmap.width, bitmap.height, profile)) {
            Timber.i(
                "PaddleOCR run#%d tiling skipped profile=%s enabled=%s bitmap=%dx%d tileSide=%d",
                runId,
                profile.name,
                profile.enableMangaTiling,
                bitmap.width,
                bitmap.height,
                MangaOcrTiling.DEFAULT_TILE_SIDE,
            )
            return recoverLargeTextQuads(bitmap, base, binThresh, scoreThresh, unclipRatio, profile, runId, probabilityMask, trace)
        }

        val tiles = trace.measure("paddle.det.tiles.plan") {
            MangaOcrTiling.tilesFor(bitmap.width, bitmap.height)
        }
        val tiled = mutableListOf<DBPostprocessor.Quad>()
        for (tile in tiles) {
            val crop = Bitmap.createBitmap(bitmap, tile.left, tile.top, tile.width, tile.height)
            try {
                val tileQuads = detectQuads(
                    bitmap = crop,
                    binThresh = binThresh,
                    scoreThresh = scoreThresh,
                    unclipRatio = unclipRatio,
                    profile = profile,
                    runId = runId,
                    passLabel = "tile[$tile]",
                    perfTrace = trace,
                    retainSupport = loadedVersion == PaddleModelVersion.V5_KOREAN,
                    splitTextColumns = loadedVersion == PaddleModelVersion.V6_SMALL,
                    probabilityMapObserver = probabilityMask?.let { accumulator ->
                        { map, scaleX, scaleY ->
                            accumulator.merge(
                                probabilityMap = map,
                                scaleX = scaleX,
                                scaleY = scaleY,
                                offsetX = tile.left,
                                offsetY = tile.top,
                                threshold = binThresh,
                            )
                        }
                    },
                )
                tiled += tileQuads.map { it.offsetBy(tile.left.toFloat(), tile.top.toFloat()) }
            } finally {
                crop.recycle()
            }
        }

        // Tiles run at full resolution. Put them first so duplicate suppression keeps the finer box.
        val merged = trace.measure("paddle.det.tiles.dedupe") {
            dedupePaddleQuads(tiled + base)
        }
        Timber.i(
            "PaddleOCR run#%d tiled detection profile=%s fullPassSkipped=%s base=%d tiled=%d merged=%d duplicates=%d tiles=%d bitmap=%dx%d",
            runId,
            profile.name,
            skipFullPass,
            base.size,
            tiled.size,
            merged.size,
            base.size + tiled.size - merged.size,
            tiles.size,
            bitmap.width,
            bitmap.height,
        )
        return if (skipFullPass) merged
        else recoverLargeTextQuads(bitmap, merged, binThresh, scoreThresh, unclipRatio, profile, runId, probabilityMask, trace)
    }

    private fun recoverLargeTextQuads(
        bitmap: Bitmap,
        normal: List<DBPostprocessor.Quad>,
        binThresh: Float,
        scoreThresh: Float,
        unclipRatio: Float,
        profile: PaddleDetectionProfile,
        runId: Long,
        probabilityMask: MangaProbabilityMaskAccumulator?,
        trace: OcrPerfTrace?,
    ): List<DBPostprocessor.Quad> {
        val coarseLimit = PaddleMultiScaleDetectionPolicy.coarseLimit(
            loadedVersion, PaddleDetectionSizing.plan(bitmap.width, bitmap.height, profile),
        ) ?: return normal
        if (normal.isEmpty()) return normal
        var coarseProbability: Array<FloatArray>? = null
        var coarseScaleX = 1f
        var coarseScaleY = 1f
        // A supplemental pass may fail without discarding the normal detection results.
        return try {
            val coarse = detectQuads(
                bitmap = bitmap,
                binThresh = binThresh,
                scoreThresh = scoreThresh,
                unclipRatio = unclipRatio,
                profile = profile,
                runId = runId,
                passLabel = "coarse",
                perfTrace = trace,
                maxSideOverride = coarseLimit,
                probabilityMapObserver = if (probabilityMask == null) null else { map, scaleX, scaleY ->
                    coarseProbability = map
                    coarseScaleX = scaleX
                    coarseScaleY = scaleY
                },
            )
            val selection = trace.measure("paddle.det.coarse.select") {
                PaddleMultiScaleDetectionPolicy.select(normal, coarse)
            }
            if (selection.recovered.isNotEmpty()) {
                coarseProbability?.let { map ->
                    probabilityMask?.merge(
                        probabilityMap = map,
                        scaleX = coarseScaleX,
                        scaleY = coarseScaleY,
                        offsetX = 0,
                        offsetY = 0,
                        threshold = binThresh,
                        allowedQuads = selection.recovered,
                    )
                }
            }
            Timber.i(
                "PaddleOCR run#%d multiScale normal=%d coarse=%d replaced=%d recovered=%d selected=%d coarseLimit=%d",
                runId, normal.size, coarse.size, selection.replacedCount, selection.recovered.size,
                selection.quads.size, coarseLimit,
            )
            selection.quads
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "PaddleOCR run#%d coarse detection failed; retaining normal boxes", runId)
            normal
        }
    }

    /**
     * DBNet detection using the selected input-size profile.
     *
     * `internal` 可见性：同包 [MangaOcrEngine] 复用此检测器（仅检测、不识别），把 DBNet 出框
     * 直接喂给 manga-ocr 做整气泡识别。调用前必须先 [ensureReady]——MangaOcrEngine 会负责。
     */
    internal fun detectQuads(
        bitmap: Bitmap,
        binThresh: Float = DET_PROB_THRESH,
        scoreThresh: Float = DET_BOX_SCORE_THRESH,
        unclipRatio: Float = DET_UNCLIP_RATIO,
        profile: PaddleDetectionProfile = PaddleDetectionProfile.FAST,
        runId: Long? = null,
        passLabel: String = "full",
        probabilityMapObserver: ((
            probabilityMap: Array<FloatArray>,
            scaleX: Float,
            scaleY: Float,
        ) -> Unit)? = null,
        maxSideOverride: Int? = null,
        retainSupport: Boolean = false,
        splitTextColumns: Boolean = false,
        perfTrace: OcrPerfTrace? = null,
    ): List<DBPostprocessor.Quad> {
        val trace = runId?.let { "run#$it " }.orEmpty()
        val detectCallId = detectCallCounter.incrementAndGet()
        val session = detSession ?: run {
            Timber.w("PaddleOCR ${trace}detCall#%d skipped: detSession=null", detectCallId)
            return emptyList()
        }
        val e = env ?: run {
            Timber.w("PaddleOCR ${trace}detCall#%d skipped: env=null", detectCallId)
            return emptyList()
        }
        val pipelineStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val resizeStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val plan = PaddleDetectionSizing.plan(bitmap.width, bitmap.height, profile, maxSideOverride)
        val resized = if (plan.resized) {
            Bitmap.createScaledBitmap(bitmap, plan.targetWidth, plan.targetHeight, true)
        } else {
            bitmap
        }
        val resizeUs = InferenceTiming.elapsedUs(resizeStartedAtNs, SystemClock.elapsedRealtimeNanos())
        val resizeMs = resizeUs / 1_000L
        val (rW, rH) = resized.width to resized.height
        Timber.i(
            "PaddleOCR ${trace}detCall#%d input pass=%s profile=%s maxSide=%d src=%dx%d tensor=%dx%d pixels=%d resize=%s resizeMs=%d inputScaleX=%.6f inputScaleY=%.6f probThresh=%.3f boxScoreThresh=%.3f unclip=%.3f connectivity=8",
            detectCallId,
            passLabel,
            profile.name,
            maxSideOverride ?: profile.maxSideLen,
            bitmap.width,
            bitmap.height,
            rW,
            rH,
            plan.inputPixels,
            plan.resized,
            resizeMs,
            plan.scaleX,
            plan.scaleY,
            binThresh,
            scoreThresh,
            unclipRatio,
        )

        try {
            val nchwStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val inputData = bitmapToNCHW(resized, DET_MEAN, DET_STD)
            val nchwUs = InferenceTiming.elapsedUs(nchwStartedAtNs, SystemClock.elapsedRealtimeNanos())
            val nchwMs = nchwUs / 1_000L

            val bufferAcquireStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val inputLease = detInputBufferPool.acquireFloat(inputData.size)
            val bufferAcquireUs = InferenceTiming.elapsedUs(
                bufferAcquireStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            return inputLease.use { lease ->
                val inputBuffer = lease.buffer
                val bufferFillStartedAtNs = SystemClock.elapsedRealtimeNanos()
                inputBuffer.put(inputData)
                inputBuffer.flip()
                val bufferFillUs = InferenceTiming.elapsedUs(
                    bufferFillStartedAtNs,
                    SystemClock.elapsedRealtimeNanos(),
                )
                val inputBufferDirect = inputBuffer.isDirect

                val tensorStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val inputTensor = OnnxTensor.createTensor(
                    e,
                    inputBuffer,
                    longArrayOf(1, 3, rH.toLong(), rW.toLong())
                )
                val tensorUs = InferenceTiming.elapsedUs(tensorStartedAtNs, SystemClock.elapsedRealtimeNanos())
                val tensorMs = tensorUs / 1_000L
                val tensorOwnsBuffer = inputTensor.ownsBuffer()

                inputTensor.use { tensor ->
                    val inferStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    val inferenceResult = session.run(mapOf(session.inputNames.first() to tensor))
                    val inferUs = InferenceTiming.elapsedUs(inferStartedAtNs, SystemClock.elapsedRealtimeNanos())
                    val inferMs = inferUs / 1_000L
                    inferenceResult.use resultUse@{ res ->
                        val outputStartedAtNs = SystemClock.elapsedRealtimeNanos()
                        @Suppress("UNCHECKED_CAST")
                        val out = res.get(0).value as Array<Array<Array<FloatArray>>>
                        val probMap = out[0][0]
                        val outputReadUs = InferenceTiming.elapsedUs(
                            outputStartedAtNs,
                            SystemClock.elapsedRealtimeNanos(),
                        )

                        val statsStartedAtNs = SystemClock.elapsedRealtimeNanos()
                        val stats = paddleProbMapStats(probMap, binThresh, scoreThresh)
                        val statsUs = InferenceTiming.elapsedUs(statsStartedAtNs, SystemClock.elapsedRealtimeNanos())
                        val outputHeight = probMap.size
                        val outputWidth = probMap.firstOrNull()?.size ?: 0
                        if (outputWidth <= 0 || outputHeight <= 0) {
                            Timber.w("PaddleOCR ${trace}detCall#%d empty probability map", detectCallId)
                            return@resultUse emptyList()
                        }
                        val outputScale = PaddleDetectionSizing.outputScale(
                            sourceWidth = bitmap.width,
                            sourceHeight = bitmap.height,
                            outputWidth = outputWidth,
                            outputHeight = outputHeight,
                        )
                        if (probabilityMapObserver != null) {
                            perfTrace.measure("paddle.det[$passLabel].probabilityMask") {
                                probabilityMapObserver(probMap, outputScale.x, outputScale.y)
                            }
                        }

                        val postStartedAtNs = SystemClock.elapsedRealtimeNanos()
                        val quads = DBPostprocessor.extractQuads(
                            probMap = probMap,
                            scaleX = outputScale.x,
                            scaleY = outputScale.y,
                            binThresh = binThresh,
                            scoreThresh = scoreThresh,
                            unclipRatio = unclipRatio,
                            retainSupport = retainSupport,
                            columnCutValidator = if (!splitTextColumns) null else { x, top, bottom ->
                                val center = (x * outputScale.x).toInt().coerceIn(0, bitmap.width - 1)
                                val left = (center - 1).coerceAtLeast(0)
                                val right = (center + 2).coerceAtMost(bitmap.width)
                                val y0 = (top * outputScale.y).toInt().coerceIn(0, bitmap.height - 1)
                                val y1 = kotlin.math.ceil(bottom * outputScale.y).toInt().coerceIn(y0 + 1, bitmap.height)
                                val pixels = IntArray((right - left) * (y1 - y0))
                                bitmap.getPixels(pixels, 0, right - left, left, y0, right - left, y1 - y0)
                                PaddleTextColumnSplitPolicy.clearSeparator(IntArray(pixels.size) { i ->
                                    val color = pixels[i]
                                    (((color ushr 16) and 255) * 77 + ((color ushr 8) and 255) * 150 + (color and 255) * 29) ushr 8
                                }).also { clear ->
                                    Timber.i("PaddleOCR run#%s column separator pass=%s sourceX=%d sourceY=%d..%d clear=%s",
                                        runId, passLabel, center, y0, y1, clear)
                                }
                            },
                        )
                        val postUs = InferenceTiming.elapsedUs(postStartedAtNs, SystemClock.elapsedRealtimeNanos())
                        val postMs = postUs / 1_000L
                        val pipelineTotalUs = InferenceTiming.elapsedUs(
                            pipelineStartedAtNs,
                            SystemClock.elapsedRealtimeNanos(),
                        )
                        val timing = InferenceTiming.stageSummary(
                            totalUs = pipelineTotalUs,
                            stagesUs = listOf(
                                resizeUs,
                                nchwUs,
                                bufferAcquireUs,
                                bufferFillUs,
                                tensorUs,
                                inferUs,
                                outputReadUs,
                                statsUs,
                                postUs,
                            ),
                        )
                        Timber.i(
                            "PaddleOCR ${trace}detCall#%d output pass=%s profile=%s %s preprocess=%dms(resize=%d,nchw=%d,buffer=%d,tensor=%d) infer=%dms post=%dms total=%dms outputScaleX=%.6f outputScaleY=%.6f mapped=%dx%d quads=%d",
                            detectCallId,
                            passLabel,
                            profile.name,
                            stats.toLogString(),
                            (resizeUs + nchwUs + bufferAcquireUs + bufferFillUs + tensorUs) / 1_000L,
                            resizeMs,
                            nchwMs,
                            (bufferAcquireUs + bufferFillUs) / 1_000L,
                            tensorMs,
                            inferMs,
                            postMs,
                            pipelineTotalUs / 1_000L,
                            outputScale.x,
                            outputScale.y,
                            (outputWidth * outputScale.x).toInt(),
                            (outputHeight * outputScale.y).toInt(),
                            quads.size,
                        )
                        Timber.tag(DBNET_DETAIL_TAG).i(
                            "detCall=%d pass=%s profile=%s timingUs total=%d resize=%d nchw=%d bufferAcquire=%d bufferFill=%d tensorCreate=%d run=%d outputRead=%d stats=%d post=%d other=%d inputFloats=%d inputBytes=%d inputDirect=%s bufferReused=%s bufferCapacityFloats=%d tensorOwnsBuffer=%s output=%dx%d quads=%d",
                            detectCallId,
                            passLabel,
                            profile.name,
                            timing.totalUs,
                            resizeUs,
                            nchwUs,
                            bufferAcquireUs,
                            bufferFillUs,
                            tensorUs,
                            inferUs,
                            outputReadUs,
                            statsUs,
                            postUs,
                            timing.unaccountedUs,
                            inputData.size,
                            inputData.size.toLong() * Float.SIZE_BYTES,
                            inputBufferDirect,
                            lease.reused,
                            lease.capacityElements,
                            tensorOwnsBuffer,
                            outputWidth,
                            outputHeight,
                            quads.size,
                        )
                        quads
                    }
                }
            }
        } finally {
            if (resized !== bitmap && !resized.isRecycled) resized.recycle()
            perfTrace?.record("paddle.det[$passLabel]", pipelineStartedAtNs, detail = "detCall=$detectCallId")
        }
    }

    /**
     * CRNN 识别：用 [Matrix.setPolyToPoly] 把 Quad 4 点透视矫正到水平矩形 → resize 到 H=48 → 跑 onnx → CTC decode。
     */
    private fun recognizeQuads(
        src: Bitmap,
        indexedQuads: List<Pair<Int, DBPostprocessor.Quad>>,
        runId: Long,
        trace: OcrPerfTrace? = null,
        node: String = "paddle.rec.lines",
    ): Map<Int, PaddleRecognitionCandidate?> {
        val session = recSession ?: run {
            Timber.w("PaddleOCR run#%d recognition skipped: recSession=null", runId)
            return indexedQuads.associate { it.first to null }
        }
        val e = env ?: run {
            Timber.w("PaddleOCR run#%d recognition skipped: env=null", runId)
            return indexedQuads.associate { it.first to null }
        }

        val results: MutableMap<Int, PaddleRecognitionCandidate?> =
            indexedQuads.associate { it.first to null }.toMutableMap()
        // Widths come from geometry alone, so batches are planned before any crop is cut and the
        // next batch's crops are cut while the current batch is recognized.
        val planned = trace.measure("$node.planWidths") {
            indexedQuads.mapNotNull { (boxIndex, quad) ->
                plannedRecognitionWidth(src, quad)?.let { width -> Triple(boxIndex, quad, width) }
            }
        }
        if (planned.isEmpty()) return results

        // Every crop that was cut, in batch order; all of them are recycled below.
        val cutCrops = mutableListOf<PreparedRecognitionCrop>()
        return try {
            val batches = trace.measure("$node.planBatches") {
                PaddleRecognitionBatchPolicy.plan(planned.map { it.third })
            }
            Timber.i(
                "PaddleOCR run#%d recognition plan crops=%d batches=%d batchSize=%d widths=%s",
                runId,
                planned.size,
                batches.size,
                PaddleRecognitionBatchPolicy.DEFAULT_BATCH_SIZE,
                planned.joinToString(",") { it.third.toString() },
            )
            runPipelinedBatches(
                batchCount = batches.size,
                executor = cropExecutor,
                prepared = cutCrops,
                await = { batchIndex, wait -> trace.measure("$node.batch[$batchIndex].awaitCrops", wait) },
                prepare = { batchIndex ->
                    trace.measure("$node.batch[$batchIndex].prepareCrops") {
                        batches[batchIndex].mapNotNull { position ->
                            val (boxIndex, quad) = planned[position]
                            prepareRecognitionCrop(src, quad, runId, boxIndex, trace, "$node.crop[$boxIndex]")
                        }
                    }
                },
            ) { batchIndex, batch ->
                if (batch.isEmpty()) return@runPipelinedBatches
                val candidates = runCatching {
                    val batchNode = "$node.batch[$batchIndex]"
                    trace.measure(batchNode) {
                        recognizeCropBatch(batch, session, e, runId, batchIndex, trace, batchNode)
                    }
                }.getOrElse { error ->
                    Timber.w(
                        error,
                        "PaddleOCR run#%d batch[%d] failed size=%d; fallback serial",
                        runId,
                        batchIndex,
                        batch.size,
                    )
                    batch.map { item ->
                        recognizeCrop(
                            crop = item.crop,
                            orientation = item.orientation,
                            session = session,
                            e = e,
                            runId = runId,
                            boxIndex = item.boxIndex,
                            trace = trace,
                            node = "$node.batch[$batchIndex].fallback[${item.boxIndex}]",
                        )
                    }
                }
                batch.zip(candidates).forEach { (item, candidate) ->
                    results[item.boxIndex] = candidate
                }
            }
            // Refinement breaks size ties by detection order, so hand it the crops in that order.
            val detectionOrder = indexedQuads.withIndex().associate { (order, entry) -> entry.first to order }
            val prepared = cutCrops.sortedBy { detectionOrder.getValue(it.boxIndex) }
            trace.measure("$node.koreanRefine") {
                refineKoreanRecognitionCrops(prepared, results, session, e, runId, trace, "$node.koreanRefine")
            }
            results
        } finally {
            cutCrops.forEach { item ->
                if (!item.crop.isRecycled) item.crop.recycle()
            }
        }
    }

    private fun refineKoreanRecognitionCrops(
        prepared: List<PreparedRecognitionCrop>,
        results: MutableMap<Int, PaddleRecognitionCandidate?>,
        session: OrtSession,
        e: OrtEnvironment,
        runId: Long,
        trace: OcrPerfTrace?,
        node: String,
    ) {
        if (loadedVersion != PaddleModelVersion.V5_KOREAN) return
        val budget = PaddleRecognitionCropPolicy.Budget()
        // Reuse already warped source pixels. No extra detector pass, no change to quad IDs,
        // sourceBoxes, masks or render coordinates, and never recursively retry a candidate.
        for (item in prepared.sortedByDescending { it.crop.width.toLong() * it.crop.height }) {
            val original = results[item.boxIndex] ?: continue
            if (!PaddleRecognitionCropPolicy.shouldRefine(original.score) ||
                item.orientation != PaddleCropOrientation.ORIGINAL || item.crop.width < item.crop.height * 1.5f) continue
            // The crop quad carries the detector support of the original box.
            val quad = item.cropQuad ?: continue
            val support = quad.support ?: continue
            if (!budget.reserve(item.crop.width, item.crop.height)) continue
            val started = SystemClock.elapsedRealtime()
            var candidateCrop: Bitmap? = null
            try {
                fun points(q: DBPostprocessor.Quad) = floatArrayOf(q.p0.x, q.p0.y, q.p1.x, q.p1.y,
                    q.p2.x, q.p2.y, q.p3.x, q.p3.y)
                val transform = Matrix()
                if (!transform.setPolyToPoly(points(quad), 0, floatArrayOf(0f, 0f, item.crop.width.toFloat(), 0f,
                        item.crop.width.toFloat(), item.crop.height.toFloat(), 0f, item.crop.height.toFloat()), 0, 4)) continue
                val mapped = points(support)
                transform.mapPoints(mapped)
                if (mapped.any { !it.isFinite() }) continue
                val xs = listOf(mapped[0], mapped[2], mapped[4], mapped[6])
                val ys = listOf(mapped[1], mapped[3], mapped[5], mapped[7])
                val supportBounds = PaddleRecognitionCropPolicy.Bounds(
                    kotlin.math.floor(xs.min()).toInt(), kotlin.math.floor(ys.min()).toInt(),
                    kotlin.math.ceil(xs.max()).toInt() + 1, kotlin.math.ceil(ys.max()).toInt() + 1,
                )
                val pixels = IntArray(item.crop.width * item.crop.height)
                item.crop.getPixels(pixels, 0, item.crop.width, 0, 0, item.crop.width, item.crop.height)
                val bounds = PaddleRecognitionCropPolicy.propose(item.crop.width, item.crop.height, pixels, supportBounds)
                if (bounds == null) {
                    Timber.i("PaddleOCR run#%d rec[%d] inkCrop skipped unsafe geometry elapsed=%dms",
                        runId, item.boxIndex, SystemClock.elapsedRealtime() - started)
                    continue
                }
                val crop = Bitmap.createBitmap(item.crop, bounds.left, bounds.top, bounds.width, bounds.height)
                candidateCrop = crop
                val candidate = recognizeCrop(crop, item.orientation, session, e, runId, item.boxIndex, trace, "$node[${item.boxIndex}]")
                val accepted = candidate.text.isNotBlank() && PaddleRecognitionCropPolicy.accept(original.score, candidate.score)
                if (accepted) results[item.boxIndex] = candidate
                Timber.i("PaddleOCR run#%d rec[%d] inkCrop bounds=%s score=%.3f->%.3f accepted=%s elapsed=%dms",
                    runId, item.boxIndex, bounds, original.score, candidate.score, accepted, SystemClock.elapsedRealtime() - started)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "PaddleOCR run#%d rec[%d] inkCrop failed; retaining original", runId, item.boxIndex)
            } finally {
                candidateCrop?.let { if (it !== item.crop && !it.isRecycled) it.recycle() }
            }
        }
    }

    /** The recognition width [prepareRecognitionCrop] will give [quad]'s crop, without cutting it. */
    private fun plannedRecognitionWidth(src: Bitmap, quad: DBPostprocessor.Quad): Int? {
        val cropQuad = DBPostprocessor.fitRecognitionCropQuad(quad, src.width, src.height) ?: return null
        val size = PaddleRotateCrop.keptCropSize(cropQuad.cornerPoints(), src.width, src.height) ?: return null
        return paddlePlannedRecognitionWidth(size[0], size[1])
    }

    private fun prepareRecognitionCrop(
        src: Bitmap,
        quad: DBPostprocessor.Quad,
        runId: Long,
        boxIndex: Int,
        trace: OcrPerfTrace? = null,
        node: String = "paddle.rec.crop[$boxIndex]",
    ): PreparedRecognitionCrop? = trace.measure(node) {
        val cropQuad = trace.measure("$node.fit") { DBPostprocessor.fitRecognitionCropQuad(quad, src.width, src.height) }
        val warped = trace.measure("$node.warp") { cropQuad?.let { warpCropQuad(src, it) } } ?: run {
            Timber.w("PaddleOCR run#%d rec[%d] warp failed quad=%s", runId, boxIndex, quad.toPaddleLogString())
            return@measure null
        }
        val sourceWidth = warped.width
        val sourceHeight = warped.height
        val rotationDegrees = paddleVerticalCropRotationDegrees(sourceWidth, sourceHeight)
        val oriented = trace.measure("$node.rotate") {
            if (rotationDegrees != null) {
                rotateCrop(warped, rotationDegrees)?.also { warped.recycle() } ?: warped
            } else {
                warped
            }
        }
        val orientation = if (rotationDegrees != null && oriented !== warped) {
            PaddleCropOrientation.ROTATED_90
        } else {
            PaddleCropOrientation.ORIGINAL
        }
        val plan = PaddleRecognitionSizing.plan(oriented.width, oriented.height)
        Timber.i(
            "PaddleOCR run#%d rec[%d] prepared sourceCrop=%dx%d orientedCrop=%dx%d orientation=%s targetW=%d quad=%s",
            runId,
            boxIndex,
            sourceWidth,
            sourceHeight,
            oriented.width,
            oriented.height,
            orientation.name,
            plan.targetWidth,
            quad.toPaddleLogString(),
        )
        PreparedRecognitionCrop(boxIndex, oriented, orientation, plan, cropQuad)
    }

    /**
     * Targeted comparison path used by Manga OCR. Paddle recognition is line-based, so each
     * existing DBNet member is recognized once instead of feeding a multi-line bubble crop into a
     * single-line CTC model. The caller decides whether a specific mixed-script span is reliable.
     */
    internal fun recognizeMangaMembers(
        src: Bitmap,
        quads: List<DBPostprocessor.Quad>,
        memberIndices: Collection<Int>,
    ): List<PaddleMangaLineRecognition> {
        val runId = runCounter.incrementAndGet()
        val modelVersion = loadedVersion?.name ?: "?"
        val distinctIndices = memberIndices.distinct()
        val recognizedByIndex = recognizeQuads(
            src = src,
            indexedQuads = distinctIndices.mapNotNull { index -> quads.getOrNull(index)?.let { index to it } },
            runId = runId,
        )
        return distinctIndices.map { memberIndex ->
            val recognized = paddleRecognizedText(recognizedByIndex[memberIndex])
            PaddleMangaLineRecognition(
                memberIndex = memberIndex,
                text = recognized.text,
                confidence = recognized.confidence,
                modelVersion = modelVersion,
            )
        }
    }

    private fun recognizeCropBatch(
        batch: List<PreparedRecognitionCrop>,
        session: OrtSession,
        e: OrtEnvironment,
        runId: Long,
        batchIndex: Int,
        trace: OcrPerfTrace?,
        node: String,
    ): List<PaddleRecognitionCandidate> {
        require(batch.isNotEmpty()) { "recognition batch must not be empty" }
        val startMs = System.currentTimeMillis()
        val targetHeight = PaddleRecognitionSizing.TARGET_HEIGHT
        val resized = trace.measure("$node.resize") {
            batch.map { item ->
                if (item.crop.width == item.resizePlan.targetWidth && item.crop.height == targetHeight) {
                    item.crop
                } else {
                    Bitmap.createScaledBitmap(item.crop, item.resizePlan.targetWidth, targetHeight, true)
                }
            }
        }
        val contentWidth = resized.maxOf { it.width }
        val tensorWidth = PaddleRecognitionSizing.tensorWidth(contentWidth)
        return try {
            val input = trace.measure("$node.nchw") { bitmapBatchToNCHW(resized, tensorWidth, REC_MEAN, REC_STD) }
            withRecInputTensor(
                e,
                input,
                longArrayOf(batch.size.toLong(), 3, targetHeight.toLong(), tensorWidth.toLong()),
                trace,
                node,
            ) { t ->
                val result = trace.measure("$node.run") { session.run(mapOf(session.inputNames.first() to t)) }
                result.use {
                    @Suppress("UNCHECKED_CAST")
                    val output = trace.measure("$node.outputRead") { result.get(0).value as Array<Array<FloatArray>> }
                    require(output.size == batch.size) {
                        "recognition batch output ${output.size} != input ${batch.size}"
                    }
                    val elapsedMs = System.currentTimeMillis() - startMs
                    Timber.i(
                        "PaddleOCR run#%d batch[%d] done size=%d input=%dx%d elapsed=%dms boxes=%s",
                        runId,
                        batchIndex,
                        batch.size,
                        tensorWidth,
                        targetHeight,
                        elapsedMs,
                        batch.joinToString(",") { it.boxIndex.toString() },
                    )
                    output.indices.map { outputIndex ->
                        val item = batch[outputIndex]
                        val decoded = trace.measure("$node.ctc[${item.boxIndex}]") {
                            ctcDecodeWithStats(output[outputIndex])
                        }
                        PaddleRecognitionCandidate(
                            text = decoded.text,
                            score = decoded.score,
                            orientation = item.orientation,
                            targetWidth = item.resizePlan.targetWidth,
                            naturalWidth = item.resizePlan.naturalWidth,
                            widthCapped = item.resizePlan.capped,
                            ctcSteps = decoded.steps,
                            numClasses = decoded.numClasses,
                            nonBlankSteps = decoded.nonBlankSteps,
                            outOfRangeIdx = decoded.outOfRangeIdx,
                            emittedChars = decoded.emittedChars,
                            elapsedMs = elapsedMs,
                        ).also { candidate ->
                            Timber.i(
                                "PaddleOCR run#%d rec[%d] batched=%s",
                                runId,
                                item.boxIndex,
                                candidate.toPaddleLogString(),
                            )
                        }
                    }
                }
            }
        } finally {
            resized.forEachIndexed { index, bitmap ->
                if (bitmap !== batch[index].crop && !bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    private fun recognizeCrop(
        crop: Bitmap,
        orientation: PaddleCropOrientation,
        session: OrtSession,
        e: OrtEnvironment,
        runId: Long,
        boxIndex: Int,
        trace: OcrPerfTrace? = null,
        node: String = "paddle.rec.serial[$boxIndex]",
    ): PaddleRecognitionCandidate = trace.measure(node) {
        val startMs = System.currentTimeMillis()
        val resizePlan = PaddleRecognitionSizing.plan(crop.width, crop.height)
        val targetW = resizePlan.targetWidth
        val targetHeight = PaddleRecognitionSizing.TARGET_HEIGHT
        val tensorWidth = PaddleRecognitionSizing.tensorWidth(targetW)
        val resized = trace.measure("$node.resize") {
            if (crop.width == targetW && crop.height == targetHeight) {
                crop
            } else {
                Bitmap.createScaledBitmap(crop, targetW, targetHeight, true)
            }
        }

        try {
            val input = trace.measure("$node.nchw") { bitmapBatchToNCHW(listOf(resized), tensorWidth, REC_MEAN, REC_STD) }
            withRecInputTensor(
                e,
                input,
                longArrayOf(1, 3, targetHeight.toLong(), tensorWidth.toLong()),
                trace,
                node,
            ) { t ->
                val result = trace.measure("$node.run") { session.run(mapOf(session.inputNames.first() to t)) }
                result.use { res ->
                    @Suppress("UNCHECKED_CAST")
                    val out = trace.measure("$node.outputRead") { res.get(0).value as Array<Array<FloatArray>> }
                    val decoded = trace.measure("$node.ctc") { ctcDecodeWithStats(out[0]) }
                    val elapsedMs = System.currentTimeMillis() - startMs
                    val candidate = PaddleRecognitionCandidate(
                        text = decoded.text,
                        score = decoded.score,
                        orientation = orientation,
                        targetWidth = targetW,
                        naturalWidth = resizePlan.naturalWidth,
                        widthCapped = resizePlan.capped,
                        ctcSteps = decoded.steps,
                        numClasses = decoded.numClasses,
                        nonBlankSteps = decoded.nonBlankSteps,
                        outOfRangeIdx = decoded.outOfRangeIdx,
                        emittedChars = decoded.emittedChars,
                        elapsedMs = elapsedMs,
                    )
                    Timber.i(
                        "PaddleOCR run#%d rec[%d] candidate orientation=%s crop=%dx%d naturalW=%d input=%dx%d capped=%s elapsed=%dms score=%.3f quality=%.3f ctcSteps=%d classes=%d nonBlank=%d emitted=%d outOfRange=%d textStats=%s text='%s'",
                        runId,
                        boxIndex,
                        orientation.name,
                        crop.width,
                        crop.height,
                        resizePlan.naturalWidth,
                        tensorWidth,
                        targetHeight,
                        resizePlan.capped,
                        elapsedMs,
                        candidate.score,
                        paddleRecognitionQuality(candidate),
                        candidate.ctcSteps,
                        candidate.numClasses,
                        candidate.nonBlankSteps,
                        candidate.emittedChars,
                        candidate.outOfRangeIdx,
                        paddleLogTextStats(candidate.text).toLogString(),
                        candidate.text.forPaddleOcrLog(),
                    )
                    candidate
                }
            }
        } finally {
            if (resized !== crop && !resized.isRecycled) resized.recycle()
        }
    }

    /**
     * PaddleX `get_rotate_crop_image`: warp the clamped quad (already refitted by
     * [DBPostprocessor.fitRecognitionCropQuad]) to `int(max edge)` size with INTER_CUBIC and
     * BORDER_REPLICATE. 竖排（高 > 宽 1.5 倍）裁出后由调用方按官方方向逆时针旋转 90 度。
     */
    private fun DBPostprocessor.Quad.cornerPoints() = floatArrayOf(p0.x, p0.y, p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)

    private fun warpCropQuad(src: Bitmap, quad: DBPostprocessor.Quad): Bitmap? {
        val points = quad.cornerPoints()
        val (cropW, cropH) = PaddleRotateCrop.keptCropSize(points, src.width, src.height)
            ?.let { it[0] to it[1] } ?: return null
        val bounds = PaddleRotateCrop.sourceBounds(points, src.width, src.height)
        val regionW = bounds[2] - bounds[0]
        val regionH = bounds[3] - bounds[1]
        return runCatching {
            val region = IntArray(regionW * regionH)
            src.getPixels(region, 0, regionW, bounds[0], bounds[1], regionW, regionH)
            val pixels = PaddleRotateCrop.warp(
                source = region,
                sourceWidth = regionW,
                sourceHeight = regionH,
                originX = bounds[0],
                originY = bounds[1],
                points = points,
                width = cropW,
                height = cropH,
            )
            Bitmap.createBitmap(pixels, cropW, cropH, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    private fun rotateCrop(crop: Bitmap, degrees: Float): Bitmap? {
        val rotateMatrix = Matrix().apply { postRotate(degrees) }
        return runCatching {
            Bitmap.createBitmap(crop, 0, 0, crop.width, crop.height, rotateMatrix, true)
        }.getOrNull()
    }


    /** CTC greedy decode：每一步取最大概率，去重 + 去 blank（idx=0）。 */
    private fun ctcDecodeWithStats(logits: Array<FloatArray>): CtcDecodeResult {
        val sb = StringBuilder()
        var prev = -1
        var nonBlankSteps = 0
        var outOfRangeIdx = 0
        var emittedScoreTotal = 0f
        var emittedChars = 0
        val numClasses = logits.firstOrNull()?.size ?: 0
        for (step in logits) {
            var best = 0
            var bestVal = step[0]
            for (i in 1 until step.size) {
                if (step[i] > bestVal) { bestVal = step[i]; best = i }
            }
            if (best != 0 && best != prev) {
                nonBlankSteps++
                val keyIdx = best - 1
                when {
                    keyIdx in keys.indices -> {
                        sb.append(keys[keyIdx])
                        emittedScoreTotal += bestVal
                        emittedChars++
                    }
                    keyIdx == keys.size -> {
                        sb.append(' ')
                        emittedScoreTotal += bestVal
                        emittedChars++
                    }
                    else -> outOfRangeIdx++
                }
            }
            prev = best
        }
        if (sb.isEmpty()) {
            Timber.w("CTC empty: T=%d C=%d keys=%d nonBlank=%d outOfRange=%d",
                logits.size, numClasses, keys.size, nonBlankSteps, outOfRangeIdx)
        }
        return CtcDecodeResult(
            text = sb.toString(),
            score = if (emittedChars == 0) 0f else emittedScoreTotal / emittedChars,
            steps = logits.size,
            numClasses = numClasses,
            nonBlankSteps = nonBlankSteps,
            outOfRangeIdx = outOfRangeIdx,
            emittedChars = emittedChars,
        )
    }

    private data class CtcDecodeResult(
        val text: String,
        val score: Float,
        val steps: Int,
        val numClasses: Int,
        val nonBlankSteps: Int,
        val outOfRangeIdx: Int,
        val emittedChars: Int,
    )

    /**
     * Bitmap → CHW float[]，按 mean / std 归一化。
     *
     * PaddleOCR 训练时用 OpenCV 读图（默认 BGR），推理也必须 BGR 顺序，否则
     * channel 错位导致识别全错（输出 blank 或乱码英文）。Android Bitmap 默认 ARGB
     * 即 RGB 顺序，必须在这里 swap。
     */
    private fun bitmapToNCHW(bitmap: Bitmap, mean: FloatArray, std: FloatArray): FloatArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val arr = FloatArray(3 * w * h)
        val planeSize = w * h
        for (i in 0 until planeSize) {
            val p = pixels[i]
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            arr[i] = (b - mean[0]) / std[0]
            arr[planeSize + i] = (g - mean[1]) / std[1]
            arr[2 * planeSize + i] = (r - mean[2]) / std[2]
        }
        return arr
    }

    /**
     * Hands ONNX Runtime a pooled native-order direct buffer filled by one bulk copy. A heap
     * FloatBuffer makes ORT allocate a direct buffer and copy into it buffer to buffer, which
     * cost 500-1000 ms per 4-line batch for the first minute after a cold start (device log
     * 2026-10-23) against about 2 ms here. The tensor values are identical either way.
     */
    private inline fun <T> withRecInputTensor(
        e: OrtEnvironment,
        input: FloatArray,
        shape: LongArray,
        trace: OcrPerfTrace?,
        node: String,
        block: (OnnxTensor) -> T,
    ): T {
        val lease = trace.measure("$node.bufferAcquire") { recInputBufferPool.acquireFloat(input.size) }
        return lease.use {
            trace.measure("$node.bufferFill") {
                lease.buffer.put(input)
                lease.buffer.flip()
            }
            trace.measure("$node.tensorCreate") { OnnxTensor.createTensor(e, lease.buffer, shape) }.use(block)
        }
    }

    private fun bitmapBatchToNCHW(
        bitmaps: List<Bitmap>,
        paddedWidth: Int,
        mean: FloatArray,
        std: FloatArray,
    ): FloatArray {
        require(bitmaps.isNotEmpty()) { "bitmaps must not be empty" }
        val height = bitmaps.first().height
        require(bitmaps.all { it.height == height && it.width <= paddedWidth })
        val planeSize = paddedWidth * height
        // Normalized zero is the official neutral padding value: source pixel 127.5 when
        // mean/std are both 0.5. FloatArray starts at zero, so only real crop pixels are written.
        val output = FloatArray(bitmaps.size * 3 * planeSize)
        bitmaps.forEachIndexed { batchIndex, bitmap ->
            val width = bitmap.width
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val batchOffset = batchIndex * 3 * planeSize
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val pixel = pixels[y * width + x]
                    val r = ((pixel shr 16) and 0xFF) / 255f
                    val g = ((pixel shr 8) and 0xFF) / 255f
                    val b = (pixel and 0xFF) / 255f
                    val position = y * paddedWidth + x
                    output[batchOffset + position] = (b - mean[0]) / std[0]
                    output[batchOffset + planeSize + position] = (g - mean[1]) / std[1]
                    output[batchOffset + 2 * planeSize + position] = (r - mean[2]) / std[2]
                }
            }
        }
        return output
    }

    override fun close() {
        runCatching { detSession?.close() }
        runCatching { recSession?.close() }
        runCatching { env?.close() }
        detSession = null
        recSession = null
        env = null
        detInputBufferPool.clear()
        recInputBufferPool.clear()
    }

    companion object {
        private const val DBNET_DETAIL_TAG = "DBNetDetail"
        private const val DET_PROB_THRESH = 0.3f
        private const val MIN_BOX_AREA = 16
        private const val DET_BOX_SCORE_THRESH = 0.6f
        private const val DET_UNCLIP_RATIO = 1.6f
        private val DET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val DET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
        private val REC_MEAN = floatArrayOf(0.5f, 0.5f, 0.5f)
        private val REC_STD = floatArrayOf(0.5f, 0.5f, 0.5f)
    }
}
