package com.gameocr.app.asr

import com.gameocr.app.data.DeepSeekTools
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * DeepSeek `/v1/tools/asr`: one multipart `file` field, 16-bit PCM WAV, language auto-detected.
 * No model, language, prompt, or hotword fields exist. https://api-docs.deepseek.com/guides/asr
 */
internal class DeepSeekAsrAdapter(private val apiKey: String) : HttpAsrAdapter {
    override fun request(pcm: ByteArray, hints: AsrRecognitionHints): Request {
        val wav = DeepSeekAsrProtocol.wav(pcm)
        return Request.Builder()
            .url(DeepSeekTools.ASR_URL)
            .header("Authorization", DeepSeekTools.authorization(apiKey))
            .post(MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
                .build())
            .build()
    }

    override fun transcript(body: String): String = OpenAiAsrProtocol.transcript(body)
}

internal object DeepSeekAsrProtocol {
    private const val BYTES_PER_SECOND = 16_000 * 2

    /** Reject before upload: the service caps each request at 120 s and 8 MiB. */
    fun wav(pcm: ByteArray): ByteArray {
        // Compare in bytes so a fraction of a millisecond over the limit is still rejected.
        require(pcm.size.toLong() * 1000 <= DeepSeekTools.ASR_MAX_DURATION_MS * BYTES_PER_SECOND) { "DeepSeek ASR segment exceeds 120 s" }
        val wav = OpenAiAsrProtocol.wav(pcm)
        require(wav.size <= DeepSeekTools.ASR_MAX_BYTES) { "DeepSeek ASR segment exceeds 8 MiB" }
        return wav
    }
}
