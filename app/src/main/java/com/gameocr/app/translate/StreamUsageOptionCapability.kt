package com.gameocr.app.translate

import com.gameocr.app.data.Settings
import java.util.concurrent.ConcurrentHashMap

/**
 * Streaming OpenAI-compatible requests send `stream_options.include_usage` so the stream ends with
 * a token usage chunk (needed for Logs > Billing). Servers that reject the field get one retry
 * without it and are remembered for the rest of the process.
 */
internal object StreamUsageOptionCapability {
    private val unsupported = ConcurrentHashMap.newKeySet<String>()

    fun shouldSend(settings: Settings): Boolean = key(settings) !in unsupported

    /** True when the request carried the field and the server rejected it; the caller retries once. */
    fun handleRejection(settings: Settings, statusCode: Int, responseBody: String): Boolean {
        if (!shouldSend(settings) || !isRejection(statusCode, responseBody)) return false
        unsupported += key(settings)
        return true
    }

    internal fun isRejection(statusCode: Int, responseBody: String): Boolean {
        if (statusCode != 400 && statusCode != 422) return false
        val normalized = responseBody.lowercase()
        return "stream_options" in normalized || "include_usage" in normalized
    }

    internal fun resetForTest() = unsupported.clear()

    private fun key(settings: Settings): String = settings.baseUrl.trim().trimEnd('/')
}

internal class StreamUsageOptionRejectedException(message: String) : RuntimeException(message)
