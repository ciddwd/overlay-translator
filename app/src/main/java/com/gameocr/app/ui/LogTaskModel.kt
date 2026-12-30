package com.gameocr.app.ui

import com.gameocr.app.data.LogRepository
import com.gameocr.app.data.LogRepository.Category
import com.gameocr.app.data.LogRepository.Level
import com.gameocr.app.data.LogRepository.TaskKind

/**
 * Pure grouping of [LogRepository.Entry] rows into task cards for the log screen.
 *
 * Every entry tagged with a task joins that task's card. Entries without a task (crashes, loop
 * toggles logged outside a session, service start failures) stay as standalone rows.
 */

/** Pipeline step a log entry belongs to, drawn as one waterfall row. */
internal enum class LogStage(val tag: String) {
    CAPTURE("CAP"),
    OCR("OCR"),
    ASR("ASR"),
    TRANSLATE("LLM"),
}

internal fun LogRepository.Entry.stage(): LogStage? = when (category) {
    Category.CAPTURE -> LogStage.CAPTURE
    Category.OCR -> LogStage.OCR
    Category.SPEECH -> LogStage.ASR
    Category.TRANSLATE -> LogStage.TRANSLATE
    Category.CRASH -> null
}

/** A timed piece of work, as offsets from the task origin. Entries without a duration are instants. */
internal data class LogSpan(val startMs: Long, val endMs: Long, val level: Level)

internal data class LogStageTiming(
    val stage: LogStage,
    val spans: List<LogSpan>,
    val entries: List<LogRepository.Entry>,
) {
    /** Time covered by the stage on the timeline, counting overlapping work only once. */
    val totalMs: Long = run {
        var coveredUntil = Long.MIN_VALUE
        var elapsed = 0L
        for (span in spans.sortedBy { it.startMs }) {
            val uncoveredStart = maxOf(span.startMs, coveredUntil)
            if (span.endMs > uncoveredStart) {
                elapsed += span.endMs - uncoveredStart
                coveredUntil = span.endMs
            }
        }
        elapsed
    }
    val level: Level get() = entries.maxOf { it.level }
}

internal enum class LogResultKind { TRANSLATION, EXTRACTED_TEXT, TRANSCRIPT, SPEECH_TRANSLATION, NONE }

internal data class LogTranslationPair(
    val source: String,
    val translated: String,
    val processedSource: String? = null,
) {
    val resultSource: String get() = processedSource ?: source
}

internal fun LogRepository.Entry.stageMessage(): String = if (source != null && translated != null) {
    "$source → ${translationBeforePostProcessing ?: translated}"
} else message

internal data class LogSegment(
    val atMs: Long,
    val source: String,
    val translated: String? = null,
    val failed: Boolean = false,
    val id: Long? = null,
)

internal data class LogTaskSummary(
    val task: LogRepository.Task,
    /** Chronological. */
    val entries: List<LogRepository.Entry>,
    val live: Boolean,
    /** Wall-clock start that every span offset is measured from. */
    val originMs: Long,
    val durationMs: Long,
    val stages: List<LogStageTiming>,
    val resultKind: LogResultKind,
    val pairs: List<LogTranslationPair>,
    val text: String?,
    val segments: List<LogSegment>,
    val storedLevel: Level? = null,
    val pairCount: Int = pairs.size,
) {
    val id: Long get() = task.id
    val level: Level get() = storedLevel ?: entries.maxOf { it.level }
    val firstProblem: LogRepository.Entry?
        get() = entries.firstOrNull { it.level == Level.ERROR } ?: entries.firstOrNull { it.level == Level.WARN }
    val lastTimestamp: Long get() = entries.maxOf { it.timestamp }
}

internal sealed interface LogListItem {
    val key: String
    val sortTimestamp: Long
    val level: Level

    data class Task(val summary: LogTaskSummary) : LogListItem {
        override val key = "task-${summary.id}"
        override val sortTimestamp = summary.lastTimestamp
        override val level = summary.level
    }

    data class Single(val entry: LogRepository.Entry, val messageTruncated: Boolean = false) : LogListItem {
        override val key = "entry-${entry.id}"
        override val sortTimestamp = entry.timestamp
        override val level = entry.level
    }
}

/** Groups [entries] (any order) into list items, newest activity first. */
internal fun buildLogList(
    entries: List<LogRepository.Entry>,
    activeTaskIds: Set<Long>,
    nowMs: Long,
): List<LogListItem> {
    val singles = entries.filter { it.task == null }.map { LogListItem.Single(it) }
    val tasks = entries.filter { it.task != null }
        .groupBy { it.task!!.id }
        .map { (id, group) ->
            LogListItem.Task(summarizeLogTask(group, live = id in activeTaskIds, nowMs = nowMs))
        }
    return (singles + tasks).sortedWith(
        compareByDescending<LogListItem> { it.sortTimestamp }.thenByDescending { it.key }
    )
}

internal fun summarizeLogTask(
    group: List<LogRepository.Entry>,
    live: Boolean,
    nowMs: Long,
    originOverride: Long? = null,
): LogTaskSummary {
    val entries = group.sortedWith(compareBy<LogRepository.Entry> { it.timestamp }.thenBy { it.id })
    val task = entries.first().task!!
    val origin = originOverride ?: minOf(task.startedAt, entries.minOf { it.startMs() })
    val lastEnd = entries.maxOf { it.timestamp }
    val end = if (live) maxOf(lastEnd, nowMs) else lastEnd
    val stages = entries.groupBy { it.stage() }
        .filterKeys { it != null }
        .map { (stage, items) ->
            LogStageTiming(
                stage = stage!!,
                spans = items.map { LogSpan(it.startMs() - origin, it.timestamp - origin, it.level) },
                entries = items,
            )
        }
        .sortedBy { it.stage.ordinal }

    val pairs = entries.filter { it.source != null && it.translated != null }
        .map { LogTranslationPair(it.source!!, it.translated!!, it.processedSource) }
    val recognized = entries.lastOrNull { it.source != null && it.translated == null && it.category == Category.OCR }
    var segments = emptyList<LogSegment>()
    val kind: LogResultKind
    if (task.kind == TaskKind.SPEECH) {
        segments = speechSegments(entries, origin)
        kind = when {
            segments.isEmpty() -> LogResultKind.NONE
            segments.any { it.translated != null || it.failed } -> LogResultKind.SPEECH_TRANSLATION
            else -> LogResultKind.TRANSCRIPT
        }
    } else {
        kind = when {
            pairs.isNotEmpty() -> LogResultKind.TRANSLATION
            recognized != null -> LogResultKind.EXTRACTED_TEXT
            else -> LogResultKind.NONE
        }
    }
    return LogTaskSummary(
        task = task,
        entries = entries,
        live = live,
        originMs = origin,
        durationMs = (end - origin).coerceAtLeast(0L),
        stages = stages,
        resultKind = kind,
        pairs = pairs,
        text = recognized?.source,
        segments = segments,
    )
}

/** Associate concurrent results by record identity; never assign an unidentified error to a sentence. */
private fun speechSegments(entries: List<LogRepository.Entry>, origin: Long): List<LogSegment> {
    val segments = mutableListOf<LogSegment>()
    val byId = mutableMapOf<Long, Int>()
    fun add(segment: LogSegment) {
        segment.id?.let { byId[it] = segments.size }
        segments += segment
    }
    for (e in entries) {
        val matchingId = e.segmentId?.let(byId::get) ?: -1
        when {
            e.category == Category.SPEECH && e.source != null && e.level == Level.INFO -> {
                if (matchingId >= 0) segments[matchingId] = segments[matchingId].copy(source = e.source)
                else add(LogSegment(e.timestamp - origin, e.source, id = e.segmentId))
            }
            e.category == Category.TRANSLATE && e.translated != null -> {
                // Older entries lack identity. Only attach when their source is unambiguous.
                val i = if (e.segmentId != null) matchingId else segments.indices.filter {
                    segments[it].id == null && segments[it].translated == null && segments[it].source == e.source
                }.singleOrNull() ?: -1
                if (i >= 0) segments[i] = segments[i].copy(translated = e.translated, failed = false)
                else add(LogSegment(e.timestamp - origin, e.source.orEmpty(), e.translated, id = e.segmentId))
            }
            e.category == Category.TRANSLATE && e.level == Level.ERROR -> {
                if (matchingId >= 0) segments[matchingId] = segments[matchingId].copy(failed = true)
            }
        }
    }
    return segments
}

private fun LogRepository.Entry.startMs(): Long = timestamp - (elapsedMs ?: 0L).coerceAtLeast(0L)

internal enum class LogTaskFilter { ALL, SCREEN, TEXT_ONLY, SPEECH, ERRORS }

internal fun LogListItem.matches(filter: LogTaskFilter): Boolean = when (filter) {
    LogTaskFilter.ALL -> true
    LogTaskFilter.ERRORS -> level != Level.INFO
    LogTaskFilter.SCREEN -> this is LogListItem.Task && summary.task.kind != TaskKind.SPEECH &&
        !summary.task.textOnly
    LogTaskFilter.TEXT_ONLY -> this is LogListItem.Task && summary.task.textOnly
    LogTaskFilter.SPEECH -> this is LogListItem.Task && summary.task.kind == TaskKind.SPEECH
}

/** `0:07`, `1:32`: offset of a speech segment inside its session. */
internal fun formatLogOffset(offsetMs: Long): String {
    val seconds = offsetMs.coerceAtLeast(0L) / 1_000L
    return "%d:%02d".format(java.util.Locale.US, seconds / 60, seconds % 60)
}

/** `+0.038s`: entry time relative to the task origin, as in the detail step list. */
internal fun formatLogRelative(offsetMs: Long): String {
    val safe = offsetMs.coerceAtLeast(0L)
    return if (safe < 10_000L) String.format(java.util.Locale.US, "+%.3fs", safe / 1_000.0)
    else String.format(java.util.Locale.US, "+%.1fs", safe / 1_000.0)
}

/** Task duration for cards; minutes once a session runs past a minute. */
internal fun formatLogDuration(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    return if (safe < 60_000L) formatLogElapsedMs(safe)
    else "${safe / 60_000L}m${"%02d".format(java.util.Locale.US, (safe % 60_000L) / 1_000L)}s"
}
