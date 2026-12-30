package com.gameocr.app.ui

import com.gameocr.app.data.CrashLogStore
import com.gameocr.app.data.LogRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogCrashExportTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun restoredCrashExportsFullTextAndOriginalBinaryWithImagesDisabled() {
        val dir = temp.newFolder()
        val binary = byteArrayOf(0, 8, 1, 18, -1)
        val fullMessage = "[CRASH-EXIT] CRASH_NATIVE\n" + "native frame\n".repeat(1_000)
        CrashLogStore(dir).save("exit-100-1-5", 100, fullMessage, binary)
        val repo = LogRepository().apply { restoreCrashes(CrashLogStore(dir)) }
        val entries = repo.entries.value
        assertEquals(LogExportKind.ARCHIVE, logExportKind(entries, includeImages = false))

        val output = ByteArrayOutputStream()
        writeLogZip(output, entries.single().message, entries, includeImages = false)
        val files = readZip(output.toByteArray())
        assertEquals(fullMessage, files.getValue("screen-translator-log.txt").toString(Charsets.UTF_8))
        assertArrayEquals(binary, files.getValue("crash/exit-100-1-5.trace"))
        repeat(2) { assertEquals(fullMessage, CrashLogStore(dir).read().single().message) }
    }

    @Test
    fun exportKindCoversPlainLogsJavaCrashesAndSystemTraces() {
        val base = LogRepository.Entry(1, 100, LogRepository.Level.ERROR, LogRepository.Category.OCR, "error")
        val cases = listOf(
            Triple(listOf(base), false, LogExportKind.TEXT_FILE),
            Triple(emptyList(), false, LogExportKind.TEXT_FILE),
            Triple(listOf(base), true, LogExportKind.ARCHIVE),
            Triple(listOf(base.copy(category = LogRepository.Category.CRASH)), false, LogExportKind.TEXT_FILE),
            Triple(listOf(base.copy(crashTracePath = "/trace")), false, LogExportKind.ARCHIVE),
        )
        cases.forEach { (entries, images, expected) -> assertEquals(expected, logExportKind(entries, images)) }
    }

    @Test
    fun imageChoiceDoesNotDropCrashTraceAndOnlySelectedEntriesAreExported() {
        val image = temp.newFile("capture.png").apply { writeBytes(byteArrayOf(7)) }
        val trace = temp.newFile("native.trace").apply { writeBytes(byteArrayOf(0, 1)) }
        val entry = LogRepository.Entry(
            1, 100, LogRepository.Level.ERROR, LogRepository.Category.CRASH, "selected",
            imagePath = image.absolutePath, crashTracePath = trace.absolutePath,
        )
        for (images in listOf(false, true)) {
            val output = ByteArrayOutputStream()
            writeLogZip(output, "selected", listOf(entry, entry), images)
            val files = readZip(output.toByteArray())
            assertArrayEquals(trace.readBytes(), files.getValue("crash/native.trace"))
            assertEquals(images, files.keys.any { it.startsWith("images/") })
            assertEquals(1, files.keys.count { it.startsWith("crash/") })
        }
        val output = ByteArrayOutputStream()
        writeLogZip(output, "filtered", emptyList(), false)
        assertEquals(setOf("screen-translator-log.txt"), readZip(output.toByteArray()).keys)
    }

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                put(entry.name, zip.readBytes())
            }
        }
    }
}
