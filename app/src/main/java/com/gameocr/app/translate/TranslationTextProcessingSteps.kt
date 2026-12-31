package com.gameocr.app.translate

import com.gameocr.app.ocr.OcrPerfTrace
import com.gameocr.app.ocr.measure
import com.gameocr.app.textprocessing.ProcessingSnapshot
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Where translation pre/post-processing sits in [RoutingTranslator]:
 *
 * source -> pre-processing -> engine -> script normalization -> post-processing -> display.
 *
 * Translation-memory hits bypass both stages (a corrected translation is final text), and a
 * source that pre-processing empties is not sent to the engine; it is shown as an empty
 * translation instead.
 */
internal object TranslationTextProcessingSteps {
    /** True when pre-processing removed all visible text from a source that had some. */
    fun clearedByPreProcessing(source: String, processed: String): Boolean =
        processed.isBlank() && source.isNotBlank()

    /**
     * Single-text path. [engine] receives the pre-processed text; its result is normalized
     * with [normalize] and then post-processed.
     */
    suspend fun translateSingle(
        source: String,
        snapshot: ProcessingSnapshot,
        normalize: (String) -> String,
        passthrough: (String) -> Boolean,
        engine: suspend (String) -> String?,
    ): String? {
        val input = snapshot.preProcess(source)
        val trace = coroutineContext[TranslationProcessingTrace]
        trace?.recordSource(input)
        if (clearedByPreProcessing(source, input)) return ""
        val beforePostProcessing = if (passthrough(input)) input else normalize(engine(input) ?: return null)
        trace?.recordOutput(beforePostProcessing)
        return snapshot.postProcess(beforePostProcessing)
    }
}

/**
 * Applies post-processing to incremental batch updates without blocking the engine callback,
 * which must return immediately. A single consumer preserves delivery order and shares its
 * results with the final batch, including any fallbacks from a failed action.
 */
internal class PostProcessedBatchUpdates(
    scope: CoroutineScope,
    private val snapshot: ProcessingSnapshot,
    private val onUpdate: (BatchTranslationUpdate) -> Unit,
) {
    private data class Processed(val input: String, val output: String)

    private val trace = scope.coroutineContext[TranslationProcessingTrace]
    private val perf = scope.coroutineContext[OcrPerfTrace]
    private val processed = mutableMapOf<Int, Processed>()
    private val queue = if (snapshot.hasPostProcessing) {
        Channel<BatchTranslationUpdate>(Channel.UNLIMITED)
    } else {
        null
    }
    private val consumer = queue?.let { updates ->
        scope.launch {
            for (update in updates) {
                val node = "translation.processing[${update.index}]"
                perf?.mark("$node.dequeued")
                val text = perf.measure("$node.apply") { update.text?.let { process(update.index, it) } }
                perf.measure("$node.deliver") { onUpdate(update.copy(text = text)) }
            }
        }
    }

    fun dispatch(update: BatchTranslationUpdate) {
        val node = "translation.processing[${update.index}]"
        if (!update.provisional) {
            perf.measure("$node.recordOutput") { update.text?.let { trace?.recordBatchOutput(update.index, it) } }
        }
        if (queue == null) {
            perf.measure("$node.deliver") { onUpdate(update) }
        } else {
            perf?.mark("$node.enqueue")
            queue.trySend(update)
        }
    }

    fun close() {
        queue?.close()
    }

    suspend fun finish(
        texts: List<String?>,
        updateIndex: (Int) -> Int = { it },
    ): List<String?> {
        consumer?.join()
        if (trace != null) {
            texts.forEachIndexed { index, text ->
                if (text != null) trace.recordBatchOutput(updateIndex(index), text)
            }
        }
        if (queue == null) return texts
        return texts.mapIndexed { index, text -> text?.let { process(updateIndex(index), it) } }
    }

    private suspend fun process(index: Int, input: String): String {
        processed[index]?.takeIf { it.input == input }?.let { return it.output }
        return snapshot.postProcess(input).also { output ->
            processed[index] = Processed(input, output)
        }
    }
}
