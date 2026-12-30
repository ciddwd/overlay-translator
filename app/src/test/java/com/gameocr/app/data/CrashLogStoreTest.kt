package com.gameocr.app.data

import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashLogStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun reportsRemainReadableWithinOneLaunchAndExpireAtTheNextLaunch() {
        val dir = temp.newFolder()
        val trace = byteArrayOf(0, 8, 1, 18, -1)
        CrashLogStore(dir).save("exit-100-2-5", 100, "[CRASH-EXIT] CRASH_NATIVE", trace)

        val nextLaunch = CrashLogStore(dir)
        nextLaunch.expireDisplayedReports()
        val repo = LogRepository()
        val timestamp = requireNotNull(repo.restoreCrashes(nextLaunch))
        nextLaunch.acknowledgeDisplayed(timestamp)
        repeat(2) {
            val record = nextLaunch.read().single()
            assertEquals(100L, record.timestamp)
            assertEquals("[CRASH-EXIT] CRASH_NATIVE", record.message)
            assertArrayEquals(trace, File(requireNotNull(record.tracePath)).readBytes())
        }

        // A crash during the current launch remains pending for the next one.
        nextLaunch.save("200", 200, "new crash")
        val followingLaunch = CrashLogStore(dir)
        followingLaunch.expireDisplayedReports()
        assertEquals(listOf(200L), followingLaunch.read().map { it.timestamp })
        assertFalse(File(dir, "exit-100-2-5.crash").exists())
        assertFalse(File(dir, "exit-100-2-5.trace").exists())
        assertFalse(followingLaunch.shouldImportExit(100))
        assertTrue(followingLaunch.shouldImportExit(200))

        followingLaunch.acknowledgeDisplayed(200)
        val lastLaunch = CrashLogStore(dir)
        lastLaunch.expireDisplayedReports()
        assertTrue(lastLaunch.read().isEmpty())
        assertFalse(lastLaunch.shouldImportExit(200))
    }

    @Test
    fun legacyJavaReportsKeepOriginalTimestampAndAreNotConsumed() {
        val dir = temp.newFolder()
        File(dir, "1725000000000.crash").writeText("Stacktrace:\njava.lang.IllegalStateException: original")
        val store = CrashLogStore(dir)
        repeat(2) {
            val record = store.read().single()
            assertEquals(1_725_000_000_000L, record.timestamp)
            assertTrue(record.message.startsWith("[CRASH] Stacktrace:"))
        }
        assertTrue(File(dir, "1725000000000.crash").isFile)
    }

    @Test
    fun retentionKeepsFiveNewestReportsAndTheirAttachments() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        listOf(30, 10, 20, 60, 50, 40, 5).forEach { time ->
            store.save("exit-$time-1-5", time.toLong(), "crash $time", byteArrayOf(time.toByte()))
        }
        assertEquals(listOf(20L, 30L, 40L, 50L, 60L), store.read().map { it.timestamp })
        assertEquals(5, dir.listFiles()!!.count { it.extension == "crash" })
        assertEquals(5, dir.listFiles()!!.count { it.extension == "trace" })
        assertFalse(File(dir, "exit-10-1-5.trace").exists())
    }

    @Test
    fun explicitClearPersistsAndSuppressesOlderSystemExits() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        store.save("100", 100, "crash", byteArrayOf(1))
        store.acknowledgeExit(110)
        store.clear(now = 200)

        val restarted = CrashLogStore(dir)
        assertTrue(restarted.read().isEmpty())
        assertEquals(200L, restarted.exitCheckpoint())
        assertEquals(0, dir.listFiles()!!.count { it.extension in listOf("crash", "trace") })
        // Even a leftover file cannot reappear after an interrupted clear.
        File(dir, "100.crash").writeText("old crash")
        assertTrue(restarted.read().isEmpty())
        restarted.save("300", 300, "new crash")
        assertEquals(listOf(300L), restarted.read().map { it.timestamp })
    }

    @Test
    fun failedSaveDoesNotAdvanceCheckpointOrDestroyHistory() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        store.save("100", 100, "original")
        store.acknowledgeExit(100)
        // Force a portable write failure without relying on Unix permission semantics.
        File(dir, "200.crash.tmp").mkdir()
        assertThrows(IOException::class.java) { store.save("200", 200, "new") }
        val restarted = CrashLogStore(dir)
        assertEquals(100L, restarted.exitCheckpoint())
        assertEquals("[CRASH] original", restarted.read().single().message)
    }

    @Test
    fun checkpointDoesNotSkipAnotherExitWithTheSameTimestamp() {
        val store = CrashLogStore(temp.newFolder())
        store.save("exit-100-1-5", 100, "first")
        store.acknowledgeExit(100)
        assertFalse(store.shouldImportExit(99))
        assertTrue(store.shouldImportExit(100))
        store.save("exit-100-2-5", 100, "second")
        assertEquals(2, store.read().size)
        store.clear(now = 200)
        assertFalse(store.shouldImportExit(100))
        assertFalse(store.shouldImportExit(200))
        assertTrue(store.shouldImportExit(201))
    }

    @Test
    fun checkpointFailureCanBeRetriedWithoutDuplicatingOrReplacingSavedEvidence() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        File(dir, "exit-checkpoint").mkdir()
        store.save("exit-100-2-5", 100, "original", byteArrayOf(1, 2))
        assertThrows(IOException::class.java) { store.acknowledgeExit(100) }
        assertEquals(0L, CrashLogStore(dir).exitCheckpoint())
        assertTrue(File(dir, "exit-checkpoint").delete())

        val restarted = CrashLogStore(dir)
        restarted.save("exit-100-2-5", 100, "replayed", byteArrayOf(3, 4))
        restarted.acknowledgeExit(100)
        assertEquals(100L, CrashLogStore(dir).exitCheckpoint())
        assertEquals("[CRASH] original", restarted.read().single().message)
        assertArrayEquals(byteArrayOf(1, 2), File(restarted.read().single().tracePath!!).readBytes())
    }

    @Test
    fun invalidAndPartialFilesDoNotPreventLoadingGoodReports() {
        val dir = temp.newFolder()
        File(dir, "100.crash").writeText("good")
        File(dir, "200.crash").writeText("")
        File(dir, "300.crash.tmp").writeText("incomplete")
        File(dir, "400.trace").writeBytes(byteArrayOf(1))
        assertEquals(listOf("[CRASH] good"), CrashLogStore(dir).read().map { it.message })
    }

    @Test
    fun traceAndReportSizesAreBounded() {
        val dir = temp.newFolder()
        val store = CrashLogStore(dir)
        assertThrows(IllegalArgumentException::class.java) {
            store.save("100", 100, "oversized trace", ByteArray(CrashLogStore.MAX_TRACE_BYTES + 1))
        }
        assertTrue(store.read().isEmpty())
        store.save("200", 200, "x".repeat(300 * 1024))
        val message = store.read().single().message
        assertTrue(message.endsWith("<crash report truncated>"))
        assertTrue(message.length < 300 * 1024)
    }
}
