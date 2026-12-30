package com.gameocr.app.ui

import java.io.File
import java.time.Instant
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogTextExportTest {
    @get:Rule val temp = TemporaryFolder()
    private val exportedAt = Date.from(Instant.parse("2026-10-31T18:30:25Z"))

    @Test fun nameUsesVersionAndDeviceLocalTime() {
        for ((zone, timestamp) in listOf(
            "America/New_York" to "20261031_143025",
            "Asia/Shanghai" to "20261101_023025",
            "UTC" to "20261031_183025",
        )) {
            val directory = temp.newFolder()
            val file = writeLogTextFile(directory, "log", "0.4.8", exportedAt, TimeZone.getTimeZone(zone))
            assertEquals("ScreenTranslator_Log_v0.4.8_$timestamp.txt", file.name)
        }
    }

    @Test fun utf8AttachmentContainsFullContentForEverySize() {
        val texts = listOf("", "屏译\n原文：こんにちは\n译文：你好😀", "长日志\n".repeat(100_000))
        texts.forEach { text ->
            val file = writeLogTextFile(temp.newFolder(), text, "0.4.8", exportedAt)
            assertArrayEquals(text.toByteArray(Charsets.UTF_8), file.readBytes())
        }
    }

    @Test fun sameSecondExportsAppendSuffixAndDoNotOverwrite() {
        val directory = temp.newFolder()
        val files = (1..3).map {
            writeLogTextFile(directory, "log $it", "0.4.8", exportedAt, TimeZone.getTimeZone("UTC"))
        }
        val stem = "ScreenTranslator_Log_v0.4.8_20261031_183025"
        assertEquals(listOf("$stem.txt", "${stem}_2.txt", "${stem}_3.txt"), files.map { it.name })
        assertEquals(listOf("log 1", "log 2", "log 3"), files.map { it.readText() })
    }

    @Test fun simultaneousSharesKeepTheirOwnContent() {
        val directory = temp.newFolder()
        val pool = Executors.newFixedThreadPool(4)
        try {
            val files = pool.invokeAll((1..8).map { index -> Callable {
                writeLogTextFile(directory, "log $index", "0.4.8", exportedAt) to "log $index"
            } }).map { it.get() }
            assertEquals(8, files.map { it.first.name }.distinct().size)
            files.forEach { (file, text) -> assertEquals(text, file.readText()) }
        } finally { pool.shutdownNow() }
    }

    @Test fun invalidExportDirectoryReportsFailureWithoutReplacingExistingFile() {
        val existing = temp.newFile().apply { writeText("keep") }
        assertThrows(IllegalStateException::class.java) {
            writeLogTextFile(existing, "log", "0.4.8", exportedAt)
        }
        assertEquals("keep", existing.readText())
    }
}
