package com.gameocr.app.overlay

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import com.gameocr.app.data.ThemeModePrefs
import com.gameocr.app.ui.theme.SlateDark
import com.gameocr.app.ui.theme.SlateLight
import com.gameocr.app.ui.theme.ThemeMode

internal data class FloatingPanelColors(
    val surface: Int,
    val actionSurface: Int,
    val selectedSurface: Int,
    val text: Int,
    val secondaryText: Int,
    val selectedText: Int,
    val border: Int,
)

/** The quick panel's existing palette, shared with floating result controls. */
internal object FloatingPanelPalette {
    fun colors(context: Context): FloatingPanelColors = colors(
        ThemeModePrefs.read(context),
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    )

    fun colors(themeMode: Int, systemDark: Boolean): FloatingPanelColors {
        val dark = when (themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            else -> systemDark
        }
        val scheme = if (dark) SlateDark else SlateLight
        return FloatingPanelColors(
            surface = scheme.surface.toArgb(),
            actionSurface = scheme.surfaceVariant.toArgb(),
            selectedSurface = if (dark) scheme.primary.toArgb() else LIGHT_SELECTION,
            text = scheme.onSurface.toArgb(),
            secondaryText = scheme.onSurfaceVariant.toArgb(),
            selectedText = if (dark) LIGHT_SELECTION else scheme.onPrimary.toArgb(),
            border = scheme.outlineVariant.toArgb(),
        )
    }

    private const val LIGHT_SELECTION = 0xFF403F46.toInt()
}
