package com.gameocr.app.data

import com.gameocr.app.data.LogRepository.Category
import com.gameocr.app.data.LogRepository.TaskKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogRepositoryTaskTest {

    @Test
    fun detachedTranslationKeepsOriginAndTaskLiveUntilResult_tableDriven() = runBlocking {
        for (failed in listOf(false, true)) withTimeout(5_000) {
            val repo = LogRepository()
            val service = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val response = CompletableDeferred<Unit>()
            lateinit var translation: Job
            try {
                repo.launchTask(service, TaskKind.SCREEN) {
                    repo.info(Category.OCR, "recognized", source = "page")
                    translation = repo.launchInCurrentTask(service) {
                        response.await()
                        if (failed) repo.error(Category.TRANSLATE, "network failed")
                        else repo.pair(Category.TRANSLATE, "page", "translated")
                    }
                }.join()
                val owner = repo.entries.value.single().task!!
                assertEquals(setOf(owner.id), repo.activeTaskIds.value)
                // Another trigger must not steal the in-flight translation.
                repo.withTask(TaskKind.WORD_SELECT, textOnly = true) { repo.info(Category.OCR, "other") }
                response.complete(Unit)
                translation.join()
                val result = repo.entries.value.single { it.category == Category.TRANSLATE }
                assertEquals(owner, result.task)
                assertTrue(repo.activeTaskIds.value.isEmpty())
            } finally { service.cancel() }
        }
    }

    @Test
    fun lazyContinuationCancelledBeforeStartReleasesItsOwner() = runBlocking {
        val repo = LogRepository()
        val service = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        lateinit var child: Job
        try {
            repo.withTask(TaskKind.SCREEN) {
                child = repo.launchInCurrentTask(service, start = CoroutineStart.LAZY) { error("must not start") }
            }
            assertEquals(1, repo.activeTaskIds.value.size)
            child.cancel()
            child.join()
            assertTrue(repo.activeTaskIds.value.isEmpty())
        } finally { service.cancel() }
    }

    @Test
    fun severalContinuationsKeepSessionAliveAndRetainOriginalSessionAfterRestart() = runBlocking {
        val repo = LogRepository()
        val service = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val original = repo.beginSession(TaskKind.LOOP)
            val first = repo.launchInCurrentTask(service, start = CoroutineStart.LAZY) { repo.info(Category.OCR, "old") }
            val second = repo.launchInCurrentTask(service, start = CoroutineStart.LAZY) { error("cancelled") }
            repo.endSession(TaskKind.LOOP)
            val next = repo.beginSession(TaskKind.LOOP)
            first.start()
            first.join()
            assertEquals(original, repo.entries.value.single().task)
            assertEquals(setOf(original.id, next.id), repo.activeTaskIds.value)
            second.cancel()
            second.join()
            assertEquals(setOf(next.id), repo.activeTaskIds.value)
            repo.endSession(TaskKind.LOOP)
            assertTrue(repo.activeTaskIds.value.isEmpty())
        } finally { service.cancel() }
    }

    @Test
    fun continuationInCancelledScopeDoesNotLeakActiveTask() = runBlocking {
        val repo = LogRepository()
        val service = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        service.cancel()
        repo.withTask(TaskKind.SCREEN) {
            repo.launchInCurrentTask(service) { error("must not start") }.join()
        }
        assertTrue(repo.activeTaskIds.value.isEmpty())
    }

    @Test
    fun entriesLoggedInsideATaskShareItAcrossDispatchers() = runBlocking {
        val repo = LogRepository()
        repo.withTask(TaskKind.SCREEN) {
            repo.info(Category.CAPTURE, "frame")
            withContext(Dispatchers.Default) { repo.info(Category.OCR, "blocks=3", source = "こんにちは") }
            repo.pair(Category.TRANSLATE, "こんにちは", "你好")
        }
        repo.info(Category.CAPTURE, "after")

        val (inside, outside) = repo.entries.value.partition { it.message != "after" }
        assertEquals(1, inside.map { it.task }.distinct().size)
        assertEquals(TaskKind.SCREEN, inside.first().task!!.kind)
        assertEquals("こんにちは", inside.single { it.category == Category.OCR }.source)
        assertNull(outside.single().task)
        assertTrue(repo.activeTaskIds.value.isEmpty())
    }

    @Test
    fun nestedTaskKeepsTheOuterTrigger() = runBlocking {
        val repo = LogRepository()
        repo.withTask(TaskKind.WORD_SELECT) {
            repo.info(Category.OCR, "outer")
            repo.withTask(TaskKind.SCREEN) { repo.info(Category.OCR, "inner") }
        }
        assertEquals(1, repo.entries.value.map { it.task!!.id }.distinct().size)
        assertEquals(TaskKind.WORD_SELECT, repo.entries.value.last().task!!.kind)
    }

    @Test
    fun sessionsClaimUntaggedEntriesByCategoryUntilEnded() = runBlocking {
        val repo = LogRepository()
        val speech = repo.beginSession(TaskKind.SPEECH)
        val loop = repo.beginSession(TaskKind.LOOP)
        assertEquals(setOf(speech.id, loop.id), repo.activeTaskIds.value)
        assertEquals(speech, repo.beginSession(TaskKind.SPEECH))

        repo.info(Category.SPEECH, "asr", source = "hello")
        repo.info(Category.OCR, "loop frame")
        repo.withTask(TaskKind.SCREEN) { repo.info(Category.OCR, "manual") }
        repo.endSession(TaskKind.SPEECH)
        repo.endSession(TaskKind.LOOP)
        repo.info(Category.SPEECH, "late")
        repo.error(Category.CRASH, "crash")

        val byMessage = repo.entries.value.associateBy { it.message }
        assertEquals(speech, byMessage.getValue("asr").task)
        assertEquals(loop, byMessage.getValue("loop frame").task)
        assertNotEquals(loop, byMessage.getValue("manual").task)
        assertNull(byMessage.getValue("late").task)
        assertNull(byMessage.getValue("crash").task)
        assertTrue(repo.activeTaskIds.value.isEmpty())
    }

    @Test
    fun explicitTaskWinsOverSessionFallback() {
        val repo = LogRepository()
        val first = repo.beginSession(TaskKind.SPEECH)
        repo.endSession(TaskKind.SPEECH)
        repo.beginSession(TaskKind.SPEECH)
        repo.pair(Category.TRANSLATE, "a", "b", task = first)
        assertEquals(first, repo.entries.value.single().task)
    }
}
