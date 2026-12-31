package com.gameocr.app.overlay

internal enum class TranslationBlockCopyTextRole {
    SOURCE,
    TRANSLATION,
}

internal data class TranslationBlockCopyTextSpec(
    val textSizeSp: Float,
    val applyTranslationDisplayStyle: Boolean,
)

internal data class TranslationBlockCardOrigin(val x: Int, val y: Int)

/**
 * Top-left of a card anchored to a tapped block, in the coordinates of the safe area bounds.
 * Prefers above the block, then below, so the card never covers the text it explains; a card too
 * tall for either side stays inside the safe area on the roomier side.
 */
internal fun translationBlockCardOrigin(
    anchorLeft: Int,
    anchorTop: Int,
    anchorRight: Int,
    anchorBottom: Int,
    cardWidth: Int,
    cardHeight: Int,
    areaLeft: Int,
    areaTop: Int,
    areaRight: Int,
    areaBottom: Int,
    gap: Int,
): TranslationBlockCardOrigin {
    val maxX = (areaRight - cardWidth).coerceAtLeast(areaLeft)
    val x = ((anchorLeft + anchorRight) / 2 - cardWidth / 2).coerceIn(areaLeft, maxX)
    val maxY = (areaBottom - cardHeight).coerceAtLeast(areaTop)
    val above = anchorTop - gap - cardHeight
    val below = anchorBottom + gap
    val y = when {
        above >= areaTop -> above
        below + cardHeight <= areaBottom -> below
        areaBottom - anchorBottom >= anchorTop - areaTop -> below.coerceIn(areaTop, maxY)
        else -> areaTop
    }
    return TranslationBlockCardOrigin(x, y)
}

internal fun translationBlockCopyTextSpec(
    role: TranslationBlockCopyTextRole,
): TranslationBlockCopyTextSpec = when (role) {
    TranslationBlockCopyTextRole.SOURCE -> TranslationBlockCopyTextSpec(
        textSizeSp = 16f,
        applyTranslationDisplayStyle = false,
    )
    TranslationBlockCopyTextRole.TRANSLATION -> TranslationBlockCopyTextSpec(
        textSizeSp = 16f,
        applyTranslationDisplayStyle = true,
    )
}
