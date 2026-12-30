package com.gameocr.app.translate

import android.content.Context
import com.gameocr.app.R
import com.gameocr.app.data.appString

/**
 * Versioned dictionary response contracts shared by remote LLM translators.
 *
 * The UI renders a fixed [WordResult] schema, so these prompts must stay owned by the app instead
 * of accepting arbitrary user-defined fields. Bump the matching version whenever a response
 * contract changes in a way that requires parser or presentation updates.
 */
internal object DictionaryPromptPolicy {
    const val FULL_SCHEMA_VERSION: Int = 1
    const val COMPACT_SCHEMA_VERSION: Int = 1

    fun resolve(
        context: Context,
        runtimeContext: String,
        sourceDisplay: String,
        targetDisplay: String,
        compact: Boolean,
    ): String {
        val template = context.appString(
            if (compact) R.string.default_compact_dictionary_prompt else R.string.default_dictionary_prompt
        )
        val version = if (compact) COMPACT_SCHEMA_VERSION else FULL_SCHEMA_VERSION
        val schemaVersion = context.appString(R.string.dictionary_prompt_schema_version, version)
        return buildString {
            append(render(template, sourceDisplay, targetDisplay))
            append('\n')
            append(schemaVersion)
            if (!compact) append(runtimeContext)
        }
    }

    fun render(template: String, sourceDisplay: String, targetDisplay: String): String =
        template.replace("{source}", sourceDisplay).replace("{target}", targetDisplay)
}
