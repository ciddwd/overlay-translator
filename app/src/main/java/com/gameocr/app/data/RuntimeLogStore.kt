package com.gameocr.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.gameocr.app.data.LogRepository.Category
import com.gameocr.app.data.LogRepository.Entry
import com.gameocr.app.data.LogRepository.Level
import com.gameocr.app.data.LogRepository.TaskKind
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.Json

internal data class LogDay(val start: Long, val end: Long) {
    operator fun contains(timestamp: Long) = timestamp >= start && timestamp < end

    companion object {
        fun at(timestamp: Long, zone: ZoneId = ZoneId.systemDefault()): LogDay {
            val day = Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
            return LogDay(
                day.atStartOfDay(zone).toInstant().toEpochMilli(),
                day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            )
        }
    }
}

internal enum class RuntimeLogFilter(val sql: String) {
    ALL("1"),
    SCREEN("c.kind IS NOT NULL AND c.kind <> 'SPEECH' AND c.text_only = 0"),
    TEXT_ONLY("c.text_only = 1"),
    SPEECH("c.kind = 'SPEECH'"),
    ERRORS("c.level > 0"),
}

internal data class StoredLogCard(
    val key: String,
    val lastAt: Long,
    val origin: Long,
    val level: Level,
    val preview: List<Entry>,
    val pairCount: Int,
    val messageTruncated: Boolean,
)

internal data class StoredLogPage(
    val cards: List<StoredLogCard>,
    val total: Int,
    val allCount: Int,
    val hasImages: Boolean,
    val dayStart: Long,
)

internal data class RuntimeLogCursor(val timestamp: Long, val key: String) {
    fun includes(timestamp: Long, key: String): Boolean =
        timestamp < this.timestamp || (timestamp == this.timestamp && key < this.key)
}

/** The disk index contains compact rows. Full text lives in separately readable chunks. */
internal class RuntimeLogStore(context: Context) : SQLiteOpenHelper(
    context, File(context.noBackupFilesDir, "runtime-logs.db").absolutePath, null, 1,
) {
    private var retainedDay: LogDay? = null

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        db.rawQuery("PRAGMA secure_delete = ON", null).use { it.moveToFirst() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE entries(
                id INTEGER PRIMARY KEY, card_key TEXT NOT NULL, at INTEGER NOT NULL, started INTEGER NOT NULL,
                task_id INTEGER, kind TEXT, text_only INTEGER NOT NULL, level INTEGER NOT NULL,
                category TEXT NOT NULL, elapsed INTEGER, message TEXT NOT NULL, source TEXT, translated TEXT,
                image_path TEXT, segment_id INTEGER, image INTEGER NOT NULL, pair INTEGER NOT NULL,
                start_at INTEGER NOT NULL, chunks INTEGER NOT NULL, message_truncated INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX entries_card ON entries(card_key, at DESC, id DESC)")
        db.execSQL("CREATE INDEX entries_at ON entries(at DESC, id DESC)")
        db.execSQL("CREATE INDEX entries_stage ON entries(card_key, category, at, id)")
        db.execSQL("CREATE INDEX entries_problem ON entries(card_key, level DESC, at, id) WHERE level > 0")
        db.execSQL("CREATE INDEX entries_pair ON entries(card_key, at DESC, id DESC) WHERE pair = 1")
        db.execSQL("CREATE INDEX entries_ocr ON entries(card_key, at DESC, id DESC) WHERE category = 'OCR' AND source IS NOT NULL")
        db.execSQL(
            """CREATE TABLE payload(
                entry_id INTEGER NOT NULL REFERENCES entries(id) ON DELETE CASCADE,
                part INTEGER NOT NULL, body TEXT NOT NULL, PRIMARY KEY(entry_id, part)
            ) WITHOUT ROWID""",
        )
        db.execSQL(
            """CREATE TABLE cards(
                key TEXT PRIMARY KEY, kind TEXT, text_only INTEGER NOT NULL, level INTEGER NOT NULL,
                latest INTEGER NOT NULL, origin INTEGER NOT NULL, images INTEGER NOT NULL, pairs INTEGER NOT NULL
            )""",
        )
        db.execSQL("CREATE INDEX cards_latest ON cards(latest DESC, key DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    @Synchronized
    fun prune(day: LogDay): Boolean {
        if (day == retainedDay) return false
        val changed = writableDatabase.transaction {
            if (delete("entries", "at < ? OR at >= ?", arrayOf(day.start.toString(), day.end.toString())) == 0) {
                false
            } else {
                delete("cards", null, null)
                execSQL(
                    """INSERT INTO cards
                       SELECT card_key, kind, text_only, MAX(level), MAX(at), MIN(MAX(?, MIN(started, start_at))),
                              MAX(image), SUM(pair)
                       FROM entries GROUP BY card_key""",
                    arrayOf(day.start),
                )
                true
            }
        }
        retainedDay = day
        return changed
    }

    @Synchronized
    fun append(day: LogDay, entries: List<Entry>) {
        prune(day)
        writableDatabase.transaction {
            entries.forEach { entry ->
                if (entry.timestamp in day) insertEntry(entry, day)
            }
        }
    }

    @Synchronized
    fun clear() {
        writableDatabase.transaction {
            delete("entries", null, null)
            delete("cards", null, null)
        }
    }

    fun page(day: LogDay, filter: RuntimeLogFilter, limit: Int, after: RuntimeLogCursor? = null): StoredLogPage {
        prune(day)
        val db = readableDatabase
        val total = db.countCards(filter)
        val all = if (filter == RuntimeLogFilter.ALL) total else db.countCards(RuntimeLogFilter.ALL)
        val hasImages = db.rawQuery("SELECT 1 FROM cards c WHERE ${filter.sql} AND images = 1 LIMIT 1", null)
            .use { it.moveToFirst() }
        val boundary = if (after == null) "" else "AND (latest < ? OR (latest = ? AND key < ?))"
        val arguments = mutableListOf<String>()
        after?.let {
            arguments.add(it.timestamp.toString())
            arguments.add(it.timestamp.toString())
            arguments.add(it.key)
        }
        arguments.add(limit.toString())
        val cards = db.rawQuery(
            """SELECT key, latest, origin, level, pairs,
                (SELECT message_truncated FROM entries WHERE card_key = c.key ORDER BY at DESC, id DESC LIMIT 1)
                FROM cards c WHERE ${filter.sql} $boundary
                ORDER BY latest DESC, key DESC LIMIT ?""",
            arguments.toTypedArray(),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val key = cursor.getString(0)
                    add(StoredLogCard(key, cursor.getLong(1), cursor.getLong(2),
                        Level.entries[cursor.getInt(3)], db.previews(key), cursor.getInt(4), cursor.getInt(5) != 0))
                }
            }
        }
        return StoredLogPage(cards, total, all, hasImages, day.start)
    }

    fun readTask(day: LogDay, taskId: Long, checkCancelled: () -> Unit = {}): List<Entry> = buildList {
        visit(day, RuntimeLogFilter.ALL, "task-$taskId") { entry ->
            checkCancelled()
            add(entry)
            true
        }
    }.asReversed()

    fun readEntry(day: LogDay, id: Long): Entry? {
        var result: Entry? = null
        visit(day, RuntimeLogFilter.ALL, "entry-$id") { result = it; false }
        return result
    }

    fun countEntries(day: LogDay, filter: RuntimeLogFilter): Int {
        prune(day)
        return readableDatabase.rawQuery(
            """SELECT COUNT(*) FROM entries e JOIN cards c ON c.key = e.card_key
               WHERE ${filter.sql} AND e.at >= ? AND e.at < ?""",
            arrayOf(day.start.toString(), day.end.toString()),
        ).use {
            it.moveToFirst()
            it.getInt(0)
        }
    }

    /** Visits newest-first. The cursor and each payload are released before the caller exits. */
    fun visit(day: LogDay, filter: RuntimeLogFilter, key: String?, visitEntry: (Entry) -> Boolean) {
        prune(day)
        val db = readableDatabase
        val scope = if (key == null) filter.sql else "e.card_key = ?"
        db.rawQuery(
            """SELECT e.id, e.chunks FROM entries e JOIN cards c ON c.key = e.card_key
               WHERE $scope AND e.at >= ? AND e.at < ? ORDER BY e.at DESC, e.id DESC""",
            listOfNotNull(key, day.start.toString(), day.end.toString()).toTypedArray(),
        ).use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                val entry = db.rawQuery(
                    "SELECT body FROM payload WHERE entry_id = ? ORDER BY part", arrayOf(id.toString()),
                ).use chunks@ { chunks ->
                    if (chunks.count != rows.getInt(1)) return@chunks null
                    val json = buildString { while (chunks.moveToNext()) append(chunks.getString(0)) }
                    Json.decodeFromString<Entry>(json)
                }
                if (entry != null && !visitEntry(entry)) break
            }
        }
    }

    private fun SQLiteDatabase.countCards(filter: RuntimeLogFilter) =
        rawQuery("SELECT COUNT(*) FROM cards c WHERE ${filter.sql}", null).use {
            it.moveToFirst()
            it.getInt(0)
        }

    private fun SQLiteDatabase.previews(key: String): List<Entry> {
        val columns = "id, at, level, category, elapsed, message, source, translated, image_path, task_id, kind, started, text_only, segment_id"
        val sql = """SELECT $columns FROM (
            SELECT $columns FROM entries WHERE card_key = ? ORDER BY at DESC, id DESC LIMIT 12
        ) UNION SELECT $columns FROM (
            SELECT $columns FROM entries WHERE card_key = ? AND level > 0 ORDER BY level DESC, at, id LIMIT 1
        ) UNION SELECT $columns FROM (
            SELECT $columns FROM entries WHERE card_key = ? AND pair = 1 ORDER BY at DESC, id DESC LIMIT 1
        ) UNION SELECT $columns FROM (
            SELECT $columns FROM entries WHERE card_key = ? AND category = 'OCR' AND source IS NOT NULL
            ORDER BY at DESC, id DESC LIMIT 1
        ) UNION SELECT $columns FROM entries e WHERE e.id IN (
            SELECT (SELECT id FROM entries s WHERE s.card_key = ? AND s.category = category.name
                    ORDER BY at, id LIMIT 1)
            FROM (SELECT 'CAPTURE' AS name UNION ALL SELECT 'OCR' UNION ALL SELECT 'SPEECH'
                  UNION ALL SELECT 'TRANSLATE') category
        )"""
        return rawQuery(sql, Array(5) { key }).use { rows ->
            buildList { while (rows.moveToNext()) add(rows.preview()) }
        }
    }

    private fun Cursor.preview(): Entry = Entry(
        id = getLong(0),
        timestamp = getLong(1),
        level = Level.entries[getInt(2)],
        category = Category.valueOf(getString(3)),
        elapsedMs = if (isNull(4)) null else getLong(4),
        message = getString(5),
        source = getString(6),
        translated = getString(7),
        imagePath = getString(8),
        task = if (isNull(9)) null else LogRepository.Task(getLong(9), TaskKind.valueOf(getString(10)),
            getLong(11), getInt(12) != 0),
        segmentId = if (isNull(13)) null else getLong(13),
    )

    private fun SQLiteDatabase.insertEntry(entry: Entry, day: LogDay) {
        val task = entry.task
        val key = task?.let { "task-${it.id}" } ?: "entry-${entry.id}"
        val startAt = entry.timestamp - (entry.elapsedMs ?: 0L).coerceAtLeast(0L)
        val started = task?.startedAt ?: startAt
        val pair = if (entry.source != null && entry.translated != null) 1 else 0
        val image = if (entry.imagePath != null) 1 else 0
        // Keep every CursorWindow row bounded even when a translation contains a very long result.
        val body = Json.encodeToString(Entry.serializer(), entry)
        val chunks = buildList {
            var start = 0
            while (start < body.length) {
                var end = (start + 32_768).coerceAtMost(body.length)
                if (end < body.length && body[end - 1].isHighSurrogate()) end--
                add(body.substring(start, end))
                start = end
            }
        }
        insertOrThrow("entries", null, ContentValues().apply {
            put("id", entry.id)
            put("card_key", key)
            put("at", entry.timestamp)
            put("started", started)
            put("task_id", task?.id)
            put("kind", task?.kind?.name)
            put("text_only", if (task?.textOnly == true) 1 else 0)
            put("level", entry.level.ordinal)
            put("category", entry.category.name)
            put("elapsed", entry.elapsedMs)
            put("message", entry.message.take(600))
            put("message_truncated", if (entry.message.length > 600) 1 else 0)
            put("source", entry.source?.take(600))
            put("translated", entry.translated?.take(600))
            put("image_path", entry.imagePath)
            put("segment_id", entry.segmentId)
            put("image", image)
            put("pair", pair)
            put("start_at", startAt)
            put("chunks", chunks.size)
        })
        chunks.forEachIndexed { index, chunk ->
            insertOrThrow("payload", null, ContentValues().apply {
                put("entry_id", entry.id)
                put("part", index)
                put("body", chunk)
            })
        }
        val origin = minOf(startAt, started).coerceAtLeast(day.start)
        execSQL("INSERT OR IGNORE INTO cards VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
            arrayOf<Any?>(key, task?.kind?.name, if (task?.textOnly == true) 1 else 0,
                entry.level.ordinal, entry.timestamp, origin, image))
        execSQL(
            """UPDATE cards SET level = MAX(level, ?), latest = MAX(latest, ?),
                origin = MIN(origin, ?), images = MAX(images, ?), pairs = pairs + ? WHERE key = ?""",
            arrayOf<Any>(entry.level.ordinal, entry.timestamp, origin, image, pair, key),
        )
    }

    private inline fun <T> SQLiteDatabase.transaction(block: SQLiteDatabase.() -> T): T {
        beginTransactionNonExclusive()
        try {
            val result = block()
            setTransactionSuccessful()
            return result
        } finally {
            endTransaction()
        }
    }
}
