package com.gameocr.app.overlay

import com.gameocr.app.data.TranslationBlockInteractionMode

internal data class TranslationBlockInteractionPlan(
    val enableNativeTextSelection: Boolean,
    val enableSelectedTextSpeech: Boolean,
    val openCopyPanelOnBlockTap: Boolean,
    val windowFocusable: Boolean,
    val useDecorViewActionModeHost: Boolean,
)

internal fun translationBlockInteractionPlan(
    mode: TranslationBlockInteractionMode,
): TranslationBlockInteractionPlan = when (mode) {
    TranslationBlockInteractionMode.COPY_BUTTON -> TranslationBlockInteractionPlan(
        enableNativeTextSelection = true,
        enableSelectedTextSpeech = true,
        openCopyPanelOnBlockTap = false,
        windowFocusable = true,
        useDecorViewActionModeHost = true,
    )

    TranslationBlockInteractionMode.OPEN_COPY_PANEL -> TranslationBlockInteractionPlan(
        enableNativeTextSelection = false,
        enableSelectedTextSpeech = false,
        openCopyPanelOnBlockTap = true,
        windowFocusable = false,
        useDecorViewActionModeHost = false,
    )
}

internal enum class TranslationBlockCopyGesture { NATIVE_SELECTION, TAP_PANEL, LONG_PRESS_PANEL }

/** A painted bubble/vertical view cannot expose native selection; keep the chosen gesture. */
internal fun translationBlockCopyGesture(
    mode: TranslationBlockInteractionMode,
    nativeSelectionAvailable: Boolean,
): TranslationBlockCopyGesture = when {
    mode == TranslationBlockInteractionMode.OPEN_COPY_PANEL -> TranslationBlockCopyGesture.TAP_PANEL
    nativeSelectionAvailable -> TranslationBlockCopyGesture.NATIVE_SELECTION
    else -> TranslationBlockCopyGesture.LONG_PRESS_PANEL
}

internal fun isTranslationBlockTextActionable(text: String?): Boolean =
    !text.isNullOrBlank() && text != "..." && text != "…"

internal fun canSelectFloatingWindowText(locked: Boolean, text: String?): Boolean =
    !locked && isTranslationBlockTextActionable(text)

internal fun floatingWindowNeedsKeyFocus(
    locked: Boolean,
    selectionActive: Boolean,
): Boolean = !locked && selectionActive
