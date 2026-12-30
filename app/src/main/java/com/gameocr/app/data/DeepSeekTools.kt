package com.gameocr.app.data

/**
 * The standalone DeepSeek ASR and TTS APIs share the official host and
 * authenticate with [Settings.deepSeekToolsApiKey] as a Bearer token; request formats differ.
 * https://api-docs.deepseek.com/guides/asr, /guides/tts
 */
object DeepSeekTools {
    const val ASR_URL = "https://api.deepseek.com/v1/tools/asr"
    const val TTS_URL = "https://api.deepseek.com/v1/tools/tts"

    /** ASR: one request may carry at most 120 s and 8 MiB of audio. */
    const val ASR_MAX_DURATION_MS = 120_000L
    const val ASR_MAX_BYTES = 8L * 1024 * 1024

    /** TTS: at most 10,000 billed characters and a 64 KiB JSON body per request. */
    const val TTS_MAX_BILLED_CHARS = 10_000
    const val TTS_MAX_BODY_BYTES = 64 * 1024

    fun authorization(apiKey: String): String = "Bearer ${apiKey.trim()}"
}
