package com.gameocr.app.data

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import com.gameocr.app.R
import java.util.Locale

/** Resolve user-facing text in the current app language, including from workers and singletons. */
internal fun Context.appString(@StringRes resourceId: Int, vararg args: Any): String {
    val localized = AppLocalePrefs.wrap(this)
    return if (args.isEmpty()) localized.getString(resourceId)
    else localized.getString(resourceId, *args)
}

internal fun Context.translationPrompt(stored: String, localizedDefault: String): String =
    resolveTranslationPrompt(stored, localizedDefault) {
        // Older settings could save any of these resource defaults as literal text.
        listOf("zh-CN", "en", "ar").map { tag ->
            val config = Configuration(resources.configuration)
                .apply { setLocale(Locale.forLanguageTag(tag)) }
            createConfigurationContext(config).getString(R.string.default_prompt)
        }
    }

internal fun resolveTranslationPrompt(
    stored: String,
    localizedDefault: String,
    legacyDefaults: () -> List<String>,
): String = when {
    stored == Settings.DEFAULT_PROMPT || stored == localizedDefault -> localizedDefault
    stored.isNotEmpty() && stored in legacyDefaults() -> localizedDefault
    else -> stored
}
