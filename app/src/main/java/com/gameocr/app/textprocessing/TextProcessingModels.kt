package com.gameocr.app.textprocessing

import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Where an action list runs relative to the translation engine. */
enum class TextProcessingStage {
    /** Source text, before it is sent to the translation engine. */
    PRE_TRANSLATION,

    /** Engine output, before it is displayed. */
    POST_TRANSLATION,
}

/**
 * One find/replace rule. Rules of an action run top to bottom; each sees the previous result.
 *
 * - Plain text matching uses [find] literally; [replacement] is inserted literally.
 * - With [regex], [find] is a java.util.regex pattern and [replacement] may reference capture
 *   groups as `$1` or `${name}`; `\` escapes the next character (`\$` is a literal dollar).
 * - [exactMatch] replaces only when the whole current text matches, never a substring.
 * - An empty [replacement] deletes the matched text.
 */
@Serializable
data class ReplacementRule(
    val id: String = newProcessingId(),
    val find: String = "",
    val replacement: String = "",
    val regex: Boolean = false,
    val caseSensitive: Boolean = true,
    val exactMatch: Boolean = false,
)

@Serializable
sealed class TextProcessingAction {
    abstract val id: String
    abstract val name: String
    abstract val enabled: Boolean

    abstract fun withEnabled(enabled: Boolean): TextProcessingAction

    @Serializable
    @SerialName("replace")
    data class StringReplacement(
        override val id: String = newProcessingId(),
        override val name: String = "",
        override val enabled: Boolean = true,
        val rules: List<ReplacementRule> = emptyList(),
    ) : TextProcessingAction() {
        override fun withEnabled(enabled: Boolean) = copy(enabled = enabled)
    }

    /** A Lua script whose global `process(text)` returns the processed string. */
    @Serializable
    @SerialName("lua")
    data class LuaScript(
        override val id: String = newProcessingId(),
        override val name: String = "",
        override val enabled: Boolean = true,
        val script: String = "",
    ) : TextProcessingAction() {
        override fun withEnabled(enabled: Boolean) = copy(enabled = enabled)
    }
}

@Serializable
data class TextProcessingStageConfig(
    val enabled: Boolean = true,
    val actions: List<TextProcessingAction> = emptyList(),
) {
    /** True when this stage can change text; otherwise translation behaves exactly as before. */
    val isActive: Boolean get() = enabled && actions.any { it.enabled }

    /** Enabled actions that will actually run (zero while the stage switch is off). */
    val activeActionCount: Int get() = if (enabled) actions.count { it.enabled } else 0
}

@Serializable
data class TextProcessingConfig(
    val version: Int = CURRENT_VERSION,
    val preTranslation: TextProcessingStageConfig = TextProcessingStageConfig(),
    val postTranslation: TextProcessingStageConfig = TextProcessingStageConfig(),
) {
    fun stage(stage: TextProcessingStage): TextProcessingStageConfig = when (stage) {
        TextProcessingStage.PRE_TRANSLATION -> preTranslation
        TextProcessingStage.POST_TRANSLATION -> postTranslation
    }

    fun withStage(
        stage: TextProcessingStage,
        transform: (TextProcessingStageConfig) -> TextProcessingStageConfig,
    ): TextProcessingConfig = when (stage) {
        TextProcessingStage.PRE_TRANSLATION -> copy(preTranslation = transform(preTranslation))
        TextProcessingStage.POST_TRANSLATION -> copy(postTranslation = transform(postTranslation))
    }

    companion object {
        const val CURRENT_VERSION = 1
    }
}

internal fun newProcessingId(): String = UUID.randomUUID().toString()

/** Pure list edits shared by the screens and tests; out-of-range moves are no-ops. */
object TextProcessingListEdits {
    fun <T> move(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) return items
        val next = items.toMutableList()
        next.add(to, next.removeAt(from))
        return next
    }

    fun upsert(
        actions: List<TextProcessingAction>,
        action: TextProcessingAction,
    ): List<TextProcessingAction> {
        val index = actions.indexOfFirst { it.id == action.id }
        return if (index < 0) actions + action else actions.toMutableList().also { it[index] = action }
    }
}
