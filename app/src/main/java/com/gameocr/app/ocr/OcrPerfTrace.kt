package com.gameocr.app.ocr

import android.os.Looper
import android.os.SystemClock
import com.gameocr.app.BuildConfig
import com.gameocr.app.util.InferenceTiming
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Temporary app-side OCR, translation and display timings. */
internal class OcrPerfTrace private constructor(private val id: Long, private val startedNs: Long) :
    AbstractCoroutineContextElement(Key) {
    fun record(node: String, startNs: Long, endNs: Long = now(), detail: String = "") {
        Timber.tag(TAG).i(
            "trace=%d node=%s startUs=%d elapsedUs=%d thread=%s %s",
            id, node, InferenceTiming.elapsedUs(startedNs, startNs),
            InferenceTiming.elapsedUs(startNs, endNs), Thread.currentThread().name, detail,
        )
    }

    fun mark(node: String, detail: String = "") {
        val atNs = now()
        record(node, atNs, atNs, detail)
    }

    fun watchMain(node: String, queuedNs: Long): ScheduledFuture<*>? {
        val main = Looper.getMainLooper().thread
        if (Thread.currentThread() === main) return null
        var remaining = 24
        return mainSampler.scheduleWithFixedDelay({
            if (remaining > 0) {
                remaining--
                val sampleNs = now()
                val state = main.state
                val stack = main.stackTrace.take(18).joinToString(" <- ") {
                    "${it.className}.${it.methodName}:${it.lineNumber}"
                }
                record("$node.mainSample", sampleNs, sampleNs,
                    "waitUs=${InferenceTiming.elapsedUs(queuedNs, sampleNs)} state=$state stack=$stack")
            }
        }, 75L, 50L, TimeUnit.MILLISECONDS)
    }

    companion object Key : CoroutineContext.Key<OcrPerfTrace> {
        private const val TAG = "OcrPerf"
        private val nextId = AtomicLong()
        private val mainSampler by lazy {
            ScheduledThreadPoolExecutor(1) { task ->
                Thread(task, "ocr-main-sampler").apply { isDaemon = true }
            }.apply { removeOnCancelPolicy = true }
        }

        fun start(): OcrPerfTrace? =
            if (BuildConfig.DEV_BUILD) OcrPerfTrace(nextId.incrementAndGet(), now()) else null

        fun now(): Long = SystemClock.elapsedRealtimeNanos()
    }
}

internal suspend fun OcrPerfTrace?.measureOnMain(
    node: String,
    sampleDelay: Boolean,
    block: () -> Unit,
) {
    if (this == null) return withContext(Dispatchers.Main) { block() }
    val queuedNs = OcrPerfTrace.now()
    val probe = if (sampleDelay) watchMain(node, queuedNs) else null
    try {
        return withContext(Dispatchers.Main) {
            val startedNs = OcrPerfTrace.now()
            probe?.cancel(false)
            record("$node.mainDispatch", queuedNs, startedNs)
            block()
        }
    } finally {
        probe?.cancel(false)
    }
}

internal inline fun <T> OcrPerfTrace?.measure(node: String, block: () -> T): T {
    if (this == null) return block()
    val startNs = OcrPerfTrace.now()
    try {
        return block()
    } finally {
        record(node, startNs)
    }
}
