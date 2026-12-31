package com.gameocr.app.textprocessing

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/** An enabled action, compiled once per configuration change. */
sealed class CompiledAction {
    abstract val id: String
    abstract val name: String

    data class Replace(
        override val id: String,
        override val name: String,
        val rules: List<CompiledRule>,
    ) : CompiledAction()

    data class Lua(
        override val id: String,
        override val name: String,
        val script: String,
    ) : CompiledAction()
}

/** Enabled actions of one stage in execution order; empty when the stage is off. */
data class CompiledStage(val actions: List<CompiledAction>) {
    val isEmpty: Boolean get() = actions.isEmpty()

    companion object {
        val EMPTY = CompiledStage(emptyList())

        fun of(config: TextProcessingStageConfig): CompiledStage {
            if (!config.isActive) return EMPTY
            return CompiledStage(
                config.actions.filter { it.enabled }.map { action ->
                    when (action) {
                        is TextProcessingAction.StringReplacement -> CompiledAction.Replace(
                            id = action.id,
                            name = action.name,
                            rules = StringReplacementEngine.compile(action.rules),
                        )
                        is TextProcessingAction.LuaScript -> CompiledAction.Lua(
                            id = action.id,
                            name = action.name,
                            script = action.script,
                        )
                    }
                }
            )
        }
    }
}

sealed class ActionFailureReason {
    data class Lua(val failure: LuaRunResult.Failure) : ActionFailureReason()

    /** A replacement exceeded its budget, typically catastrophic regex backtracking. */
    data object ReplacementTimeout : ActionFailureReason()

    data class Unexpected(val message: String) : ActionFailureReason()
}

data class ActionFailure(
    val actionId: String,
    val actionName: String,
    val reason: ActionFailureReason,
)

data class ProcessingOutcome(
    val text: String,
    val failures: List<ActionFailure> = emptyList(),
)

/**
 * Runs a stage's actions top to bottom, feeding each action the previous output. A failing
 * action leaves the text exactly as it entered that action and the remaining actions still run,
 * so a broken script or rule can never stop a translation.
 */
class TextProcessingPipeline(
    private val luaRunner: LuaScriptRunner,
    private val watchdog: ActionWatchdog = ActionWatchdog(),
    private val replacementBudgetMs: Long = REPLACEMENT_BUDGET_MS,
    private val luaBudgetMs: Long = LuaLimits.TIMEOUT_MS + LUA_GRACE_MS,
) {
    fun process(stage: CompiledStage, text: String): ProcessingOutcome {
        if (stage.isEmpty) return ProcessingOutcome(text)
        var current = text
        val failures = mutableListOf<ActionFailure>()
        for (action in stage.actions) {
            when (val result = runAction(action, current)) {
                is ActionResult.Changed -> current = result.text
                is ActionResult.Failed -> failures += ActionFailure(action.id, action.name, result.reason)
            }
        }
        return ProcessingOutcome(current, failures)
    }

    /** Single-script entry used by the script test screen; same runner and limits as translation. */
    fun runLua(script: String, input: String): LuaRunResult =
        when (val outcome = watchdog.run(luaBudgetMs) { luaRunner.run(script, input) }) {
            is WatchdogOutcome.Completed -> outcome.value
            WatchdogOutcome.TimedOut, WatchdogOutcome.Busy -> LuaRunResult.Failure(LuaFailureKind.TIMEOUT)
            is WatchdogOutcome.Crashed -> LuaRunResult.Failure(LuaFailureKind.RUNTIME, outcome.message)
        }

    private fun runAction(action: CompiledAction, input: String): ActionResult = when (action) {
        is CompiledAction.Replace -> {
            if (action.rules.isEmpty()) {
                ActionResult.Changed(input)
            } else {
                when (val outcome = watchdog.run(replacementBudgetMs) {
                    StringReplacementEngine.apply(input, action.rules)
                }) {
                    is WatchdogOutcome.Completed -> ActionResult.Changed(outcome.value)
                    WatchdogOutcome.TimedOut, WatchdogOutcome.Busy ->
                        ActionResult.Failed(ActionFailureReason.ReplacementTimeout)
                    is WatchdogOutcome.Crashed ->
                        ActionResult.Failed(ActionFailureReason.Unexpected(outcome.message))
                }
            }
        }
        is CompiledAction.Lua -> when (val result = runLua(action.script, input)) {
            is LuaRunResult.Success -> ActionResult.Changed(result.output)
            is LuaRunResult.Failure -> ActionResult.Failed(ActionFailureReason.Lua(result))
        }
    }

    private sealed interface ActionResult {
        data class Changed(val text: String) : ActionResult
        data class Failed(val reason: ActionFailureReason) : ActionResult
    }

    companion object {
        const val REPLACEMENT_BUDGET_MS = 500L

        /** Backstop over the in-VM Lua deadline for time spent inside a single C library call. */
        const val LUA_GRACE_MS = 500L
    }
}

sealed interface WatchdogOutcome<out T> {
    data class Completed<T>(val value: T) : WatchdogOutcome<T>
    data object TimedOut : WatchdogOutcome<Nothing>
    data object Busy : WatchdogOutcome<Nothing>
    data class Crashed(val message: String) : WatchdogOutcome<Nothing>
}

/**
 * Runs an action on a bounded worker pool and stops waiting after a deadline. Neither ICU regex
 * nor a long C call inside Lua can be interrupted, so a runaway worker is abandoned and finishes
 * on its own while the translation continues with the action's input. The pool bound keeps
 * abandoned workers from piling up.
 */
class ActionWatchdog(maxWorkers: Int = 4) {
    private val executor = ThreadPoolExecutor(
        maxWorkers,
        maxWorkers,
        30L,
        TimeUnit.SECONDS,
        ArrayBlockingQueue(maxWorkers),
        WorkerFactory,
    ).apply { allowCoreThreadTimeOut(true) }

    fun <T> run(timeoutMs: Long, block: () -> T): WatchdogOutcome<T> {
        val future = FutureTask(Callable(block))
        try {
            executor.execute(future)
        } catch (_: RejectedExecutionException) {
            return WatchdogOutcome.Busy
        }
        return try {
            WatchdogOutcome.Completed(future.get(timeoutMs, TimeUnit.MILLISECONDS))
        } catch (_: TimeoutException) {
            future.cancel(true)
            executor.remove(future)
            WatchdogOutcome.TimedOut
        } catch (error: ExecutionException) {
            val cause = error.cause ?: error
            WatchdogOutcome.Crashed(cause.message ?: cause.javaClass.simpleName)
        } catch (error: InterruptedException) {
            future.cancel(true)
            executor.remove(future)
            Thread.currentThread().interrupt()
            WatchdogOutcome.Crashed(error.message ?: "interrupted")
        }
    }

    private object WorkerFactory : ThreadFactory {
        private val counter = AtomicInteger()

        override fun newThread(runnable: Runnable): Thread =
            Thread(runnable, "text-processing-${counter.incrementAndGet()}").apply { isDaemon = true }
    }
}
