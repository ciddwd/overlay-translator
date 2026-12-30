package com.gameocr.app.textprocessing

import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Translation-side entry point. [snapshot] compiles the current configuration once (cached
 * until it changes) so a single translation call, including every streaming partial, sees one
 * consistent set of actions.
 */
@Singleton
class TextProcessor internal constructor(
    private val configs: Flow<TextProcessingConfig>,
    private val pipeline: TextProcessingPipeline,
    private val diagnostics: TextProcessingDiagnostics,
) {
    @Inject
    constructor(
        repository: TextProcessingRepository,
        diagnostics: TextProcessingDiagnostics,
    ) : this(repository.config, TextProcessingPipeline(NativeLuaScriptRunner()), diagnostics)

    private var cached: Pair<TextProcessingConfig, ProcessingSnapshot>? = null
    private var revision = 0L

    suspend fun snapshot(allowEncoding: Boolean = true): ProcessingSnapshot {
        val config = configs.first()
        return compiledSnapshot(if (allowEncoding) config else config.withStage(TextProcessingStage.PRE_TRANSLATION) {
            it.copy(actions = it.actions.filterNot { action -> BuiltinEncoding.find(action.id) != null })
        })
    }

    @Synchronized
    private fun compiledSnapshot(config: TextProcessingConfig): ProcessingSnapshot {
        cached?.let { (cachedConfig, snapshot) -> if (cachedConfig == config) return snapshot }
        val pre = CompiledStage.of(config.preTranslation)
        val post = CompiledStage.of(config.postTranslation)
        // Keep numeric detection and context lookup on plain text. From the encoder onward
        // the remaining actions run in list order when the request formats each source.
        val split = pre.actions.indexOfFirst { BuiltinEncoding.find(it.id) != null }
        val snapshot = ProcessingSnapshot(
            wire = if (split < 0) CompiledStage.EMPTY else CompiledStage(pre.actions.drop(split)),
            pre = if (split < 0) pre else CompiledStage(pre.actions.take(split)),
            post = post,
            pipeline = pipeline,
            diagnostics = diagnostics,
            revision = if (pre.isEmpty && post.isEmpty) 0 else ++revision,
        )
        cached = config to snapshot
        return snapshot
    }

    /** Script test screen: same runner, sandbox and limits as translation. */
    suspend fun testLua(script: String, input: String): LuaRunResult =
        withContext(Dispatchers.Default) { pipeline.runLua(script, input) }

    /** Replacement preview: same compiled rules and pipeline as translation. */
    suspend fun previewReplacement(rules: List<ReplacementRule>, input: String): ProcessingOutcome =
        withContext(Dispatchers.Default) {
            pipeline.process(
                CompiledStage(
                    listOf(CompiledAction.Replace("preview", "", StringReplacementEngine.compile(rules)))
                ),
                input,
            )
        }
}

class ProcessingSnapshot internal constructor(
    private val pre: CompiledStage,
    private val post: CompiledStage,
    private val pipeline: TextProcessingPipeline,
    private val diagnostics: TextProcessingDiagnostics,
    internal val revision: Long = 0,
    private val wire: CompiledStage = CompiledStage.EMPTY,
) {
    internal val encoding = wire.actions.firstOrNull()?.let { BuiltinEncoding.find(it.id) }

    internal fun transformSource(text: String, fallback: (String) -> String): String {
        val outcome = pipeline.process(wire, text)
        diagnostics.record(wire, outcome)
        // A broken encoder must not send plain text with a decode instruction.
        return if (outcome.failures.any { it.actionId == encoding?.id }) fallback(text) else outcome.text
    }

    val hasPreProcessing: Boolean get() = !pre.isEmpty || !wire.isEmpty
    val hasPostProcessing: Boolean get() = !post.isEmpty

    suspend fun preProcess(text: String): String = run(TextProcessingStage.PRE_TRANSLATION, pre, text)

    suspend fun postProcess(text: String): String = run(TextProcessingStage.POST_TRANSLATION, post, text)

    suspend fun preProcessAll(texts: List<String>): List<String> =
        if (pre.isEmpty) texts else texts.map { preProcess(it) }

    private suspend fun run(stage: TextProcessingStage, compiled: CompiledStage, text: String): String {
        if (compiled.isEmpty) return text
        val outcome = withContext(Dispatchers.Default) { pipeline.process(compiled, text) }
        diagnostics.record(compiled, outcome)
        if (outcome.text != text || outcome.failures.isNotEmpty()) {
            Timber.tag(LOG_TAG).i(
                "stage=%s actions=%d failures=%d inLen=%d outLen=%d",
                stage.name,
                compiled.actions.size,
                outcome.failures.size,
                text.length,
                outcome.text.length,
            )
        }
        return outcome.text
    }

    internal companion object {
        const val LOG_TAG = "TextProcessing"

        /** A snapshot that changes nothing, for callers and tests without a configuration. */
        fun idle(pipeline: TextProcessingPipeline, diagnostics: TextProcessingDiagnostics) =
            ProcessingSnapshot(CompiledStage.EMPTY, CompiledStage.EMPTY, pipeline, diagnostics)
    }
}

/**
 * Last translation-time Lua failure per action, kept in memory so the script editor can show
 * why a script fell back during real translation. Cleared when the action next succeeds.
 */
@Singleton
class TextProcessingDiagnostics @Inject constructor() {
    private val lastLuaFailures = ConcurrentHashMap<String, LuaRunResult.Failure>()

    fun lastLuaFailure(actionId: String): LuaRunResult.Failure? = lastLuaFailures[actionId]

    internal fun record(stage: CompiledStage, outcome: ProcessingOutcome) {
        val failed = outcome.failures.associateBy { it.actionId }
        for (action in stage.actions) {
            if (action !is CompiledAction.Lua) continue
            when (val reason = failed[action.id]?.reason) {
                is ActionFailureReason.Lua -> lastLuaFailures[action.id] = reason.failure
                null -> lastLuaFailures.remove(action.id)
                else -> Unit
            }
        }
        outcome.failures.forEach { failure ->
            Timber.tag(ProcessingSnapshot.LOG_TAG)
                .w("action failed id=%s reason=%s", failure.actionId, failure.reason)
        }
    }
}
