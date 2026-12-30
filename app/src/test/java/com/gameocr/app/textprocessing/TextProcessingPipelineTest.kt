package com.gameocr.app.textprocessing

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextProcessingPipelineTest {
    /** Interprets scripts as tiny commands so tests stay independent of the native runtime. */
    private val fakeLua = LuaScriptRunner { script, input ->
        when {
            script == "upper" -> LuaRunResult.Success(input.uppercase())
            script.startsWith("append:") -> LuaRunResult.Success(input + script.removePrefix("append:"))
            script == "syntax" -> LuaRunResult.Failure(LuaFailureKind.SYNTAX, "script:1: unexpected symbol")
            script == "nil" -> LuaRunResult.Failure(LuaFailureKind.BAD_RETURN, "nil")
            script == "timeout" -> LuaRunResult.Failure(LuaFailureKind.TIMEOUT)
            script == "throw" -> throw IllegalStateException("boom")
            else -> LuaRunResult.Failure(LuaFailureKind.MISSING_PROCESS)
        }
    }

    private val pipeline = TextProcessingPipeline(fakeLua)

    private fun replace(find: String, to: String, enabled: Boolean = true) =
        TextProcessingAction.StringReplacement(
            name = "r:$find",
            enabled = enabled,
            rules = listOf(ReplacementRule(find = find, replacement = to)),
        )

    private fun lua(script: String, enabled: Boolean = true) =
        TextProcessingAction.LuaScript(name = "lua:$script", enabled = enabled, script = script)

    @Test
    fun process_tableDriven_runsEnabledActionsTopToBottomAndKeepsInputOnFailure() {
        data class Case(
            val name: String,
            val stage: TextProcessingStageConfig,
            val input: String,
            val expected: String,
            val failures: Int = 0,
        )
        val cases = listOf(
            Case("no actions", TextProcessingStageConfig(), "abc", "abc"),
            Case("stage off ignores actions", TextProcessingStageConfig(false, listOf(lua("upper"))), "abc", "abc"),
            Case("disabled action skipped", TextProcessingStageConfig(true, listOf(lua("upper", enabled = false))), "abc", "abc"),
            Case(
                "output of one action feeds the next",
                TextProcessingStageConfig(true, listOf(replace("a", "b"), lua("upper"), lua("append:!"))),
                "aa",
                "BB!",
            ),
            Case(
                "order matters",
                TextProcessingStageConfig(true, listOf(lua("upper"), replace("a", "b"))),
                "aa",
                "AA",
            ),
            Case(
                "syntax error keeps the text from before that action; later actions run",
                TextProcessingStageConfig(true, listOf(replace("a", "b"), lua("syntax"), lua("append:!"))),
                "a",
                "b!",
                failures = 1,
            ),
            Case(
                "non-string return keeps input",
                TextProcessingStageConfig(true, listOf(lua("nil"), lua("upper"))),
                "x",
                "X",
                failures = 1,
            ),
            Case(
                "timeout keeps input",
                TextProcessingStageConfig(true, listOf(lua("timeout"))),
                "x",
                "x",
                failures = 1,
            ),
            Case(
                "runner crash keeps input",
                TextProcessingStageConfig(true, listOf(lua("throw"), lua("append:?"))),
                "x",
                "x?",
                failures = 1,
            ),
            Case(
                "every action failing still returns the original text",
                TextProcessingStageConfig(true, listOf(lua("syntax"), lua("nil"), lua("missing"))),
                "orig",
                "orig",
                failures = 3,
            ),
            Case(
                "replacement action with only invalid rules is a no-op",
                TextProcessingStageConfig(
                    true,
                    listOf(TextProcessingAction.StringReplacement(rules = listOf(ReplacementRule(find = "")))),
                ),
                "x",
                "x",
            ),
        )
        cases.forEach { case ->
            val outcome = pipeline.process(CompiledStage.of(case.stage), case.input)
            assertEquals(case.name, case.expected, outcome.text)
            assertEquals(case.name, case.failures, outcome.failures.size)
        }
    }

    @Test
    fun failures_identifyTheFailingAction() {
        val bad = lua("syntax")
        val outcome = pipeline.process(
            CompiledStage.of(TextProcessingStageConfig(true, listOf(lua("upper"), bad))),
            "a",
        )
        assertEquals(bad.id, outcome.failures.single().actionId)
        val reason = outcome.failures.single().reason as ActionFailureReason.Lua
        assertEquals(LuaFailureKind.SYNTAX, reason.failure.kind)
    }

    @Test
    fun watchdog_slowActionTimesOutAndTranslationContinuesWithInput() {
        val release = CountDownLatch(1)
        val slow = TextProcessingPipeline(
            luaRunner = { _, input ->
                release.await(5, TimeUnit.SECONDS)
                LuaRunResult.Success("late $input")
            },
            luaBudgetMs = 100,
        )
        val startedAt = System.nanoTime()
        val outcome = slow.process(
            CompiledStage.of(TextProcessingStageConfig(true, listOf(lua("anything")))),
            "keep",
        )
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        release.countDown()
        assertEquals("keep", outcome.text)
        val reason = outcome.failures.single().reason as ActionFailureReason.Lua
        assertEquals(LuaFailureKind.TIMEOUT, reason.failure.kind)
        assertTrue("waited ${elapsedMs}ms", elapsedMs < 2_000)
    }

    @Test
    fun watchdog_tableDriven_outcomes() {
        val watchdog = ActionWatchdog(maxWorkers = 1)
        assertEquals(WatchdogOutcome.Completed(3), watchdog.run(1_000) { 1 + 2 })
        val crashed = watchdog.run(1_000) { error("bad") }
        assertTrue(crashed is WatchdogOutcome.Crashed)
        // Like ICU regex or a native call, this worker ignores the interrupt sent on timeout.
        val released = AtomicBoolean(false)
        assertEquals(WatchdogOutcome.TimedOut, watchdog.run(50) { while (!released.get()) Thread.onSpinWait() })
        // The abandoned worker still occupies the only worker slot. The queued action
        // times out without executing, and is removed so it cannot delay later actions.
        val queuedRan = AtomicBoolean(false)
        assertEquals(WatchdogOutcome.TimedOut, watchdog.run(50) { queuedRan.set(true) })
        released.set(true)
        assertEquals(WatchdogOutcome.Completed(1), watchdog.run(1_000) { 1 })
        assertTrue(!queuedRan.get())
    }

    @Test
    fun listEdits_tableDriven() {
        val items = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), TextProcessingListEdits.move(items, 0, 1))
        assertEquals(listOf("a", "c", "b"), TextProcessingListEdits.move(items, 2, 1))
        assertEquals(listOf("b", "c", "a"), TextProcessingListEdits.move(items, 0, 2))
        assertEquals(items, TextProcessingListEdits.move(items, 0, -1))
        assertEquals(items, TextProcessingListEdits.move(items, 2, 3))
        assertEquals(items, TextProcessingListEdits.move(items, 1, 1))
        assertEquals(emptyList<String>(), TextProcessingListEdits.move(emptyList<String>(), 0, 0))

        val a = lua("upper")
        val b = lua("append:x")
        assertEquals(listOf(a, b), TextProcessingListEdits.upsert(listOf(a), b))
        val renamed = a.copy(name = "renamed")
        assertEquals(listOf(renamed, b), TextProcessingListEdits.upsert(listOf(a, b), renamed))
    }

    @Test
    fun luaErrorLocation_tableDriven() {
        assertEquals(3, LuaErrorLocation.lineOf("script:3: attempt to call a nil value"))
        assertEquals(12, LuaErrorLocation.lineOf("script:12: 'end' expected"))
        assertEquals(null, LuaErrorLocation.lineOf("timeout"))
        assertEquals(null, LuaErrorLocation.lineOf(""))
    }

    @Test
    fun nativeDecode_tableDriven() {
        fun raw(status: Int, output: String? = null, message: String = "", printed: String = "") =
            arrayOf(byteArrayOf(status.toByte()), output?.toByteArray(), message.toByteArray(), printed.toByteArray())
        assertEquals(LuaRunResult.Success("ok", "p\n"), NativeLuaScriptRunner.decode(raw(0, "ok", printed = "p\n")))
        assertEquals(LuaRunResult.Success(""), NativeLuaScriptRunner.decode(raw(0, null)))
        assertEquals(LuaFailureKind.SYNTAX, (NativeLuaScriptRunner.decode(raw(1, message = "m")) as LuaRunResult.Failure).kind)
        assertEquals("number", (NativeLuaScriptRunner.decode(raw(5, message = "number")) as LuaRunResult.Failure).detail)
        assertEquals(LuaFailureKind.UNAVAILABLE, (NativeLuaScriptRunner.decode(null) as LuaRunResult.Failure).kind)
        assertEquals(LuaFailureKind.UNAVAILABLE, (NativeLuaScriptRunner.decode(raw(99)) as LuaRunResult.Failure).kind)
        val tooLong = "x".repeat(LuaLimits.MAX_OUTPUT_CHARS + 1)
        assertEquals(LuaFailureKind.OUTPUT_TOO_LONG, (NativeLuaScriptRunner.decode(raw(0, tooLong)) as LuaRunResult.Failure).kind)
        // Invalid UTF-8 from a script never throws; it decodes with replacement characters.
        val invalid = arrayOf<ByteArray?>(byteArrayOf(0), byteArrayOf(0xC3.toByte()), ByteArray(0), ByteArray(0))
        assertTrue(NativeLuaScriptRunner.decode(invalid) is LuaRunResult.Success)
    }
}
