package com.gameocr.app.translate

import com.gameocr.app.data.Settings
import com.gameocr.app.data.TranslationContextMode
import com.gameocr.app.textprocessing.BuiltinEncoding
import com.gameocr.app.textprocessing.ActionWatchdog
import com.gameocr.app.textprocessing.LuaFailureKind
import com.gameocr.app.textprocessing.LuaRunResult
import com.gameocr.app.textprocessing.LuaScriptRunner
import com.gameocr.app.textprocessing.ReplacementRule
import com.gameocr.app.textprocessing.TextProcessingAction
import com.gameocr.app.textprocessing.TextProcessingConfig
import com.gameocr.app.textprocessing.TextProcessingDiagnostics
import com.gameocr.app.textprocessing.TextProcessingPipeline
import com.gameocr.app.textprocessing.TextProcessingStageConfig
import com.gameocr.app.textprocessing.TextProcessor
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Acceptance tests for where processing sits in translation: pre-processed text reaches the
 * engine, post-processed text is what callers display, the stages toggle independently, and a
 * failing script never stops a translation.
 */
class TranslationTextProcessingStepsTest {
    private val fakeLua = LuaScriptRunner { script, input ->
        when (script) {
            "fail" -> LuaRunResult.Failure(LuaFailureKind.RUNTIME, "script:1: boom")
            "bracket" -> LuaRunResult.Success("[$input]")
            else -> LuaRunResult.Failure(LuaFailureKind.MISSING_PROCESS)
        }
    }
    private val diagnostics = TextProcessingDiagnostics()

    private val preAction = TextProcessingAction.StringReplacement(
        name = "timestamps",
        rules = listOf(ReplacementRule(find = "(?m)^[ \\t]*\\d{1,2}:\\d{2}[ \\t]*$\\n?", regex = true)),
    )
    private val postAction = TextProcessingAction.StringReplacement(
        name = "cooldown",
        rules = listOf(ReplacementRule(find = "技能冷却", replacement = "冷却时间")),
    )

    @Test
    fun singleTranslationRecordsTextOnBothSidesOfUserActions() = runBlocking {
        val trace = TranslationProcessingTrace()
        val output = withContext(trace) {
            TranslationTextProcessingSteps.translateSingle(
                source = "12:30\n技能说明",
                snapshot = processor(config(true, true)).snapshot(),
                normalize = { it },
                passthrough = { false },
            ) { input ->
                assertEquals("技能说明", input)
                "技能冷却"
            }
        }

        assertEquals("技能说明", trace.source())
        assertEquals("技能冷却", trace.output())
        assertEquals("冷却时间", output)
    }

    @Test
    fun batchTraceUsesFirstEmittedOutputAndMapsFinalOnlyItems() = runBlocking {
        val trace = TranslationProcessingTrace()
        withContext(trace) {
            val dispatcher = PostProcessedBatchUpdates(this, processor(config(false, true)).snapshot()) { }
            dispatcher.dispatch(BatchTranslationUpdate(4, "技能冷却"))
            dispatcher.close()
            dispatcher.finish(listOf("最终文本", "技能冷却")) { index -> index + 4 }
        }
        assertEquals("技能冷却", trace.output(4))
        assertEquals("技能冷却", trace.output(5))

        val retry = trace.retryItem(4)
        trace.recordBatchOutput(4, "过时结果")
        retry.recordOutput("重试结果")
        assertEquals("重试结果", trace.output(4))
        assertEquals("技能冷却", trace.output(5))
    }

    @Test
    fun editedEncoderRunsOnceInOrderAndReplacesLegacyFlags() = runBlocking {
        val encoder = BuiltinEncoding.BASE64.action("renamed", true).copy(script = "bracket")
        val suffix = TextProcessingAction.StringReplacement(rules = listOf(ReplacementRule(find = "]", replacement = "!]")))
        val actions = listOf(preAction, encoder, suffix)
        val processor = processor(config(true, false, actions))
        val settings = Settings(openAiRequestOptions = com.gameocr.app.data.OpenAiRequestOptions(encodeUserTextUnicode = true))
        val snapshot = processor.snapshot()
        val input = snapshot.preProcess("12:30\nabc")
        val options = snapshot.requestSettings(settings).openAiRequestOptions
        assertEquals("[abc!]", OpenAiRequestPolicy.encodeUserText(input, options))
        assertTrue(OpenAiRequestPolicy.sourceEncodingProtocol(options)!!.contains("Base64"))
        val payload = StructuredBatchPromptPolicy.buildUserPayload(StructuredBatchAttempt(listOf(input), listOf(0)), options)
        assertTrue(payload.contains("\"source\":\"[abc!]\""))
        for (off in listOf(processor.snapshot(false), processor(config(false, false, actions)).snapshot(),
            processor(config(true, false, emptyList())).snapshot())) {
            val plain = off.requestSettings(settings).openAiRequestOptions
            assertEquals(null, OpenAiRequestPolicy.sourceEncodingProtocol(plain))
            assertEquals("abc", OpenAiRequestPolicy.encodeUserText("abc", plain))
        }
    }

    private fun processor(config: TextProcessingConfig) =
        TextProcessor(MutableStateFlow(config), TextProcessingPipeline(fakeLua), diagnostics)

    private fun config(preOn: Boolean, postOn: Boolean, pre: List<TextProcessingAction> = listOf(preAction), post: List<TextProcessingAction> = listOf(postAction)) =
        TextProcessingConfig(
            preTranslation = TextProcessingStageConfig(enabled = preOn, actions = pre),
            postTranslation = TextProcessingStageConfig(enabled = postOn, actions = post),
        )

    /** Mirrors RoutingTranslator.translate: records what the engine receives. */
    private fun translate(config: TextProcessingConfig, source: String, engineOutput: (String) -> String?): Pair<String?, List<String>> =
        runBlocking {
            val received = mutableListOf<String>()
            val result = TranslationTextProcessingSteps.translateSingle(
                source = source,
                snapshot = processor(config).snapshot(),
                normalize = { it },
                passthrough = ::shouldPassthroughNumericTranslation,
            ) { input ->
                received += input
                engineOutput(input)
            }
            result to received
        }

    @Test
    fun stages_tableDriven_independentTogglesAndDataFlow() {
        val source = "12:30\n技能说明"
        data class Case(val pre: Boolean, val post: Boolean, val engineSees: String, val display: String)
        val cases = listOf(
            Case(pre = false, post = false, engineSees = source, display = "技能冷却 <- $source"),
            Case(pre = true, post = false, engineSees = "技能说明", display = "技能冷却 <- 技能说明"),
            Case(pre = false, post = true, engineSees = source, display = "冷却时间 <- $source"),
            Case(pre = true, post = true, engineSees = "技能说明", display = "冷却时间 <- 技能说明"),
        )
        cases.forEach { case ->
            val (display, received) = translate(config(case.pre, case.post), source) { "技能冷却 <- $it" }
            assertEquals("pre=${case.pre} post=${case.post}: engine input", listOf(case.engineSees), received)
            assertEquals("pre=${case.pre} post=${case.post}: displayed", case.display, display)
        }
    }

    @Test
    fun noEnabledActions_behavesExactlyAsBefore() {
        val disabledActions = config(
            preOn = true,
            postOn = true,
            pre = listOf(preAction.copy(enabled = false)),
            post = listOf(postAction.copy(enabled = false)),
        )
        listOf(TextProcessingConfig(), disabledActions).forEach { config ->
            val (display, received) = translate(config, "12:30 技能冷却") { "out:$it" }
            assertEquals(listOf("12:30 技能冷却"), received)
            assertEquals("out:12:30 技能冷却", display)
        }
    }

    @Test
    fun actionOrder_isRespectedInBothStages() {
        val bracket = TextProcessingAction.LuaScript(name = "b", script = "bracket")
        val toX = TextProcessingAction.StringReplacement(rules = listOf(ReplacementRule(find = "a", replacement = "x")))
        val (displayA, receivedA) = translate(config(true, true, pre = listOf(bracket, toX), post = listOf(toX, bracket)), "a") { it + "a" }
        assertEquals(listOf("[x]"), receivedA)
        assertEquals("[[x]x]", displayA)
        val (displayB, receivedB) = translate(config(true, true, pre = listOf(toX, bracket), post = listOf(bracket, toX)), "a") { it + "a" }
        assertEquals(listOf("[x]"), receivedB)
        assertEquals("[[x]x]", displayB)
        val (_, receivedC) = translate(
            config(true, false, pre = listOf(bracket, TextProcessingAction.StringReplacement(rules = listOf(ReplacementRule(find = "[", replacement = "<"))))),
            "a",
        ) { it }
        assertEquals(listOf("<a]"), receivedC)
    }

    @Test
    fun failingScript_translationStillCompletes() {
        val failing = TextProcessingAction.LuaScript(id = "bad", name = "bad", script = "fail")
        val (display, received) = translate(
            config(true, true, pre = listOf(failing, preAction), post = listOf(failing, postAction)),
            "12:30\n技能冷却",
        ) { it }
        assertEquals(listOf("技能冷却"), received)
        assertEquals("冷却时间", display)
        assertEquals(LuaFailureKind.RUNTIME, diagnostics.lastLuaFailure("bad")?.kind)
    }

    @Test
    fun specialCases_tableDriven() {
        // Pre-processing empties the text: the engine is not called and the translation is empty.
        val (empty, receivedEmpty) = translate(config(true, true), "12:30") { error("engine must not run") }
        assertEquals("", empty)
        assertTrue(receivedEmpty.isEmpty())
        // An already blank source keeps the old behavior and still reaches the engine.
        val (_, receivedBlank) = translate(config(true, true), " ") { it }
        assertEquals(listOf(" "), receivedBlank)
        // Numeric passthrough is decided on the processed text and still post-processed.
        val digitsToX = TextProcessingAction.StringReplacement(rules = listOf(ReplacementRule(find = "1", replacement = "一")))
        val (passthrough, receivedPassthrough) = translate(config(true, true, post = listOf(digitsToX)), "12:30\n100") { error("no engine") }
        assertEquals("一00", passthrough)
        assertTrue(receivedPassthrough.isEmpty())
        // Engine failure (null) stays a failure.
        val (failed, _) = translate(config(true, true), "文本") { null }
        assertEquals(null, failed)
    }

    @Test
    fun batchUpdates_arePostProcessedWithoutBlockingTheCallback() = runBlocking {
        val updates = mutableListOf<BatchTranslationUpdate>()
        val snapshot = processor(config(preOn = false, postOn = true)).snapshot()
        coroutineScope {
            val dispatcher = PostProcessedBatchUpdates(this, snapshot) { updates += it }
            dispatcher.dispatch(BatchTranslationUpdate(index = 0, text = "技能冷却"))
            dispatcher.dispatch(BatchTranslationUpdate(index = 1, text = null))
            assertTrue(updates.isEmpty())
            dispatcher.close()
            assertEquals(listOf("冷却时间", null), dispatcher.finish(listOf("技能冷却", null)))
        }
        assertEquals(
            listOf(BatchTranslationUpdate(0, "冷却时间"), BatchTranslationUpdate(1, null)),
            updates,
        )
        // Without post-processing, updates pass through synchronously.
        val direct = mutableListOf<BatchTranslationUpdate>()
        val idle = processor(TextProcessingConfig()).snapshot()
        coroutineScope { PostProcessedBatchUpdates(this, idle) { direct += it }.dispatch(BatchTranslationUpdate(2, "x")) }
        assertEquals(listOf(BatchTranslationUpdate(2, "x")), direct)
    }

    @Test
    fun batchBurstReusesProcessedResultsIncludingFallbacks() = runBlocking {
        val inputs = List(12) { "item-$it" }
        val calls = mutableListOf<String>()
        val lua = LuaScriptRunner { _, input ->
            calls += input
            if (input == "item-3") LuaRunResult.Failure(LuaFailureKind.RUNTIME)
            else LuaRunResult.Success("[$input]")
        }
        val configurations = MutableStateFlow(
            config(false, true, post = listOf(TextProcessingAction.LuaScript(script = "test")))
        )
        val pipeline = TextProcessingPipeline(lua, ActionWatchdog(maxWorkers = 1))
        val snapshot = TextProcessor(configurations, pipeline, diagnostics).snapshot()
        val updates = mutableListOf<BatchTranslationUpdate>()
        val final = coroutineScope {
            val dispatcher = PostProcessedBatchUpdates(this, snapshot) { updates += it }
            inputs.forEachIndexed { index, text -> dispatcher.dispatch(BatchTranslationUpdate(index + 2, text)) }
            dispatcher.close()
            dispatcher.finish(inputs) { it + 2 }
        }
        assertEquals(inputs, calls)
        assertEquals(inputs.indices.map { it + 2 }, updates.map { it.index })
        assertEquals(inputs.mapIndexed { index, input -> if (index == 3) input else "[$input]" }, final)
        assertEquals(final, updates.map { it.text })
    }

    @Test
    fun continuousReuseStopsWhenProcessingChanges() = runBlocking {
        val before = config(preOn = false, postOn = true)
        val configs = MutableStateFlow(before)
        val processor = TextProcessor(configs, TextProcessingPipeline(fakeLua), diagnostics)
        val settings = Settings(translationContextMode = TranslationContextMode.CONTINUOUS_CONTEXT)
        val units = listOf(PageTranslationUnit(0, "原文", DialogueGeometry(0, 0, 10, 10)))
        val history = DialogueHistorySession()
        val keyBefore = DialogueTranslationContextPolicy.contextKey(
            settings.copy(runtimeTextProcessingSnapshot = processor.snapshot())
        )
        assertEquals(
            keyBefore,
            DialogueTranslationContextPolicy.contextKey(settings.copy(runtimeTextProcessingSnapshot = processor.snapshot())),
        )
        history.commitUnits(keyBefore, units, mapOf(0 to "旧译文"))
        assertEquals(
            mapOf(0 to "旧译文"),
            ContinuousTranslationReusePolicy.plan(settings.translationContextMode, units, history.historyFor(keyBefore)),
        )

        val editedRule = postAction.rules.single().copy(replacement = "新译文")
        val edited = config(false, true, post = listOf(postAction.copy(rules = listOf(editedRule))))
        var previousKey = keyBefore
        for (updated in listOf(edited, edited.copy(postTranslation = edited.postTranslation.copy(enabled = false)))) {
            configs.value = updated
            val key = DialogueTranslationContextPolicy.contextKey(
                settings.copy(runtimeTextProcessingSnapshot = processor.snapshot())
            )
            assertTrue(previousKey != key)
            assertTrue(
                ContinuousTranslationReusePolicy.plan(settings.translationContextMode, units, history.historyFor(key)).isEmpty()
            )
            history.commitUnits(key, units, mapOf(0 to "译文"))
            previousKey = key
        }
    }

    @Test
    fun provisionalTextIsShownButOnlyFinalOutputIsRecorded() = runBlocking {
        val trace = TranslationProcessingTrace()
        val snapshot = processor(config(false, true)).snapshot()
        val updates = mutableListOf<BatchTranslationUpdate>()
        withContext(trace) {
            val dispatcher = PostProcessedBatchUpdates(this, snapshot) { updates += it }
            dispatcher.dispatch(BatchTranslationUpdate(0, "技能冷却…", provisional = true))
            assertEquals(null, trace.output(0))
            dispatcher.dispatch(BatchTranslationUpdate(0, "技能冷却完成"))
            dispatcher.close()
            assertEquals(listOf("冷却时间完成"), dispatcher.finish(listOf("技能冷却完成")))
        }
        assertEquals(listOf(true, false), updates.map { it.provisional })
        assertEquals(listOf("冷却时间…", "冷却时间完成"), updates.map { it.text })
        assertEquals("技能冷却完成", trace.output(0))
    }
}
