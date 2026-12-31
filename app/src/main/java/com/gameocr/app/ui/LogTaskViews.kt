package com.gameocr.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.data.FloatingSkill
import com.gameocr.app.data.LogRepository
import com.gameocr.app.data.LogRepository.Level
import com.gameocr.app.data.LogRepository.TaskKind
import com.gameocr.app.overlay.MenuItemRegistry
import com.gameocr.app.ui.theme.Slate200
import com.gameocr.app.ui.theme.Slate300
import com.gameocr.app.ui.theme.Slate400
import com.gameocr.app.ui.theme.Slate500
import com.gameocr.app.ui.theme.Slate600
import com.gameocr.app.ui.theme.Slate700
import com.gameocr.app.ui.theme.Slate800
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Shared bits
// ---------------------------------------------------------------------------------------------

@Composable
private fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Waterfall bar color per step; slate tones so the stage shape reads before any color does. */
@Composable
private fun stageColor(stage: LogStage): Color {
    val dark = isDarkSurface()
    return when (stage) {
        LogStage.CAPTURE -> if (dark) Slate700 else Slate300
        LogStage.OCR -> Slate500
        LogStage.ASR -> if (dark) Slate600 else Slate400
        LogStage.TRANSLATE -> if (dark) Slate200 else Slate800
    }
}

@Composable
private fun levelColor(level: Level, fallback: Color): Color = when (level) {
    Level.ERROR -> MaterialTheme.colorScheme.error
    Level.WARN -> HomeStatusColors.warn()
    Level.INFO -> fallback
}

private data class StatusTone(val content: Color, val container: Color)

@Composable
private fun statusTone(summary: LogTaskSummary): StatusTone = when {
    summary.level == Level.ERROR ->
        StatusTone(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.errorContainer)
    summary.level == Level.WARN -> StatusTone(HomeStatusColors.warn(), HomeStatusColors.warnContainer())
    summary.live -> StatusTone(HomeStatusColors.ok(), HomeStatusColors.okContainer())
    else -> StatusTone(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceVariant)
}

internal fun LogTaskSummary.icon(): ImageVector = when {
    task.kind == TaskKind.SPEECH ->
        if (resultKind == LogResultKind.SPEECH_TRANSLATION) Icons.Outlined.RecordVoiceOver else Icons.Outlined.Mic
    task.textOnly -> Icons.Outlined.TextFields
    task.kind == TaskKind.SCREEN -> Icons.Outlined.FitScreen
    task.kind == TaskKind.WORD_SELECT -> Icons.Outlined.CropFree
    task.kind == TaskKind.INPUT_TRANSLATE -> Icons.Outlined.Keyboard
    task.kind == TaskKind.LOOP -> Icons.Outlined.Autorenew
    else -> Icons.Outlined.Translate
}

@androidx.annotation.StringRes
internal fun taskKindLabelRes(kind: TaskKind): Int {
    val skill = when (kind) {
        TaskKind.SCREEN -> FloatingSkill.FULL_SCREEN
        TaskKind.WORD_SELECT -> FloatingSkill.WORD_SELECT
        TaskKind.INPUT_TRANSLATE -> FloatingSkill.INPUT_TRANSLATE
        TaskKind.LOOP -> FloatingSkill.LOOP
        TaskKind.SPEECH -> FloatingSkill.SPEECH
        TaskKind.PROCESS_TEXT -> return R.string.log_task_kind_process_text
    }
    return MenuItemRegistry.skillPresentation(skill).labelRes
}

@Composable
internal fun taskKindLabel(kind: TaskKind): String = stringResource(taskKindLabelRes(kind))

@Composable
private fun resultLabel(summary: LogTaskSummary): String = when (summary.resultKind) {
    LogResultKind.TRANSLATION -> stringResource(R.string.log_result_translation)
    LogResultKind.EXTRACTED_TEXT -> stringResource(R.string.log_result_extracted_text)
    LogResultKind.TRANSCRIPT -> stringResource(R.string.log_result_transcript)
    LogResultKind.SPEECH_TRANSLATION -> stringResource(R.string.log_result_speech_translation)
    LogResultKind.NONE -> taskKindLabel(summary.task.kind)
}

@Composable
private fun stageName(stage: LogStage): String = stringResource(
    when (stage) {
        LogStage.CAPTURE -> R.string.log_stage_capture
        LogStage.OCR -> R.string.log_stage_ocr
        LogStage.ASR -> R.string.log_stage_asr
        LogStage.TRANSLATE -> R.string.log_stage_translate
    }
)

@Composable
private fun TaskIcon(summary: LogTaskSummary) {
    val tone = statusTone(summary)
    Box(
        modifier = Modifier.size(30.dp).background(tone.container, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(summary.icon(), contentDescription = null, tint = tone.content, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Pill(text: String, content: Color, container: Color) {
    Box(
        modifier = Modifier
            .background(container, RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 1.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = content)
    }
}

@Composable
private fun StageTag(stage: LogStage, level: Level) {
    Box(
        modifier = Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(
            stage.tag,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = levelColor(level, MaterialTheme.colorScheme.onSurfaceVariant),
        )
    }
}

@Composable
private fun StatusDot(summary: LogTaskSummary) {
    Box(Modifier.size(7.dp).background(statusTone(summary).content.let {
        if (summary.level == Level.INFO && !summary.live) HomeStatusColors.ok() else it
    }, CircleShape))
}

@Composable
private fun ProblemLine(entry: LogRepository.Entry, maxLines: Int) {
    val color = levelColor(entry.level, MaterialTheme.colorScheme.onSurface)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(
            Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp).padding(top = 2.dp),
        )
        Text(
            entry.message,
            style = MaterialTheme.typography.bodySmall,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private val monoSmall = 10.5.sp

// ---------------------------------------------------------------------------------------------
// Waterfall
// ---------------------------------------------------------------------------------------------

/**
 * One row per pipeline step, every span drawn to the same time scale. A session's repeated work
 * (one ASR result or translation per segment) shows as ticks on the step's single row, so the
 * height never grows with session length.
 */
@Composable
internal fun LogWaterfall(summary: LogTaskSummary, large: Boolean, modifier: Modifier = Modifier) {
    val total = summary.durationMs.coerceAtLeast(1L).toFloat()
    val track = MaterialTheme.colorScheme.surfaceVariant
    val error = MaterialTheme.colorScheme.error
    val warn = HomeStatusColors.warn()
    val liveColor = HomeStatusColors.ok()
    val barHeight = if (large) 12.dp else 6.dp
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (large) 8.dp else 4.dp)) {
        summary.stages.forEachIndexed { index, timing ->
            val base = stageColor(timing.stage)
            val label = levelColor(timing.level, MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    timing.stage.tag,
                    modifier = Modifier.width(30.dp),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    color = label,
                )
                Canvas(modifier = Modifier.weight(1f).height(barHeight)) {
                    if (size.width <= 0f) return@Canvas
                    val radius = CornerRadius(size.height / 2f)
                    drawRoundRect(track, cornerRadius = radius)
                    if (summary.live && index == 0) {
                        // A running session: faint band across the elapsed time so far.
                        drawRoundRect(liveColor.copy(alpha = 0.22f), cornerRadius = radius)
                    }
                    val minWidth = 3.dp.toPx().coerceAtMost(size.width)
                    timing.spans.forEach { span ->
                        val color = when (span.level) {
                            Level.ERROR -> error
                            Level.WARN -> warn
                            Level.INFO -> base
                        }
                        val x = (span.startMs / total * size.width).coerceIn(0f, size.width - minWidth)
                        val w = ((span.endMs - span.startMs) / total * size.width)
                            .coerceAtLeast(minWidth)
                            .coerceAtMost(size.width - x)
                        drawRoundRect(color, Offset(x, 0f), Size(w, size.height), radius)
                    }
                }
                Text(
                    formatLogElapsedMs(timing.totalMs),
                    modifier = Modifier.width(if (large) 52.dp else 44.dp),
                    textAlign = TextAlign.End,
                    fontFamily = FontFamily.Monospace,
                    fontSize = monoSmall,
                    color = label,
                )
            }
        }
        if (large) {
            Row(modifier = Modifier.fillMaxWidth().padding(start = 38.dp, end = 60.dp)) {
                val axis = MaterialTheme.colorScheme.onSurfaceVariant
                Text("0", fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, color = axis)
                Spacer(Modifier.weight(1f))
                Text(formatLogDuration(summary.durationMs / 2), fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, color = axis)
                Spacer(Modifier.weight(1f))
                Text(formatLogDuration(summary.durationMs), fontFamily = FontFamily.Monospace, fontSize = 9.5.sp, color = axis)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// List card
// ---------------------------------------------------------------------------------------------

private const val CARD_SEGMENTS = 2
private const val DETAIL_ROWS_PER_ITEM = 20

/** Fixed-shape task card: result, waterfall, footer. The whole card opens the detail page. */
@Composable
internal fun LogTaskCard(summary: LogTaskSummary, onOpen: () -> Unit) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TaskIcon(summary)
                Text(
                    resultLabel(summary),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (summary.live) {
                    Pill(stringResource(R.string.log_task_live), HomeStatusColors.ok(), HomeStatusColors.okContainer())
                }
                Text(
                    timeFmt.format(Date(summary.originMs)),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            summary.firstProblem?.let { ProblemLine(it, maxLines = 2) }
            ResultPreview(summary)
            if (summary.stages.isNotEmpty()) {
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                )
                LogWaterfall(summary, large = false)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusDot(summary)
                Text(
                    formatLogDuration(summary.durationMs),
                    modifier = Modifier.weight(1f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.log_task_details),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ResultPreview(summary: LogTaskSummary) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (summary.resultKind) {
        LogResultKind.TRANSLATION -> {
            val last = summary.pairs.last()
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(last.source, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(last.translated, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (summary.pairCount > 1) {
                    Text(
                        stringResource(R.string.log_task_more_pairs_format, summary.pairCount - 1),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                    )
                }
            }
        }
        LogResultKind.EXTRACTED_TEXT -> Text(
            summary.text.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        LogResultKind.TRANSCRIPT, LogResultKind.SPEECH_TRANSLATION -> {
            val shown = summary.segments.takeLast(CARD_SEGMENTS)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                shown.forEach { segment ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            formatLogOffset(segment.atMs),
                            modifier = Modifier.width(34.dp).padding(top = 2.dp),
                            fontFamily = FontFamily.Monospace,
                            fontSize = monoSmall,
                            color = muted,
                        )
                        Text(
                            segment.translated ?: segment.source,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val more = summary.segments.size - shown.size
                if (more > 0) {
                    Text(
                        stringResource(R.string.log_task_more_segments_format, more),
                        modifier = Modifier.padding(start = 42.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                    )
                }
            }
        }
        LogResultKind.NONE -> Unit
    }
}

@Composable
internal fun LogSectionHeader(text: String) {
    Text(
        text.uppercase(Locale.getDefault()),
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        style = MaterialTheme.typography.labelSmall,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ---------------------------------------------------------------------------------------------
// Detail page
// ---------------------------------------------------------------------------------------------

internal fun LogTaskSummary.resultText(): String = when (resultKind) {
    LogResultKind.TRANSLATION -> pairs.joinToString("\n\n") { "${it.resultSource}\n${it.translated}" }
    LogResultKind.EXTRACTED_TEXT -> text.orEmpty()
    LogResultKind.TRANSCRIPT -> segments.joinToString("\n") { it.source }
    LogResultKind.SPEECH_TRANSLATION -> segments.joinToString("\n\n") { s ->
        listOfNotNull(s.source, s.translated).joinToString("\n")
    }
    LogResultKind.NONE -> ""
}

@Composable
internal fun LogTaskDetailScreen(
    summary: LogTaskSummary?,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onCopyTask: (LogTaskSummary) -> Unit,
    onShareTask: (LogTaskSummary) -> Unit,
    onCopyResult: (LogTaskSummary) -> Unit,
    loading: Boolean = false,
) {
    BackHandler { onBack() }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            summary?.let { taskKindLabel(it.task.kind) } ?: stringResource(R.string.main_logs),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        summary?.let {
                            Text(
                                timeFmt.format(Date(it.originMs)),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (summary != null) {
                        IconButton(onClick = { onCopyTask(summary) }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = stringResource(R.string.log_task_copy_task))
                        }
                        IconButton(onClick = { onShareTask(summary) }) {
                            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.log_task_share_task))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { inner ->
        if (summary == null) {
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                if (loading) androidx.compose.material3.CircularProgressIndicator()
                else Text(stringResource(R.string.log_task_missing), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "status") { StatusRow(summary) }
            item(key = "facts") { FactsCard(summary, timeFmt) }
            summary.firstProblem?.let { problem -> item(key = "problem") { ProblemLine(problem, maxLines = 4) } }
            if (summary.resultKind != LogResultKind.NONE) {
                val translation = summary.resultKind == LogResultKind.TRANSLATION
                val rows = (if (translation) summary.pairs.size else summary.segments.size).coerceAtLeast(1)
                val chunks = (rows - 1) / DETAIL_ROWS_PER_ITEM + 1
                items(chunks, key = { index -> "result-$index" }) { index ->
                    val start = index * DETAIL_ROWS_PER_ITEM
                    val end = minOf(start + DETAIL_ROWS_PER_ITEM, rows)
                    val preview = summary.copy(
                        pairs = if (translation) summary.pairs.subList(start, end) else emptyList(),
                        segments = if (summary.segments.isEmpty()) emptyList() else summary.segments.subList(start, end),
                        live = summary.live && index == chunks - 1,
                    )
                    if (index == 0) {
                        DetailSection(
                            title = resultLabel(summary),
                            count = if (summary.segments.isNotEmpty()) {
                                stringResource(R.string.log_task_segments_format, summary.segments.size)
                            } else null,
                            action = {
                                TextButton(onClick = { onCopyResult(summary) }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.log_task_copy_result))
                                }
                            },
                        ) { FullResult(preview) }
                    } else {
                        DetailPanel { FullResult(preview) }
                    }
                }
            }
            if (summary.stages.isNotEmpty()) {
                item(key = "timing") {
                    DetailSection(title = stringResource(R.string.log_task_section_timing)) {
                        LogWaterfall(summary, large = true)
                    }
                }
                if (summary.entries.size <= DETAIL_ROWS_PER_ITEM) {
                    item(key = "steps") {
                        DetailSection(title = stringResource(R.string.log_task_section_steps)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                summary.stages.forEach { StepBlock(summary, it) }
                            }
                        }
                    }
                } else {
                    item(key = "steps") {
                        Text(stringResource(R.string.log_task_section_steps), style = MaterialTheme.typography.labelSmall)
                    }
                    summary.stages.forEach { stage ->
                        val chunks = (stage.entries.size - 1) / DETAIL_ROWS_PER_ITEM + 1
                        items(chunks, key = { "steps-${stage.stage}-$it" }) { index ->
                            val start = index * DETAIL_ROWS_PER_ITEM
                            val rows = stage.entries.subList(start, minOf(start + DETAIL_ROWS_PER_ITEM, stage.entries.size))
                            DetailPanel { StepBlock(summary, stage, entries = rows, showHeading = index == 0) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(summary: LogTaskSummary) {
    val tone = statusTone(summary)
    val label = stringResource(
        when {
            summary.live -> R.string.log_task_status_running
            summary.level == Level.ERROR -> R.string.log_task_status_failed
            summary.level == Level.WARN -> R.string.log_task_status_warning
            else -> R.string.log_task_status_done
        }
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Pill(
            label,
            if (summary.level == Level.INFO && !summary.live) HomeStatusColors.ok() else tone.content,
            if (summary.level == Level.INFO && !summary.live) HomeStatusColors.okContainer() else tone.container,
        )
        Spacer(Modifier.weight(1f))
        summary.stages.forEach { StageTag(it.stage, it.level) }
    }
}

@Composable
private fun FactsCard(summary: LogTaskSummary, timeFmt: SimpleDateFormat) {
    DetailPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Fact(stringResource(R.string.log_task_fact_trigger), taskKindLabel(summary.task.kind), Modifier.weight(1f), mono = false)
            Fact(
                stringResource(R.string.log_task_fact_started),
                timeFmt.format(Date(summary.originMs)),
                Modifier.weight(1f),
                textAlign = TextAlign.Center,
            )
            Fact(
                stringResource(R.string.log_task_fact_total),
                formatLogDuration(summary.durationMs) + if (summary.live) "+" else "",
                Modifier.weight(1f),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun Fact(
    label: String,
    value: String,
    modifier: Modifier,
    mono: Boolean = true,
    textAlign: TextAlign = TextAlign.Start,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            label,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = textAlign,
        )
        Text(
            value,
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            textAlign = textAlign,
            fontFamily = if (mono) FontFamily.Monospace else null,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailPanel(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) { content() }
    }
}

@Composable
private fun DetailSection(
    title: String,
    count: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                title.uppercase(Locale.getDefault()),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 0.8.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            count?.let {
                Text(it, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            action?.invoke()
        }
        DetailPanel(content)
    }
}

@Composable
private fun FullResult(summary: LogTaskSummary) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (summary.resultKind) {
        LogResultKind.TRANSLATION -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            summary.pairs.forEach { pair ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(pair.resultSource, style = MaterialTheme.typography.bodySmall, color = muted)
                    Text(pair.translated, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        LogResultKind.EXTRACTED_TEXT -> Text(summary.text.orEmpty(), style = MaterialTheme.typography.bodyMedium)
        LogResultKind.TRANSCRIPT, LogResultKind.SPEECH_TRANSLATION -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            summary.segments.forEach { segment ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        formatLogOffset(segment.atMs),
                        modifier = Modifier.width(38.dp).padding(top = 2.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = monoSmall,
                        color = muted,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(segment.source, style = MaterialTheme.typography.bodyMedium)
                        if (summary.resultKind == LogResultKind.SPEECH_TRANSLATION) {
                            Text(
                                segment.translated ?: stringResource(R.string.log_task_not_translated),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (segment.failed) MaterialTheme.colorScheme.error else muted,
                            )
                        }
                    }
                }
            }
            if (summary.live) {
                Text(
                    stringResource(R.string.log_task_listening),
                    modifier = Modifier.padding(start = 46.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }
        LogResultKind.NONE -> Unit
    }
}

@Composable
private fun StepBlock(
    summary: LogTaskSummary,
    timing: LogStageTiming,
    entries: List<LogRepository.Entry> = timing.entries,
    showHeading: Boolean = true,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showHeading) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                timing.stage.tag,
                modifier = Modifier.width(30.dp),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = monoSmall,
                color = levelColor(timing.level, muted),
            )
            Text(stageName(timing.stage), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Text(
                formatLogElapsedMs(timing.totalMs),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = muted,
            )
        }
        entries.forEach { entry ->
            val message = entry.stageMessage()
            val preview = remember(message) { previewLogText(message, maxChars = STEP_LINE_MAX_CHARS, maxLines = 12) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    formatLogRelative(entry.timestamp - summary.originMs),
                    modifier = Modifier.width(62.dp),
                    fontFamily = FontFamily.Monospace,
                    fontSize = monoSmall,
                    color = muted,
                )
                Text(
                    preview.text + if (preview.truncated) "…" else "",
                    fontFamily = FontFamily.Monospace,
                    fontSize = monoSmall,
                    color = levelColor(entry.level, MaterialTheme.colorScheme.onSurface),
                )
            }
            entry.imagePath?.let { path -> LogEntryImage(path) }
        }
    }
}

private const val STEP_LINE_MAX_CHARS = 600
