package com.gameocr.app.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun coordinateDiagnosticsKeepTheirTaskAfterLayoutAndBypassVerboseFiltering() = runBlocking {
        for (kind in listOf(null, LogRepository.TaskKind.SCREEN, LogRepository.TaskKind.WORD_SELECT)) {
            val repo = LogRepository().apply { verboseEnabled = false }
            val report = if (kind == null) {
                repo.coordinateDiagnosticReporter()
            } else {
                repo.withTask(kind) { repo.coordinateDiagnosticReporter() }
            }
            report("CoordinateDiag overlay laidOut=1080x2376")

            val entry = repo.entries.value.single()
            assertEquals(kind, entry.task?.kind)
            assertEquals(LogRepository.Category.CAPTURE, entry.category)
            assertEquals("CoordinateDiag overlay laidOut=1080x2376", entry.message)
            assertNull(entry.source)
        }
    }

    @Test
    fun crashHistorySurvivesLogTrafficAndRepeatedProcessRestores() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        store.save("100", 100, "java.lang.IllegalStateException: original stack")
        val repo = LogRepository()
        repo.restoreCrashes(store)
        val originalId = repo.entries.value.single().id
        repeat(250) { repo.info(LogRepository.Category.OCR, "temporary result $it") }
        repo.restoreCrashes(store)
        assertEquals(251, repo.entries.value.size)
        assertEquals(originalId, repo.entries.value.single { it.crashKey != null }.id)

        repeat(3) {
            val restarted = LogRepository()
            restarted.restoreCrashes(CrashLogStore(dir))
            assertEquals("[CRASH] java.lang.IllegalStateException: original stack", restarted.entries.value.single().message)
        }
    }

    @Test
    fun clearRemovesDurableHistoryAsWellAsTransientEntries() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        store.save("100", 100, "old crash")
        val repo = LogRepository()
        repo.restoreCrashes(store)
        repo.info(LogRepository.Category.OCR, "result")
        repo.clear()
        assertTrue(repo.entries.value.isEmpty())
        val restarted = LogRepository()
        restarted.restoreCrashes(CrashLogStore(dir))
        assertTrue(restarted.entries.value.isEmpty())
    }

    @Test
    fun failedDurableClearLeavesVisibleHistoryIntact() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        store.save("100", 100, "keep me")
        val repo = LogRepository()
        repo.restoreCrashes(store)
        val before = repo.entries.value
        java.io.File(dir, "cleared-at.tmp").mkdir()
        repo.clear()
        assertEquals(before, repo.entries.value)
        assertEquals("[CRASH] keep me", CrashLogStore(dir).read().single().message)
    }

    @Test
    fun releaseAndDebug_tableDriven_keepOcrTranslationTimingsAndFailureDetails() {
        for (debug in listOf(false, true)) {
            for (developerOptions in listOf(false, true)) {
                val label = "debug=$debug developerOptions=$developerOptions"
                val repo = LogRepository().apply {
                    verboseEnabled = RuntimeLogPolicy.verboseEnabled(debug, developerOptions)
                    configureVerbose(developerOptions)
                }
                repo.info(LogRepository.Category.OCR, "recognized source", elapsedMs = 25L)
                repo.pair(LogRepository.Category.TRANSLATE, "source", "translation", elapsedMs = 80L)
                repo.warn(LogRepository.Category.OCR, "low confidence")
                repo.error(LogRepository.Category.TRANSLATE, "request failed", IllegalStateException("HTTP 429"))

                val entries = repo.entries.value
                assertEquals(label, 4, entries.size)
                assertEquals(label, "recognized source", entries[0].message)
                assertEquals(label, 25L, entries[0].elapsedMs)
                assertEquals(label, "source", entries[1].source)
                assertEquals(label, "translation", entries[1].translated)
                assertEquals(label, 80L, entries[1].elapsedMs)
                assertEquals(label, LogRepository.Level.WARN, entries[2].level)
                assertEquals(label, "request failed: IllegalStateException: HTTP 429", entries[3].message)
            }
        }
    }

    @Test
    fun verbosePolicy_tableDriven_keepsInAppLogsForEveryBuildType() {
        data class Case(
            val name: String,
            val debugBuild: Boolean,
            val developerOptions: Boolean,
            val expected: Boolean,
        )

        listOf(
            Case("normal release", debugBuild = false, developerOptions = false, expected = true),
            Case("release developer diagnostics", debugBuild = false, developerOptions = true, expected = true),
            Case("debug default", debugBuild = true, developerOptions = false, expected = true),
            Case("debug developer diagnostics", debugBuild = true, developerOptions = true, expected = true),
        ).forEach { case ->
            assertEquals(
                case.name,
                case.expected,
                RuntimeLogPolicy.verboseEnabled(case.debugBuild, case.developerOptions),
            )
        }
    }

    @Test
    fun disabledVerboseLogging_dropsInfoAndPairs_butKeepsWarningsAndErrors() {
        val repo = LogRepository().apply { verboseEnabled = false }

        repo.info(LogRepository.Category.OCR, "normal result")
        repo.pair(LogRepository.Category.TRANSLATE, "source", "translation")
        repo.warn(LogRepository.Category.OCR, "warning")
        repo.error(LogRepository.Category.TRANSLATE, "failure")

        assertEquals(listOf(LogRepository.Level.WARN, LogRepository.Level.ERROR), repo.entries.value.map { it.level })
    }

    @Test
    fun entries_preserveOptionalElapsedTime() {
        val repo = LogRepository()

        repo.info(LogRepository.Category.OCR, "done", elapsedMs = 842L)
        repo.warn(LogRepository.Category.OCR, "low confidence", elapsedMs = 1_250L)
        repo.error(LogRepository.Category.OCR, "failed", RuntimeException("boom"), elapsedMs = 77L)
        repo.pair(LogRepository.Category.TRANSLATE, "src", "dst", elapsedMs = 2_000L)
        repo.info(LogRepository.Category.CAPTURE, "plain")

        val entries = repo.entries.value
        assertEquals(842L, entries[0].elapsedMs)
        assertEquals(1_250L, entries[1].elapsedMs)
        assertEquals(77L, entries[2].elapsedMs)
        assertEquals(2_000L, entries[3].elapsedMs)
        assertNull(entries[4].elapsedMs)
    }

    @Test
    fun entries_preserveOptionalImagePath_tableDriven() {
        data class Case(
            val name: String,
            val write: (LogRepository) -> Unit,
            val expectedImagePath: String?,
        )

        val cases = listOf(
            Case(
                name = "info capture image",
                write = { repo ->
                    repo.info(
                        LogRepository.Category.CAPTURE,
                        "frame dumped",
                        imagePath = "/tmp/capture.png"
                    )
                },
                expectedImagePath = "/tmp/capture.png",
            ),
            Case(
                name = "warn capture image",
                write = { repo ->
                    repo.warn(
                        LogRepository.Category.CAPTURE,
                        "frame suspicious",
                        imagePath = "/tmp/suspicious.png"
                    )
                },
                expectedImagePath = "/tmp/suspicious.png",
            ),
            Case(
                name = "plain text log",
                write = { repo -> repo.info(LogRepository.Category.OCR, "done") },
                expectedImagePath = null,
            ),
        )

        cases.forEach { case ->
            val repo = LogRepository()
            case.write(repo)

            assertEquals(case.name, case.expectedImagePath, repo.entries.value.single().imagePath)
        }
    }

    @Test
    fun entries_preserveExplicitHistoricalTimestamp() {
        val repo = LogRepository()

        repo.error(
            category = LogRepository.Category.CRASH,
            message = "historical crash",
            timestamp = 1_725_000_000_000L,
        )

        val entry = repo.entries.value.single()
        assertEquals(LogRepository.Category.CRASH, entry.category)
        assertEquals(1_725_000_000_000L, entry.timestamp)
    }
}
