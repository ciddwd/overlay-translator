package com.gameocr.app.ui

import com.gameocr.app.R
import com.gameocr.app.data.FloatingSkill
import com.gameocr.app.data.LogRepository.Category
import com.gameocr.app.data.LogRepository.Entry
import com.gameocr.app.data.LogRepository.Level
import com.gameocr.app.data.LogRepository.Task
import com.gameocr.app.data.LogRepository.TaskKind
import com.gameocr.app.overlay.MenuItemRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogTaskModelTest {
    @Test
    fun taskLabelsMatchTheFloatingSkillsAndKeepSystemTextSelectionSeparate() {
        val skills = mapOf(
            TaskKind.SCREEN to FloatingSkill.FULL_SCREEN,
            TaskKind.WORD_SELECT to FloatingSkill.WORD_SELECT,
            TaskKind.INPUT_TRANSLATE to FloatingSkill.INPUT_TRANSLATE,
            TaskKind.LOOP to FloatingSkill.LOOP,
            TaskKind.SPEECH to FloatingSkill.SPEECH,
        )
        skills.forEach { (kind, skill) ->
            assertEquals(kind.name, MenuItemRegistry.skillPresentation(skill).labelRes, taskKindLabelRes(kind))
        }
        assertEquals(R.string.log_task_kind_process_text, taskKindLabelRes(TaskKind.PROCESS_TEXT))
    }

    @Test
    fun mergingLogBatchesKeepsTheUpdatedItemAndStableOrdering() {
        fun item(id: Long, timestamp: Long, message: String) = LogListItem.Single(
            Entry(id, timestamp, Level.INFO, Category.CAPTURE, message),
        )
        val updated = item(1, 200, "updated")
        val older = item(3, 100, "older")
        val sameTime = item(2, 100, "same time")

        assertEquals(
            listOf(updated, older, sameTime),
            mergeLogItems(listOf(updated, sameTime), listOf(item(1, 99, "old"), older)),
        )
    }

    @Test
    fun translationStageUsesOriginalPairAndResultUsesProcessedPair() {
        val task = Task(1, TaskKind.SCREEN, 0)
        val original = entry(task, 10, Category.TRANSLATE, source = "GET\nA GRIP", translated = "振作点")
        val processed = original.copy(processedSource = "GET A GRIP", translationBeforePostProcessing = "打起精神")

        val summary = summarizeLogTask(listOf(processed, original.copy(id = 2, timestamp = 20)), false, 20)

        assertEquals("GET\nA GRIP → 打起精神", summary.stages.single().entries.first().stageMessage())
        assertEquals("GET\nA GRIP → 振作点", summary.stages.single().entries.last().stageMessage())
        assertEquals("GET\nA GRIP", summary.pairs.first().source)
        assertEquals(listOf("GET A GRIP", "GET\nA GRIP"), summary.pairs.map { it.resultSource })
        assertEquals(listOf("振作点", "振作点"), summary.pairs.map { it.translated })
    }

    private var nextId = 0L
    private fun entry(
        task: Task?,
        at: Long,
        category: Category,
        level: Level = Level.INFO,
        elapsed: Long? = null,
        source: String? = null,
        translated: String? = null,
        message: String = "m",
        segmentId: Long? = null,
    ) = Entry(
        id = ++nextId, timestamp = at, level = level, category = category, message = message,
        elapsedMs = elapsed, source = source, translated = translated, task = task, segmentId = segmentId,
    )

    @Test
    fun screenTaskBecomesOneCardWithStagesInPipelineOrderAndOffsetsFromStart() {
        val task = Task(1, TaskKind.SCREEN, startedAt = 1_000)
        val entries = listOf(
            entry(task, 1_250, Category.TRANSLATE, elapsed = 200, source = "A", translated = "甲"),
            entry(task, 1_040, Category.CAPTURE, elapsed = 40),
            entry(task, 1_050, Category.OCR, elapsed = 10, source = "A"),
            entry(null, 900, Category.CRASH, Level.ERROR),
        )
        val items = buildLogList(entries, activeTaskIds = emptySet(), nowMs = 5_000)

        assertEquals(2, items.size)
        val summary = (items.first() as LogListItem.Task).summary
        assertEquals(listOf(LogStage.CAPTURE, LogStage.OCR, LogStage.TRANSLATE), summary.stages.map { it.stage })
        assertEquals(LogSpan(50, 250, Level.INFO), summary.stages.last().spans.single())
        assertEquals(LogSpan(0, 40, Level.INFO), summary.stages.first().spans.single())
        assertEquals(250, summary.durationMs)
        assertEquals(LogResultKind.TRANSLATION, summary.resultKind)
        assertTrue(items.last() is LogListItem.Single)
    }

    @Test
    fun translationDurationCountsOverlappingSpansOnceAndExcludesGaps() {
        val task = Task(1, TaskKind.SCREEN, startedAt = 0)
        val summary = summarizeLogTask(
            listOf(
                entry(task, 2_000, Category.TRANSLATE, elapsed = 1_000),
                entry(task, 2_100, Category.TRANSLATE, elapsed = 1_300),
                entry(task, 2_300, Category.TRANSLATE, elapsed = 600),
                entry(task, 3_500, Category.TRANSLATE, elapsed = 500),
                entry(task, 4_000, Category.TRANSLATE),
            ),
            live = false, nowMs = 0,
        )

        assertEquals(2_000L, summary.stages.single().totalMs)
    }

    @Test
    fun ocrWithoutTranslationIsExtractedText() {
        val task = Task(2, TaskKind.WORD_SELECT, 0, textOnly = true)
        val summary = summarizeLogTask(
            listOf(entry(task, 10, Category.CAPTURE), entry(task, 60, Category.OCR, elapsed = 50, source = "line 1\nline 2")),
            live = false, nowMs = 0,
        )
        assertEquals(LogResultKind.EXTRACTED_TEXT, summary.resultKind)
        assertEquals("line 1\nline 2", summary.text)
        assertTrue(LogListItem.Task(summary).matches(LogTaskFilter.TEXT_ONLY))
        assertFalse(LogListItem.Task(summary).matches(LogTaskFilter.SCREEN))
    }

    @Test
    fun speechSessionPairsTranslationsWithSegmentsAndMarksFailures() {
        val task = Task(3, TaskKind.SPEECH, 0)
        val summary = summarizeLogTask(
            listOf(
                entry(task, 1_000, Category.SPEECH, source = "one", segmentId = 10),
                entry(task, 2_000, Category.SPEECH, source = "two", segmentId = 11),
                entry(task, 2_500, Category.TRANSLATE, elapsed = 400, source = "one", translated = "一", segmentId = 10),
                entry(task, 4_000, Category.TRANSLATE, Level.ERROR, segmentId = 11),
            ),
            live = true, nowMs = 10_000,
        )
        assertEquals(LogResultKind.SPEECH_TRANSLATION, summary.resultKind)
        assertEquals(listOf("一", null), summary.segments.map { it.translated })
        assertEquals(listOf(false, true), summary.segments.map { it.failed })
        assertEquals(10_000, summary.durationMs)
        assertEquals(Level.ERROR, summary.level)
        assertTrue(LogListItem.Task(summary).matches(LogTaskFilter.ERRORS))
        assertTrue(LogListItem.Task(summary).matches(LogTaskFilter.SPEECH))
    }

    @Test
    fun transcriptOnlySessionStaysTranscript() {
        val task = Task(4, TaskKind.SPEECH, 0)
        val summary = summarizeLogTask(listOf(entry(task, 5, Category.SPEECH, source = "hi")), live = false, nowMs = 0)
        assertEquals(LogResultKind.TRANSCRIPT, summary.resultKind)
    }

    @Test
    fun screenFilterUsesIntentBeforeDuringAndAfterTranslation_tableDriven() {
        for (textOnly in listOf(false, true)) for (state in listOf("capture", "waiting", "failed", "done")) {
            val task = Task(1, TaskKind.WORD_SELECT, 0, textOnly = textOnly)
            val entries = mutableListOf(entry(task, 1, Category.CAPTURE))
            if (state != "capture") entries += entry(task, 2, Category.OCR, source = "text")
            if (state == "failed") entries += entry(task, 3, Category.TRANSLATE, Level.ERROR)
            if (state == "done" && !textOnly) entries += entry(task, 3, Category.TRANSLATE, source = "text", translated = "译文")
            val item = LogListItem.Task(summarizeLogTask(entries, live = state == "waiting", nowMs = 10))
            assertEquals("$state/$textOnly", textOnly, item.matches(LogTaskFilter.TEXT_ONLY))
            assertEquals("$state/$textOnly", !textOnly, item.matches(LogTaskFilter.SCREEN))
        }
    }

    @Test
    fun speechFailuresAttachByIdentityEvenWithIdenticalSourcesAndOutOfOrderCompletion() {
        for (sameText in listOf(false, true)) {
            val task = Task(1, TaskKind.SPEECH, 0)
            val second = if (sameText) "one" else "two"
            val summary = summarizeLogTask(listOf(
                entry(task, 1, Category.SPEECH, source = "one", segmentId = 10),
                entry(task, 2, Category.SPEECH, source = second, segmentId = 11),
                entry(task, 3, Category.TRANSLATE, Level.ERROR, segmentId = 11),
                entry(task, 4, Category.TRANSLATE, source = "one", translated = "一", segmentId = 10),
            ), live = false, nowMs = 5)
            assertEquals(listOf("one", second), summary.segments.map { it.source })
            assertEquals(listOf(false, true), summary.segments.map { it.failed })
            assertEquals(listOf("一", null), summary.segments.map { it.translated })
        }
    }

    @Test
    fun revisedProviderResultsUpdateTheirOwnSegmentAndUnknownErrorsDoNotGuess() {
        val task = Task(1, TaskKind.SPEECH, 0)
        val summary = summarizeLogTask(listOf(
            entry(task, 1, Category.SPEECH, source = "one", segmentId = 10),
            entry(task, 2, Category.TRANSLATE, Level.ERROR, segmentId = 10),
            entry(task, 3, Category.SPEECH, source = "one!", segmentId = 10),
            entry(task, 4, Category.TRANSLATE, source = "one!", translated = "一", segmentId = 10),
            entry(task, 5, Category.SPEECH, source = "two", segmentId = 11),
            entry(task, 6, Category.TRANSLATE, Level.ERROR),
            entry(task, 7, Category.TRANSLATE, Level.ERROR, segmentId = 99),
        ), live = false, nowMs = 8)
        assertEquals(listOf("one!", "two"), summary.segments.map { it.source })
        assertEquals(listOf(false, false), summary.segments.map { it.failed })
        assertEquals(listOf("一", null), summary.segments.map { it.translated })
        assertEquals(Level.ERROR, summary.level)
    }

    @Test
    fun formatsOffsetsAndDurations() {
        assertEquals("1:05", formatLogOffset(65_400))
        assertEquals("+0.038s", formatLogRelative(38))
        assertEquals("+12.5s", formatLogRelative(12_500))
        assertEquals("2m11s", formatLogDuration(131_000))
        assertEquals("1.7s", formatLogDuration(1_650))
    }
}
