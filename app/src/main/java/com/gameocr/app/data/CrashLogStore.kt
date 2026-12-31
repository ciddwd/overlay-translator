package com.gameocr.app.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Crash reports and attachments kept through the launch that displays them. */
internal class CrashLogStore(private val directory: File) {
    data class Record(
        val key: String,
        val timestamp: Long,
        val message: String,
        val tracePath: String?,
    )

    @Synchronized
    fun save(key: String, timestamp: Long, message: String, trace: ByteArray? = null) {
        require(key.matches(Regex("[a-zA-Z0-9_-]+")))
        require(trace == null || trace.size <= MAX_TRACE_BYTES)
        ensureDirectory()
        val report = File(directory, "$key.crash")
        // A replay after a failed checkpoint must not duplicate or overwrite the evidence.
        if (!report.isFile) {
            if (trace != null && trace.isNotEmpty()) atomicWrite(File(directory, "$key.trace"), trace)
            val text = if (message.length > MAX_REPORT_CHARS) {
                message.take(MAX_REPORT_CHARS) + "\n<crash report truncated>"
            } else message
            atomicWrite(report, text.toByteArray(Charsets.UTF_8))
            report.setLastModified(timestamp)
        }
        prune()
    }

    @Synchronized
    fun read(): List<Record> {
        val clearedAt = readMarker("cleared-at")
        return reports().take(MAX_RECORDS).asReversed().mapNotNull { report ->
            runCatching {
                val timestamp = timestamp(report.name, report.lastModified())
                if (timestamp <= clearedAt || report.length() > MAX_REPORT_BYTES) return@runCatching null
                val content = report.readText(Charsets.UTF_8)
                if (content.isBlank()) return@runCatching null
                val key = report.name.removeSuffix(".crash")
                Record(
                    key = key,
                    timestamp = timestamp,
                    message = if (content.startsWith("[CRASH")) content else "[CRASH] $content",
                    tracePath = File(directory, "$key.trace").takeIf(File::isFile)?.absolutePath,
                )
            }.getOrNull()
        }
    }

    @Synchronized
    fun acknowledgeDisplayed(timestamp: Long) {
        atomicWrite(File(directory, "displayed-through"), timestamp.toString().toByteArray())
    }

    @Synchronized
    fun expireDisplayedReports() {
        val displayedThrough = readMarker("displayed-through")
        if (displayedThrough == 0L) return
        // Persist the cutoff before deletion so Android's exit history cannot replay these reports.
        if (displayedThrough > readMarker("cleared-at")) {
            atomicWrite(File(directory, "cleared-at"), displayedThrough.toString().toByteArray())
        }
        val cutoff = readMarker("cleared-at")
        reports().filter { timestamp(it.name, it.lastModified()) <= cutoff }.forEach { report ->
            if (report.delete()) File(directory, report.name.removeSuffix(".crash") + ".trace").delete()
        }
        prune()
    }

    @Synchronized
    fun exitCheckpoint(): Long = maxOf(readMarker("exit-checkpoint"), readMarker("cleared-at"))

    @Synchronized
    fun shouldImportExit(timestamp: Long): Boolean =
        timestamp > readMarker("cleared-at") && timestamp >= readMarker("exit-checkpoint")

    @Synchronized
    fun contains(key: String): Boolean = File(directory, "$key.crash").isFile

    /** Advance only after the corresponding report has been committed to disk. */
    @Synchronized
    fun acknowledgeExit(timestamp: Long) {
        if (timestamp > exitCheckpoint()) {
            ensureDirectory()
            atomicWrite(File(directory, "exit-checkpoint"), timestamp.toString().toByteArray())
        }
    }

    @Synchronized
    fun clear(now: Long = System.currentTimeMillis()) {
        ensureDirectory()
        // Commit first: even interrupted/failed deletion cannot resurrect cleared history.
        atomicWrite(File(directory, "cleared-at"), maxOf(now, exitCheckpoint()).toString().toByteArray())
        directory.listFiles()?.filter {
            it.isFile && (it.name.endsWith(".crash") || it.name.endsWith(".trace") || it.name.endsWith(".tmp"))
        }?.forEach { it.delete() }
    }

    private fun reports(): List<File> = directory.listFiles { file ->
        file.isFile && file.name.endsWith(".crash")
    }?.sortedWith(compareByDescending<File> { timestamp(it.name, it.lastModified()) }.thenBy { it.name })
        ?: emptyList()

    private fun prune() {
        val reports = reports()
        reports.drop(MAX_RECORDS).forEach { report ->
            if (report.delete()) File(directory, report.name.removeSuffix(".crash") + ".trace").delete()
        }
        // Remove partial attachments left by an interrupted write, never a committed report.
        directory.listFiles()?.filter { it.isFile && it.name.endsWith(".trace") }?.forEach { trace ->
            if (!File(directory, trace.name.removeSuffix(".trace") + ".crash").isFile) trace.delete()
        }
    }

    private fun readMarker(name: String): Long = runCatching {
        File(directory, name).takeIf { it.length() <= 32 }?.readText()?.toLongOrNull() ?: 0L
    }.getOrDefault(0L)

    private fun ensureDirectory() {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create crash directory")
    }

    private fun atomicWrite(target: File, bytes: ByteArray) {
        val temporary = File(directory, "${target.name}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            try {
                Files.move(temporary.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary.toPath(), target.toPath(), REPLACE_EXISTING)
            }
        } finally {
            temporary.delete()
        }
    }

    companion object {
        const val MAX_RECORDS = 5
        const val MAX_TRACE_BYTES = 2 * 1024 * 1024
        private const val MAX_REPORT_CHARS = 256 * 1024
        private const val MAX_REPORT_BYTES = 4L * MAX_REPORT_CHARS

        fun timestamp(fileName: String, lastModified: Long, fallbackNow: Long = System.currentTimeMillis()): Long =
            fileName.removeSuffix(".crash").removePrefix("exit-").substringBefore('-')
                .toLongOrNull()?.takeIf { it > 0L }
                ?: lastModified.takeIf { it > 0L }
                ?: fallbackNow
    }
}
