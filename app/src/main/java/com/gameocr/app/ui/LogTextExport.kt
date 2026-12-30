package com.gameocr.app.ui

import java.io.File
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** A full UTF-8 attachment; allocating the name never overwrites an earlier shared file. */
internal fun writeLogTextFile(
    directory: File,
    text: String,
    version: String,
    exportedAt: Date = Date(),
    timeZone: TimeZone = TimeZone.getDefault(),
): File = writeLogTextFile(directory, version, exportedAt, timeZone) { it.write(text) }

internal fun writeLogTextFile(
    directory: File,
    version: String,
    exportedAt: Date = Date(),
    timeZone: TimeZone = TimeZone.getDefault(),
    write: (Writer) -> Unit,
): File {
    check(directory.mkdirs() || directory.isDirectory) { "Cannot create log export directory" }
    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).apply {
        this.timeZone = timeZone
    }.format(exportedAt)
    val safeVersion = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val stem = "ScreenTranslator_Log_v${safeVersion}_$timestamp"
    var sequence = 1
    while (true) {
        val suffix = if (sequence == 1) "" else "_$sequence"
        val file = File(directory, "$stem$suffix.txt")
        if (file.createNewFile()) {
            try {
                file.bufferedWriter(Charsets.UTF_8).use(write)
                return file
            } catch (error: Exception) {
                file.delete()
                throw error
            }
        }
        sequence++
    }
}
