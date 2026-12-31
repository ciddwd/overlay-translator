package com.gameocr.app.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import com.gameocr.app.data.appString
import com.gameocr.app.BuildConfig
import com.gameocr.app.R
import com.gameocr.app.data.LogRepository
import com.gameocr.app.data.MangaOcrAdvancedSettingsPolicy
import com.gameocr.app.data.OcrEngineKind
import com.gameocr.app.data.Settings
import com.gameocr.app.data.adaptiveOverlayActive
import com.gameocr.app.data.dbnetUnclipRatioFor
import com.gameocr.app.data.paddleDetectionThresholds
import com.gameocr.app.util.CpuThreadPolicy
import com.gameocr.app.util.DecoderStepTimingSample
import com.gameocr.app.util.DecoderStepTimingSummary
import com.gameocr.app.util.InferenceDiagnostics
import com.gameocr.app.util.InferenceRuntimeDelta
import com.gameocr.app.util.InferenceRuntimeSnapshot
import com.gameocr.app.util.InferenceTiming
import com.gameocr.app.util.ReusableDirectBufferPool
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.Closeable
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * manga-ocr 端侧 OCR 引擎（[OcrEngineKind.MANGA_OCR_JA]）。
 *
 * **流水线**：
 * 1. 复用 [PaddleOcrEngine.detectQuads] 跑 DBNet 出文本行级 quads
 * 2. 转轴对齐 rect → [BubbleClusterer] 聚成「漫画气泡」级矩形
 * 3. 每个气泡 [Bitmap.createBitmap] 裁出 crop → ViT encoder (224×224) → 自回归 greedy decoder
 * 4. 输出 [TextBlock]（每气泡一段，[recognizedLanguage] = "ja"）
 *
 * **不变量**：
 * - 传入 bitmap 是 raw 的（CaptureService 已按 [OcrEngineKind.needsRawBitmap] 跳过 invert/binarize），
 *   只可能 upscale 过。坐标除 2 的缩回逻辑在 CaptureService 端统一处理。
 * - 不走 `warpCropQuad` 透视矫正——manga-ocr 训练时见的是矩形气泡 crop，不是窄条
 * - encoder hidden state 一次跑，复用给所有 decoder 步骤；input_ids 每步重建（长度+1）
 * - 每生成一个 token 检查 [coroutineContext.ensureActive]，用户取消时立刻退出 generate loop
 *
 * **模型来源**：l0wgear/manga-ocr-2025-onnx（基于 kha-white 训练，jzhang533 2025 改进版，
 * Optimum 导出 ONNX）。encoder hidden dim **192**（ViT-Small），decoder vocab **6144**。
 *
 * Phase 0 PoC 验证：8 张日漫页 5 分制均分 4.19 vs PPOCRv5 mobile 1.25，Δ=+2.94。
 * 单气泡 CPU 推理 30~300ms（远低于原估 1.5s），FP32 直接搬已可用，无需量化 / KV cache。
 */
@Singleton
class MangaOcrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val paddle: PaddleOcrEngine,
    private val installer: MangaOcrModelInstaller,
    private val baberu: BaberuOcrEngine,
    private val settingsRepository: com.gameocr.app.data.SettingsRepository,
    private val logRepository: LogRepository,
    private val shapeAwareSessionStore: ShapeAwareBubbleSessionStore,
) : OcrEngine {

    private val initLock = Mutex()
    private val warmupLock = Mutex()
    private var env: OrtEnvironment? = null
    private var encSession: OrtSession? = null
    private var decSession: OrtSession? = null
    private var encSessionOptions: OrtSession.SessionOptions? = null
    private var decSessionOptions: OrtSession.SessionOptions? = null
    /** Int8 draft decoder for speculative decoding; null decodes with the FP32 decoder alone. */
    private var draftSession: OrtSession? = null
    private var draftSessionOptions: OrtSession.SessionOptions? = null
    /** Length and modification time of the draft file last tried, so a failed load is not retried per capture. */
    private var draftLoadStamp: Pair<Long, Long>? = null
    @Volatile private var inferenceWarmupCompleted = false
    private var id2tok: Array<String> = emptyArray()
    private val directBufferPool = ReusableDirectBufferPool(
        maxRetainedFloatBuffers = 2,
        maxRetainedLongBuffers = 2,
    )
    private val powerManager by lazy {
        context.getSystemService(PowerManager::class.java)
    }

    // 启动时自适应解析（不同 Optimum 版本输入/输出名可能不一致）
    private var encOutputName: String = "last_hidden_state"
    private var decInputIdsName: String = "input_ids"
    private var decHiddenName: String = "encoder_hidden_states"
    private val availableProcessors by lazy { CpuThreadPolicy.availableProcessors() }
    private val ortThreads by lazy { CpuThreadPolicy.select(availableProcessors) }
    private val diagnostics by lazy { com.gameocr.app.data.BenchmarkDiagnostics(context) }
    private var trialDecoderThreads: Int? = null
    private val decoderThreads get() = trialDecoderThreads ?: diagnostics.mangaThreads(ortThreads)

    override suspend fun recognize(bitmap: Bitmap, kind: OcrEngineKind): List<TextBlock> {
        return recognize(bitmap, kind, settingsRepository.get())
    }

    override suspend fun recognize(
        bitmap: Bitmap,
        kind: OcrEngineKind,
        settings: Settings,
    ): List<TextBlock> {
        if (kind == OcrEngineKind.BABERU_OCR) {
            val detectorVersion = BaberuOcrModelInstaller.detectorVersion
            return withContext(Dispatchers.Default) {
                baberu.withCropRecognition { recognizeCrop ->
                    paddle.ensureReady(detectorVersion)
                    runFull(bitmap, settings.copy(paddleModelVersion = detectorVersion), recognizeCrop)
                }
            }
        }

        return initLock.withLock { recognizeManga(bitmap, settings) }
    }

    private suspend fun recognizeManga(bitmap: Bitmap, settings: Settings): List<TextBlock> {
        val startedAt = SystemClock.elapsedRealtime()
        val mangaReadyStartedAt = SystemClock.elapsedRealtime()
        ensureReadyLocked()
        val mangaReadyMs = InferenceTiming.elapsedMs(mangaReadyStartedAt, SystemClock.elapsedRealtime())
        // DBNet 也得就绪。Paddle 和 manga-ocr 都未就绪时分别抛各自的 ModelNotReadyException
        val paddleReadyStartedAt = SystemClock.elapsedRealtime()
        paddle.ensureReady(settings.paddleModelVersion)
        val paddleReadyMs = InferenceTiming.elapsedMs(paddleReadyStartedAt, SystemClock.elapsedRealtime())
        val results = withContext(Dispatchers.Default) {
            traceSection(MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.RUN)) {
                runFull(bitmap, settings)
            }
        }
        Timber.tag(PERF_TAG).i(
            "recognize totalMs=%d settingsMs=%d mangaReadyMs=%d paddleReadyMs=%d bitmap=%dx%d blocks=%d ortThreads=%d decoderThreads=%d",
            InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
            0L,
            mangaReadyMs,
            paddleReadyMs,
            bitmap.width,
            bitmap.height,
            results.size,
            ortThreads,
            decoderThreads,
        )
        return results
    }

    internal fun claimDelayedMaskDebugBatch(
        imageWidth: Int,
        imageHeight: Int,
        coordinateScale: Float,
        blocks: List<TextBlock>,
    ): MangaDelayedMaskDebugSessionManager.Batch? =
        shapeAwareSessionStore.manager.claim(
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            coordinateScale = coordinateScale,
            blocks = blocks,
        )

    internal fun isShapeAwareRenderingEnabled(
        settings: com.gameocr.app.data.Settings,
    ): Boolean = MangaShapeAwareFramePolicy.decide(
        shapeAwareRenderingEnabled = adaptiveOverlayActive(
            settings.overlayStyleMode,
            settings.renderMode,
        ),
        developerOptionsEnabled = settings.developerOptionsEnabled,
        screenshotSavingEnabled = false,
        bubbleDetectorAvailable = MangaBubbleDetectionDebugEngine.isInstalled(context),
        localSegmentationModelAvailable = true,
    ).createDelayedSession

    internal suspend fun prepareDelayedMaskDebugBatch(
        batch: MangaDelayedMaskDebugSessionManager.Batch,
        blockIndices: Set<Int>,
    ): MangaDelayedMaskDebugSessionManager.Prepared =
        shapeAwareSessionStore.manager.prepare(
            batch = batch,
            blockIndices = blockIndices,
        )

    internal suspend fun finishPreparedDelayedMaskDebugBatch(
        prepared: MangaDelayedMaskDebugSessionManager.Prepared,
        successfulBlockIndices: Set<Int>,
        translatedBlockTexts: Map<Int, String>,
        outputOrientation: TextOrientation,
        followBlockOrientations: Boolean,
        displayPatches: suspend (List<ShapeAwareBubblePatch>) -> Int,
    ): MangaDelayedMaskDebugSessionManager.Dump =
        shapeAwareSessionStore.manager.finish(
            prepared = prepared,
            successfulBlockIndices = successfulBlockIndices,
            translatedBlockTexts = translatedBlockTexts,
            outputOrientation = outputOrientation,
            followBlockOrientations = followBlockOrientations,
            displayPatches = displayPatches,
        )

    internal suspend fun finishDelayedMaskDebugBatch(
        batch: MangaDelayedMaskDebugSessionManager.Batch,
        successfulBlockIndices: Set<Int>,
        translatedBlockTexts: Map<Int, String>,
        outputOrientation: TextOrientation,
        followBlockOrientations: Boolean,
        displayPatches: suspend (List<ShapeAwareBubblePatch>) -> Int,
    ): MangaDelayedMaskDebugSessionManager.Dump =
        shapeAwareSessionStore.manager.finish(
            batch = batch,
            successfulBlockIndices = successfulBlockIndices,
            translatedBlockTexts = translatedBlockTexts,
            outputOrientation = outputOrientation,
            followBlockOrientations = followBlockOrientations,
            displayPatches = displayPatches,
        )

    // Keep the encoder shape, batch and both decoder graphs identical between trials.
    internal suspend fun benchmarkThreads(progress: (Int, Int) -> Unit) = initLock.withLock {
        val candidates = MangaThreadPolicy.candidates(ortThreads)
        if (candidates.size < 2) return@withLock
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 40f }
        val crops = listOf("ありがとう", "ちょっと待って", "大丈夫だよ", "明日また会おう").map { line ->
            Bitmap.createBitmap(56, line.length * 46 + 8, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
                val canvas = Canvas(this)
                line.forEachIndexed { i, ch -> canvas.drawText(ch.toString(), 8f, 41f + i * 46, paint) }
            }
        }
        val indices = crops.indices.toList()
        val medians = mutableMapOf<Int, Long>()
        var baseline: List<String>? = null
        var speculative: Boolean? = null
        try {
            for ((index, threads) in candidates.withIndex()) {
                coroutineContext.ensureActive()
                close()
                trialDecoderThreads = threads
                diagnostics.manga("testing", ortThreads, threads)
                ensureReadyLocked()
                val usingDraft = draftSession != null
                if (speculative == null) speculative = usingDraft
                if (usingDraft != speculative) continue
                suspend fun sample() = recognizeBubbleBatch(crops, indices).map { it.text }
                val warm = sample()
                if (baseline == null) {
                    check(warm.none { it.isBlank() })
                    baseline = warm
                }
                val times = mutableListOf<Long>()
                if (warm == baseline) repeat(3) { round ->
                    coroutineContext.ensureActive()
                    val start = SystemClock.elapsedRealtimeNanos()
                    val output = sample()
                    val elapsed = SystemClock.elapsedRealtimeNanos() - start
                    if (output == baseline) times.add(elapsed)
                    progress(index * 3 + round + 1, candidates.size * 3)
                }
                if (times.size == 3) medians[threads] = times.sorted()[1]
            }
            coroutineContext.ensureActive()
            val selected = MangaThreadPolicy.best(ortThreads, medians)
            val summary = "applied draft=$speculative medianMs=" + medians.mapValues { it.value / 1_000_000 }
            diagnostics.manga(summary, ortThreads, selected, applied = true)
            Timber.tag(PERF_TAG).i("benchmark encoder=%d decoder=%d %s", ortThreads, selected, summary)
        } catch (e: Exception) {
            diagnostics.manga(e.javaClass.simpleName, ortThreads, decoderThreads)
            throw e
        } finally {
            close()
            trialDecoderThreads = null
            crops.forEach { it.recycle() }
        }
    }

    suspend fun ensureReady() = initLock.withLock { ensureReadyLocked() }

    private fun ensureReadyLocked() {
        if (encSession != null && decSession != null) {
            // The draft decoder may have been downloaded after the engine became ready.
            val e = env
            if (BuildConfig.MANGA_OCR_SPECULATIVE && e != null && draftSession == null) {
                loadDraftDecoder(e, installer.installedDraftDecoder())
            }
            return
        }
        val startedAt = SystemClock.elapsedRealtime()
        val files = installer.checkInstalled()
            ?: throw ModelNotReadyException(context.appString(R.string.err_manga_ocr_not_ready))

        // 解析 vocab —— 行号即 token id（6144 行 BertJapaneseTokenizer 风格）
        val tokens = files.vocab.readText(Charsets.UTF_8).split('\n')
            .map { it.trim('\r', '\n', ' ', '\t') }
        if (tokens.size < 100 ||
            tokens.getOrNull(PAD_ID) != "[PAD]" ||
            tokens.getOrNull(CLS_ID) != "[CLS]" ||
            tokens.getOrNull(SEP_ID) != "[SEP]"
        ) {
            throw ModelNotReadyException(
                context.appString(R.string.err_manga_ocr_not_ready) + " (vocab broken)"
            )
        }
        id2tok = tokens.toTypedArray()

        val e = env ?: OrtEnvironment.getEnvironment().also { env = it }
        val encLoaded = createSessionWithOptimizedCache(e, files.encoder, "encoder")
        val decLoaded = try {
            createSessionWithOptimizedCache(e, files.decoder, "decoder")
        } catch (t: Throwable) {
            runCatching { encLoaded.session.close() }
            runCatching { encLoaded.options.close() }
            throw t
        }
        val enc = encLoaded.session
        val dec = decLoaded.session

        // 自适应输入/输出名
        encOutputName = pickName(enc.outputNames, "last_hidden_state", "hidden_states", "output_0")
        decInputIdsName = pickName(dec.inputNames, "input_ids", "decoder_input_ids")
        decHiddenName = pickName(dec.inputNames, "encoder_hidden_states", "encoder_outputs", "last_hidden_state")

        encSession = enc
        decSession = dec
        encSessionOptions = encLoaded.options
        decSessionOptions = decLoaded.options
        loadDraftDecoder(e, files.draftDecoder)
        Timber.i(
            "MangaOcr ready: enc=%dKB dec=%dKB vocab=%d encCache=%s decCache=%s encOut=%s decIn=%s decHidden=%s",
            files.encoder.length() / 1024, files.decoder.length() / 1024, tokens.size,
            encLoaded.cacheHit, decLoaded.cacheHit,
            encOutputName, decInputIdsName, decHiddenName
        )
        Timber.tag(PERF_TAG).i(
            "init totalMs=%d encMs=%d decMs=%d encCache=%s decCache=%s encKb=%d decKb=%d vocab=%d availableProcessors=%d ortThreads=%d",
            InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
            encLoaded.createMs,
            decLoaded.createMs,
            encLoaded.cacheHit,
            decLoaded.cacheHit,
            files.encoder.length() / 1024,
            files.decoder.length() / 1024,
            tokens.size,
            availableProcessors,
            ortThreads,
        )
    }

    /**
     * Loads the int8 draft decoder when speculative decoding is built in and the file is installed.
     * Any failure leaves decoding FP32-only; output never depends on the draft decoder.
     */
    private fun loadDraftDecoder(environment: OrtEnvironment, file: File?) {
        if (!BuildConfig.MANGA_OCR_SPECULATIVE || file == null || draftSession != null) return
        val stamp = file.length() to file.lastModified()
        if (draftLoadStamp == stamp) return
        draftLoadStamp = stamp
        val loaded = try {
            createSessionWithOptimizedCache(environment, file, "draft")
        } catch (failure: Exception) {
            Timber.w(failure, "MangaOcr draft decoder failed to load; decoding stays FP32-only")
            return
        }
        val inputs = loaded.session.inputNames
        if (decInputIdsName !in inputs || decHiddenName !in inputs) {
            Timber.w("MangaOcr draft decoder inputs %s differ from the decoder's; decoding stays FP32-only", inputs)
            runCatching { loaded.session.close() }
            runCatching { loaded.options.close() }
            return
        }
        draftSession = loaded.session
        draftSessionOptions = loaded.options
        Timber.tag(PERF_TAG).i(
            "draft ready createMs=%d cacheHit=%s draftKb=%d",
            loaded.createMs,
            loaded.cacheHit,
            file.length() / 1024,
        )
    }

    suspend fun prewarm() = initLock.withLock { prewarmLocked() }

    private suspend fun prewarmLocked() {
        val startedAt = SystemClock.elapsedRealtime()
        val settingsStartedAt = SystemClock.elapsedRealtime()
        val settings = settingsRepository.get()
        val settingsMs = InferenceTiming.elapsedMs(settingsStartedAt, SystemClock.elapsedRealtime())
        val mangaStartedAt = SystemClock.elapsedRealtime()
        ensureReadyLocked()
        val mangaMs = InferenceTiming.elapsedMs(mangaStartedAt, SystemClock.elapsedRealtime())
        val paddleStartedAt = SystemClock.elapsedRealtime()
        paddle.ensureReady(settings.paddleModelVersion)
        val paddleMs = InferenceTiming.elapsedMs(paddleStartedAt, SystemClock.elapsedRealtime())
        val displayMetrics = context.resources.displayMetrics
        val plan = MangaOcrStartupPolicy.inferenceWarmupPlan(
            screenWidth = displayMetrics.widthPixels,
            screenHeight = displayMetrics.heightPixels,
        )
        var skipped = false
        var inference = InferenceWarmupTiming()
        var bubblePrepareMs = 0L
        warmupLock.withLock {
            if (adaptiveOverlayActive(settings.overlayStyleMode, settings.renderMode)) {
                val bubbleStartedAt = SystemClock.elapsedRealtime()
                try {
                    MangaBubbleDetectionDebugEngine.prewarm(context)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    Timber.w(failure, "Manga bubble detector prewarm failed; first capture will retry")
                }
                bubblePrepareMs = SystemClock.elapsedRealtime() - bubbleStartedAt
            }
            if (!MangaOcrStartupPolicy.shouldRunInferenceWarmup(inferenceWarmupCompleted)) {
                skipped = true
                return@withLock
            }
            Timber.tag(PERF_TAG).i(
                "prewarm inference start detector=%dx%d profile=%s encoderRuns=%d decoderSteps=%d",
                plan.detectorWidth,
                plan.detectorHeight,
                settings.paddleDetectionProfile,
                plan.encoderRuns,
                plan.decoderSteps,
            )
            inference = withContext(Dispatchers.Default) {
                runInferenceWarmup(settings, plan)
            }
            inferenceWarmupCompleted = true
        }
        Timber.tag(PERF_TAG).i(
            "prewarm totalMs=%d settingsMs=%d mangaMs=%d paddleMs=%d bubblePrepareMs=%d inferenceMs=%d dbnetMs=%d encoderMs=%d decoderMs=%d encoderRuns=%d decoderSteps=%d skipped=%s completed=%s",
            InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
            settingsMs,
            mangaMs,
            paddleMs,
            bubblePrepareMs,
            inference.totalMs,
            inference.dbnetMs,
            inference.encoderMs,
            inference.decoderMs,
            inference.encoderRuns,
            inference.decoderSteps,
            skipped,
            inferenceWarmupCompleted,
        )
    }

    private data class InferenceWarmupTiming(
        val totalMs: Long = 0L,
        val dbnetMs: Long = 0L,
        val encoderMs: Long = 0L,
        val decoderMs: Long = 0L,
        val encoderRuns: Int = 0,
        val decoderSteps: Int = 0,
    )

    private suspend fun runInferenceWarmup(
        settings: com.gameocr.app.data.Settings,
        plan: MangaOcrInferenceWarmupPlan,
    ): InferenceWarmupTiming {
        val startedAt = SystemClock.elapsedRealtime()
        coroutineContext.ensureActive()

        val detectorStartedAt = SystemClock.elapsedRealtime()
        val detectorBitmap = Bitmap.createBitmap(
            plan.detectorWidth,
            plan.detectorHeight,
            Bitmap.Config.ARGB_8888,
        ).apply {
            eraseColor(Color.WHITE)
        }
        try {
            paddle.detectQuads(
                bitmap = detectorBitmap,
                binThresh = settings.detectorThresholds.binThresh,
                scoreThresh = settings.detectorThresholds.boxThresh,
                unclipRatio = settings.dbnetUnclipRatioFor(OcrEngineKind.MANGA_OCR_JA),
                profile = settings.paddleDetectionProfile,
                passLabel = "manga-prewarm",
            )
        } finally {
            detectorBitmap.recycle()
        }
        val dbnetMs = InferenceTiming.elapsedMs(detectorStartedAt, SystemClock.elapsedRealtime())

        val e = checkNotNull(env) { "MangaOcr environment missing after ensureReady" }
        val enc = checkNotNull(encSession) { "MangaOcr encoder missing after ensureReady" }
        val dec = checkNotNull(decSession) { "MangaOcr decoder missing after ensureReady" }
        var encoderMs = 0L
        var decoderMs = 0L
        var decoderSteps = 0
        val encoderBitmap = Bitmap.createBitmap(
            IMG_SIZE,
            IMG_SIZE,
            Bitmap.Config.ARGB_8888,
        ).apply {
            eraseColor(Color.WHITE)
        }
        try {
            repeat(plan.encoderRuns) { runIndex ->
                coroutineContext.ensureActive()
                val encoderRun = runEncoderInference(encoderBitmap, e, enc)
                encoderMs += encoderRun.timing.totalMs
                logEncoderDetail(
                    scope = "prewarm[$runIndex]",
                    timing = encoderRun.timing,
                    cropWidth = encoderBitmap.width,
                    cropHeight = encoderBitmap.height,
                )

                var currentDecoderMs = 0L
                var warmupToken = -1
                encoderRun.use { encoderOutput ->
                    if (runIndex < plan.decoderSteps) {
                        coroutineContext.ensureActive()
                        val decoderRuntimeStart = captureInferenceRuntimeSnapshot(
                            includeSystemStats = false,
                            startingBoundary = true,
                        )
                        val ids = IntArray(1) { CLS_ID }
                        val step = runDecoderStep(
                            environment = e,
                            decoder = dec,
                            hidden = encoderOutput.hidden,
                            ids = ids,
                            length = 1,
                        )
                        warmupToken = step.nextId
                        // The first speculative capture should not pay the draft decoder's cold start.
                        draftSession?.let { draft ->
                            runDecoderStep(environment = e, decoder = draft, hidden = encoderOutput.hidden, ids = ids, length = 1)
                        }
                        val decoderRuntime = InferenceDiagnostics.runtimeDelta(
                            decoderRuntimeStart,
                            captureInferenceRuntimeSnapshot(
                                includeSystemStats = false,
                                startingBoundary = false,
                            ),
                        )
                        val decoderTotalUs = decoderRuntime.wallUs
                        val decoderSummary = InferenceTiming.stageSummary(
                            totalUs = decoderTotalUs,
                            stagesUs = listOf(
                                step.bufferAcquireUs,
                                step.inputFillUs,
                                step.tensorCreateUs,
                                step.runUs,
                                step.logitsReadUs,
                                step.argmaxUs,
                            ),
                        )
                        val decoderTiming = MangaDecoderTiming(
                            totalMs = decoderTotalUs / 1_000L,
                            totalUs = decoderTotalUs,
                            bufferAcquireUs = step.bufferAcquireUs,
                            inputFillUs = step.inputFillUs,
                            tensorCreateUs = step.tensorCreateUs,
                            runUs = step.runUs,
                            logitsReadUs = step.logitsReadUs,
                            argmaxUs = step.argmaxUs,
                            otherUs = decoderSummary.unaccountedUs,
                            steps = 1,
                            nonDirectInputs = if (step.inputDirect) 0 else 1,
                            reusedInputs = if (step.bufferReused) 1 else 0,
                            tensorOwnedCopies = if (step.tensorOwnsBuffer) 1 else 0,
                            runtime = decoderRuntime,
                            stepRun = InferenceDiagnostics.summarizeDecoderSteps(
                                listOf(
                                    DecoderStepTimingSample(
                                        stepIndex = 0,
                                        inputLength = 1,
                                        runUs = step.runUs,
                                    ),
                                ),
                            ),
                        )
                        currentDecoderMs = decoderTiming.totalMs
                        decoderMs += currentDecoderMs
                        decoderSteps++
                        logDecoderDetail("prewarm[$runIndex]", decoderTiming)
                    }
                }
                Timber.tag(PERF_TAG).i(
                    "prewarm manga run=%d encoderMs=%d decoderMs=%d decoderToken=%d",
                    runIndex,
                    encoderRun.timing.totalMs,
                    currentDecoderMs,
                    warmupToken,
                )
            }
        } finally {
            encoderBitmap.recycle()
        }

        return InferenceWarmupTiming(
            totalMs = InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
            dbnetMs = dbnetMs,
            encoderMs = encoderMs,
            decoderMs = decoderMs,
            encoderRuns = plan.encoderRuns,
            decoderSteps = decoderSteps,
        )
    }

    private data class LoadedOrtSession(
        val session: OrtSession,
        val options: OrtSession.SessionOptions,
        val cacheHit: Boolean,
        val createMs: Long,
    )

    private fun createSessionWithOptimizedCache(
        environment: OrtEnvironment,
        source: File,
        role: String,
    ): LoadedOrtSession {
        val threads = if (role == "encoder") ortThreads else decoderThreads
        val cacheDir = checkNotNull(source.parentFile) {
            "MangaOcr model has no parent directory: ${source.absolutePath}"
        }
        val cache = File(
            cacheDir,
            MangaOcrStartupPolicy.optimizedCacheFileName(
                sourceFileName = source.name,
                sourceLength = source.length(),
                sourceLastModified = source.lastModified(),
                runtimeSignature = "cpu-all-t$ortThreads-ort${environment.version}",
            ),
        )
        cacheDir.listFiles()
            ?.filter {
                it.name != cache.name &&
                    MangaOcrStartupPolicy.isOptimizedCacheFileFor(source.name, it.name)
            }
            ?.forEach { stale ->
                if (!stale.delete()) {
                    Timber.w("MangaOcr failed to delete stale %s cache: %s", role, stale.absolutePath)
                }
            }

        if (cache.isFile && MangaOcrStartupPolicy.isReusableOptimizedCache(cache.length())) {
            val cachedOptions = newSessionOptions(OrtSession.SessionOptions.OptLevel.NO_OPT, threads)
            val cacheStartedAt = SystemClock.elapsedRealtime()
            try {
                val session = environment.createSession(cache.absolutePath, cachedOptions)
                val createMs = InferenceTiming.elapsedMs(cacheStartedAt, SystemClock.elapsedRealtime())
                Timber.tag(PERF_TAG).i(
                    "session role=%s cacheHit=true createMs=%d sourceKb=%d cacheKb=%d",
                    role,
                    createMs,
                    source.length() / 1024,
                    cache.length() / 1024,
                )
                return LoadedOrtSession(session, cachedOptions, cacheHit = true, createMs = createMs)
            } catch (t: Throwable) {
                runCatching { cachedOptions.close() }
                if (!cache.delete()) {
                    Timber.w("MangaOcr failed to delete broken %s cache: %s", role, cache.absolutePath)
                }
                Timber.w(t, "MangaOcr %s optimized cache load failed; falling back to source model", role)
            }
        }

        val tempCache = File(cacheDir, cache.name + ".tmp")
        if (tempCache.exists() && !tempCache.delete()) {
            Timber.w("MangaOcr failed to delete stale %s temp cache: %s", role, tempCache.absolutePath)
        }
        val sourceOptions = newSessionOptions(OrtSession.SessionOptions.OptLevel.ALL_OPT, threads)
        val cacheOutputConfigured = runCatching {
            sourceOptions.setOptimizedModelFilePath(tempCache.absolutePath)
        }.onFailure {
            Timber.w(it, "MangaOcr %s optimized cache output unavailable", role)
        }.isSuccess
        val sourceStartedAt = SystemClock.elapsedRealtime()
        try {
            val session = environment.createSession(source.absolutePath, sourceOptions)
            val createMs = InferenceTiming.elapsedMs(sourceStartedAt, SystemClock.elapsedRealtime())
            if (cacheOutputConfigured &&
                tempCache.isFile &&
                MangaOcrStartupPolicy.isReusableOptimizedCache(tempCache.length())
            ) {
                if (cache.exists() && !cache.delete()) {
                    Timber.w("MangaOcr failed to replace old %s cache: %s", role, cache.absolutePath)
                }
                if (!tempCache.renameTo(cache)) {
                    Timber.w("MangaOcr failed to publish %s optimized cache: %s", role, tempCache.absolutePath)
                }
            }
            Timber.tag(PERF_TAG).i(
                "session role=%s cacheHit=false createMs=%d sourceKb=%d cacheKb=%d",
                role,
                createMs,
                source.length() / 1024,
                cache.takeIf(File::isFile)?.length()?.div(1024) ?: 0L,
            )
            return LoadedOrtSession(session, sourceOptions, cacheHit = false, createMs = createMs)
        } catch (t: Throwable) {
            runCatching { sourceOptions.close() }
            runCatching { tempCache.delete() }
            throw t
        }
    }

    private fun newSessionOptions(
        optimizationLevel: OrtSession.SessionOptions.OptLevel,
        threads: Int,
    ): OrtSession.SessionOptions = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(threads)
        setOptimizationLevel(optimizationLevel)
    }

    private fun pickName(names: Set<String>, vararg candidates: String): String {
        for (c in candidates) if (c in names) return c
        // 兜底用第一个名字（不应该走到这里，走到说明 Optimum 改了导出格式）
        Timber.w("MangaOcr unknown name set %s; candidates=%s; falling back to first", names, candidates.toList())
        return names.firstOrNull() ?: candidates.first()
    }

    private suspend fun runFull(
        bitmap: Bitmap,
        settings: com.gameocr.app.data.Settings,
        recognizeCrop: BaberuCropRecognition? = null,
    ): List<TextBlock> = coroutineScope {
        val shapeAwareFrameDecision = MangaShapeAwareFramePolicy.decide(
            shapeAwareRenderingEnabled = adaptiveOverlayActive(
                settings.overlayStyleMode,
                settings.renderMode,
            ),
            developerOptionsEnabled = settings.developerOptionsEnabled,
            screenshotSavingEnabled = settings.ocrScreenshotSavingEnabled,
            bubbleDetectorAvailable =
                MangaBubbleDetectionDebugEngine.isInstalled(context),
            localSegmentationModelAvailable = true,
        )
        // The bubble detector only needs the bitmap, so it runs beside DBNet instead of after it.
        val boxDetection = if (shapeAwareFrameDecision.runBoxDetector) {
            async(Dispatchers.Default) {
                val startedAt = SystemClock.elapsedRealtime()
                runCatching {
                    MangaBubbleDetectionDebugEngine.runIfInstalled(context, bitmap)
                }.onFailure { error ->
                    if (error is CancellationException) throw error
                    Timber.w(error, "Manga bubble detection inference failed")
                }.getOrNull().also {
                    Timber.tag(PERF_TAG).i(
                        "boxDetector concurrentMs=%d",
                        InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
                    )
                }
            }
        } else {
            null
        }
        try {
            runFull(this, bitmap, settings, shapeAwareFrameDecision, boxDetection, recognizeCrop)
        } finally {
            // Early returns must not leave the detector running against a bitmap the caller may recycle.
            boxDetection?.cancel()
        }
    }

    private suspend fun runFull(
        runScope: CoroutineScope,
        bitmap: Bitmap,
        settings: com.gameocr.app.data.Settings,
        shapeAwareFrameDecision: MangaShapeAwareFramePolicy.Decision,
        boxDetection: Deferred<MangaBubbleDetectionDebugEngine.Output?>?,
        recognizeCrop: BaberuCropRecognition?,
    ): List<TextBlock> {
        val startedAt = SystemClock.elapsedRealtime()
        val runtimeStart = captureInferenceRuntimeSnapshot(
            includeSystemStats = true,
            startingBoundary = true,
        )
        // 1) 复用 paddle DBNet 检测 → quads；大图额外走重叠分块，提升整屏小字召回。
        val mangaUnclipRatio = settings.dbnetUnclipRatioFor(OcrEngineKind.MANGA_OCR_JA)
        val probabilityMask = if (shapeAwareFrameDecision.analyzeFrame) {
            MangaProbabilityMaskAccumulator(bitmap.width, bitmap.height)
        } else {
            null
        }
        val detectStartedAt = SystemClock.elapsedRealtime()
        val quads = traceSection(MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.DETECT)) {
            detectQuadsForManga(
                bitmap = bitmap,
                settings = settings,
                mangaUnclipRatio = mangaUnclipRatio,
                probabilityMask = probabilityMask,
            )
        }
        val detectMs = InferenceTiming.elapsedMs(detectStartedAt, SystemClock.elapsedRealtime())
        if (quads.isEmpty() && !shapeAwareFrameDecision.runBoxDetector) {
            Timber.i("MangaOcr: DBNet returned 0 quads")
            Timber.tag(PERF_TAG).i(
                "run totalMs=%d detectMs=%d clusterMs=0 bubblesMs=0 bitmap=%dx%d quads=0 bubbles=0 blocks=0",
                InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
                detectMs,
                bitmap.width,
                bitmap.height,
            )
            logRuntimeDetail(
                scope = "run-empty",
                start = runtimeStart,
                end = captureInferenceRuntimeSnapshot(
                    includeSystemStats = true,
                    startingBoundary = false,
                ),
            )
            return emptyList()
        }

        // 2) quad → IntRect → 气泡聚类（用 BubbleClusterer.IntRect 而非 android.graphics.Rect，
        //    后者在 JVM 单测里是 Stub 不能直接构造）
        val clusterStartedAt = SystemClock.elapsedRealtime()
        val (rects, legacyBubbles) = traceSection(
            MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.CLUSTER)
        ) {
            val clusteredRects = quads.map { quad ->
                val b = quad.axisAlignedBounds()
                BubbleClusterer.IntRect(
                    left = b[0].coerceAtLeast(0),
                    top = b[1].coerceAtLeast(0),
                    right = b[2].coerceAtMost(bitmap.width),
                    bottom = b[3].coerceAtMost(bitmap.height)
                )
            }
            val bubbleClusterGap = MangaOcrAdvancedSettingsPolicy.effectiveBubbleClusterGap(
                settings.bubbleClusterGap
            )
            val cropPaddingPx = MangaOcrAdvancedSettingsPolicy.effectiveCropPaddingPx(
                settings.mangaOcrCropPaddingPx
            )
            val clusteredBubbles = BubbleClusterer.cluster(
                rects = clusteredRects,
                imgW = bitmap.width,
                imgH = bitmap.height,
                pad = cropPaddingPx,
                gap = bubbleClusterGap,
            )
            clusteredRects to clusteredBubbles
        }
        val bubbleClusterGap = MangaOcrAdvancedSettingsPolicy.effectiveBubbleClusterGap(
            settings.bubbleClusterGap
        )
        val cropPaddingPx = MangaOcrAdvancedSettingsPolicy.effectiveCropPaddingPx(
            settings.mangaOcrCropPaddingPx
        )
        val clusterMs = InferenceTiming.elapsedMs(clusterStartedAt, SystemClock.elapsedRealtime())
        var shapeAwareReport: MangaMaskDebugReport? = null
        // Includes any wait for the concurrent bubble detector that outlasted DBNet.
        val shapeStartedAt = SystemClock.elapsedRealtime()
        var panelSeparators: Deferred<List<MangaPanelGroupingPolicy.Separator>>? = null
        var panelScanMs = 0L
        if (shapeAwareFrameDecision.analyzeFrame && probabilityMask != null) {
            // Panel separators depend only on pixels, so scan them while the shape masks build.
            val framePixels = IntArray(bitmap.width * bitmap.height).also {
                bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            }
            panelSeparators = runScope.async(Dispatchers.Default) {
                val scanStartedAt = SystemClock.elapsedRealtime()
                MangaPanelGroupingPolicy.separators(bitmap.width, bitmap.height, framePixels).also {
                    panelScanMs = InferenceTiming.elapsedMs(scanStartedAt, SystemClock.elapsedRealtime())
                }
            }
            runCatching {
                dumpMangaMaskDebugSet(
                    context = context,
                    bitmap = bitmap,
                    sourceArgb = framePixels,
                    quads = quads,
                    bubbles = legacyBubbles,
                    probabilityTextMask = probabilityMask.snapshot(),
                    bubbleClusterGap = bubbleClusterGap,
                    cropPaddingPx = cropPaddingPx,
                    analyzeFrame = shapeAwareFrameDecision.analyzeFrame,
                    createDelayedSession = shapeAwareFrameDecision.createDelayedSession,
                    useDetectorGuidedPatches =
                        shapeAwareFrameDecision.useDetectorGuidedPatches,
                    runBoxDetector = shapeAwareFrameDecision.runBoxDetector,
                    runLegacySegmentation =
                        shapeAwareFrameDecision.runLegacySegmentation,
                    boxDetectionProvider = boxDetection?.let { deferred -> { deferred.await() } },
                )
            }.onSuccess { report ->
                shapeAwareReport = report
            }.onFailure { error ->
                Timber.w(error, "Unable to prepare shape-aware manga frame")
            }
        }
        val shapeMs = InferenceTiming.elapsedMs(shapeStartedAt, SystemClock.elapsedRealtime())
        val bubbleSelection = MangaOcrBubbleGroupingPolicy.select(
            legacyBubbles = legacyBubbles,
            guidedGroups = shapeAwareReport?.detectorGuidedRegroupedGroups.orEmpty(),
            memberCount = rects.size,
            enabled = shapeAwareFrameDecision.useDetectorGuidedPatches,
            excludedMemberIndices =
                shapeAwareReport?.detectorGuidedExcludedMemberIndices.orEmpty(),
            freeTextMemberIndices =
                shapeAwareReport?.detectorGuidedFreeTextMemberIndices.orEmpty(),
        )
        val freeTextParagraphs = MangaFreeTextParagraphRegrouper.regroup(
            entries = bubbleSelection.entries,
            memberBounds = rects,
        )
        val textDetections = shapeAwareReport?.boxDetection?.textDetections.orEmpty()
        val memberConsolidation = MangaTextMemberConsolidator.consolidate(
            freeTextParagraphs.entries, rects, textDetections,
        )
        val preservedFragmentBounds = mutableListOf<BubbleClusterer.IntRect>()
        val fragmentEntries = memberConsolidation.entries.filterNot { entry ->
            val drop = MangaOcrFragmentPolicy.dropBeforeRecognition(entry, textDetections, bitmap.width, bitmap.height)
            if (drop) {
                preservedFragmentBounds += entry.bubble.contentRect
                Timber.i("MangaOcr unsupported tiny fragment skipped bounds=%s members=%s",
                    entry.bubble.contentRect, entry.bubble.memberIndices)
            }
            drop
        }
        Timber.i("MangaOcr member consolidation before=%d after=%d moved=%s tinySkipped=%d",
            freeTextParagraphs.entries.size, memberConsolidation.entries.size, memberConsolidation.movedMembers,
            memberConsolidation.entries.size - fragmentEntries.size)
        val filteredTextEvidence = MangaOcrTextEvidencePolicy.filter(
            entries = fragmentEntries,
            textDetections = shapeAwareReport?.boxDetection?.textDetections.orEmpty(),
            evidenceAvailable = shapeAwareReport?.boxDetection != null,
        )
        val textRecovery = MangaTextRegionRecoveryPolicy.recover(
            evidence = filteredTextEvidence,
            textDetections = shapeAwareReport?.boxDetection?.textDetections.orEmpty(),
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
        )
        val textEvidenceResult = textRecovery.evidence
        val panelStartedAt = SystemClock.elapsedRealtime()
        // Only multi-member entries can be split, so without one the separators cannot matter.
        val separators = when {
            panelSeparators != null -> panelSeparators.await()
            textEvidenceResult.entries.none { it.bubble.memberIndices.size > 1 } -> emptyList()
            else -> {
                val scanStartedAt = SystemClock.elapsedRealtime()
                val panelPixels = IntArray(bitmap.width * bitmap.height).also {
                    bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                }
                MangaPanelGroupingPolicy.separators(bitmap.width, bitmap.height, panelPixels).also {
                    panelScanMs = InferenceTiming.elapsedMs(scanStartedAt, SystemClock.elapsedRealtime())
                }
            }
        }
        val panelGrouping = MangaPanelGroupingPolicy.split(textEvidenceResult.entries, rects, separators)
        // panelMs is time spent waiting on the critical path; panelScanMs is the scan itself.
        val panelMs = InferenceTiming.elapsedMs(panelStartedAt, SystemClock.elapsedRealtime())
        val selectedEntries = panelGrouping.entries
        val cropMemberRects = panelGrouping.memberBounds
        com.gameocr.app.util.VerticalDiagnosticLog.i(
            "manga panel grouping before=${textEvidenceResult.entries.size} after=${selectedEntries.size} " +
                "split=${panelGrouping.splitOriginalIndices}")
        val bubbles = selectedEntries.map(MangaOcrBubbleGroupingPolicy.Entry::bubble)
        val recognizedConfidenceTotals = DoubleArray(bubbles.size)
        val recognizedConfidenceWeights = IntArray(bubbles.size)
        val splitByTextBandBubbleIndices = selectedEntries.mapIndexedNotNull { index, entry ->
            index.takeIf {
                entry.guidedSource == BubbleModelRegrouper.Source.LEGACY_FALLBACK &&
                    !entry.paragraphRegrouped &&
                    (panelGrouping.originalIndices[index] !in textEvidenceResult.textSupportedEntryIndices ||
                        panelGrouping.originalIndices[index] in panelGrouping.splitOriginalIndices)
            }
        }.toSet()
        Timber.i(
            "MangaOcr grouping source=%s legacy=%d selected=%d guided=%d excluded=%s freeText=%s " +
                "paragraphRegrouped=%s removedEntries=%s textSupported=%s splitFallback=%s",
            bubbleSelection.source,
            legacyBubbles.size,
            bubbles.size,
            shapeAwareReport?.detectorGuidedRegroupedGroups?.size ?: 0,
            shapeAwareReport?.detectorGuidedExcludedMemberIndices.orEmpty(),
            shapeAwareReport?.detectorGuidedFreeTextMemberIndices.orEmpty(),
            freeTextParagraphs.mergedOriginalEntryIndices,
            textEvidenceResult.droppedIndices,
            textEvidenceResult.textSupportedEntryIndices,
            splitByTextBandBubbleIndices,
        )
        Timber.i(
            "MangaOcr evidence assignments=%s unassignedTextBubble=%s duplicateCrops=%s recoveredText=%s recoverySkipped=%s",
            textEvidenceResult.assignments.map { assignment ->
                "${assignment.detectionIndex}->${assignment.entryIndex}"
            },
            textEvidenceResult.unassignedTextBubbleDetectionIndices,
            textEvidenceResult.duplicateCropEntryIndices,
            textRecovery.recoveredDetectionIndices,
            textRecovery.skippedDetectionIndices,
        )
        Timber.i(
            "MangaOcr: %d quads -> %d bubbles (profile=%s maxSide=%d tiling=%s gap=%d cropPad=%d dbnet=%.2f/%.2f×%.2f)",
            quads.size,
            bubbles.size,
            settings.paddleDetectionProfile.name,
            settings.paddleDetectionProfile.maxSideLen,
            settings.paddleDetectionProfile.enableMangaTiling,
            bubbleClusterGap,
            cropPaddingPx,
            settings.detectorThresholds.binThresh, settings.detectorThresholds.boxThresh, mangaUnclipRatio
        )

        // 3) 每气泡裁切 + 推理
        val cropPlans = MangaOcrCropPlanner.plan(
            bubbles = bubbles,
            rects = cropMemberRects,
            imageWidth = bitmap.width,
            imageHeight = bitmap.height,
            padding = cropPaddingPx,
            splitByTextBandBubbleIndices = splitByTextBandBubbleIndices,
        )
        cropPlans
            .groupBy(MangaOcrCropPlan::sourceBubbleIndex)
            .filterValues { plans -> plans.size > 1 }
            .forEach { (bubbleIndex, plans) ->
                Timber.i(
                    "MangaOcr split bubble[%d] members=%d into=%d maxBands=%d cropMembers=%s",
                    bubbleIndex,
                    bubbles[bubbleIndex].memberIndices.size,
                    plans.size,
                    MangaOcrCropPlanner.MAX_TEXT_BANDS_PER_CROP,
                    plans.map { plan -> plan.bubble.memberIndices.size },
                )
            }

        val bubblesStartedAt = SystemClock.elapsedRealtime()
        val recognizedChunks = Array(bubbles.size) { mutableListOf<String>() }
        val paddleMixedScriptCache = mutableMapOf<Int, PaddleMangaLineRecognition>()
        var shortFragmentChecks = 0
        var paddleCheckMs = 0L
        var paddleCheckCalls = 0
        val ocrBatchSize = if (recognizeCrop != null) 1 else {
            MangaOcrBatchPolicy.effectiveBatchSize(BuildConfig.MANGA_OCR_BATCH_SIZE)
        }
        for (planChunk in cropPlans.withIndex().chunked(ocrBatchSize)) {
            coroutineContext.ensureActive()
            val croppedPlans = planChunk.mapNotNull { indexedPlan ->
                val crop = cropBubble(bitmap, indexedPlan.value.bubble.rect) ?: return@mapNotNull null
                MangaCropInput(
                    planIndex = indexedPlan.index,
                    plan = indexedPlan.value,
                    crop = crop,
                )
            }
            if (croppedPlans.isEmpty()) continue
            val batchStartedAt = SystemClock.elapsedRealtime()
            val recognitions = try {
                traceSection(
                    MangaOcrTracePolicy.sectionName(
                        MangaOcrTraceStage.BUBBLE,
                        croppedPlans.first().planIndex,
                    )
                ) {
                    if (recognizeCrop != null) {
                        croppedPlans.map { input ->
                            BubbleRecognition(recognizeCrop(input.crop, input.planIndex + 1))
                        }
                    } else {
                        recognizeBubbleBatch(
                            crops = croppedPlans.map(MangaCropInput::crop),
                            bubbleIndices = croppedPlans.map(MangaCropInput::planIndex),
                        )
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (recognizeCrop != null) throw failure
                Timber.w(
                    failure,
                    "MangaOcr batch failed size=%d; falling back to single-crop inference",
                    croppedPlans.size,
                )
                croppedPlans.map { input ->
                    coroutineContext.ensureActive()
                    traceSection(
                        MangaOcrTracePolicy.sectionName(
                            MangaOcrTraceStage.BUBBLE,
                            input.planIndex,
                        )
                    ) {
                        recognizeBubble(input.crop, input.planIndex)
                    }
                }
            } finally {
                croppedPlans.forEach { input -> if (input.crop !== bitmap) input.crop.recycle() }
            }
            check(recognitions.size == croppedPlans.size) {
                "Manga OCR batch result mismatch: inputs=${croppedPlans.size} outputs=${recognitions.size}"
            }
            Timber.tag(PERF_TAG).i(
                "bubbleBatch size=%d totalMs=%d firstPlan=%d",
                croppedPlans.size,
                InferenceTiming.elapsedMs(batchStartedAt, SystemClock.elapsedRealtime()),
                croppedPlans.first().planIndex,
            )
            for ((input, recognition) in croppedPlans.zip(recognitions)) {
                val plan = input.plan
                val bubble = plan.bubble
                val mangaText = recognition.text.trim()
                val memberRects = bubble.memberIndices.mapNotNull(cropMemberRects::getOrNull)
                if (recognizeCrop == null) {
                    Timber.tag(PERF_TAG).i(
                        "bubble index=%d crop=%d/%d batch=%d encoderMs=%d decoderMs=%d decoderSteps=%d crop=%dx%d chars=%d",
                        plan.sourceBubbleIndex,
                        plan.cropIndex + 1,
                        plan.cropCount,
                        recognition.batchSize,
                        recognition.encoder.totalMs,
                        recognition.decoder.totalMs,
                        recognition.decoder.steps,
                        input.cropWidth,
                        input.cropHeight,
                        mangaText.length,
                    )
                    val detailLabel =
                        "bubble[${plan.sourceBubbleIndex}] crop[${plan.cropIndex + 1}/${plan.cropCount}] batch[${recognition.batchSize}]"
                    logEncoderDetail(detailLabel, recognition.encoder, input.cropWidth, input.cropHeight)
                    logDecoderDetail(detailLabel, recognition.decoder)
                } else {
                    Timber.tag(PERF_TAG).i(
                        "bubble index=%d crop=%d/%d engine=Baberu planCrop=%d",
                        plan.sourceBubbleIndex, plan.cropIndex + 1, plan.cropCount, input.planIndex + 1,
                    )
                }
                Timber.i(
                    "MangaOcr bub[%d] crop=%d/%d content=%s rect=%s cropPad=%d members=%d memberRects=%s -> '%s' (%d chars)",
                    plan.sourceBubbleIndex,
                    plan.cropIndex + 1,
                    plan.cropCount,
                    bubble.contentRect,
                    bubble.rect,
                    cropPaddingPx,
                    bubble.memberIndices.size,
                    memberRects,
                    mangaText,
                    mangaText.length,
                )
                if (mangaText.isEmpty()) continue
                val recognitionEntry = selectedEntries[plan.sourceBubbleIndex]
                if (MangaOcrFragmentPolicy.dropAfterRecognition(mangaText, recognitionEntry, textDetections,
                        bitmap.width, bitmap.height, recognition.averageTokenConfidence)) {
                    Timber.i("MangaOcr unsupported fragment rejected bubble=%d chars=%d confidence=%.3f",
                        plan.sourceBubbleIndex, mangaText.length, recognition.averageTokenConfidence)
                    preservedFragmentBounds += plan.bubble.contentRect
                    continue
                }
                val text = if (recognizeCrop == null && MangaOcrFragmentPolicy.needsSecondaryCheck(mangaText, recognitionEntry,
                        textDetections, bitmap.width, bitmap.height)) {
                    // Bound secondary work even on heavily textured pages. An unverified glyph
                    // preserves the source image rather than publishing an arbitrary translation.
                    if (shortFragmentChecks >= SHORT_FRAGMENT_CHECK_BUDGET) {
                        Timber.i("MangaOcr short fragment preserved bubble=%d reason=check_budget", plan.sourceBubbleIndex)
                        preservedFragmentBounds += plan.bubble.contentRect
                        continue
                    }
                    shortFragmentChecks++
                    coroutineContext.ensureActive()
                    val checkStartedAt = SystemClock.elapsedRealtime()
                    val missing = plan.bubble.memberIndices.filterNot(paddleMixedScriptCache::containsKey)
                    try {
                        if (missing.isNotEmpty()) paddle.recognizeMangaMembers(bitmap, quads, missing).forEach { line ->
                            paddleMixedScriptCache[line.memberIndex] = line
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Timber.w(failure, "MangaOcr short fragment comparison failed")
                    }
                    val decision = MangaOcrFragmentPolicy.resolveSecondary(mangaText,
                        plan.bubble.memberIndices.mapNotNull(paddleMixedScriptCache::get).map {
                            MangaMixedScriptPaddleLine(it.text, it.confidence)
                        })
                    val checkMs = SystemClock.elapsedRealtime() - checkStartedAt
                    paddleCheckMs += checkMs
                    paddleCheckCalls++
                    Timber.i("MangaOcr short fragment bubble=%d reason=%s accepted=%s elapsedMs=%d",
                        plan.sourceBubbleIndex, decision.reason, decision.outputText != null,
                        checkMs)
                    val verified = decision.outputText
                    if (verified == null) {
                        preservedFragmentBounds += plan.bubble.contentRect
                        continue
                    }
                    verified
                } else if (
                    recognizeCrop == null && MangaMixedScriptCorrectionPolicy.requiresPaddleComparison(mangaText)
                ) {
                    coroutineContext.ensureActive()
                    val checkStartedAt = SystemClock.elapsedRealtime()
                    val decision = correctMangaMixedScript(
                        bitmap = bitmap,
                        quads = quads,
                        rects = rects,
                        entry = selectedEntries.getOrNull(plan.sourceBubbleIndex),
                        plan = plan,
                        recognition = recognition,
                        mangaText = mangaText,
                        cache = paddleMixedScriptCache,
                    )
                    paddleCheckMs += SystemClock.elapsedRealtime() - checkStartedAt
                    paddleCheckCalls++
                    decision.outputText ?: continue
                } else {
                    mangaText
                }
                if (shouldDropMangaOcrNoise(text, bubble.rect, bitmap.width, bitmap.height)) {
                    Timber.i(
                        "MangaOcr drop edge noise bub[%d] crop=%d/%d %s -> '%s'",
                        plan.sourceBubbleIndex,
                        plan.cropIndex + 1,
                        plan.cropCount,
                        bubble.rect,
                        text,
                    )
                    continue
                }
                recognizedChunks[plan.sourceBubbleIndex] += text
                if (recognition.averageTokenConfidence.isFinite()) {
                    val weight = recognition.confidenceTokenCount.coerceAtLeast(1)
                    recognizedConfidenceTotals[plan.sourceBubbleIndex] += recognition.averageTokenConfidence * weight
                    recognizedConfidenceWeights[plan.sourceBubbleIndex] += weight
                }
            }
        }

        val consolidated = MangaRecognizedTextConsolidator.consolidate(
            entries = selectedEntries,
            texts = recognizedChunks.map { chunks ->
                val separator = if (recognizeCrop != null &&
                    settings.sourceLang.substringBefore('-').equals("en", ignoreCase = true)
                ) " " else ""
                chunks.joinToString(separator).trim()
            },
        )
        Timber.i("MangaOcr recognized consolidation before=%d after=%d absorbed=%s",
            selectedEntries.size, consolidated.entries.size, consolidated.absorbedByOwner)
        // Publish final ownership after both geometry-based and text-confirmed consolidation.
        shapeAwareReport?.delayedMaskInput?.let { input ->
            shapeAwareSessionStore.publish(input.copy(
                protectedSourceBounds = (input.protectedSourceBounds + preservedFragmentBounds).distinct(),
                modelGroups = if (bubbleSelection.source == MangaOcrBubbleGroupingPolicy.Source.DETECTOR_GUIDED) {
                    textEvidenceResult.copy(entries = consolidated.entries).toModelGroups()
                } else input.modelGroups,
            ))
        }
        val results = mutableListOf<TextBlock>()
        for ((bubbleIndex, entry) in consolidated.entries.withIndex()) {
            val bubble = entry.bubble
            val text = consolidated.texts[bubbleIndex]
            if (text.isEmpty()) continue
            val memberRects = bubble.memberIndices.mapNotNull(cropMemberRects::getOrNull)
            val sourceBoxes = memberRects.map { rect ->
                Rect(rect.left, rect.top, rect.right, rect.bottom)
            }
            val bubbleBounds = Rect(
                bubble.contentRect.left,
                bubble.contentRect.top,
                bubble.contentRect.right,
                bubble.contentRect.bottom,
            )
            results += TextBlock(
                text = text,
                boundingBox = bubbleBounds,
                confidence = consolidated.retainedIndices[bubbleIndex].let { original ->
                    if (recognizedConfidenceWeights[original] > 0) {
                        (recognizedConfidenceTotals[original] / recognizedConfidenceWeights[original]).toFloat().coerceIn(0f, 1f)
                    } else if (recognizeCrop != null) 1f else 0f
                },
                recognizedLanguage = if (recognizeCrop == null) "ja" else null,
                layoutOrientation = inferSourceLayoutOrientation(
                    sourceBoxes = memberRects,
                    blockBounds = bubble.contentRect,
                ),
                sourceBoxes = sourceBoxes,
                regionId = bubbleIndex,
                parentRegionId = entry.modelBubbleIndex,
                regionGranularity = entry.regionGranularity,
            )
        }
        val bubblesMs = InferenceTiming.elapsedMs(bubblesStartedAt, SystemClock.elapsedRealtime())
        Timber.tag(PERF_TAG).i(
            "run profile=%s maxSide=%d tiling=%s cropPad=%d totalMs=%d detectMs=%d clusterMs=%d shapeMs=%d panelMs=%d panelScanMs=%d bubblesMs=%d paddleCheckMs=%d paddleChecks=%d bitmap=%dx%d quads=%d bubbles=%d crops=%d blocks=%d",
            settings.paddleDetectionProfile.name,
            settings.paddleDetectionProfile.maxSideLen,
            settings.paddleDetectionProfile.enableMangaTiling,
            cropPaddingPx,
            InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
            detectMs,
            clusterMs,
            shapeMs,
            panelMs,
            panelScanMs,
            bubblesMs,
            paddleCheckMs,
            paddleCheckCalls,
            bitmap.width,
            bitmap.height,
            quads.size,
            bubbles.size,
            cropPlans.size,
            results.size,
        )
        logRuntimeDetail(
            scope = "run",
            start = runtimeStart,
            end = captureInferenceRuntimeSnapshot(
                includeSystemStats = true,
                startingBoundary = false,
            ),
        )
        return results
    }

    private fun correctMangaMixedScript(
        bitmap: Bitmap,
        quads: List<DBPostprocessor.Quad>,
        rects: List<BubbleClusterer.IntRect>,
        entry: MangaOcrBubbleGroupingPolicy.Entry?,
        plan: MangaOcrCropPlan,
        recognition: BubbleRecognition,
        mangaText: String,
        cache: MutableMap<Int, PaddleMangaLineRecognition>,
    ): MangaMixedScriptDecision {
        val missingMembers = plan.bubble.memberIndices.filterNot(cache::containsKey)
        val startedAt = SystemClock.elapsedRealtime()
        if (missingMembers.isNotEmpty()) {
            runCatching {
                paddle.recognizeMangaMembers(
                    src = bitmap,
                    quads = quads,
                    memberIndices = missingMembers,
                )
            }.onFailure { failure ->
                Timber.tag(MANGA_MIXED_SCRIPT_TAG).w(
                    failure,
                    "MangaMixedScript Paddle comparison failed bubble=%d crop=%d/%d members=%s",
                    plan.sourceBubbleIndex,
                    plan.cropIndex + 1,
                    plan.cropCount,
                    missingMembers,
                )
            }.getOrDefault(emptyList()).forEach { line ->
                cache[line.memberIndex] = line
            }
        }
        val paddleLines = plan.bubble.memberIndices.mapNotNull(cache::get)
        val decision = MangaMixedScriptCorrectionPolicy.decide(
            mangaText = mangaText,
            paddleLines = paddleLines.map { line ->
                MangaMixedScriptPaddleLine(line.text, line.confidence)
            },
        )
        val memberDetails = plan.bubble.memberIndices.joinToString(
            prefix = "[",
            postfix = "]",
            separator = " || ",
        ) { memberIndex ->
            val line = cache[memberIndex]
            "member=$memberIndex rect=${rects.getOrNull(memberIndex)} " +
                "paddleConfidence=${confidenceForMangaAbLog(line?.confidence ?: Float.NaN)} " +
                "paddleText='${line?.text.orEmpty().forMangaAbLog()}'"
        }
        Timber.tag(MANGA_MIXED_SCRIPT_TAG).i(
            "MangaMixedScript bubble=%d crop=%d/%d source=%s granularity=%s " +
                "members=%s mangaAvgTokenConfidence=%s mangaMinTokenConfidence=%s mangaTokens=%d " +
                "mangaText='%s' paddleLines=%s outcome=%s reason=%s outputText='%s' paddleElapsedMs=%d",
            plan.sourceBubbleIndex,
            plan.cropIndex + 1,
            plan.cropCount,
            entry?.guidedSource ?: MangaOcrBubbleGroupingPolicy.Source.LEGACY,
            entry?.regionGranularity ?: "unknown",
            plan.bubble.memberIndices,
            confidenceForMangaAbLog(recognition.averageTokenConfidence),
            confidenceForMangaAbLog(recognition.minimumTokenConfidence),
            recognition.confidenceTokenCount,
            mangaText.forMangaAbLog(),
            memberDetails,
            decision.outcome,
            decision.reason,
            decision.outputText.orEmpty().forMangaAbLog(),
            InferenceTiming.elapsedMs(startedAt, SystemClock.elapsedRealtime()),
        )
        return decision
    }

    private fun confidenceForMangaAbLog(value: Float): String =
        if (value.isFinite()) String.format(Locale.US, "%.4f", value) else "unavailable"

    private fun String.forMangaAbLog(): String =
        replace("\r", "\\r").replace("\n", "\\n")

    private suspend fun detectQuadsForManga(
        bitmap: Bitmap,
        settings: com.gameocr.app.data.Settings,
        mangaUnclipRatio: Float,
        probabilityMask: MangaProbabilityMaskAccumulator? = null,
    ): List<DBPostprocessor.Quad> {
        val skipFullPass = MangaOcrTiling.shouldSkipFullPass(bitmap.width, bitmap.height, settings.paddleDetectionProfile)
        val base = if (skipFullPass) emptyList() else paddle.detectQuads(
            bitmap,
            binThresh = settings.detectorThresholds.binThresh,
            scoreThresh = settings.detectorThresholds.boxThresh,
            unclipRatio = mangaUnclipRatio,
            profile = settings.paddleDetectionProfile,
            passLabel = "manga-full",
            probabilityMapObserver = probabilityMask?.let { accumulator ->
                { map, scaleX, scaleY ->
                    accumulator.merge(
                        probabilityMap = map,
                        scaleX = scaleX,
                        scaleY = scaleY,
                        offsetX = 0,
                        offsetY = 0,
                        threshold = settings.detectorThresholds.binThresh,
                    )
                }
            },
        )
        if (!MangaOcrTiling.shouldUseTiles(
                bitmap.width,
                bitmap.height,
                settings.paddleDetectionProfile,
            )
        ) {
            Timber.i(
                "MangaOcr tiling skipped profile=%s enabled=%s bitmap=%dx%d tileSide=%d",
                settings.paddleDetectionProfile.name,
                settings.paddleDetectionProfile.enableMangaTiling,
                bitmap.width,
                bitmap.height,
                MangaOcrTiling.DEFAULT_TILE_SIDE,
            )
            return base
        }

        val tiles = MangaOcrTiling.tilesFor(bitmap.width, bitmap.height)
        val tiled = mutableListOf<DBPostprocessor.Quad>()
        for (tile in tiles) {
            coroutineContext.ensureActive()
            val crop = Bitmap.createBitmap(bitmap, tile.left, tile.top, tile.width, tile.height)
            try {
                val tileQuads = paddle.detectQuads(
                    crop,
                    binThresh = settings.detectorThresholds.binThresh,
                    scoreThresh = settings.detectorThresholds.boxThresh,
                    unclipRatio = mangaUnclipRatio,
                    profile = settings.paddleDetectionProfile,
                    passLabel = "manga-tile[$tile]",
                    probabilityMapObserver = probabilityMask?.let { accumulator ->
                        { map, scaleX, scaleY ->
                            accumulator.merge(
                                probabilityMap = map,
                                scaleX = scaleX,
                                scaleY = scaleY,
                                offsetX = tile.left,
                                offsetY = tile.top,
                                threshold = settings.detectorThresholds.binThresh,
                            )
                        }
                    },
                )
                tiled += tileQuads.map { it.offsetBy(tile.left.toFloat(), tile.top.toFloat()) }
            } finally {
                crop.recycle()
            }
        }

        // Keep the full-page result as the structural anchor. Tiled detections may recover isolated
        // text, but an overlapping/nearby tiled box must not bridge or enlarge an existing bubble.
        val bubbleClusterGap = MangaOcrAdvancedSettingsPolicy.effectiveBubbleClusterGap(
            settings.bubbleClusterGap
        )
        val merged = if (skipFullPass) dedupePaddleQuads(tiled) else fuseMangaOcrQuads(
            base = base,
            tiled = tiled,
            anchorGuardGap = bubbleClusterGap,
        )
        Timber.i(
            "MangaOcr tiled DBNet: fullPassSkipped=%s base=%d tiled=%d merged=%d supplements=%d tiles=%d bitmap=%dx%d",
            skipFullPass,
            base.size,
            tiled.size,
            merged.size,
            (merged.size - dedupePaddleQuads(base).size).coerceAtLeast(0),
            tiles.size,
            bitmap.width,
            bitmap.height,
        )
        return merged
    }

    private fun cropBubble(src: Bitmap, rect: BubbleClusterer.IntRect): Bitmap? {
        val w = rect.width
        val h = rect.height
        if (w <= 0 || h <= 0) return null
        // 不做 rotate90 预处理。错误假设过：以为 manga-ocr 的 ViT 训练时是横排矩形需要把竖排旋转过去。
        // 实际 manga-ocr 训练数据集是 Manga109 即日漫整页，**ViT 见过的就是竖排长条 squash 到 224×224**，
        // 旋转反而把输入打成 out-of-distribution，整张图识别质量崩盘（实测 12 bubbles 9 个乱码）。
        // 保留 cropBubble 简单形式；OOD 改进留给"上采样长边到 2400"以及未来的更换检测器方向。
        return runCatching {
            Bitmap.createBitmap(src, rect.left, rect.top, w, h)
        }.getOrNull()
    }

    private data class MangaPreprocessResult(
        val data: FloatArray,
        val totalUs: Long,
        val scaleUs: Long,
        val grayUs: Long,
        val pixelReadUs: Long,
        val nchwUs: Long,
        val otherUs: Long,
    )

    private data class MangaCropInput(
        val planIndex: Int,
        val plan: MangaOcrCropPlan,
        val crop: Bitmap,
        val cropWidth: Int = crop.width,
        val cropHeight: Int = crop.height,
    )

    private data class MangaEncoderTiming(
        val totalMs: Long = 0L,
        val totalUs: Long = 0L,
        val preprocessUs: Long = 0L,
        val scaleUs: Long = 0L,
        val grayUs: Long = 0L,
        val pixelReadUs: Long = 0L,
        val nchwUs: Long = 0L,
        val inputBufferAcquireUs: Long = 0L,
        val inputBufferFillUs: Long = 0L,
        val inputTensorCreateUs: Long = 0L,
        val runUs: Long = 0L,
        val outputLookupUs: Long = 0L,
        val otherUs: Long = 0L,
        val inputFloats: Int = 0,
        val inputDirect: Boolean = false,
        val inputBufferReused: Boolean = false,
        val inputBufferCapacityFloats: Int = 0,
        val inputTensorOwnsBuffer: Boolean = false,
        val hiddenFloats: Int = 0,
    )

    private class MangaEncoderRun(
        private val result: OrtSession.Result,
        val hidden: OnnxTensor,
        val timing: MangaEncoderTiming,
    ) : Closeable {
        override fun close() {
            result.close()
        }
    }

    private class MangaActiveHiddenTensor(
        val sourceRows: IntArray,
        val tensor: OnnxTensor,
        private val lease: ReusableDirectBufferPool.FloatLease,
    ) : Closeable {
        override fun close() {
            tensor.close()
            lease.close()
        }
    }

    private data class DecoderStepResult(
        val nextId: Int,
        val confidence: Float,
        val bufferAcquireUs: Long,
        val inputFillUs: Long,
        val tensorCreateUs: Long,
        val runUs: Long,
        val logitsReadUs: Long,
        val argmaxUs: Long,
        val inputDirect: Boolean,
        val bufferReused: Boolean,
        val tensorOwnsBuffer: Boolean,
    )

    private data class DecoderBatchStepResult(
        val nextIds: IntArray,
        val confidences: FloatArray,
        val bufferAcquireUs: Long,
        val inputFillUs: Long,
        val tensorCreateUs: Long,
        val runUs: Long,
        val logitsReadUs: Long,
        val argmaxUs: Long,
        val inputDirect: Boolean,
        val bufferReused: Boolean,
        val tensorOwnsBuffer: Boolean,
    )

    private data class MangaDecoderTiming(
        val totalMs: Long = 0L,
        val totalUs: Long = 0L,
        val bufferAcquireUs: Long = 0L,
        val inputFillUs: Long = 0L,
        val tensorCreateUs: Long = 0L,
        val hiddenCompactionUs: Long = 0L,
        val runUs: Long = 0L,
        val logitsReadUs: Long = 0L,
        val argmaxUs: Long = 0L,
        val decodeUs: Long = 0L,
        val otherUs: Long = 0L,
        val steps: Int = 0,
        val nonDirectInputs: Int = 0,
        val reusedInputs: Int = 0,
        val tensorOwnedCopies: Int = 0,
        val runtime: InferenceRuntimeDelta? = null,
        val stepRun: DecoderStepTimingSummary = DecoderStepTimingSummary(),
    )

    private data class BubbleRecognition(
        val text: String,
        val averageTokenConfidence: Float = Float.NaN,
        val minimumTokenConfidence: Float = Float.NaN,
        val confidenceTokenCount: Int = 0,
        val encoder: MangaEncoderTiming = MangaEncoderTiming(),
        val decoder: MangaDecoderTiming = MangaDecoderTiming(),
        val batchSize: Int = 1,
    )

    private suspend fun recognizeBubble(
        crop: Bitmap,
        bubbleIndex: Int,
    ): BubbleRecognition {
        val e = env ?: return BubbleRecognition("")
        val enc = encSession ?: return BubbleRecognition("")
        val dec = decSession ?: return BubbleRecognition("")

        val encoderRun = traceSection(
            MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.ENCODER, bubbleIndex)
        ) {
            runEncoderInference(crop, e, enc)
        }
        draftSession?.let { draft ->
            return decodeSpeculatively(e, dec, draft, encoderRun, rowCount = 1, firstBubbleIndex = bubbleIndex).single()
        }
        val decoderRuntimeStart = captureInferenceRuntimeSnapshot(
            includeSystemStats = false,
            startingBoundary = true,
        )
        var bufferAcquireUs = 0L
        var inputFillUs = 0L
        var tensorCreateUs = 0L
        var runUs = 0L
        var logitsReadUs = 0L
        var argmaxUs = 0L
        var decoderSteps = 0
        var nonDirectInputs = 0
        var reusedInputs = 0
        var tensorOwnedCopies = 0
        var decodeUs = 0L
        val stepRunSamples = ArrayList<DecoderStepTimingSample>(MAX_TOKENS)
        val tokenConfidences = ArrayList<Float>(MAX_TOKENS)

        val text = traceSection(
            MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.DECODER, bubbleIndex)
        ) {
            encoderRun.use { encoderOutput ->
                val ids = IntArray(MAX_TOKENS + 1)
                ids[0] = CLS_ID
                var len = 1
                for (step in 0 until MAX_TOKENS) {
                    coroutineContext.ensureActive()
                    val stepResult = runDecoderStep(e, dec, encoderOutput.hidden, ids, len)
                    decoderSteps++
                    bufferAcquireUs += stepResult.bufferAcquireUs
                    inputFillUs += stepResult.inputFillUs
                    tensorCreateUs += stepResult.tensorCreateUs
                    runUs += stepResult.runUs
                    logitsReadUs += stepResult.logitsReadUs
                    argmaxUs += stepResult.argmaxUs
                    stepRunSamples += DecoderStepTimingSample(
                        stepIndex = step,
                        inputLength = len,
                        runUs = stepResult.runUs,
                    )
                    if (!stepResult.inputDirect) nonDirectInputs++
                    if (stepResult.bufferReused) reusedInputs++
                    if (stepResult.tensorOwnsBuffer) tensorOwnedCopies++

                    if (stepResult.nextId == SEP_ID) break
                    if (stepResult.nextId > MASK_ID && stepResult.confidence.isFinite()) {
                        tokenConfidences += stepResult.confidence
                    }
                    ids[len] = stepResult.nextId
                    len++
                    if (len > MAX_TOKENS) break
                }
                val decodeStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val decoded = decodeTokens(ids, fromIdx = 1, toIdx = len)
                decodeUs = InferenceTiming.elapsedUs(
                    decodeStartedAtNs,
                    SystemClock.elapsedRealtimeNanos(),
                )
                decoded
            }
        }
        val decoderRuntime = InferenceDiagnostics.runtimeDelta(
            decoderRuntimeStart,
            captureInferenceRuntimeSnapshot(
                includeSystemStats = false,
                startingBoundary = false,
            ),
        )
        val decoderTotalUs = decoderRuntime.wallUs
        val decoderSummary = InferenceTiming.stageSummary(
            totalUs = decoderTotalUs,
            stagesUs = listOf(
                bufferAcquireUs,
                inputFillUs,
                tensorCreateUs,
                runUs,
                logitsReadUs,
                argmaxUs,
                decodeUs,
            ),
        )
        val sequenceConfidence = mangaSequenceConfidence(tokenConfidences)
        return BubbleRecognition(
            text = text,
            averageTokenConfidence = sequenceConfidence.average,
            minimumTokenConfidence = sequenceConfidence.minimum,
            confidenceTokenCount = sequenceConfidence.tokenCount,
            encoder = encoderRun.timing,
            decoder = MangaDecoderTiming(
                totalMs = decoderTotalUs / 1_000L,
                totalUs = decoderTotalUs,
                bufferAcquireUs = bufferAcquireUs,
                inputFillUs = inputFillUs,
                tensorCreateUs = tensorCreateUs,
                runUs = runUs,
                logitsReadUs = logitsReadUs,
                argmaxUs = argmaxUs,
                decodeUs = decodeUs,
                otherUs = decoderSummary.unaccountedUs,
                steps = decoderSteps,
                nonDirectInputs = nonDirectInputs,
                reusedInputs = reusedInputs,
                tensorOwnedCopies = tensorOwnedCopies,
                runtime = decoderRuntime,
                stepRun = InferenceDiagnostics.summarizeDecoderSteps(stepRunSamples),
            ),
        )
    }

    private suspend fun recognizeBubbleBatch(
        crops: List<Bitmap>,
        bubbleIndices: List<Int>,
    ): List<BubbleRecognition> {
        require(crops.isNotEmpty()) { "Manga OCR batch cannot be empty" }
        require(crops.size == bubbleIndices.size) {
            "Manga OCR crop/index mismatch: crops=${crops.size} indices=${bubbleIndices.size}"
        }
        if (crops.size == 1) {
            return listOf(recognizeBubble(crops.single(), bubbleIndices.single()))
        }

        val e = env ?: return List(crops.size) { BubbleRecognition("") }
        val enc = encSession ?: return List(crops.size) { BubbleRecognition("") }
        val dec = decSession ?: return List(crops.size) { BubbleRecognition("") }
        val encoderRun = traceSection(
            MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.ENCODER, bubbleIndices.first())
        ) {
            runEncoderBatchInference(crops, e, enc)
        }
        draftSession?.let { draft ->
            return decodeSpeculatively(e, dec, draft, encoderRun, crops.size, bubbleIndices.first())
        }
        val decoderRuntimeStart = captureInferenceRuntimeSnapshot(
            includeSystemStats = false,
            startingBoundary = true,
        )
        var bufferAcquireUs = 0L
        var inputFillUs = 0L
        var tensorCreateUs = 0L
        var runUs = 0L
        var logitsReadUs = 0L
        var argmaxUs = 0L
        var decoderSteps = 0
        var nonDirectInputs = 0
        var reusedInputs = 0
        var tensorOwnedCopies = 0
        var decodeUs = 0L
        var hiddenCompactionUs = 0L
        val stepRunSamples = ArrayList<DecoderStepTimingSample>(MAX_TOKENS)
        val activeBatchSteps = IntArray(crops.size + 1)
        val tokenConfidences = Array(crops.size) { ArrayList<Float>(MAX_TOKENS) }

        val texts = traceSection(
            MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.DECODER, bubbleIndices.first())
        ) {
            encoderRun.use { encoderOutput ->
                val state = MangaGreedyBatchState(
                    rowCount = crops.size,
                    maxTokens = MAX_TOKENS,
                    startTokenId = CLS_ID,
                    endTokenId = SEP_ID,
                )
                var hiddenValues: java.nio.FloatBuffer? = null
                var activeHidden: MangaActiveHiddenTensor? = null
                try {
                    for (step in 0 until MAX_TOKENS) {
                        coroutineContext.ensureActive()
                        val activeRows = state.activeRows()
                        activeBatchSteps[activeRows.size]++
                        val hiddenForStep = if (activeRows.size == crops.size) {
                            encoderOutput.hidden
                        } else {
                            if (activeHidden?.sourceRows?.contentEquals(activeRows) != true) {
                                activeHidden?.close()
                                activeHidden = null
                                val compactStartedAtNs = SystemClock.elapsedRealtimeNanos()
                                val sourceValues = hiddenValues
                                    // ByteBuffer bulk copy avoids getFloatBuffer()'s generic
                                    // native-to-heap FloatBuffer transfer on Android. The model
                                    // output is FP32; native byte order preserves its exact bits.
                                    ?: encoderOutput.hidden.let { hidden ->
                                        if (hidden.info.type == ai.onnxruntime.OnnxJavaType.FLOAT) {
                                            hidden.byteBuffer.order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
                                        } else {
                                            // Preserve ONNX's FP16/BF16 conversion for imported models.
                                            hidden.floatBuffer
                                        }
                                    }
                                        .also { hiddenValues = it }
                                activeHidden = createActiveHiddenTensor(
                                    environment = e,
                                    sourceHidden = encoderOutput.hidden,
                                    sourceValues = sourceValues,
                                    activeRows = activeRows,
                                )
                                hiddenCompactionUs += InferenceTiming.elapsedUs(
                                    compactStartedAtNs,
                                    SystemClock.elapsedRealtimeNanos(),
                                )
                            }
                            checkNotNull(activeHidden).tensor
                        }
                        val stepResult = runDecoderBatchStep(
                            environment = e,
                            decoder = dec,
                            hidden = hiddenForStep,
                            state = state,
                            activeRows = activeRows,
                        )
                        decoderSteps++
                        bufferAcquireUs += stepResult.bufferAcquireUs
                        inputFillUs += stepResult.inputFillUs
                        tensorCreateUs += stepResult.tensorCreateUs
                        runUs += stepResult.runUs
                        logitsReadUs += stepResult.logitsReadUs
                        argmaxUs += stepResult.argmaxUs
                        stepRunSamples += DecoderStepTimingSample(
                            stepIndex = step,
                            inputLength = state.inputLength,
                            runUs = stepResult.runUs,
                        )
                        if (!stepResult.inputDirect) nonDirectInputs++
                        if (stepResult.bufferReused) reusedInputs++
                        if (stepResult.tensorOwnsBuffer) tensorOwnedCopies++
                        activeRows.forEachIndexed { activeIndex, row ->
                            val nextId = stepResult.nextIds[activeIndex]
                            val confidence = stepResult.confidences[activeIndex]
                            if (nextId > MASK_ID && nextId != SEP_ID && confidence.isFinite()) {
                                tokenConfidences[row] += confidence
                            }
                        }
                        state.accept(activeRows, stepResult.nextIds)
                        if (state.isComplete) break
                    }
                } finally {
                    activeHidden?.close()
                }
                val decodeStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val decoded = List(crops.size) { row ->
                    decodeTokens(
                        ids = state.tokenIds(row),
                        fromIdx = 1,
                        toIdx = state.tokenLength(row),
                    )
                }
                decodeUs = InferenceTiming.elapsedUs(
                    decodeStartedAtNs,
                    SystemClock.elapsedRealtimeNanos(),
                )
                decoded
            }
        }
        val decoderRuntime = InferenceDiagnostics.runtimeDelta(
            decoderRuntimeStart,
            captureInferenceRuntimeSnapshot(
                includeSystemStats = false,
                startingBoundary = false,
            ),
        )
        val decoderTotalUs = decoderRuntime.wallUs
        val decoderSummary = InferenceTiming.stageSummary(
            totalUs = decoderTotalUs,
            stagesUs = listOf(
                bufferAcquireUs,
                inputFillUs,
                tensorCreateUs,
                hiddenCompactionUs,
                runUs,
                logitsReadUs,
                argmaxUs,
                decodeUs,
            ),
        )
        val decoderTiming = MangaDecoderTiming(
            totalMs = decoderTotalUs / 1_000L,
            totalUs = decoderTotalUs,
            bufferAcquireUs = bufferAcquireUs,
            inputFillUs = inputFillUs,
            tensorCreateUs = tensorCreateUs,
            hiddenCompactionUs = hiddenCompactionUs,
            runUs = runUs,
            logitsReadUs = logitsReadUs,
            argmaxUs = argmaxUs,
            decodeUs = decodeUs,
            otherUs = decoderSummary.unaccountedUs,
            steps = decoderSteps,
            nonDirectInputs = nonDirectInputs,
            reusedInputs = reusedInputs,
            tensorOwnedCopies = tensorOwnedCopies,
            runtime = decoderRuntime,
            stepRun = InferenceDiagnostics.summarizeDecoderSteps(stepRunSamples),
        )
        Timber.tag(PERF_TAG).i(
            "onnxBatch size=%d encoderMs=%d decoderMs=%d decoderSteps=%d activeSteps=%s hiddenCompactUs=%d",
            crops.size,
            encoderRun.timing.totalMs,
            decoderTiming.totalMs,
            decoderSteps,
            activeBatchSteps.indices
                .filter { activeSize -> activeBatchSteps[activeSize] > 0 }
                .joinToString(separator = ",") { activeSize ->
                    "${activeSize}x${activeBatchSteps[activeSize]}"
                },
            hiddenCompactionUs,
        )
        return texts.mapIndexed { row, text ->
            val sequenceConfidence = mangaSequenceConfidence(tokenConfidences[row])
            BubbleRecognition(
                text = text,
                averageTokenConfidence = sequenceConfidence.average,
                minimumTokenConfidence = sequenceConfidence.minimum,
                confidenceTokenCount = sequenceConfidence.tokenCount,
                encoder = encoderRun.timing,
                decoder = decoderTiming,
                batchSize = crops.size,
            )
        }
    }

    /** Decoder-side counters for one speculative decode, filled by [speculativeDecoder]. */
    private class SpeculativeDecodeStats {
        var bufferAcquireUs = 0L
        var inputFillUs = 0L
        var tensorCreateUs = 0L
        var hiddenCompactionUs = 0L
        var draftRunUs = 0L
        var referenceRunUs = 0L
        var logitsReadUs = 0L
        var nonDirectInputs = 0
        var reusedInputs = 0
        var tensorOwnedCopies = 0
        val stepRunSamples = ArrayList<DecoderStepTimingSample>(MAX_TOKENS)
    }

    /**
     * Encoder outputs of one batch for any subset of its rows: the full output for every row, else
     * a compacted copy, made once per distinct subset as production compacts finished rows away.
     */
    private inner class SpeculativeHiddenRows(
        private val environment: OrtEnvironment,
        private val source: OnnxTensor,
        private val rowCount: Int,
        private val stats: SpeculativeDecodeStats,
    ) : Closeable {
        private var sourceValues: java.nio.FloatBuffer? = null
        private val compacted = mutableMapOf<List<Int>, MangaActiveHiddenTensor>()

        fun tensorFor(rows: IntArray): OnnxTensor {
            if (rows.size == rowCount) return source
            return compacted.getOrPut(rows.toList()) {
                val startedAtNs = SystemClock.elapsedRealtimeNanos()
                val values = sourceValues ?: if (source.info.type == ai.onnxruntime.OnnxJavaType.FLOAT) {
                    source.byteBuffer.order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
                } else {
                    source.floatBuffer
                }.also { sourceValues = it }
                createActiveHiddenTensor(environment, source, values, rows).also {
                    stats.hiddenCompactionUs += InferenceTiming.elapsedUs(startedAtNs, SystemClock.elapsedRealtimeNanos())
                }
            }.tensor
        }

        override fun close() {
            compacted.values.forEach { runCatching { it.close() } }
            compacted.clear()
        }
    }

    /**
     * One batched decoder call: rows are right-padded with [PAD_ID] to the longest. The decoder is
     * causal, so the padding cannot change the logits read at any row's own positions.
     */
    private fun speculativeDecoder(
        environment: OrtEnvironment,
        session: OrtSession,
        hidden: SpeculativeHiddenRows,
        stats: SpeculativeDecodeStats,
        isDraft: Boolean,
    ) = MangaSpeculativeDecoding.Decoder { rows, ids, lengths ->
        val width = lengths.max()
        val acquireStartedAtNs = SystemClock.elapsedRealtimeNanos()
        directBufferPool.acquireLong(rows.size * width).use { lease ->
            stats.bufferAcquireUs += InferenceTiming.elapsedUs(acquireStartedAtNs, SystemClock.elapsedRealtimeNanos())
            if (lease.reused) stats.reusedInputs++
            val fillStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val input = lease.buffer
            ids.forEachIndexed { row, rowIds ->
                for (index in 0 until width) {
                    input.put(if (index < lengths[row]) rowIds[index].toLong() else PAD_ID.toLong())
                }
            }
            input.flip()
            if (!input.isDirect) stats.nonDirectInputs++
            stats.inputFillUs += InferenceTiming.elapsedUs(fillStartedAtNs, SystemClock.elapsedRealtimeNanos())
            val hiddenTensor = hidden.tensorFor(rows)
            val tensorStartedAtNs = SystemClock.elapsedRealtimeNanos()
            OnnxTensor.createTensor(environment, input, longArrayOf(rows.size.toLong(), width.toLong())).use { inputIds ->
                stats.tensorCreateUs += InferenceTiming.elapsedUs(tensorStartedAtNs, SystemClock.elapsedRealtimeNanos())
                if (inputIds.ownsBuffer()) stats.tensorOwnedCopies++
                val runStartedAtNs = SystemClock.elapsedRealtimeNanos()
                session.run(mapOf(decInputIdsName to inputIds, decHiddenName to hiddenTensor)).use { result ->
                    val runUs = InferenceTiming.elapsedUs(runStartedAtNs, SystemClock.elapsedRealtimeNanos())
                    if (isDraft) stats.draftRunUs += runUs else stats.referenceRunUs += runUs
                    stats.stepRunSamples += DecoderStepTimingSample(
                        stepIndex = stats.stepRunSamples.size,
                        inputLength = width,
                        runUs = runUs,
                    )
                    val readStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    @Suppress("UNCHECKED_CAST")
                    val logits = result[0].value as Array<Array<FloatArray>>
                    require(logits.size == rows.size) {
                        "Manga OCR decoder batch mismatch: expected=${rows.size} actual=${logits.size}"
                    }
                    stats.logitsReadUs += InferenceTiming.elapsedUs(readStartedAtNs, SystemClock.elapsedRealtimeNanos())
                    logits
                }
            }
        }
    }

    /**
     * Decodes one encoded batch speculatively: the int8 [draft] proposes, the FP32 [reference]
     * verifies. The text and confidences are the reference's own greedy result; see
     * [MangaSpeculativeDecoding].
     */
    private suspend fun decodeSpeculatively(
        e: OrtEnvironment,
        reference: OrtSession,
        draft: OrtSession,
        encoderRun: MangaEncoderRun,
        rowCount: Int,
        firstBubbleIndex: Int,
    ): List<BubbleRecognition> {
        val decoderRuntimeStart = captureInferenceRuntimeSnapshot(
            includeSystemStats = false,
            startingBoundary = true,
        )
        val stats = SpeculativeDecodeStats()
        val job = coroutineContext[kotlinx.coroutines.Job]
        val decoded = traceSection(
            MangaOcrTracePolicy.sectionName(MangaOcrTraceStage.DECODER, firstBubbleIndex)
        ) {
            encoderRun.use { encoderOutput ->
                SpeculativeHiddenRows(e, encoderOutput.hidden, rowCount, stats).use { hidden ->
                    MangaSpeculativeDecoding(
                        maxTokens = MAX_TOKENS,
                        startTokenId = CLS_ID,
                        endTokenId = SEP_ID,
                        calculateConfidence = true,
                    ).decode(
                        rowCount = rowCount,
                        draft = speculativeDecoder(e, draft, hidden, stats, isDraft = true),
                        reference = speculativeDecoder(e, reference, hidden, stats, isDraft = false),
                        checkActive = { job?.ensureActive() },
                    )
                }
            }
        }
        val decodeStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val texts = decoded.ids.map { ids -> decodeTokens(ids = ids, fromIdx = 1, toIdx = ids.size) }
        val decodeUs = InferenceTiming.elapsedUs(decodeStartedAtNs, SystemClock.elapsedRealtimeNanos())
        val decoderRuntime = InferenceDiagnostics.runtimeDelta(
            decoderRuntimeStart,
            captureInferenceRuntimeSnapshot(
                includeSystemStats = false,
                startingBoundary = false,
            ),
        )
        val decoderTotalUs = decoderRuntime.wallUs
        val runUs = stats.draftRunUs + stats.referenceRunUs
        val decoderSummary = InferenceTiming.stageSummary(
            totalUs = decoderTotalUs,
            stagesUs = listOf(
                stats.bufferAcquireUs,
                stats.inputFillUs,
                stats.tensorCreateUs,
                stats.hiddenCompactionUs,
                runUs,
                stats.logitsReadUs,
                decodeUs,
            ),
        )
        val decoderTiming = MangaDecoderTiming(
            totalMs = decoderTotalUs / 1_000L,
            totalUs = decoderTotalUs,
            bufferAcquireUs = stats.bufferAcquireUs,
            inputFillUs = stats.inputFillUs,
            tensorCreateUs = stats.tensorCreateUs,
            hiddenCompactionUs = stats.hiddenCompactionUs,
            runUs = runUs,
            logitsReadUs = stats.logitsReadUs,
            decodeUs = decodeUs,
            otherUs = decoderSummary.unaccountedUs,
            steps = stats.stepRunSamples.size,
            nonDirectInputs = stats.nonDirectInputs,
            reusedInputs = stats.reusedInputs,
            tensorOwnedCopies = stats.tensorOwnedCopies,
            runtime = decoderRuntime,
            stepRun = InferenceDiagnostics.summarizeDecoderSteps(stats.stepRunSamples),
        )
        Timber.tag(PERF_TAG).i(
            "onnxSpeculative size=%d encoderMs=%d decoderMs=%d draftCalls=%d verifyCalls=%d fallbackCalls=%d " +
                "fallbackRows=%d draftRunUs=%d referenceRunUs=%d hiddenCompactUs=%d",
            rowCount,
            encoderRun.timing.totalMs,
            decoderTiming.totalMs,
            decoded.draftCalls,
            decoded.verifyCalls,
            decoded.fallbackCalls,
            decoded.fallbackRows,
            stats.draftRunUs,
            stats.referenceRunUs,
            stats.hiddenCompactionUs,
        )
        return texts.mapIndexed { row, text ->
            val ids = decoded.ids[row]
            val confidences = decoded.confidences[row]
            // The same tokens production greedy decoding scores: real ids, never the end token.
            val scored = (1 until ids.size)
                .filter { index -> ids[index] > MASK_ID && ids[index] != SEP_ID && confidences[index].isFinite() }
                .map { index -> confidences[index] }
            val sequenceConfidence = mangaSequenceConfidence(scored)
            BubbleRecognition(
                text = text,
                averageTokenConfidence = sequenceConfidence.average,
                minimumTokenConfidence = sequenceConfidence.minimum,
                confidenceTokenCount = sequenceConfidence.tokenCount,
                encoder = encoderRun.timing,
                decoder = decoderTiming,
                batchSize = rowCount,
            )
        }
    }

    private fun runEncoderInference(
        crop: Bitmap,
        environment: OrtEnvironment,
        encoder: OrtSession,
    ): MangaEncoderRun {
        val totalStartedAtMs = SystemClock.elapsedRealtime()
        val totalStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val preprocess = preprocess224Timed(crop)

        val bufferAcquireStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val inputLease = directBufferPool.acquireFloat(preprocess.data.size)
        val inputBufferAcquireUs = InferenceTiming.elapsedUs(
            bufferAcquireStartedAtNs,
            SystemClock.elapsedRealtimeNanos(),
        )

        var inputBufferFillUs = 0L
        var inputTensorCreateUs = 0L
        var inputDirect = false
        var inputTensorOwnsBuffer = false
        var runUs = 0L
        var outputLookupUs = 0L
        var encoderResult: OrtSession.Result? = null
        lateinit var hidden: OnnxTensor
        var hiddenFloats = 0
        inputLease.use { lease ->
            val inputBuffer = lease.buffer
            val bufferFillStartedAtNs = SystemClock.elapsedRealtimeNanos()
            inputBuffer.put(preprocess.data)
            inputBuffer.flip()
            inputBufferFillUs = InferenceTiming.elapsedUs(
                bufferFillStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            inputDirect = inputBuffer.isDirect

            val tensorStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val pixelTensor = OnnxTensor.createTensor(
                environment,
                inputBuffer,
                longArrayOf(1, 3, IMG_SIZE.toLong(), IMG_SIZE.toLong()),
            )
            inputTensorCreateUs = InferenceTiming.elapsedUs(
                tensorStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            inputTensorOwnsBuffer = pixelTensor.ownsBuffer()

            pixelTensor.use { tensor ->
                val runStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val result = encoder.run(mapOf("pixel_values" to tensor))
                runUs = InferenceTiming.elapsedUs(runStartedAtNs, SystemClock.elapsedRealtimeNanos())
                try {
                    val lookupStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    hidden = result[encOutputName].get() as OnnxTensor
                    outputLookupUs = InferenceTiming.elapsedUs(
                        lookupStartedAtNs,
                        SystemClock.elapsedRealtimeNanos(),
                    )
                    hiddenFloats = tensorElementCount(hidden.info.shape)
                    encoderResult = result
                } catch (t: Throwable) {
                    result.close()
                    throw t
                }
            }
        }
        val totalUs = InferenceTiming.elapsedUs(totalStartedAtNs, SystemClock.elapsedRealtimeNanos())
        val summary = InferenceTiming.stageSummary(
            totalUs = totalUs,
            stagesUs = listOf(
                preprocess.totalUs,
                inputBufferAcquireUs,
                inputBufferFillUs,
                inputTensorCreateUs,
                runUs,
                outputLookupUs,
            ),
        )
        return MangaEncoderRun(
            result = checkNotNull(encoderResult),
            hidden = hidden,
            timing = MangaEncoderTiming(
                totalMs = InferenceTiming.elapsedMs(totalStartedAtMs, SystemClock.elapsedRealtime()),
                totalUs = totalUs,
                preprocessUs = preprocess.totalUs,
                scaleUs = preprocess.scaleUs,
                grayUs = preprocess.grayUs,
                pixelReadUs = preprocess.pixelReadUs,
                nchwUs = preprocess.nchwUs,
                inputBufferAcquireUs = inputBufferAcquireUs,
                inputBufferFillUs = inputBufferFillUs,
                inputTensorCreateUs = inputTensorCreateUs,
                runUs = runUs,
                outputLookupUs = outputLookupUs,
                otherUs = summary.unaccountedUs + preprocess.otherUs,
                inputFloats = preprocess.data.size,
                inputDirect = inputDirect,
                inputBufferReused = inputLease.reused,
                inputBufferCapacityFloats = inputLease.capacityElements,
                inputTensorOwnsBuffer = inputTensorOwnsBuffer,
                hiddenFloats = hiddenFloats,
            ),
        )
    }

    private fun runEncoderBatchInference(
        crops: List<Bitmap>,
        environment: OrtEnvironment,
        encoder: OrtSession,
    ): MangaEncoderRun {
        require(crops.size > 1) { "Batch encoder requires at least two crops" }
        val totalStartedAtMs = SystemClock.elapsedRealtime()
        val totalStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val preprocessResults = crops.map(::preprocess224Timed)
        val preprocessUs = preprocessResults.sumOf(MangaPreprocessResult::totalUs)
        val inputFloatCount = preprocessResults.sumOf { result -> result.data.size }

        val bufferAcquireStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val inputLease = directBufferPool.acquireFloat(inputFloatCount)
        val inputBufferAcquireUs = InferenceTiming.elapsedUs(
            bufferAcquireStartedAtNs,
            SystemClock.elapsedRealtimeNanos(),
        )

        var inputBufferFillUs = 0L
        var inputTensorCreateUs = 0L
        var inputDirect = false
        var inputTensorOwnsBuffer = false
        var runUs = 0L
        var outputLookupUs = 0L
        var encoderResult: OrtSession.Result? = null
        lateinit var hidden: OnnxTensor
        var hiddenFloats = 0
        inputLease.use { lease ->
            val inputBuffer = lease.buffer
            val bufferFillStartedAtNs = SystemClock.elapsedRealtimeNanos()
            preprocessResults.forEach { result -> inputBuffer.put(result.data) }
            inputBuffer.flip()
            inputBufferFillUs = InferenceTiming.elapsedUs(
                bufferFillStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            inputDirect = inputBuffer.isDirect

            val tensorStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val pixelTensor = OnnxTensor.createTensor(
                environment,
                inputBuffer,
                longArrayOf(
                    crops.size.toLong(),
                    3,
                    IMG_SIZE.toLong(),
                    IMG_SIZE.toLong(),
                ),
            )
            inputTensorCreateUs = InferenceTiming.elapsedUs(
                tensorStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            inputTensorOwnsBuffer = pixelTensor.ownsBuffer()

            pixelTensor.use { tensor ->
                val runStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val result = encoder.run(mapOf("pixel_values" to tensor))
                runUs = InferenceTiming.elapsedUs(runStartedAtNs, SystemClock.elapsedRealtimeNanos())
                try {
                    val lookupStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    hidden = result[encOutputName].get() as OnnxTensor
                    outputLookupUs = InferenceTiming.elapsedUs(
                        lookupStartedAtNs,
                        SystemClock.elapsedRealtimeNanos(),
                    )
                    hiddenFloats = tensorElementCount(hidden.info.shape)
                    encoderResult = result
                } catch (t: Throwable) {
                    result.close()
                    throw t
                }
            }
        }
        val totalUs = InferenceTiming.elapsedUs(totalStartedAtNs, SystemClock.elapsedRealtimeNanos())
        val summary = InferenceTiming.stageSummary(
            totalUs = totalUs,
            stagesUs = listOf(
                preprocessUs,
                inputBufferAcquireUs,
                inputBufferFillUs,
                inputTensorCreateUs,
                runUs,
                outputLookupUs,
            ),
        )
        return MangaEncoderRun(
            result = checkNotNull(encoderResult),
            hidden = hidden,
            timing = MangaEncoderTiming(
                totalMs = InferenceTiming.elapsedMs(totalStartedAtMs, SystemClock.elapsedRealtime()),
                totalUs = totalUs,
                preprocessUs = preprocessUs,
                scaleUs = preprocessResults.sumOf(MangaPreprocessResult::scaleUs),
                grayUs = preprocessResults.sumOf(MangaPreprocessResult::grayUs),
                pixelReadUs = preprocessResults.sumOf(MangaPreprocessResult::pixelReadUs),
                nchwUs = preprocessResults.sumOf(MangaPreprocessResult::nchwUs),
                inputBufferAcquireUs = inputBufferAcquireUs,
                inputBufferFillUs = inputBufferFillUs,
                inputTensorCreateUs = inputTensorCreateUs,
                runUs = runUs,
                outputLookupUs = outputLookupUs,
                otherUs = summary.unaccountedUs +
                    preprocessResults.sumOf(MangaPreprocessResult::otherUs),
                inputFloats = inputFloatCount,
                inputDirect = inputDirect,
                inputBufferReused = inputLease.reused,
                inputBufferCapacityFloats = inputLease.capacityElements,
                inputTensorOwnsBuffer = inputTensorOwnsBuffer,
                hiddenFloats = hiddenFloats,
            ),
        )
    }

    private fun runDecoderStep(
        environment: OrtEnvironment,
        decoder: OrtSession,
        hidden: OnnxTensor,
        ids: IntArray,
        length: Int,
    ): DecoderStepResult {
        val bufferAcquireStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val inputLease = directBufferPool.acquireLong(MAX_TOKENS + 1)
        val bufferAcquireUs = InferenceTiming.elapsedUs(
            bufferAcquireStartedAtNs,
            SystemClock.elapsedRealtimeNanos(),
        )
        return inputLease.use { lease ->
            val inputBuffer = lease.buffer
            val inputFillStartedAtNs = SystemClock.elapsedRealtimeNanos()
            for (index in 0 until length) {
                inputBuffer.put(ids[index].toLong())
            }
            inputBuffer.flip()
            val inputFillUs = InferenceTiming.elapsedUs(
                inputFillStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            val inputDirect = inputBuffer.isDirect

            val tensorStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val idsTensor = OnnxTensor.createTensor(
                environment,
                inputBuffer,
                longArrayOf(1, length.toLong()),
            )
            val tensorCreateUs = InferenceTiming.elapsedUs(
                tensorStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            val tensorOwnsBuffer = idsTensor.ownsBuffer()

            var runUs = 0L
            var logitsReadUs = 0L
            var argmaxUs = 0L
            val prediction = idsTensor.use { inputIds ->
                val runStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val result = decoder.run(
                    mapOf(
                        decInputIdsName to inputIds,
                        decHiddenName to hidden,
                    ),
                )
                runUs = InferenceTiming.elapsedUs(runStartedAtNs, SystemClock.elapsedRealtimeNanos())
                result.use {
                    val logitsStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    @Suppress("UNCHECKED_CAST")
                    val logits = it[0].value as Array<Array<FloatArray>>
                    logitsReadUs = InferenceTiming.elapsedUs(
                        logitsStartedAtNs,
                        SystemClock.elapsedRealtimeNanos(),
                    )
                    val argmaxStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    val next = mangaTokenPrediction(
                        logitsByStep = logits[0],
                        calculateConfidence = true,
                    )
                    argmaxUs = InferenceTiming.elapsedUs(
                        argmaxStartedAtNs,
                        SystemClock.elapsedRealtimeNanos(),
                    )
                    next
                }
            }
            DecoderStepResult(
                nextId = prediction.tokenId,
                confidence = prediction.confidence,
                bufferAcquireUs = bufferAcquireUs,
                inputFillUs = inputFillUs,
                tensorCreateUs = tensorCreateUs,
                runUs = runUs,
                logitsReadUs = logitsReadUs,
                argmaxUs = argmaxUs,
                inputDirect = inputDirect,
                bufferReused = lease.reused,
                tensorOwnsBuffer = tensorOwnsBuffer,
            )
        }
    }

    /** ONNX result 出 use 块后底层 buffer 会释放，必须 deep copy。 */
    private fun createActiveHiddenTensor(
        environment: OrtEnvironment,
        sourceHidden: OnnxTensor,
        sourceValues: java.nio.FloatBuffer,
        activeRows: IntArray,
    ): MangaActiveHiddenTensor {
        require(activeRows.isNotEmpty()) { "Active Manga OCR hidden batch cannot be empty" }
        val sourceShape = sourceHidden.info.shape
        require(sourceShape.isNotEmpty()) {
            "Unexpected Manga OCR hidden shape: ${sourceShape.contentToString()}"
        }
        val sourceBatchSize = sourceShape[0].toInt()
        require(sourceBatchSize > 0 && activeRows.all { row -> row in 0 until sourceBatchSize }) {
            "Invalid Manga OCR active rows ${activeRows.contentToString()} " +
                "for hidden shape ${sourceShape.contentToString()}"
        }
        val totalElements = tensorElementCount(sourceShape)
        require(totalElements % sourceBatchSize == 0) {
            "Manga OCR hidden tensor cannot be sliced by batch: ${sourceShape.contentToString()}"
        }
        require(sourceValues.remaining() >= totalElements) {
            "Manga OCR hidden buffer is too small: remaining=${sourceValues.remaining()} " +
                "required=$totalElements"
        }
        val elementsPerRow = totalElements / sourceBatchSize
        val lease = directBufferPool.acquireFloat(activeRows.size * elementsPerRow)
        try {
            val compacted = lease.buffer
            MangaHiddenRowCompactor.copyRows(
                source = sourceValues,
                sourceRowCount = sourceBatchSize,
                elementsPerRow = elementsPerRow,
                selectedRows = activeRows,
                destination = compacted,
            )
            compacted.flip()
            val activeShape = sourceShape.copyOf().also { shape ->
                shape[0] = activeRows.size.toLong()
            }
            val tensor = OnnxTensor.createTensor(environment, compacted, activeShape)
            return MangaActiveHiddenTensor(
                sourceRows = activeRows.copyOf(),
                tensor = tensor,
                lease = lease,
            )
        } catch (failure: Throwable) {
            lease.close()
            throw failure
        }
    }

    private fun runDecoderBatchStep(
        environment: OrtEnvironment,
        decoder: OrtSession,
        hidden: OnnxTensor,
        state: MangaGreedyBatchState,
        activeRows: IntArray,
    ): DecoderBatchStepResult {
        val bufferAcquireStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val inputLease = directBufferPool.acquireLong(
            activeRows.size * (MAX_TOKENS + 1),
        )
        val bufferAcquireUs = InferenceTiming.elapsedUs(
            bufferAcquireStartedAtNs,
            SystemClock.elapsedRealtimeNanos(),
        )
        return inputLease.use { lease ->
            val inputBuffer = lease.buffer
            val inputFillStartedAtNs = SystemClock.elapsedRealtimeNanos()
            state.writeInput(inputBuffer, activeRows)
            inputBuffer.flip()
            val inputFillUs = InferenceTiming.elapsedUs(
                inputFillStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            val inputDirect = inputBuffer.isDirect

            val tensorStartedAtNs = SystemClock.elapsedRealtimeNanos()
            val idsTensor = OnnxTensor.createTensor(
                environment,
                inputBuffer,
                longArrayOf(activeRows.size.toLong(), state.inputLength.toLong()),
            )
            val tensorCreateUs = InferenceTiming.elapsedUs(
                tensorStartedAtNs,
                SystemClock.elapsedRealtimeNanos(),
            )
            val tensorOwnsBuffer = idsTensor.ownsBuffer()

            var runUs = 0L
            var logitsReadUs = 0L
            var argmaxUs = 0L
            val predictions = idsTensor.use { inputIds ->
                val runStartedAtNs = SystemClock.elapsedRealtimeNanos()
                val result = decoder.run(
                    mapOf(
                        decInputIdsName to inputIds,
                        decHiddenName to hidden,
                    ),
                )
                runUs = InferenceTiming.elapsedUs(runStartedAtNs, SystemClock.elapsedRealtimeNanos())
                result.use {
                    val logitsStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    @Suppress("UNCHECKED_CAST")
                    val logits = it[0].value as Array<Array<FloatArray>>
                    require(logits.size == activeRows.size) {
                        "Manga OCR decoder batch mismatch: expected=${activeRows.size} actual=${logits.size}"
                    }
                    logitsReadUs = InferenceTiming.elapsedUs(
                        logitsStartedAtNs,
                        SystemClock.elapsedRealtimeNanos(),
                    )
                    val argmaxStartedAtNs = SystemClock.elapsedRealtimeNanos()
                    val values = Array(activeRows.size) { row ->
                        mangaTokenPrediction(
                            logitsByStep = logits[row],
                            calculateConfidence = true,
                        )
                    }
                    argmaxUs = InferenceTiming.elapsedUs(
                        argmaxStartedAtNs,
                        SystemClock.elapsedRealtimeNanos(),
                    )
                    values
                }
            }
            DecoderBatchStepResult(
                nextIds = IntArray(predictions.size) { index -> predictions[index].tokenId },
                confidences = FloatArray(predictions.size) { index ->
                    predictions[index].confidence
                },
                bufferAcquireUs = bufferAcquireUs,
                inputFillUs = inputFillUs,
                tensorCreateUs = tensorCreateUs,
                runUs = runUs,
                logitsReadUs = logitsReadUs,
                argmaxUs = argmaxUs,
                inputDirect = inputDirect,
                bufferReused = lease.reused,
                tensorOwnsBuffer = tensorOwnsBuffer,
            )
        }
    }

    private fun tensorElementCount(shape: LongArray): Int {
        val count = shape.fold(1L) { total, dimension ->
            require(dimension > 0L) { "Unexpected MangaOcr tensor shape: ${shape.contentToString()}" }
            require(total <= Int.MAX_VALUE / dimension) {
                "MangaOcr tensor is too large: ${shape.contentToString()}"
            }
            total * dimension
        }
        return count.toInt()
    }

    private fun captureInferenceRuntimeSnapshot(
        includeSystemStats: Boolean,
        startingBoundary: Boolean,
    ): InferenceRuntimeSnapshot {
        val boundaryNs = if (startingBoundary) null else SystemClock.elapsedRealtimeNanos()
        val thread = Thread.currentThread()
        val threadId = Process.myTid()
        val processCpuMs = Process.getElapsedCpuTime()
        val callerThreadCpuNs = Debug.threadCpuTimeNanos().takeIf { it >= 0L }
        val callerThreadPriority = runCatching {
            Process.getThreadPriority(threadId)
        }.getOrNull()
        val javaHeapUsedBytes = if (includeSystemStats) {
            Runtime.getRuntime().let { runtime -> runtime.totalMemory() - runtime.freeMemory() }
        } else {
            0L
        }
        val nativeHeapAllocatedBytes = if (includeSystemStats) {
            Debug.getNativeHeapAllocatedSize()
        } else {
            0L
        }
        val gcCount = runtimeStatLong("art.gc.gc-count", includeSystemStats)
        val gcTimeMs = runtimeStatLong("art.gc.gc-time", includeSystemStats)
        val blockingGcCount = runtimeStatLong("art.gc.blocking-gc-count", includeSystemStats)
        val blockingGcTimeMs = runtimeStatLong("art.gc.blocking-gc-time", includeSystemStats)
        val thermalStatus = if (includeSystemStats && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus }.getOrNull()
        } else {
            null
        }
        return InferenceRuntimeSnapshot(
            elapsedRealtimeNs = boundaryNs ?: SystemClock.elapsedRealtimeNanos(),
            processCpuMs = processCpuMs,
            callerThreadCpuNs = callerThreadCpuNs,
            callerThreadId = threadId,
            callerThreadName = thread.name,
            callerThreadPriority = callerThreadPriority,
            gcCount = gcCount,
            gcTimeMs = gcTimeMs,
            blockingGcCount = blockingGcCount,
            blockingGcTimeMs = blockingGcTimeMs,
            javaHeapUsedBytes = javaHeapUsedBytes,
            nativeHeapAllocatedBytes = nativeHeapAllocatedBytes,
            thermalStatus = thermalStatus,
        )
    }

    private fun runtimeStatLong(name: String, enabled: Boolean): Long? =
        if (enabled) Debug.getRuntimeStat(name)?.toLongOrNull() else null

    private fun logRuntimeDetail(
        scope: String,
        start: InferenceRuntimeSnapshot,
        end: InferenceRuntimeSnapshot,
    ) {
        val runtime = InferenceDiagnostics.runtimeDelta(start, end)
        Timber.tag(RUNTIME_DETAIL_TAG).i(
            "scope=%s wallUs=%d processCpuMs=%d processCpuCorePermille=%d callerThreadCpuUs=%d callerCpuWallPermille=%d thread=%s(tid=%d,priority=%d)->%s(tid=%d,priority=%d) gc(count=%d,timeMs=%d,blockingCount=%d,blockingTimeMs=%d) heap(javaDeltaBytes=%d,nativeDeltaBytes=%d,javaEndBytes=%d,nativeEndBytes=%d) thermal=%s->%s availableProcessors=%d ortThreads=%d",
            scope,
            runtime.wallUs,
            runtime.processCpuMs,
            runtime.processCpuCorePermille ?: -1,
            runtime.callerThreadCpuUs ?: -1L,
            runtime.callerThreadCpuWallPermille ?: -1,
            runtime.callerThreadStartName ?: "unknown",
            runtime.callerThreadStartId ?: -1,
            runtime.callerThreadStartPriority ?: -1,
            runtime.callerThreadEndName ?: "unknown",
            runtime.callerThreadEndId ?: -1,
            runtime.callerThreadEndPriority ?: -1,
            runtime.gcCount ?: -1L,
            runtime.gcTimeMs ?: -1L,
            runtime.blockingGcCount ?: -1L,
            runtime.blockingGcTimeMs ?: -1L,
            runtime.javaHeapDeltaBytes,
            runtime.nativeHeapDeltaBytes,
            runtime.javaHeapEndBytes,
            runtime.nativeHeapEndBytes,
            InferenceDiagnostics.thermalStatusName(runtime.thermalStart),
            InferenceDiagnostics.thermalStatusName(runtime.thermalEnd),
            availableProcessors,
            ortThreads,
        )
    }

    private fun logEncoderDetail(
        scope: String,
        timing: MangaEncoderTiming,
        cropWidth: Int,
        cropHeight: Int,
    ) {
        Timber.tag(ENCODER_DETAIL_TAG).i(
            "scope=%s crop=%dx%d timingUs total=%d preprocess=%d(scale=%d,gray=%d,pixels=%d,nchw=%d) inputBuffer(acquire=%d,fill=%d,reused=%s,capacityFloats=%d) inputTensor=%d run=%d outputLookup=%d hiddenRetained=true other=%d inputFloats=%d inputBytes=%d inputDirect=%s inputTensorOwnsBuffer=%s hiddenFloats=%d hiddenBytes=%d",
            scope,
            cropWidth,
            cropHeight,
            timing.totalUs,
            timing.preprocessUs,
            timing.scaleUs,
            timing.grayUs,
            timing.pixelReadUs,
            timing.nchwUs,
            timing.inputBufferAcquireUs,
            timing.inputBufferFillUs,
            timing.inputBufferReused,
            timing.inputBufferCapacityFloats,
            timing.inputTensorCreateUs,
            timing.runUs,
            timing.outputLookupUs,
            timing.otherUs,
            timing.inputFloats,
            timing.inputFloats.toLong() * Float.SIZE_BYTES,
            timing.inputDirect,
            timing.inputTensorOwnsBuffer,
            timing.hiddenFloats,
            timing.hiddenFloats.toLong() * Float.SIZE_BYTES,
        )
    }

    private fun logDecoderDetail(
        scope: String,
        timing: MangaDecoderTiming,
    ) {
        val runtime = timing.runtime
        val stepRun = timing.stepRun
        val slowest = stepRun.slowest.joinToString(separator = ",") {
            "${it.stepIndex}:${it.inputLength}:${it.runUs}"
        }
        Timber.tag(DECODER_DETAIL_TAG).i(
            "scope=%s timingUs total=%d bufferAcquire=%d inputFill=%d tensorCreate=%d hiddenCompact=%d run=%d logitsRead=%d argmax=%d decode=%d other=%d steps=%d nonDirectInputs=%d reusedInputs=%d tensorOwnedCopies=%d runtime(processCpuMs=%d,processCpuCorePermille=%d,callerThreadCpuUs=%d,callerCpuWallPermille=%d,thread=%s/%d/p%d->%s/%d/p%d) stepRunUs(count=%d,avg=%d,min=%d,p50=%d,p90=%d,p95=%d,max=%d,firstQuarterAvg=%d,lastQuarterAvg=%d,slowestStepInputRun=%s)",
            scope,
            timing.totalUs,
            timing.bufferAcquireUs,
            timing.inputFillUs,
            timing.tensorCreateUs,
            timing.hiddenCompactionUs,
            timing.runUs,
            timing.logitsReadUs,
            timing.argmaxUs,
            timing.decodeUs,
            timing.otherUs,
            timing.steps,
            timing.nonDirectInputs,
            timing.reusedInputs,
            timing.tensorOwnedCopies,
            runtime?.processCpuMs ?: -1L,
            runtime?.processCpuCorePermille ?: -1,
            runtime?.callerThreadCpuUs ?: -1L,
            runtime?.callerThreadCpuWallPermille ?: -1,
            runtime?.callerThreadStartName ?: "unknown",
            runtime?.callerThreadStartId ?: -1,
            runtime?.callerThreadStartPriority ?: -1,
            runtime?.callerThreadEndName ?: "unknown",
            runtime?.callerThreadEndId ?: -1,
            runtime?.callerThreadEndPriority ?: -1,
            stepRun.count,
            stepRun.averageUs,
            stepRun.minUs,
            stepRun.p50Us,
            stepRun.p90Us,
            stepRun.p95Us,
            stepRun.maxUs,
            stepRun.firstQuarterAverageUs,
            stepRun.lastQuarterAverageUs,
            slowest.ifEmpty { "none" },
        )
    }

    /** logits shape [seq, vocab]，取最后一步 argmax */
    private fun argmaxLastStep(logits: Array<FloatArray>): Int {
        val last = logits[logits.size - 1]
        var best = 0
        var bestVal = last[0]
        for (i in 1 until last.size) {
            if (last[i] > bestVal) { bestVal = last[i]; best = i }
        }
        return best
    }

    /** 拼接 ids[fromIdx until toIdx] 对应的字符串。跳过 special tokens (id ≤ MASK_ID)；strip `##` WordPiece 前缀。 */
    private fun decodeTokens(ids: IntArray, fromIdx: Int, toIdx: Int): String {
        val sb = StringBuilder()
        for (i in fromIdx until toIdx) {
            val tid = ids[i]
            if (tid <= MASK_ID) continue
            val tok = id2tok.getOrNull(tid) ?: continue
            sb.append(if (tok.startsWith("##")) tok.substring(2) else tok)
        }
        return sb.toString()
    }

    /**
     * 224×224 squash + L→RGB + (x/255 - 0.5)/0.5 + NCHW float[]。
     * 与 PoC `preprocess_224` 1:1 等价（manga-ocr 官方 ViTImageProcessor 行为）。
     */
    private fun preprocess224Timed(crop: Bitmap): MangaPreprocessResult {
        val totalStartedAtNs = SystemClock.elapsedRealtimeNanos()
        // L→RGB：强制把任何输入转灰度再扩到 3 通道，与 kha-white 训练流程一致
        val scaleStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val squashed = if (crop.width == IMG_SIZE && crop.height == IMG_SIZE) crop
        else Bitmap.createScaledBitmap(crop, IMG_SIZE, IMG_SIZE, true)
        val scaleUs = InferenceTiming.elapsedUs(scaleStartedAtNs, SystemClock.elapsedRealtimeNanos())

        val grayStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val grayRgb = toGrayThenRgb(squashed)
        if (squashed !== crop) squashed.recycle()
        val grayUs = InferenceTiming.elapsedUs(grayStartedAtNs, SystemClock.elapsedRealtimeNanos())

        val pixelReadStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val pixels = IntArray(IMG_SIZE * IMG_SIZE)
        grayRgb.getPixels(pixels, 0, IMG_SIZE, 0, 0, IMG_SIZE, IMG_SIZE)
        grayRgb.recycle()
        val pixelReadUs = InferenceTiming.elapsedUs(
            pixelReadStartedAtNs,
            SystemClock.elapsedRealtimeNanos(),
        )

        // NCHW: channel-major
        val nchwStartedAtNs = SystemClock.elapsedRealtimeNanos()
        val arr = FloatArray(3 * IMG_SIZE * IMG_SIZE)
        val plane = IMG_SIZE * IMG_SIZE
        for (i in 0 until plane) {
            val p = pixels[i]
            // 灰度后 R=G=B；按 (x/255-0.5)/0.5 = (x-127.5)/127.5
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            arr[i] = (r - 0.5f) / 0.5f
            arr[plane + i] = (g - 0.5f) / 0.5f
            arr[2 * plane + i] = (b - 0.5f) / 0.5f
        }
        val nchwUs = InferenceTiming.elapsedUs(nchwStartedAtNs, SystemClock.elapsedRealtimeNanos())
        val totalUs = InferenceTiming.elapsedUs(totalStartedAtNs, SystemClock.elapsedRealtimeNanos())
        val summary = InferenceTiming.stageSummary(
            totalUs = totalUs,
            stagesUs = listOf(scaleUs, grayUs, pixelReadUs, nchwUs),
        )
        return MangaPreprocessResult(
            data = arr,
            totalUs = totalUs,
            scaleUs = scaleUs,
            grayUs = grayUs,
            pixelReadUs = pixelReadUs,
            nchwUs = nchwUs,
            otherUs = summary.unaccountedUs,
        )
    }

    /**
     * `PIL.Image.convert('L').convert('RGB')` 的 Kotlin 等价：先按 luminance 灰度化（ITU-R BT.601），
     * 再三通道复制。manga-ocr 训练时 PIL 这一步必须复刻，否则识别质量明显下降。
     */
    private fun toGrayThenRgb(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint().apply {
            isAntiAlias = false
            isFilterBitmap = true
            // BT.601 灰度变换矩阵：所有通道用 0.299 R + 0.587 G + 0.114 B
            colorFilter = android.graphics.ColorMatrixColorFilter(
                android.graphics.ColorMatrix(
                    floatArrayOf(
                        0.299f, 0.587f, 0.114f, 0f, 0f,
                        0.299f, 0.587f, 0.114f, 0f, 0f,
                        0.299f, 0.587f, 0.114f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    override fun close() {
        runCatching { encSession?.close() }
        runCatching { decSession?.close() }
        runCatching { draftSession?.close() }
        runCatching { encSessionOptions?.close() }
        runCatching { decSessionOptions?.close() }
        runCatching { draftSessionOptions?.close() }
        encSession = null
        decSession = null
        draftSession = null
        encSessionOptions = null
        decSessionOptions = null
        draftSessionOptions = null
        draftLoadStamp = null
        inferenceWarmupCompleted = false
        directBufferPool.clear()
        // env 是 ORT 全局单例，不在这里关；与 PaddleOcrEngine.close() 行为一致
    }

    companion object {
        private const val PERF_TAG = "MangaOcrPerf"
        // Bounds secondary Paddle work on heavily textured pages.
        private const val SHORT_FRAGMENT_CHECK_BUDGET = 4
        private const val MANGA_MIXED_SCRIPT_TAG = "MangaMixedScript"
        private const val ENCODER_DETAIL_TAG = "MangaEncoderDetail"
        private const val DECODER_DETAIL_TAG = "MangaDecoderDetail"
        private const val RUNTIME_DETAIL_TAG = "MangaRuntimeDetail"
        const val PAD_ID = 0
        const val UNK_ID = 1
        const val CLS_ID = 2
        const val SEP_ID = 3
        const val MASK_ID = 4

        /** ViT 输入边长（manga-ocr 训练固定 224×224 squash） */
        const val IMG_SIZE = 224

        /**
         * decoder greedy 上限。比 PoC 用的 64 紧——端侧坏 case 兜底。日漫单气泡实测多数 < 30 token，
         * 极少超过 40。打满说明气泡 crop 过大或模型走偏，加 hit_limit 警告比硬等更安全。
         */
        const val MAX_TOKENS = 48

        const val CLUSTER_GAP_PX = 18
    }
}

private inline fun <T> traceSection(
    sectionName: String,
    block: () -> T,
): T {
    Trace.beginSection(sectionName)
    return try {
        block()
    } finally {
        Trace.endSection()
    }
}

/** Manga OCR runs the configured (normalized v6 small) detector with its thresholds. */
private val Settings.detectorThresholds
    get() = paddleDetectionThresholds(paddleModelVersion)
