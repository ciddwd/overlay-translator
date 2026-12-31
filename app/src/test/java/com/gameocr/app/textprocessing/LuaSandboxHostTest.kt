package com.gameocr.app.textprocessing

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test

/**
 * Runs real scripts through the same C sandbox the app ships, built for the desktop by
 * tools/lua_host/build_host_lua.sh. Skipped (not passed) when that library has not been built.
 */
class LuaSandboxHostTest {
    companion object {
        private var hostLibrary: File? = null

        @BeforeClass
        @JvmStatic
        fun loadHostLibrary() {
            val names = listOf("gameocr_lua_host.dll", "gameocr_lua_host.so", "gameocr_lua_host.dylib")
            hostLibrary = listOf(File("build/lua-host"), File("../build/lua-host"))
                .flatMap { dir -> names.map { File(dir, it) } }
                .firstOrNull(File::isFile)
            hostLibrary?.let { System.setProperty(NativeLuaBridge.HOST_LIBRARY_PROPERTY, it.absolutePath) }
        }
    }

    @Test
    fun builtinEncodersMatchWireFormats() {
        for (text in listOf("", "a", "ab", "abc", "游戏\n🎮\\a")) {
            val base64 = java.util.Base64.getEncoder().encodeToString(text.toByteArray())
            val unicode = text.map { "\\u%04X".format(it.code) }.joinToString("")
            assertEquals(LuaRunResult.Success(base64), run(BuiltinEncoding.BASE64.script, text))
            assertEquals(LuaRunResult.Success(unicode), run(BuiltinEncoding.UNICODE.script, text))
        }
    }

    private val runner = NativeLuaScriptRunner()

    private fun run(script: String, input: String = "hello"): LuaRunResult {
        assumeTrue("host Lua library not built; run tools/lua_host/build_host_lua.sh", hostLibrary != null)
        assertTrue(NativeLuaBridge.loadError.orEmpty(), NativeLuaBridge.isAvailable)
        return runner.run(script, input)
    }

    private fun failureKind(script: String, input: String = "hello"): LuaFailureKind? =
        (run(script, input) as? LuaRunResult.Failure)?.kind

    @Test
    fun success_tableDriven() {
        val cases = listOf(
            Triple("identity template", "-- text\nfunction process(text)\n  return text\nend\n", "hello"),
            Triple("string library", "function process(t) return (t:gsub('l', 'L')) end", "heLLo"),
            Triple("utf8 library", "function process(t) return tostring(utf8.len(t)) end", "5"),
            Triple("table and math", "function process(t) local a={} for i=1,3 do a[i]=math.max(i,2) end return table.concat(a, ',') end", "2,2,3"),
            Triple("pcall is available", "function process(t) local ok = pcall(error, 'x') return tostring(ok) end", "false"),
            Triple("empty string return", "function process(t) return '' end", ""),
            Triple("locals and helpers", "local function f(s) return s .. '!' end\nfunction process(t) return f(t) end", "hello!"),
        )
        cases.forEach { (name, script, expected) ->
            val result = run(script)
            assertEquals(name, LuaRunResult.Success(expected), result.let { if (it is LuaRunResult.Success) it.copy(printed = "") else it })
        }
    }

    @Test
    fun chineseTextRoundTripsAsUtf8() {
        val result = run("function process(t) return (t:gsub('技能冷却', '冷却时间')) end", "技能冷却还剩 3 秒")
        assertEquals(LuaRunResult.Success("冷却时间还剩 3 秒"), result)
    }

    @Test
    fun printIsCapturedForTheTestScreen() {
        val result = run("function process(t) print('len', #t) print('done') return t end")
        assertEquals("len\t5\ndone\n", result.printed)
    }

    @Test
    fun failures_tableDriven() {
        val cases = listOf(
            Triple("syntax error", "function process(t) return t", LuaFailureKind.SYNTAX),
            Triple("runtime error", "function process(t) return t .. nil end", LuaFailureKind.RUNTIME),
            Triple("numeric error object", "function process(t) error(42) end", LuaFailureKind.RUNTIME),
            Triple("error at load time", "error('boom')", LuaFailureKind.RUNTIME),
            Triple("missing process", "local x = 1", LuaFailureKind.MISSING_PROCESS),
            Triple("process is not a function", "process = 'x'", LuaFailureKind.MISSING_PROCESS),
            Triple("returns nil", "function process(t) end", LuaFailureKind.BAD_RETURN),
            Triple("returns number", "function process(t) return 42 end", LuaFailureKind.BAD_RETURN),
            Triple("returns table", "function process(t) return {} end", LuaFailureKind.BAD_RETURN),
            Triple("infinite loop", "function process(t) while true do end end", LuaFailureKind.TIMEOUT),
            Triple(
                "pcall cannot swallow the timeout",
                "function process(t) while true do pcall(function() while true do end end) end end",
                LuaFailureKind.TIMEOUT,
            ),
            Triple("memory limit via string growth", "function process(t) local s = 'x' while true do s = s .. s end end", LuaFailureKind.MEMORY),
            Triple("memory limit via string.rep", "function process(t) return string.rep('x', 64 * 1024 * 1024) end", LuaFailureKind.MEMORY),
            Triple("memory limit via tables", "function process(t) local a = {} for i = 1, 1e9 do a[i] = {i} end end", LuaFailureKind.MEMORY),
            Triple("output too long", "function process(t) return string.rep('x', 20001) end", LuaFailureKind.OUTPUT_TOO_LONG),
            Triple("bytecode chunks are rejected", "\u001bLua", LuaFailureKind.SYNTAX),
        )
        cases.forEach { (name, script, kind) ->
            assertEquals(name, kind, failureKind(script))
        }
    }

    @Test
    fun runtimeErrorsCarryTheLineNumber() {
        val failure = run("function process(t)\n  local x = nil\n  return x.y\nend") as LuaRunResult.Failure
        assertEquals(3, LuaErrorLocation.lineOf(failure.detail))
        assertEquals("nil", (run("function process(t) end") as LuaRunResult.Failure).detail)
    }

    @Test
    fun sandbox_tableDriven_hostCapabilitiesAreAbsent() {
        val absent = listOf(
            "io", "os", "require", "package", "debug", "coroutine", "load", "loadfile", "dofile",
            "collectgarbage", "setmetatable", "xpcall", "string.dump", "luajava", "java",
        )
        absent.forEach { name ->
            val script = "function process(t) return type($name) end"
            assertEquals(name, LuaRunResult.Success("nil"), run(script))
        }
        assertEquals(
            LuaFailureKind.RUNTIME,
            failureKind("function process(t) return io.open('/etc/hosts'):read('a') end"),
        )
        assertEquals(LuaFailureKind.RUNTIME, failureKind("function process(t) return require('os') end"))
    }

    @Test
    fun runsDoNotShareState() {
        val script = "counter = (counter or 0) + 1\nfunction process(t) return tostring(counter) end"
        assertEquals(LuaRunResult.Success("1"), run(script))
        assertEquals(LuaRunResult.Success("1"), run(script))
    }

    @Test
    fun inputAllocationFailureReturnsToTheHost() {
        val script = "function process(t) return t end"
        assertEquals(LuaFailureKind.MEMORY, failureKind(script, "a".repeat(LuaLimits.MEMORY_LIMIT_BYTES.toInt())))
        assertEquals(LuaRunResult.Success("hello"), run(script))
    }

    @Test
    fun timeoutReturnsPromptly() {
        val startedAt = System.nanoTime()
        assertEquals(LuaFailureKind.TIMEOUT, failureKind("function process(t) while true do end end"))
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue("took ${elapsedMs}ms", elapsedMs < LuaLimits.TIMEOUT_MS + 500)
    }

    @Test
    fun pipelineKeepsInputWhenRealScriptFails() {
        assumeTrue(hostLibrary != null)
        val pipeline = TextProcessingPipeline(runner)
        val stage = CompiledStage.of(
            TextProcessingStageConfig(
                true,
                listOf(
                    TextProcessingAction.LuaScript(script = "function process(t) while true do end end"),
                    TextProcessingAction.LuaScript(script = "function process(t) return t .. '!' end"),
                ),
            )
        )
        val outcome = pipeline.process(stage, "原文")
        assertEquals("原文!", outcome.text)
        assertEquals(1, outcome.failures.size)
    }
}
