package com.gameocr.app.data

import android.content.Context
import com.gameocr.app.llm.LocalLlmThreadConfig
import com.gameocr.app.llm.LocalModelConfig

internal class BenchmarkDiagnostics(context: Context) {
    private val prefs = context.getSharedPreferences("local_performance", Context.MODE_PRIVATE)

    fun dismissed() = prefs.getBoolean("dismissed", false)

    fun skip() = prefs.edit().putBoolean("dismissed", true).apply()

    fun mangaThreads(encoder: Int): Int =
        if (prefs.getInt("mangaEncoder", 0) == encoder)
            prefs.getInt("mangaDecoder", encoder).coerceIn(1, encoder)
        else encoder

    fun manga(stage: String, encoder: Int, decoder: Int, applied: Boolean = false) {
        val edit = prefs.edit().putLong("mangaTime", System.currentTimeMillis())
            .putString("manga", "encoder=$encoder decoder=$decoder $stage")
        if (applied) edit.putInt("mangaEncoder", encoder).putInt("mangaDecoder", decoder)
        edit.commit()
    }

    // Persist before entering native inference. A native crash can bypass the Java handler.
    fun record(stage: String, applied: Boolean = false) {
        val edit = prefs.edit().putLong("testTime", System.currentTimeMillis()).putString("test", stage)
        if (applied) edit.putBoolean("dismissed", true)
        edit.commit()
    }

    fun requested(model: String, threads: LocalLlmThreadConfig) {
        val value = "$model TG=${threads.generationThreads} PP=${threads.promptThreads}"
        if (prefs.getString("requested", null) != value) {
            prefs.edit().putLong("requestTime", System.currentTimeMillis()).putString("requested", value).apply()
        }
    }

    fun summary(crashTime: Long) = buildString {
        append(entry("Manga OCR benchmark", prefs.getLong("mangaTime", 0), prefs.getString("manga", null), crashTime))
        append(entry("Local benchmark", prefs.getLong("testTime", 0), prefs.getString("test", null), crashTime))
        append(entry("Last LLM thread request", prefs.getLong("requestTime", 0), prefs.getString("requested", null), crashTime))
    }

    companion object {
        // Earlier versions saved the pair without distinguishing manual edits from a test.
        fun shouldSuggest(dismissed: Boolean, config: LocalModelConfig) =
            !dismissed && (config.generationThreads == null || config.promptThreads == null)

        fun entry(label: String, time: Long, value: String?, crashTime: Long): String =
            if (time in 1..crashTime && value != null) "$label: $value (at=$time)\n" else ""
    }
}
