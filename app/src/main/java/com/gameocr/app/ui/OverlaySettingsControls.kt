package com.gameocr.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.data.OverlayPlacement
import com.gameocr.app.data.RenderMode
import com.gameocr.app.data.TranslationBlockInteractionMode
import kotlin.math.roundToInt

private const val FLOATING_WINDOW_AUTO_CLOSE_SLIDER_MAX_SECONDS = 60

@Composable
internal fun FloatingWindowAutoCloseSlider(seconds: Int, onSecondsChange: (Int) -> Unit) {
    val label = stringResource(R.string.settings_floating_window_auto_close_seconds)
    val maxSeconds = FLOATING_WINDOW_AUTO_CLOSE_SLIDER_MAX_SECONDS
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(seconds.toString(), style = MaterialTheme.typography.labelLarge)
        }
        Slider(
            // Keep a previously saved value above the range until the user adjusts the slider.
            value = seconds.coerceIn(0, maxSeconds).toFloat(),
            onValueChange = { onSecondsChange(it.roundToInt().coerceIn(0, maxSeconds)) },
            valueRange = 0f..maxSeconds.toFloat(),
            steps = maxSeconds - 1,
            modifier = Modifier.semantics { contentDescription = label },
        )
        Text(
            stringResource(R.string.settings_floating_window_auto_close_off),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.settings_floating_window_auto_close_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Small grey heading inside the Overlay card, with an optional "Set by Adapt" tag. */
@Composable
internal fun OverlaySubsectionLabel(text: String, lockedByAdaptive: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (lockedByAdaptive) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = stringResource(R.string.settings_overlay_set_by_adaptive),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

/** Thin rule between subsections of the Overlay card. */
@Composable
internal fun OverlaySubsectionDivider() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}

/** Display mode as two picture cards: Stick to text and Floating window. */
@Composable
internal fun OverlayDisplayModeCards(renderMode: RenderMode, onSelect: (RenderMode) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OverlayPictureCard(
            selected = renderMode == RenderMode.BLOCKS,
            title = stringResource(R.string.settings_render_blocks_chip),
            subtitle = stringResource(R.string.settings_render_blocks_desc),
            thumbnailHeight = 60.dp,
            modifier = Modifier.weight(1f),
            onClick = { if (renderMode != RenderMode.BLOCKS) onSelect(RenderMode.BLOCKS) },
        ) { colors -> drawStickToTextThumbnail(colors) }
        OverlayPictureCard(
            selected = renderMode == RenderMode.FLOATING_WINDOW,
            title = stringResource(R.string.settings_render_floating_window_chip),
            subtitle = stringResource(R.string.settings_render_floating_window_desc),
            thumbnailHeight = 60.dp,
            modifier = Modifier.weight(1f),
            onClick = {
                if (renderMode != RenderMode.FLOATING_WINDOW) onSelect(RenderMode.FLOATING_WINDOW)
            },
        ) { colors -> drawFloatingWindowThumbnail(colors) }
    }
}

/** Placement as three small picture cards: Below, Overlap, Above. */
@Composable
internal fun OverlayPlacementCards(selected: OverlayPlacement, onSelect: (OverlayPlacement) -> Unit) {
    val options = listOf(
        OverlayPlacement.BELOW to R.string.settings_placement_below_chip,
        OverlayPlacement.OVERLAP to R.string.settings_placement_overlap_chip,
        OverlayPlacement.ABOVE to R.string.settings_placement_above_chip,
    )
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (option, labelRes) ->
            OverlayPictureCard(
                selected = selected == option,
                title = stringResource(labelRes),
                subtitle = null,
                thumbnailHeight = 44.dp,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(option) },
            ) { colors -> drawPlacementThumbnail(option, colors) }
        }
    }
}

/** Uses the same leading-switch row as the rest of settings. */
@Composable
internal fun AdaptiveScreenToggle(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    SwitchRow(
        label = stringResource(R.string.settings_overlay_style_adaptive),
        checked = checked,
        enabled = enabled,
        helpText = stringResource(R.string.settings_overlay_style_adaptive_desc),
        onChange = onChange,
    )
}

@Composable
internal fun TranslationSwitchButtonRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    SwitchRow(
        label = stringResource(R.string.settings_translation_switch_button),
        checked = checked,
        helpText = stringResource(R.string.settings_translation_switch_button_desc),
        onChange = onChange,
    )
}

/** The shared two-option selector stays editable with either rendering style. */
@Composable
internal fun TranslationBlockCopyOptions(
    selected: TranslationBlockInteractionMode,
    onSelect: (TranslationBlockInteractionMode) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.settings_translation_block_interaction_label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.weight(1f),
        )
        SettingHelpTooltip(
            text = stringResource(R.string.settings_translation_block_interaction_vertical_help),
            modifier = Modifier.padding(start = 4.dp),
        )
    }
    val options = listOf(
        TranslationBlockInteractionMode.COPY_BUTTON to R.string.settings_translation_block_interaction_copy_button,
        TranslationBlockInteractionMode.OPEN_COPY_PANEL to R.string.settings_translation_block_interaction_open_panel,
    )
    SettingsChoiceRow(Modifier.fillMaxWidth()) {
        options.forEach { (mode, labelRes) ->
            SettingsChoiceButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                label = { Text(stringResource(labelRes)) },
            )
        }
    }
    Text(
        stringResource(
            if (selected == TranslationBlockInteractionMode.COPY_BUTTON) {
                R.string.settings_translation_block_interaction_copy_button_hint
            } else {
                R.string.settings_translation_block_interaction_open_panel_hint
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun OverlayPictureCard(
    selected: Boolean,
    title: String,
    subtitle: String?,
    thumbnailHeight: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    drawThumbnail: DrawScope.(ThumbnailColors) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val colors = ThumbnailColors(
        ground = scheme.surfaceVariant,
        line = scheme.outline,
        sourceLine = scheme.onSurfaceVariant.copy(alpha = 0.55f),
        block = scheme.primary,
        panel = scheme.surface,
        panelBorder = scheme.onSurfaceVariant.copy(alpha = 0.6f),
    )
    val shape = RoundedCornerShape(12.dp)
    Surface(
        shape = shape,
        color = scheme.surface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) scheme.primary else scheme.outlineVariant,
        ),
        modifier = modifier
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(thumbnailHeight)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.ground),
            ) { drawThumbnail(colors) }
            Column(modifier = Modifier.padding(horizontal = 2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = if (subtitle == null) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth(),
                )
                subtitle?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 12.sp,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private data class ThumbnailColors(
    val ground: Color,
    val line: Color,
    val sourceLine: Color,
    val block: Color,
    val panel: Color,
    val panelBorder: Color,
)

private fun DrawScope.textLine(color: Color, top: Float, widthFraction: Float, left: Float = 10.dp.toPx()) {
    val height = 6.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(size.width * widthFraction, height),
        cornerRadius = CornerRadius(height / 2f),
    )
}

private fun DrawScope.drawStickToTextThumbnail(colors: ThumbnailColors) {
    textLine(colors.line, 12.dp.toPx(), 0.6f)
    drawRoundRect(
        color = colors.block,
        topLeft = Offset(10.dp.toPx(), 24.dp.toPx()),
        size = Size(size.width * 0.7f, 18.dp.toPx()),
        cornerRadius = CornerRadius(5.dp.toPx()),
    )
    textLine(colors.line, 48.dp.toPx(), 0.45f)
}

private fun DrawScope.drawFloatingWindowThumbnail(colors: ThumbnailColors) {
    textLine(colors.line, 12.dp.toPx(), 0.6f)
    textLine(colors.line, 23.dp.toPx(), 0.7f)
    val inset = 10.dp.toPx()
    val panelHeight = 22.dp.toPx()
    val topLeft = Offset(inset, size.height - panelHeight - 7.dp.toPx())
    val panelSize = Size(size.width - inset * 2, panelHeight)
    val radius = CornerRadius(6.dp.toPx())
    drawRoundRect(colors.panel, topLeft, panelSize, radius)
    drawRoundRect(colors.panelBorder, topLeft, panelSize, radius, style = Stroke(1.5.dp.toPx()))
}

private fun DrawScope.drawPlacementThumbnail(placement: OverlayPlacement, colors: ThumbnailColors) {
    val blockHeight = 12.dp.toPx()
    val lineHeight = 6.dp.toPx()
    val middle = size.height / 2f
    val (sourceTop, blockTop) = when (placement) {
        OverlayPlacement.BELOW -> (middle - lineHeight - 5.dp.toPx()) to (middle + 1.dp.toPx())
        OverlayPlacement.OVERLAP -> (middle - lineHeight / 2f) to (middle - blockHeight / 2f)
        OverlayPlacement.ABOVE -> (middle + 5.dp.toPx()) to (middle - blockHeight - 1.dp.toPx())
    }
    textLine(colors.sourceLine, sourceTop, 0.62f)
    drawRoundRect(
        color = colors.block,
        topLeft = Offset(8.dp.toPx(), blockTop),
        size = Size(size.width - 22.dp.toPx(), blockHeight),
        cornerRadius = CornerRadius(4.dp.toPx()),
    )
}
