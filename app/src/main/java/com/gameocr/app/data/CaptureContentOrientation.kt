package com.gameocr.app.data

import kotlinx.serialization.Serializable

/** The orientation of the content inside a capture, independent of the host device orientation. */
@Serializable
enum class CaptureContentOrientation(
    // Clockwise angle shown in the picker, undone counterclockwise before OCR.
    val fixedCorrectionDegrees: Int? = null,
) {
    AUTO,
    // Retain the aspect hints in existing settings and exported presets.
    LANDSCAPE,
    PORTRAIT,
    UPRIGHT(0),
    UPSIDE_DOWN(180),
    TOP_LEFT(270),
    TOP_RIGHT(90),
}
