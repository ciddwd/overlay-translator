package com.gameocr.app.translate

import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Text snapshots for one capture task's log, indexed by its translation items. */
internal class TranslationProcessingTrace : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<TranslationProcessingTrace>

    private val sources = ConcurrentHashMap<Int, String>()
    private val outputs = ConcurrentHashMap<Int, String>()
    private val retries = ConcurrentHashMap<Int, TranslationProcessingTrace>()

    fun recordSource(text: String, index: Int = 0) {
        sources[index] = text
    }

    fun recordOutput(text: String) {
        outputs[0] = text
    }

    fun recordBatchOutput(index: Int, text: String) {
        outputs.putIfAbsent(index, text)
    }

    fun source(index: Int = 0): String? {
        val retry = retries[index]
        return if (retry == null) sources[index] else retry.source()
    }

    fun output(index: Int = 0): String? {
        val retry = retries[index]
        return if (retry == null) outputs[index] else retry.output()
    }

    fun retryItem(index: Int): TranslationProcessingTrace = TranslationProcessingTrace().also { retries[index] = it }
}
