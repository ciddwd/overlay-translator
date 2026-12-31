package com.gameocr.app.ui

import android.icu.text.BreakIterator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.data.CaptureContentOrientation
import com.gameocr.app.data.TranslationOutputDirection
import com.gameocr.app.data.TranslationOutputLayout
import com.gameocr.app.ocr.TextOrientation
import com.gameocr.app.overlay.horizontalRtlDisplayText
import java.util.Locale
import kotlin.math.sin
import kotlinx.coroutines.launch

internal fun orientationSample(targetLang: String): String {
    val locale = Locale.forLanguageTag(targetLang.trim().replace('_', '-'))
    return when (locale.language) {
        "ko" -> "안녕!"
        "ja" -> "こんにちは"
        "en" -> "Hello"
        "zh" -> "你好"
        "", "auto" -> "ABC"
        else -> locale.getDisplayLanguage(locale).ifBlank { "ABC" }
    }
}

private val directionRows = listOf(
    listOf(
        CaptureContentOrientation.UPRIGHT to R.string.settings_capture_orientation_upright,
        CaptureContentOrientation.UPSIDE_DOWN to R.string.settings_capture_orientation_inverted,
    ),
    listOf(
        CaptureContentOrientation.TOP_LEFT to R.string.settings_capture_orientation_left,
        CaptureContentOrientation.TOP_RIGHT to R.string.settings_capture_orientation_right,
    ),
)

private val layoutRows = listOf(
    listOf(
        null to R.string.settings_orient_manual_auto,
        TextOrientation.HORIZONTAL_LTR to R.string.settings_orient_horizontal_ltr,
    ),
    listOf(
        TextOrientation.VERTICAL_RTL to R.string.settings_orient_vertical_rtl,
        TextOrientation.STACKED to R.string.settings_orient_stacked,
    ),
)

private val outputLayoutRows = listOf(
    listOf(
        TranslationOutputLayout.HORIZONTAL to R.string.settings_translation_output_horizontal,
        TranslationOutputLayout.VERTICAL to R.string.settings_translation_output_vertical,
    ),
)

private val outputDirectionRows = listOf(
    listOf(
        TranslationOutputDirection.LEFT_TO_RIGHT to R.string.settings_translation_output_ltr,
        TranslationOutputDirection.RIGHT_TO_LEFT to R.string.settings_translation_output_rtl,
    ),
)

@Composable
internal fun CaptureOrientationPicker(
    current: CaptureContentOrientation,
    targetLang: String,
    onSelect: (CaptureContentOrientation) -> Unit,
) {
    val fixed = current.fixedCorrectionDegrees != null
    var lastFixed by rememberSaveable { mutableStateOf(CaptureContentOrientation.UPRIGHT) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.settings_capture_content_orientation_label),
            style = MaterialTheme.typography.titleMedium)
        SettingsChoiceRow(Modifier.fillMaxWidth()) {
            SettingsChoiceButton(selected = !fixed, onClick = {
                if (fixed) lastFixed = current
                onSelect(CaptureContentOrientation.AUTO)
            }) { Text(stringResource(R.string.settings_capture_orientation_detect)) }
            SettingsChoiceButton(selected = fixed, onClick = {
                if (!fixed) onSelect(lastFixed)
            }) { Text(stringResource(R.string.settings_capture_orientation_fixed)) }
        }
        if (fixed) {
            val layout = measureSample(remember(targetLang) { orientationSample(targetLang) })
            DirectionGrid(directionRows, current, onSelect) { direction ->
                drawSample(layout, angle = requireNotNull(direction.fixedCorrectionDegrees).toFloat())
            }
        }
    }
}

// Keep combining marks with their base letter, including during the reading-order animation.
private fun sampleGlyphs(sample: String): List<String> = buildList {
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(sample) }
    var start = iterator.first()
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        add(sample.substring(start, end))
        start = end
        end = iterator.next()
    }
}

private data class LayoutExamples(val short: String, val right: String, val left: String, val logo: String)

private fun layoutExamples(targetLang: String, sample: String): LayoutExamples =
    when (Locale.forLanguageTag(targetLang.trim().replace('_', '-')).language) {
        "en" -> LayoutExamples("Hi", "Hello", "World", "LOGO")
        "zh" -> LayoutExamples("你好", "你好", "世界", "你好")
        "ja" -> LayoutExamples("朝日", "おはよう", "朝です", "ロゴ")
        "ko" -> LayoutExamples("안녕", "안녕", "세상", "로고")
        else -> {
            val letters = sampleGlyphs(sample).filterNot { it.isBlank() }.take(10)
            val split = (letters.size + 1) / 2
            LayoutExamples(
                letters.take(2).joinToString(""),
                letters.take(split).joinToString(""),
                letters.drop(split).joinToString(""),
                letters.take(4).joinToString(""),
            )
        }
    }

@Composable
internal fun TextOrientationPicker(
    current: TextOrientation?,
    targetLang: String,
    onSelect: (TextOrientation?) -> Unit,
) {
    val sample = remember(targetLang) { orientationSample(targetLang) }
    val words = remember(targetLang) { layoutExamples(targetLang, sample) }
    val horizontal = measureSample(sample)
    val short = measureSample(words.short)
    val measurer = rememberTextMeasurer()
    val style = horizontal.layoutInput.style
    @Composable fun letters(word: String) = remember(word, style, measurer) {
        sampleGlyphs(word).map { measurer.measure(it, style, softWrap = false) }
    }
    val shortColumn = letters(words.short)
    val right = letters(words.right)
    val left = letters(words.left)
    val tiles = letters(words.logo)
    val colors = MaterialTheme.colorScheme
    val ink = colors.onSurface
    val muted = colors.onSurfaceVariant
    val progress = remember(targetLang) { Animatable(1f) }
    val scope = rememberCoroutineScope()
    fun replay(option: TextOrientation?) {
        onSelect(option)
        val duration = when (option) {
            null -> 1150
            TextOrientation.VERTICAL_RTL -> readingDuration(right.size + left.size)
            TextOrientation.STACKED -> readingDuration(tiles.size)
            else -> 0
        }
        scope.launch {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(duration, easing = LinearEasing))
        }
    }
    Text(stringResource(R.string.settings_orient_manual_label), style = MaterialTheme.typography.titleMedium)
    DirectionGrid(layoutRows, current, ::replay) { orientation ->
        val fraction = if (orientation == current) progress.value else 1f
        when (orientation) {
            null -> drawAutomaticSample(short, shortColumn, ink, muted, fraction)
            TextOrientation.VERTICAL_RTL -> {
                val elapsed = fraction * readingDuration(right.size + left.size)
                val pitch = minOf(28.dp.toPx(), 86.dp.toPx() / maxOf(right.size, left.size, 1))
                drawReadingColumn(right, center.x + 22.dp.toPx(), pitch, ink, elapsed)
                drawReadingColumn(left, center.x - 22.dp.toPx(), pitch, muted, elapsed - right.size * STEP_MS)
                drawOrderArrow(center, Offset(-11.dp.toPx(), 0f), muted)
            }
            TextOrientation.STACKED -> {
                val selected = orientation == current
                val pitch = if (tiles.size <= 3) 30.dp.toPx() else 23.dp.toPx()
                val box = Size(if (tiles.size <= 3) 30.dp.toPx() else 26.dp.toPx(), pitch - 3.dp.toPx())
                val radius = CornerRadius(5.dp.toPx())
                val x = center.x - 11.dp.toPx()
                tiles.indices.forEach { i ->
                    val corner = Offset(x - box.width / 2, center.y + (i - tiles.size / 2f) * pitch + 1.5.dp.toPx())
                    drawRoundRect(if (selected) colors.surface else colors.surfaceVariant, corner, box, radius)
                    drawRoundRect(if (selected) colors.outline else colors.outlineVariant, corner, box, radius,
                        style = Stroke(1.dp.toPx()))
                }
                drawReadingColumn(tiles, x, pitch, ink, fraction * readingDuration(tiles.size), box.height - 3.dp.toPx())
                drawOrderArrow(center + Offset(20.dp.toPx(), 0f), Offset(0f, 30.dp.toPx()), muted)
            }
            else -> drawSample(horizontal)
        }
    }
}

private const val STEP_MS = 135
private const val PULSE_MS = 520
private fun readingDuration(count: Int) = PULSE_MS + STEP_MS * (count - 1).coerceAtLeast(0)

private fun DrawScope.drawReadingColumn(
    letters: List<TextLayoutResult>,
    x: Float,
    pitch: Float,
    color: Color,
    elapsed: Float,
    letterHeight: Float = pitch,
) {
    letters.forEachIndexed { index, glyph ->
        val phase = ((elapsed - index * STEP_MS) / PULSE_MS).coerceIn(0f, 1f)
        val pulse = 1f + 0.16f * sin(phase * Math.PI).toFloat()
        val point = Offset(x, center.y + (index - (letters.size - 1) / 2f) * pitch)
        drawSampleAt(glyph, point, letterHeight * pulse, letterHeight * pulse, color,
            alpha = 0.35f + 0.65f * (phase * 2f).coerceAtMost(1f))
    }
}

private fun DrawScope.drawSampleAt(
    layout: TextLayoutResult, point: Offset, width: Float, height: Float, color: Color, alpha: Float = 1f,
) {
    val fit = minOf(width / layout.size.width.coerceAtLeast(1), height / layout.size.height.coerceAtLeast(1))
    scale(fit, pivot = point) {
        drawText(layout, color = color, alpha = alpha,
            topLeft = point - Offset(layout.size.width / 2f, layout.size.height / 2f))
    }
}

private fun DrawScope.drawAutomaticSample(
    text: TextLayoutResult, column: List<TextLayoutResult>, ink: Color, muted: Color, progress: Float,
) {
    val mid = Offset(center.x, 55.dp.toPx())
    val halfWidth = minOf(51.dp.toPx(), size.width * 0.42f)
    val halfHeight = 26.dp.toPx()
    val stroke = 2.dp.toPx()
    val arm = 10.dp.toPx()
    for (x in -1..1 step 2) for (y in -1..1 step 2) {
        val corner = mid + Offset(x * halfWidth, y * halfHeight)
        drawLine(ink, corner, corner - Offset(x * arm, 0f), stroke)
        drawLine(ink, corner, corner - Offset(0f, y * arm), stroke)
    }
    val unit = halfWidth / 51f
    drawSampleAt(text, mid - Offset(22 * unit, 0f), 32 * unit, 23.dp.toPx(), ink)
    column.forEachIndexed { index, glyph ->
        val point = mid + Offset(29 * unit, (index - (column.size - 1) / 2f) * 18.dp.toPx())
        drawSampleAt(glyph, point, 19 * unit, 19.dp.toPx(), ink)
    }
    for (sign in -1..1 step 2) {
        val tip = mid + Offset((7 + sign * 8) * unit, -sign * 3.5.dp.toPx())
        drawLine(muted, tip - Offset(sign * 16 * unit, 0f), tip, stroke, StrokeCap.Round)
        drawLine(muted, tip, tip - Offset(sign * 3.5f * unit, sign * 3.5f * unit), stroke, StrokeCap.Round)
    }
    if (progress < 1f) {
        val y = mid.y + (progress - 0.5f) * 38.dp.toPx()
        drawLine(muted, Offset(mid.x - halfWidth * 0.88f, y), Offset(mid.x + halfWidth * 0.88f, y),
            stroke, alpha = 0.8f * sin(progress * Math.PI).toFloat().coerceIn(0f, 1f))
    }
}

private fun DrawScope.drawOrderArrow(mid: Offset, half: Offset, color: Color) {
    val tip = mid + half
    val head = half / half.getDistance() * 5.dp.toPx()
    val side = Offset(-head.y, head.x)
    val stroke = 2.dp.toPx()
    drawLine(color, mid - half, tip, stroke, StrokeCap.Round)
    drawLine(color, tip, tip - head + side, stroke, StrokeCap.Round)
    drawLine(color, tip, tip - head - side, stroke, StrokeCap.Round)
}

@Composable
internal fun TranslationOutputPicker(
    layout: TranslationOutputLayout,
    direction: TranslationOutputDirection,
    targetLang: String,
    onLayout: (TranslationOutputLayout) -> Unit,
    onDirection: (TranslationOutputDirection) -> Unit,
) {
    val sample = remember(targetLang) { orientationSample(targetLang) }
    val vertical = measureSample(remember(sample) { sampleGlyphs(sample).joinToString("\n") })
    val ltr = measureSample(sample, TextDirection.Ltr)
    val rtl = measureSample(remember(sample) { horizontalRtlDisplayText(sample) }, TextDirection.Rtl)
    fun horizontal(order: TranslationOutputDirection) =
        if (order == TranslationOutputDirection.RIGHT_TO_LEFT) rtl else ltr

    val arrowColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(stringResource(R.string.settings_translation_output_layout_label), style = MaterialTheme.typography.titleMedium)
    DirectionGrid(outputLayoutRows, layout, onLayout) { option ->
        if (option == TranslationOutputLayout.VERTICAL) drawSample(vertical, columnOrder = direction)
        else drawSample(horizontal(direction))
    }
    Text(stringResource(R.string.settings_translation_output_direction_label), style = MaterialTheme.typography.titleMedium)
    DirectionGrid(outputDirectionRows, direction, onDirection) { option ->
        inset(left = 0f, top = 0f, right = 0f, bottom = 24.dp.toPx()) {
            if (layout == TranslationOutputLayout.VERTICAL) drawSample(vertical, columnOrder = option)
            else drawSample(horizontal(option), maxWidth = size.width - 36.dp.toPx())
        }
        val sign = if (option == TranslationOutputDirection.LEFT_TO_RIGHT) 1f else -1f
        val half = minOf(24.dp.toPx(), size.width * 0.25f) * sign
        val mid = Offset(center.x, size.height - 15.dp.toPx())
        val tip = mid + Offset(half, 0f)
        val stroke = 2.dp.toPx()
        drawLine(arrowColor, mid - Offset(half, 0f), tip, stroke, StrokeCap.Round)
        val head = 6.dp.toPx()
        drawLine(arrowColor, tip, tip - Offset(sign * head, head), stroke, StrokeCap.Round)
        drawLine(arrowColor, tip, tip - Offset(sign * head, -head), stroke, StrokeCap.Round)
    }
}

@Composable
private fun measureSample(text: String, direction: TextDirection = TextDirection.Content): TextLayoutResult = rememberTextMeasurer().measure(
    text = text,
    style = MaterialTheme.typography.headlineSmall.copy(
        fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center, textDirection = direction,
    ),
    softWrap = false,
)

private fun DrawScope.drawSample(
    layout: TextLayoutResult,
    angle: Float = 0f,
    columnOrder: TranslationOutputDirection? = null,
    maxWidth: Float = size.minDimension - 12.dp.toPx(),
    maxHeight: Float = size.minDimension - 12.dp.toPx(),
) {
    val width = layout.size.width.toFloat()
    val height = layout.size.height.toFloat()
    val gap = if (columnOrder != null) width + 8.dp.toPx() else 0f
    val fit = minOf(maxWidth / (width + gap).coerceAtLeast(1f), maxHeight / height.coerceAtLeast(1f))
        .coerceIn(0f, 1f)
    withTransform({
        rotate(angle)
        scale(fit, fit)
    }) {
        val origin = center - Offset(width / 2f, height / 2f)
        val leading = Offset(if (columnOrder == TranslationOutputDirection.LEFT_TO_RIGHT) -gap / 2f else gap / 2f, 0f)
        if (columnOrder != null) drawText(layout, topLeft = origin - leading, alpha = 0.4f)
        drawText(layout, topLeft = origin + leading)
    }
}

@Composable
private fun <T> DirectionGrid(
    rows: List<List<Pair<T, Int>>>,
    current: T,
    onSelect: (T) -> Unit,
    preview: DrawScope.(T) -> Unit,
) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (value, label) ->
                    DirectionCard(
                        caption = stringResource(label),
                        selected = current == value,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { onSelect(value) },
                        preview = { preview(value) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectionCard(
    caption: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    preview: DrawScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier.clip(shape)
            .background(if (selected) colors.surfaceVariant else colors.surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.onSurface else colors.outlineVariant, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.fillMaxWidth().height(100.dp), onDraw = preview)
            Text(
                caption, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
                style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        if (selected) {
            Icon(
                Icons.Filled.Check, contentDescription = null, tint = colors.surface,
                modifier = Modifier.align(Alignment.TopEnd).padding(9.dp).size(18.dp)
                    .background(colors.onSurface, CircleShape).padding(2.dp),
            )
        }
    }
}
