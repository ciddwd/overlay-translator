package com.gameocr.app.translate

import com.gameocr.app.llm.LlamaMultiSequence
import kotlin.math.min

internal data class LocalLlmNativeBatchPlan<T>(
    val items: List<T>,
    val promptTokens: Int,
    val decodedPromptTokens: Int,
    val requiredKvTokens: Int,
    val nativeBatch: Boolean,
)

internal fun localLlmBatchResultUpdates(
    resultIndexes: List<Int>,
    translated: String?,
    elapsedMs: Long,
): List<BatchTranslationUpdate> = resultIndexes.map { index ->
    BatchTranslationUpdate(index = index, text = translated, elapsedMs = elapsedMs)
}

/**
 * Plans independent native sequences without exceeding the per-sequence context, unified KV,
 * JNI sequence capacity, or the maximum logical prompt batch accepted by llama_decode.
 */
internal object LocalLlmNativeBatchPolicy {
    const val CONTEXT_HEADROOM_TOKENS = 4
    val SUPPORTED_BATCH_SIZES = setOf(1, 2, 4, 8)

    fun selectedBatchSize(requested: Int, nativeSequenceCapacity: Int): Int {
        if (requested !in SUPPORTED_BATCH_SIZES) return 1
        return min(
            requested,
            nativeSequenceCapacity.coerceIn(1, LlamaMultiSequence.MAX_SEQUENCE_COUNT),
        )
    }

    fun <T> plan(
        items: List<T>,
        requestedBatchSize: Int,
        configuredContextTokens: Int,
        engineContextTokens: Int,
        systemPromptTokens: Int,
        nativePromptBatchTokens: Int,
        nativeSequenceCapacity: Int,
        maxNewTokensPerItem: Int,
        promptTokenCount: (T) -> Int,
        effectivePromptTokenCount: ((List<T>) -> Int)? = null,
    ): List<LocalLlmNativeBatchPlan<T>> {
        if (items.isEmpty()) return emptyList()

        val batchSize = selectedBatchSize(requestedBatchSize, nativeSequenceCapacity)
        val engineContext = engineContextTokens.coerceAtLeast(1)
        val perSequenceContext = configuredContextTokens
            .takeIf { it > 0 }
            ?.coerceAtMost(engineContext)
            ?: engineContext
        val systemTokens = systemPromptTokens.coerceAtLeast(0)
        val promptBatchTokens = nativePromptBatchTokens.coerceAtLeast(1)
        val predictTokens = maxNewTokensPerItem.coerceAtLeast(1)
        val tokenCounts = items.map(promptTokenCount)
        val result = mutableListOf<LocalLlmNativeBatchPlan<T>>()
        var cursor = 0

        while (cursor < items.size) {
            val start = cursor
            var acceptedPromptTokens = 0
            var acceptedDecodedPromptTokens = 0
            var acceptedKvTokens = systemTokens

            while (cursor < items.size && cursor - start < batchSize) {
                val promptTokens = tokenCounts[cursor]
                if (promptTokens <= 0) break

                val perSequenceRequired = systemTokens.toLong() + promptTokens + predictTokens +
                    CONTEXT_HEADROOM_TOKENS
                val candidatePromptTokens = acceptedPromptTokens.toLong() + promptTokens
                val candidateItems = items.subList(start, cursor + 1)
                val candidateDecodedPromptTokens = if (
                    candidateItems.size > 1 && effectivePromptTokenCount != null
                ) {
                    effectivePromptTokenCount(candidateItems)
                } else {
                    candidatePromptTokens.toInt()
                }
                val candidateKvTokens = acceptedKvTokens.toLong() + promptTokens + predictTokens
                val fits = perSequenceRequired <= perSequenceContext &&
                    candidateDecodedPromptTokens > 0 &&
                    candidateDecodedPromptTokens <= promptBatchTokens &&
                    candidateKvTokens + CONTEXT_HEADROOM_TOKENS <= engineContext
                if (!fits) break

                acceptedPromptTokens = candidatePromptTokens.toInt()
                acceptedDecodedPromptTokens = candidateDecodedPromptTokens
                acceptedKvTokens = candidateKvTokens.toInt()
                cursor += 1
            }

            if (cursor == start) {
                val promptTokens = tokenCounts[cursor]
                result += LocalLlmNativeBatchPlan(
                    items = listOf(items[cursor]),
                    promptTokens = promptTokens,
                    decodedPromptTokens = promptTokens,
                    requiredKvTokens = systemTokens + promptTokens.coerceAtLeast(0) + predictTokens,
                    nativeBatch = false,
                )
                cursor += 1
            } else {
                val acceptedItems = items.subList(start, cursor).toList()
                result += LocalLlmNativeBatchPlan(
                    items = acceptedItems,
                    promptTokens = acceptedPromptTokens,
                    decodedPromptTokens = acceptedDecodedPromptTokens,
                    requiredKvTokens = acceptedKvTokens,
                    nativeBatch = acceptedItems.size > 1,
                )
            }
        }
        return result
    }
}

/** JNI notifications and the final array are serialized on either side of the native call. */
internal class SequenceDelivery<T>(private val items: List<T>) {
    private val handled = BooleanArray(items.size)

    fun once(offset: Int, deliver: (T) -> Unit) {
        if (offset !in items.indices || handled[offset]) return
        handled[offset] = true
        deliver(items[offset])
    }
}

/** Only reorder independent, already-built prompts within two adjacent batches. */
internal fun <T> groupLocalPrompts(items: List<T>, width: Int, length: (T) -> Int): List<T> {
    if (width <= 1 || items.size <= width) return items
    return items.chunked(width * 2).flatMap { window ->
        if (window.size <= width) window else window.sortedBy(length)
    }
}

/** A non-null value, including an empty string, means that the native output was cut off. */
internal fun limitedBatchText(raw: String?): String? {
    val marker = LlamaMultiSequence.TOKEN_LIMIT_SENTINEL
    return raw?.takeIf { it.endsWith(marker) }?.removeSuffix(marker)?.trimEnd()
}
