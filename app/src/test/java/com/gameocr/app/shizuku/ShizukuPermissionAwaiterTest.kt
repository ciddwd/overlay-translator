package com.gameocr.app.shizuku

import com.gameocr.app.capture.CaptureStartMode
import com.gameocr.app.ui.captureSetupMethodResult
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuPermissionAwaiterTest {
    private class PermissionDialog {
        val listeners = mutableListOf<(Int, Boolean) -> Unit>()
        val requests = mutableListOf<Int>()
        var removals = 0
        var onRequest: (Int) -> Unit = {}

        fun register(listener: (Int, Boolean) -> Unit): () -> Unit {
            listeners += listener
            return { listeners.remove(listener); removals++ }
        }

        fun request(code: Int) {
            requests += code
            onRequest(code)
        }

        fun answer(code: Int, granted: Boolean) = listeners.toList().forEach { it(code, granted) }

        suspend fun await(code: Int, timeoutMs: Long = 1_000L): Boolean =
            awaitShizukuPermissionResult(code, ::register, ::request, timeoutMs)
    }

    @Test(timeout = 5_000L)
    fun grantAndDenialReturnImmediatelyAndOnlyTheFirstMatchingResultWins() = runBlocking {
        for (granted in listOf(true, false)) {
            val dialog = PermissionDialog()
            dialog.onRequest = { code ->
                dialog.answer(code + 1, !granted)
                dialog.answer(code, granted)
                dialog.answer(code, !granted)
            }
            assertEquals(granted, dialog.await(100))
            assertEquals(listOf(100), dialog.requests)
            assertEquals(1, dialog.removals)
            assertTrue(dialog.listeners.isEmpty())
        }
    }

    @Test(timeout = 5_000L)
    fun dismissedDialogTimesOutAndSetupContinuesToTheNextAvailableMethod() = runBlocking {
        for (accessibilityEnabled in listOf(false, true)) {
            val dialog = PermissionDialog()
            val granted = dialog.await(100, timeoutMs = 20L)
            assertFalse(granted)
            assertEquals(1, dialog.removals)
            assertTrue(dialog.listeners.isEmpty())
            val setup = captureSetupMethodResult(
                preferred = null,
                rootGranted = false,
                shizukuUsable = granted,
                sdk = 34,
                accessibilityEnabled = accessibilityEnabled,
            )
            assertEquals(
                if (accessibilityEnabled) CaptureStartMode.ACCESSIBILITY else CaptureStartMode.SYSTEM,
                setup.resolved,
            )
            assertEquals("continuing setup must not request permission again", listOf(100), dialog.requests)
        }
    }

    @Test(timeout = 5_000L)
    fun expiredRequestCannotCompleteTheNextRetry() = runBlocking {
        val dialog = PermissionDialog()
        lateinit var oldCallback: (Int, Boolean) -> Unit
        dialog.onRequest = { oldCallback = dialog.listeners.single() }
        assertFalse(dialog.await(100, timeoutMs = 20L))
        dialog.onRequest = {}
        val retry = async(start = CoroutineStart.UNDISPATCHED) { dialog.await(101) }
        oldCallback(100, true)
        dialog.answer(100, true)
        assertFalse("a stale authorization result must not finish the retry", retry.isCompleted)
        dialog.answer(101, true)
        assertTrue(retry.await())
        assertEquals(listOf(100, 101), dialog.requests)
        assertEquals(2, dialog.removals)
        assertTrue(dialog.listeners.isEmpty())
    }

    @Test(timeout = 5_000L)
    fun callerCancellationCleansUpWithoutContinuingSetup() = runBlocking {
        val dialog = PermissionDialog()
        var continued = false
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            dialog.await(100)
            continued = true
        }
        val queuedCallback = dialog.listeners.single()
        pending.cancelAndJoin()
        queuedCallback(100, true)
        assertFalse(continued)
        assertTrue(pending.isCancelled)
        assertEquals(1, dialog.removals)
        assertTrue(dialog.listeners.isEmpty())
    }

    @Test(timeout = 5_000L)
    fun requestFailureReleasesTheListenerAndPreservesTheCause() = runBlocking {
        val dialog = PermissionDialog()
        val failure = IllegalStateException("service disconnected")
        dialog.onRequest = { throw failure }
        val actual = runCatching { dialog.await(100) }.exceptionOrNull()
        assertTrue(actual is IllegalStateException)
        assertEquals(failure.message, actual?.message)
        assertEquals(1, dialog.removals)
        assertTrue(dialog.listeners.isEmpty())
    }

    @Test(timeout = 5_000L)
    fun expiredDeadlineDoesNotOpenAnAuthorizationDialog() = runBlocking {
        for (timeout in listOf(0L, -1L)) {
            val dialog = PermissionDialog()
            assertFalse(dialog.await(100, timeoutMs = timeout))
            assertTrue(dialog.requests.isEmpty())
            assertTrue(dialog.listeners.isEmpty())
            assertEquals(0, dialog.removals)
        }
    }
}
