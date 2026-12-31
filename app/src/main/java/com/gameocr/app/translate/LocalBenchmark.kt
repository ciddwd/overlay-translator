package com.gameocr.app.translate

import android.os.SystemClock
import com.gameocr.app.BuildConfig
import com.gameocr.app.data.Settings
import com.gameocr.app.llm.LocalLlmThreadConfig
import com.gameocr.app.llm.LocalLlmThreadPolicy
import com.gameocr.app.llm.LocalModelConfig
import com.gameocr.app.util.CpuThreadPolicy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class LocalBenchmarkResult(
    val id: String,
    val original: LocalModelConfig,
    val best: LocalLlmThreadConfig,
    val medianMs: Long,
)

internal fun benchmarkThreads(cores: Int, config: LocalModelConfig): List<LocalLlmThreadConfig> {
    val current = LocalLlmThreadPolicy.configured(cores, BuildConfig.LOCAL_LLM_GENERATION_THREADS, config)
    val pp = CpuThreadPolicy.select(cores)
    val tg = minOf(4, cores)
    return (listOf(current) + listOf(2, 4, 6).map { LocalLlmThreadConfig(minOf(it, cores), pp) } +
        listOf(tg, minOf(8, cores)).map { LocalLlmThreadConfig(tg, it) }).distinct()
}

internal suspend fun runLocalBenchmark(
    id: String,
    snapshot: Settings,
    local: LocalLlamaTranslator,
    progress: (Int, Int) -> Unit,
    stage: (String) -> Unit,
): LocalBenchmarkResult {
    val original = requireNotNull(snapshot.runtimeLocalModelConfig)
    val candidates = benchmarkThreads(CpuThreadPolicy.availableProcessors(), original)
    val japanese = snapshot.targetLang.startsWith("en") ||
        (snapshot.sourceLang.startsWith("ja") && !snapshot.targetLang.startsWith("ja"))
    val samples = if (japanese) {
        listOf("おはよう。", "少し待って。", "駅はどこですか？", "また明日会いましょう。")
    } else {
        listOf("Good morning.", "Wait a minute.", "Where is the station?", "See you tomorrow.")
    }
    val benchmarkConfig = original.copy(isBenchmark = true)
    val test = snapshot.copy(sourceLang = if (japanese) "ja" else "en", runtimeLocalModelConfig = benchmarkConfig)
    val timings = candidates.associateWith { mutableListOf<Long>() }
    val rounds = 3
    val total = candidates.size * rounds
    progress(0, total)
    stage("prewarm")
    local.prewarm(test)
    // Rotate starting order so one combination does not always run first.
    repeat(rounds) { round ->
        for (index in candidates.indices) {
            currentCoroutineContext().ensureActive()
            val threads = candidates[(index + round) % candidates.size]
            val request = test.copy(runtimeLocalModelConfig = benchmarkConfig.copy(
                generationThreads = threads.generationThreads, promptThreads = threads.promptThreads,
            ))
            stage("testing round=${round + 1} TG=${threads.generationThreads} PP=${threads.promptThreads}")
            val start = SystemClock.elapsedRealtime()
            val outputs = local.translateBatch(samples, request)
            val elapsed = SystemClock.elapsedRealtime() - start
            check(outputs.size == samples.size && outputs.none { it.isNullOrBlank() })
            timings.getValue(threads).add(elapsed)
            progress(round * candidates.size + index + 1, total)
        }
    }
    val best = timings.mapValues { it.value.sorted()[rounds / 2] }.minBy { it.value }
    timber.log.Timber.tag("LocalLlmPerf").i("benchmark model=%s TG=%d PP=%d medianMs=%d",
        id, best.key.generationThreads, best.key.promptThreads, best.value)
    return LocalBenchmarkResult(id, original, best.key, best.value)
}
