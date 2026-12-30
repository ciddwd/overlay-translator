package com.gameocr.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingWindowIdleTimerTest {
    @Test
    fun timeoutBehavior_tableDriven() {
        data class Case(val name: String, val steps: Fixture.() -> Unit, val closeTimes: List<Long>)

        listOf(
            Case("disabled by default", { timer.setVisible(true); advance(30_000) }, emptyList()),
            Case("closes once at the deadline", {
                show(3)
                advance(2_999)
                assertEquals(emptyList<Long>(), closes)
                advance(40_000)
            }, listOf(3_000L)),
            Case("new translation restarts the timeout", {
                show(3)
                advance(2_500)
                timer.onActivity()
                advance(5_500)
            }, listOf(5_500L)),
            Case("held touch pauses the timer until release", {
                show(3)
                advance(2_500)
                timer.setTouching(true)
                advance(9_000)
                timer.onActivity()
                advance(10_000)
                timer.setTouching(false)
                advance(13_000)
            }, listOf(13_000L)),
            Case("closing the window or disabling cancels any queued close", {
                show(3)
                advance(2_500)
                timer.setVisible(false)
                advance(3_500)
                timer.setVisible(true)
                timer.setTimeoutSeconds(0)
                advance(12_000)
            }, emptyList()),
            Case("same settings do not reset the clock", {
                show(3)
                advance(1_000)
                timer.setTimeoutSeconds(3)
                advance(3_000)
            }, listOf(3_000L)),
            Case("late translation can start a fresh visible timeout", {
                show(2)
                advance(2_000)
                advance(5_000)
                timer.setVisible(true)
                advance(7_000)
            }, listOf(2_000L, 7_000L)),
        ).forEach { case ->
            val fixture = Fixture()
            case.steps(fixture)
            assertEquals(case.name, case.closeTimes, fixture.closes)
        }
    }

    private class Fixture {
        var now = 0L
        val closes = mutableListOf<Long>()
        private val tasks = mutableMapOf<Runnable, Long>()
        val timer = FloatingWindowIdleTimer(
            schedule = { task, delay -> tasks[task] = now + delay },
            cancel = { tasks.remove(it) },
            onTimeout = { closes += now },
        )

        fun show(seconds: Int) {
            timer.setTimeoutSeconds(seconds)
            timer.setVisible(true)
        }

        fun advance(until: Long) {
            val ready = tasks.entries.singleOrNull()?.takeIf { it.value <= until }
            if (ready != null) {
                val task = ready.key
                now = ready.value
                tasks.remove(task)
                task.run()
            }
            now = until
        }
    }
}
