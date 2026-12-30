package com.gameocr.app.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.gameocr.app.BuildConfig
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.security.MessageDigest

/**
 * 闪退记录器：挂全局 [Thread.UncaughtExceptionHandler]，把 stacktrace 写到磁盘；
 * 下次启动 [loadPendingCrashes] 加载到 [LogRepository] 让用户在日志页看 + 导出。
 *
 * - 不联网、不上报；用户复现 → 重启 → 在日志页看到 / 导出后发给维护者
 * - 仅 Java/Kotlin 层未捕获异常能记到；native crash / ANR / OOM kill 由 [loadExitReasons]
 *   通过 [ActivityManager.getHistoricalProcessExitReasons]（API 30+）补
 * - 保留最近 5 条崩溃历史；读取和导出不消费文件，用户清空日志时才删除。
 * - 系统 trace 同步保留为附件，尤其不能把 native protobuf 当成文本丢弃。
 */
object CrashRecorder {

    private const val MAX_EXIT_TRACE_CHARS = 16 * 1024
    private const val MAX_EXIT_TRACE_BYTES = 64 * 1024
    private const val CRASH_DIR_NAME = "crash"
    @Volatile private var installed = false
    @Volatile private var store: CrashLogStore? = null

    /**
     * 由 [com.gameocr.app.GameOcrApp] collect settings 时持续更新的脱敏快照字符串。
     * crash handler 直接读这个内存值，避免在异常路径走 DataStore IO 二次 crash。
     */
    @Volatile private var settingsSummary: String? = null

    /** 由 App 层调用：每次 settings 变化把脱敏后的快照塞进来。 */
    fun updateSettingsSummary(summary: String) {
        settingsSummary = summary
    }

    /**
     * 把 [com.gameocr.app.data.Settings] 转成多行 key=value 字符串。**敏感字段**（API key /
     * Secret / base URL / prompt 全文）替换为 `<set>` / `<unset>` 或截断，避免泄露给反馈接收方。
     */
    fun formatSettings(s: Settings): String = SettingsFieldPolicy.formatDiagnostics(s)
    /** 设备 + 屏幕信息（不会变，理论上 install 时算一次就够，简化成每次写文件时取）。 */
    private fun formatEnvironment(context: Context, crashTime: Long): String = buildString {
        val dm = context.resources.displayMetrics
        append("Device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        append(" (brand=").append(Build.BRAND)
        append(", device=").append(Build.DEVICE).append(")\n")
        append("OS: Android ").append(Build.VERSION.RELEASE)
        append(" (SDK ").append(Build.VERSION.SDK_INT).append(")")
        append(" / build ").append(Build.DISPLAY).append('\n')
        append("Screen: ").append(dm.widthPixels).append('x').append(dm.heightPixels)
        append(" density=").append(dm.density)
        append(" densityDpi=").append(dm.densityDpi).append('\n')
        append("App: ").append(BuildConfig.VERSION_NAME)
        append(" (versionCode ").append(BuildConfig.VERSION_CODE)
        append(", debug=").append(BuildConfig.DEV_BUILD).append(")\n")
        append(runCatching { BenchmarkDiagnostics(context).summary(crashTime) }.getOrDefault(""))
    }

    /** 安装全局未捕获异常 handler，在 Application.attachBaseContext 后尽早调用。 */
    @Synchronized
    fun install(context: Context) {
        if (installed) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val appContext = context.applicationContext ?: context
        store = CrashLogStore(crashDir(appContext))
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashFile(appContext, thread, throwable)
            } catch (t: Throwable) {
                Timber.e(t, "Failed to write crash file")
            }
            // 调用原 handler 让系统继续 crash 流程（保留 logcat / 系统对话框 / 进程退出）
            previous?.uncaughtException(thread, throwable)
        }
        installed = true
    }

    fun loadStartupCrashes(context: Context, logRepository: LogRepository) {
        val history = crashStore(context)
        runCatching {
            history.expireDisplayedReports()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                loadExitReasonsApi30(context.applicationContext, history)
            }
            logRepository.restoreCrashes(history)?.let(history::acknowledgeDisplayed)
        }.onFailure { Timber.w(it, "Failed to load startup crash reports") }
    }

    /** Import native crashes and other abnormal exits that the Java handler cannot record. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun loadExitReasonsApi30(context: Context, history: CrashLogStore) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val infos = runCatching {
            am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
        }.getOrNull() ?: return
        val abnormal = setOf(
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            ApplicationExitInfo.REASON_SIGNALED
        )
        val pending = infos
            .filter { history.shouldImportExit(it.timestamp) && it.reason in abnormal }
            .sortedBy { it.timestamp }
        for (info in pending) {
            val key = "exit-${info.timestamp}-${info.pid}-${info.reason}"
            // A stored record needs no second read of a potentially expired system trace.
            val saved = runCatching {
                if (!history.contains(key)) {
                    // System trace files can expire independently of exit metadata. Keep the
                    // reason even then, and do not block newer exits behind an expired trace.
                    val traceResult = runCatching { readExitTrace(info.traceInputStream) }
                    val trace = traceResult.getOrNull()
                    val msg = buildString {
                        append("[CRASH-EXIT] ").append(reasonName(info.reason))
                        append('\n').append(formatEnvironment(context, info.timestamp))
                        append("status=").append(info.status)
                        append(" pid=").append(info.pid)
                        append(" process=").append(info.processName)
                        append(" importance=").append(info.importance)
                        append(" pssKb=").append(info.pss)
                        append(" rssKb=").append(info.rss)
                        if (!info.description.isNullOrBlank()) append('\n').append(info.description)
                        if (trace != null && trace.bytes.isNotEmpty()) {
                            append("\nTrace attachment: crash/").append(key).append(".trace")
                            append("\nTrace:\n").append(formatExitTraceForLog(trace.bytes))
                            if (trace.truncated) append("\n<trace attachment truncated after ${CrashLogStore.MAX_TRACE_BYTES} bytes>")
                        } else if (traceResult.isFailure) {
                            append("\n<system trace unavailable: ")
                                .append(traceResult.exceptionOrNull()?.javaClass?.simpleName).append('>')
                        }
                    }
                    history.save(key, info.timestamp, msg, trace?.bytes)
                }
                history.acknowledgeExit(info.timestamp)
            }
            // Never advance past a failed save; retry the system record next launch.
            if (saved.isFailure) {
                Timber.w(saved.exceptionOrNull(), "Failed to persist process exit")
                break
            }
        }
    }

    internal data class ExitTrace(val bytes: ByteArray, val truncated: Boolean)

    internal fun readExitTrace(input: InputStream?): ExitTrace? = input?.use { source ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (output.size() < CrashLogStore.MAX_TRACE_BYTES) {
            val count = source.read(buffer, 0, minOf(buffer.size, CrashLogStore.MAX_TRACE_BYTES - output.size()))
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        ExitTrace(output.toByteArray(), output.size() == CrashLogStore.MAX_TRACE_BYTES && source.read() >= 0)
    }

    internal fun formatExitTraceForLog(input: InputStream?): String? = input?.use { source ->
        val buffer = ByteArray(8 * 1024)
        val output = java.io.ByteArrayOutputStream(MAX_EXIT_TRACE_BYTES)
        var truncated = false
        while (output.size() < MAX_EXIT_TRACE_BYTES) {
            val remaining = MAX_EXIT_TRACE_BYTES - output.size()
            val count = source.read(buffer, 0, minOf(buffer.size, remaining))
            if (count < 0) break
            output.write(buffer, 0, count)
        }
        if (output.size() == MAX_EXIT_TRACE_BYTES && source.read() >= 0) {
            truncated = true
        }
        formatExitTraceForLog(output.toByteArray())?.let { formatted ->
            if (truncated) {
                "$formatted\n<trace input truncated after $MAX_EXIT_TRACE_BYTES bytes>"
            } else {
                formatted
            }
        }
    }

    internal fun crashTimestamp(
        fileName: String,
        lastModified: Long,
        fallbackNow: Long = System.currentTimeMillis(),
    ): Long =
        CrashLogStore.timestamp(fileName, lastModified, fallbackNow)

    internal fun formatExitTraceForLog(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        if (!isLikelyText(bytes)) {
            return "<binary trace omitted: ${bytes.size} bytes, sha256=${sha256(bytes)}, head=${headHex(bytes)}. " +
                "Native tombstone may be protobuf; capture adb logcat -b crash for the C/C++ backtrace.>"
        }

        val text = bytes.toString(Charsets.UTF_8).trim()
        if (text.isBlank()) return null
        return if (text.length <= MAX_EXIT_TRACE_CHARS) {
            text
        } else {
            text.take(MAX_EXIT_TRACE_CHARS) +
                "\n<truncated ${text.length - MAX_EXIT_TRACE_CHARS} chars>"
        }
    }

    private fun isLikelyText(bytes: ByteArray): Boolean {
        var control = 0
        bytes.forEach { raw ->
            val b = raw.toInt() and 0xff
            if (b == 0) return false
            if (b < 0x20 && b != '\n'.code && b != '\r'.code && b != '\t'.code) {
                control++
            }
        }
        return control * 20 <= bytes.size
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun headHex(bytes: ByteArray): String =
        bytes.take(16).joinToString(" ") { "%02x".format(it.toInt() and 0xff) }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "CRASH(Java)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        else -> "REASON_$reason"
    }

    private fun writeCrashFile(context: Context, thread: Thread, throwable: Throwable) {
        val timestamp = System.currentTimeMillis()
        val sw = StringWriter()
        PrintWriter(sw).use { throwable.printStackTrace(it) }
        val content = buildString {
            append("Time: ").append(timestamp).append('\n')
            append(formatEnvironment(context, timestamp))
            append("Thread: ").append(thread.name).append('\n')
            // 脱敏后的设置快照。订阅在 App.onCreate 启动，理论上 onCreate 跑完一拍就有值；
            // 极早期 crash（init 期间）可能还没第一次 emit，那时显示提示。
            append("Settings:\n")
            append(settingsSummary ?: "  <not captured yet>\n")
            append("Stacktrace:\n").append(sw.toString())
        }
        crashStore(context).save("$timestamp", timestamp, "[CRASH] $content")
    }

    private fun crashStore(context: Context): CrashLogStore =
        store ?: CrashLogStore(crashDir(context.applicationContext ?: context)).also { store = it }

    private fun crashDir(context: Context): File =
        File(context.filesDir, CRASH_DIR_NAME)
}
