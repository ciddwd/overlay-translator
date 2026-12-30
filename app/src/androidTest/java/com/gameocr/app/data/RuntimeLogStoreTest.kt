package com.gameocr.app.data

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gameocr.app.data.LogRepository.Category
import com.gameocr.app.data.LogRepository.Entry
import com.gameocr.app.data.LogRepository.Level
import com.gameocr.app.data.LogRepository.Task
import com.gameocr.app.data.LogRepository.TaskKind
import com.gameocr.app.ui.summarizeLogTask
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RuntimeLogStoreTest {
    @Test
    fun storesTheWholeDayAndPagesSummariesAcrossReopen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(app.cacheDir, "log-store-test-${UUID.randomUUID()}")
        check(directory.mkdirs())
        val context = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = directory
        }
        val day = LogDay.at(Instant.parse("2026-11-22T15:00:00Z").toEpochMilli(), ZoneId.of("America/New_York"))
        val last = Task(600, TaskKind.SCREEN, day.start + 600)
        val longText = "文字🙂".repeat(24_000)
        val records = (1L..260L).map { id ->
            val task = Task(id, TaskKind.SPEECH, day.start + id)
            Entry(id, day.start + id, Level.INFO, Category.SPEECH, "speech", task = task, source = "words")
        }
        val timed = listOf(
            Entry(600, day.start + 641, Level.INFO, Category.CAPTURE, "capture", elapsedMs = 20, task = last),
            Entry(601, day.start + 670, Level.INFO, Category.OCR, "OCR", elapsedMs = 28, task = last),
            Entry(602, day.start + 700, Level.WARN, Category.TRANSLATE, "translated", elapsedMs = 25,
                task = last, source = longText, translated = "translated"),
        )
        try {
            RuntimeLogStore(context).use { store ->
                store.append(LogDay(day.start - 86_400_000, day.start), listOf(
                    Entry(900, day.start - 1, Level.ERROR, Category.CAPTURE, "yesterday"),
                ))
                store.append(day, records + timed)
            }
            RuntimeLogStore(context).use { store ->
                val page = store.page(day, RuntimeLogFilter.ALL, limit = 50)
                assertEquals(261, page.total)
                assertEquals(50, page.cards.size)
                assertEquals("task-600", page.cards.first().key)
                val anchor = page.cards.last()
                store.append(day, listOf(Entry(901, day.start + 800, Level.INFO, Category.CAPTURE, "newer")))
                val secondPage = store.page(day, RuntimeLogFilter.ALL, limit = 50,
                    after = RuntimeLogCursor(anchor.lastAt, anchor.key))
                assertEquals(50, secondPage.cards.size)
                assertEquals("task-211", secondPage.cards.first().key)
                assertTrue(page.cards.none { first -> secondPage.cards.any { it.key == first.key } })
                assertTrue(page.cards.first().preview.all { (it.source?.length ?: 0) <= 600 })
                assertEquals(1, store.page(day, RuntimeLogFilter.ERRORS, limit = 50).total)
                val detail = store.readTask(day, last.id)
                assertEquals(timed, detail)
                val stageTimes = summarizeLogTask(detail, false, day.start + 700).stages
                    .associate { it.stage.tag to it.totalMs }
                assertEquals(mapOf("CAP" to 20L, "OCR" to 28L, "LLM" to 25L), stageTimes)
                assertEquals(264, store.countEntries(day, RuntimeLogFilter.ALL))
                var visited = 0
                store.visit(day, RuntimeLogFilter.ALL, key = null) {
                    assertFalse(it.message == "yesterday")
                    visited++
                    true
                }
                assertEquals(264, visited)
                val nextDay = LogDay.at(day.end, ZoneId.of("America/New_York"))
                assertTrue(store.prune(nextDay))
                assertEquals(0, store.page(nextDay, RuntimeLogFilter.ALL, limit = 50).total)
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
