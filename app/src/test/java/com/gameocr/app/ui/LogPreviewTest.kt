package com.gameocr.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogPreviewTest {

    @Test
    fun previewLogText_tableDriven() {
        data class Case(
            val name: String,
            val text: String,
            val maxChars: Int,
            val maxLines: Int,
            val expectedText: String,
            val expectedTruncated: Boolean,
            val expectedOmittedChars: Int,
        )

        val cases = listOf(
            Case(
                name = "short text unchanged",
                text = "short log",
                maxChars = 20,
                maxLines = 3,
                expectedText = "short log",
                expectedTruncated = false,
                expectedOmittedChars = 0,
            ),
            Case(
                name = "char limit",
                text = "abcdef",
                maxChars = 3,
                maxLines = 10,
                expectedText = "abc",
                expectedTruncated = true,
                expectedOmittedChars = 3,
            ),
            Case(
                name = "line limit",
                text = "l1\nl2\nl3\nl4",
                maxChars = 100,
                maxLines = 2,
                expectedText = "l1\nl2",
                expectedTruncated = true,
                expectedOmittedChars = 6,
            ),
            Case(
                name = "trims trailing newline",
                text = "l1\nl2\n",
                maxChars = 5,
                maxLines = 10,
                expectedText = "l1\nl2",
                expectedTruncated = true,
                expectedOmittedChars = 1,
            ),
        )

        cases.forEach { case ->
            val actual = previewLogText(case.text, case.maxChars, case.maxLines)
            assertEquals(case.name, case.expectedText, actual.text)
            assertEquals(case.name, case.expectedTruncated, actual.truncated)
            assertEquals(case.name, case.expectedOmittedChars, actual.omittedChars)
        }
    }

    @Test
    fun clipboardSummaryThresholdKeepsExistingCopyBehavior() {
        data class Case(
            val name: String,
            val text: String,
            val expected: Boolean,
        )

        val cases = listOf(
            Case("small text", "a".repeat(128), false),
            Case("large crash export", "a".repeat(300 * 1024), true),
        )

        cases.forEach { case ->
            assertEquals(case.name, case.expected, shouldTruncateLogForClipboard(case.text))
        }
    }

    @Test
    fun calculateImagePreviewSampleSize_tableDriven() {
        data class Case(
            val name: String,
            val width: Int,
            val height: Int,
            val maxDimension: Int,
            val expected: Int,
        )

        val cases = listOf(
            Case("small image unchanged", width = 320, height = 240, maxDimension = 720, expected = 1),
            Case("miui gallery portrait screenshot", width = 1440, height = 3200, maxDimension = 720, expected = 4),
            Case("wide screenshot", width = 2560, height = 1080, maxDimension = 720, expected = 2),
            Case("invalid dimensions unchanged", width = 0, height = 3200, maxDimension = 720, expected = 1),
            Case("invalid max unchanged", width = 1440, height = 3200, maxDimension = 0, expected = 1),
        )

        cases.forEach { case ->
            assertEquals(
                case.name,
                case.expected,
                calculateImagePreviewSampleSize(case.width, case.height, case.maxDimension)
            )
        }
    }

    @Test
    fun zipImageEntryName_tableDriven() {
        data class Case(
            val name: String,
            val logId: Long,
            val imagePath: String,
            val expected: String,
        )

        val cases = listOf(
            Case(
                name = "android png path",
                logId = 42L,
                imagePath = "/storage/emulated/0/Android/data/app/files/capture-1.png",
                expected = "images/42-capture-1.png",
            ),
            Case(
                name = "windows style path",
                logId = 7L,
                imagePath = "C:\\tmp\\capture frame.png",
                expected = "images/7-capture-frame.png",
            ),
            Case(
                name = "unsafe file name",
                logId = 3L,
                imagePath = "/tmp/capture:miui?gallery.png",
                expected = "images/3-capture-miui-gallery.png",
            ),
            Case(
                name = "blank file name fallback",
                logId = 1L,
                imagePath = "/",
                expected = "images/1-image.png",
            ),
        )

        cases.forEach { case ->
            assertEquals(case.name, case.expected, zipImageEntryName(case.logId, case.imagePath))
        }
    }

    @Test
    fun uniqueZipEntryName_tableDriven() {
        data class Case(
            val name: String,
            val preferred: String,
            val initialUsed: Set<String>,
            val expected: String,
        )

        val cases = listOf(
            Case(
                name = "first use unchanged",
                preferred = "images/1-capture.png",
                initialUsed = emptySet(),
                expected = "images/1-capture.png",
            ),
            Case(
                name = "duplicate with extension",
                preferred = "images/1-capture.png",
                initialUsed = setOf("images/1-capture.png"),
                expected = "images/1-capture-2.png",
            ),
            Case(
                name = "duplicate without extension",
                preferred = "images/1-capture",
                initialUsed = setOf("images/1-capture", "images/1-capture-2"),
                expected = "images/1-capture-3",
            ),
        )

        cases.forEach { case ->
            val used = case.initialUsed.toMutableSet()

            assertEquals(case.name, case.expected, uniqueZipEntryName(case.preferred, used))
            assertTrue(case.name, used.contains(case.expected))
        }
    }

    @Test
    fun defaultPreviewLimits_areEnoughForCrashSummary() {
        val text = (1..120).joinToString("\n") { line -> "line-$line " + "x".repeat(30) }

        val preview = previewLogText(text)

        assertTrue(preview.truncated)
        assertTrue(preview.text.length <= 2 * 1024)
        assertTrue(preview.text.lines().size <= 80)
        assertFalse(preview.text.contains("line-120"))
    }
}
