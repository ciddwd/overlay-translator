package com.gameocr.app.textprocessing

/** Why a script did not produce output. [LuaRunResult.Failure.detail] carries the specifics. */
enum class LuaFailureKind {
    SYNTAX,
    RUNTIME,
    TIMEOUT,
    MEMORY,
    BAD_RETURN,
    MISSING_PROCESS,
    OUTPUT_TOO_LONG,
    UNAVAILABLE,
}

sealed class LuaRunResult {
    abstract val printed: String

    data class Success(val output: String, override val printed: String = "") : LuaRunResult()

    /** [detail] is Lua's error message, or the returned type name for [LuaFailureKind.BAD_RETURN]. */
    data class Failure(
        val kind: LuaFailureKind,
        val detail: String = "",
        override val printed: String = "",
    ) : LuaRunResult()
}

/** Limits applied to every script invocation. */
object LuaLimits {
    const val TIMEOUT_MS = 500L
    const val MEMORY_LIMIT_MB = 8
    const val MEMORY_LIMIT_BYTES = MEMORY_LIMIT_MB * 1024L * 1024L
    const val MAX_OUTPUT_CHARS = 20_000

    /** UTF-8 can take up to four bytes per char; the char limit is re-checked after decoding. */
    const val MAX_OUTPUT_BYTES = MAX_OUTPUT_CHARS * 4
}

fun interface LuaScriptRunner {
    fun run(script: String, input: String): LuaRunResult
}

/**
 * Calls the sandboxed native Lua host (app/src/main/cpp/lua_sandbox.c). The library is loaded
 * lazily; if it cannot be loaded every run fails with [LuaFailureKind.UNAVAILABLE] and the
 * pipeline keeps the action's input, so translation still completes.
 */
class NativeLuaScriptRunner(
    private val timeoutMs: Long = LuaLimits.TIMEOUT_MS,
    private val memoryLimitBytes: Long = LuaLimits.MEMORY_LIMIT_BYTES,
) : LuaScriptRunner {
    override fun run(script: String, input: String): LuaRunResult {
        if (!NativeLuaBridge.isAvailable) {
            return LuaRunResult.Failure(LuaFailureKind.UNAVAILABLE, NativeLuaBridge.loadError.orEmpty())
        }
        val raw = NativeLuaBridge.nativeRun(
            script.toByteArray(Charsets.UTF_8),
            input.toByteArray(Charsets.UTF_8),
            timeoutMs,
            memoryLimitBytes,
            LuaLimits.MAX_OUTPUT_BYTES,
        )
        return decode(raw)
    }

    internal companion object {
        fun decode(raw: Array<ByteArray?>?): LuaRunResult {
            if (raw == null || raw.size < 4) {
                return LuaRunResult.Failure(LuaFailureKind.UNAVAILABLE)
            }
            val status = raw[0]?.firstOrNull()?.toInt() ?: STATUS_INTERNAL
            val message = raw[2]?.toString(Charsets.UTF_8).orEmpty()
            val printed = raw[3]?.toString(Charsets.UTF_8).orEmpty()
            fun failure(kind: LuaFailureKind, detail: String = message) =
                LuaRunResult.Failure(kind, detail, printed)
            return when (status) {
                STATUS_OK -> {
                    val output = raw[1]?.toString(Charsets.UTF_8).orEmpty()
                    if (output.length > LuaLimits.MAX_OUTPUT_CHARS) {
                        failure(LuaFailureKind.OUTPUT_TOO_LONG, "")
                    } else {
                        LuaRunResult.Success(output, printed)
                    }
                }
                STATUS_SYNTAX -> failure(LuaFailureKind.SYNTAX)
                STATUS_RUNTIME -> failure(LuaFailureKind.RUNTIME)
                STATUS_TIMEOUT -> failure(LuaFailureKind.TIMEOUT, "")
                STATUS_MEMORY -> failure(LuaFailureKind.MEMORY, "")
                STATUS_BAD_RETURN -> failure(LuaFailureKind.BAD_RETURN)
                STATUS_MISSING_PROCESS -> failure(LuaFailureKind.MISSING_PROCESS, "")
                STATUS_OUTPUT_TOO_LONG -> failure(LuaFailureKind.OUTPUT_TOO_LONG, "")
                else -> failure(LuaFailureKind.UNAVAILABLE)
            }
        }

        private const val STATUS_OK = 0
        private const val STATUS_SYNTAX = 1
        private const val STATUS_RUNTIME = 2
        private const val STATUS_TIMEOUT = 3
        private const val STATUS_MEMORY = 4
        private const val STATUS_BAD_RETURN = 5
        private const val STATUS_MISSING_PROCESS = 6
        private const val STATUS_OUTPUT_TOO_LONG = 7
        private const val STATUS_INTERNAL = 8
    }
}

internal object NativeLuaBridge {
    /** Desktop tests point this at a host build of the same C sources. */
    const val HOST_LIBRARY_PROPERTY = "gameocr.lua.hostLibrary"

    @Volatile
    var loadError: String? = null
        private set

    val isAvailable: Boolean by lazy {
        runCatching {
            val hostLibrary = System.getProperty(HOST_LIBRARY_PROPERTY)
            if (hostLibrary.isNullOrBlank()) System.loadLibrary("gameocr_lua") else System.load(hostLibrary)
        }.onFailure { loadError = it.message ?: it.javaClass.simpleName }.isSuccess
    }

    @JvmStatic
    external fun nativeRun(
        script: ByteArray,
        input: ByteArray,
        timeoutMs: Long,
        memoryLimitBytes: Long,
        maxOutputBytes: Int,
    ): Array<ByteArray?>?
}

/** Extracts the 1-based line number from a Lua message such as `script:3: ...`. */
object LuaErrorLocation {
    private val LINE = Regex("""^script:(\d+):""")

    fun lineOf(message: String): Int? = LINE.find(message)?.groupValues?.get(1)?.toIntOrNull()
}
