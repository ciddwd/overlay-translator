package com.gameocr.app.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import timber.log.Timber

/**
 * App 内可见的运行日志。区别于 [timber.log.Timber]（只到 logcat，用户看不到），
 * 这里的日志是给用户调试用：识别原文、翻译译文、接口错误等。
 *
 * 设计取舍：
 * 普通运行日志按设备本地日期保存在应用私有数据库中。崩溃报告继续单独保存。
 *
 * 用法：在 OCR/翻译路径里直接调 [info]/[warn]/[error]/[pair]。
 */
@Singleton
class LogRepository private constructor(private val store: RuntimeLogStore?) {
    internal constructor() : this(null)

    @Inject constructor(@ApplicationContext context: Context) : this(RuntimeLogStore(context))

    enum class Level { INFO, WARN, ERROR }
    enum class Category { CAPTURE, OCR, TRANSLATE, CRASH, SPEECH }

    /** What the user did to start a task. Every entry logged while the task runs carries it. */
    enum class TaskKind { SCREEN, WORD_SELECT, INPUT_TRANSLATE, LOOP, SPEECH, PROCESS_TEXT }

    /**
     * One user-visible unit of work: a single trigger (screen translate, word select, …) or a
     * long-lived session (speech, loop) that groups many recognitions.
     */
    @Serializable
    data class Task(val id: Long, val kind: TaskKind, val startedAt: Long, val textOnly: Boolean = false)

    @Serializable
    data class Entry(
        /** 全局递增唯一 id。同毫秒并发产生多条日志时也保证不撞，给 LazyColumn 用作稳定 key。 */
        val id: Long,
        val timestamp: Long,
        val level: Level,
        val category: Category,
        val message: String,
        val elapsedMs: Long? = null,
        val imagePath: String? = null,
        /** 可选：OCR / 翻译这种场景的源文本。 */
        val source: String? = null,
        /** 可选：翻译完成后的译文。 */
        val translated: String? = null,
        /** Durable record identity and optional system trace attachment. */
        val crashKey: String? = null,
        val crashTracePath: String? = null,
        /** Owning task; null for service-level entries such as crashes or loop toggles. */
        val task: Task? = null,
        /** Stable speech record identity within the owning session, independent of completion order. */
        val segmentId: Long? = null,
        val processedSource: String? = null,
        val translationBeforePostProcessing: String? = null,
    )

    private val idGen = AtomicLong(startingId())
    private val taskIdGen = AtomicLong(startingId())
    private fun startingId() = if (store == null) 0L else ThreadLocalRandom.current().nextLong(1L shl 60)
    private val currentTask = ThreadLocal<Task?>()
    private val sessions = mutableMapOf<TaskKind, Task>()
    private val activeOwners = mutableMapOf<Long, Int>()
    private val _activeTaskIds = MutableStateFlow<Set<Long>>(emptySet())
    /** Tasks still running; the log screen shows them as live. */
    val activeTaskIds: StateFlow<Set<Long>> = _activeTaskIds.asStateFlow()
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    private var crashStore: CrashLogStore? = null
    private val storageChanges = MutableStateFlow(0L)
    internal val changes = storageChanges.asStateFlow()

    private sealed interface StorageCommand {
        data class Append(val entry: Entry) : StorageCommand
        data object Prune : StorageCommand
        data object Clear : StorageCommand
    }

    private val commands = store?.let { Channel<StorageCommand>(Channel.UNLIMITED) }

    init {
        val queue = commands
        if (store != null && queue != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                var pending: StorageCommand? = StorageCommand.Prune
                while (true) {
                    val command = pending ?: queue.receive()
                    pending = null
                    runCatching {
                        val changed = when (command) {
                            is StorageCommand.Append -> {
                                val batch = mutableListOf(command.entry)
                                while (batch.size < 64) {
                                    when (val next = queue.tryReceive().getOrNull()) {
                                        is StorageCommand.Append -> batch.add(next.entry)
                                        else -> {
                                            pending = next
                                            break
                                        }
                                    }
                                }
                                store.append(LogDay.at(System.currentTimeMillis()), batch)
                                true
                            }
                            StorageCommand.Prune -> store.prune(LogDay.at(System.currentTimeMillis()))
                            StorageCommand.Clear -> {
                                store.clear()
                                clearCrashesAndMemory()
                                true
                            }
                        }
                        if (changed) storageChanges.value++
                    }.onFailure { Timber.w(it, "Failed to update runtime log storage") }
                }
            }
        }
    }

    internal fun pruneRuntimeLogs() {
        commands?.trySend(StorageCommand.Prune)
    }

    internal suspend fun page(filter: RuntimeLogFilter, limit: Int, after: RuntimeLogCursor?): StoredLogPage =
        withContext(Dispatchers.IO) {
            val day = LogDay.at(System.currentTimeMillis())
            store?.page(day, filter, limit, after)
                ?: StoredLogPage(emptyList(), 0, 0, false, day.start)
        }

    internal suspend fun readTask(taskId: Long): List<Entry> = withContext(Dispatchers.IO) {
        store?.readTask(LogDay.at(System.currentTimeMillis()), taskId) { ensureActive() }.orEmpty()
    }

    internal suspend fun readEntry(id: Long): Entry? = withContext(Dispatchers.IO) {
        _entries.value.firstOrNull { it.id == id }
            ?: store?.readEntry(LogDay.at(System.currentTimeMillis()), id)
    }

    internal fun countRuntimeEntries(filter: RuntimeLogFilter): Int =
        store?.countEntries(LogDay.at(System.currentTimeMillis()), filter) ?: 0

    /** Called by the background exporter. Returns entries newest first. */
    internal fun visitRuntimeEntries(filter: RuntimeLogFilter, visitor: (Entry) -> Boolean) {
        store?.visit(LogDay.at(System.currentTimeMillis()), filter, key = null, visitor)
    }

    /** App 内运行日志在 Debug / Release 都保留；系统 Logcat 由构建类型单独控制。 */
    @Volatile
    internal var verboseEnabled: Boolean = true

    internal fun configureVerbose(developerOptionsEnabled: Boolean) {
        verboseEnabled = RuntimeLogPolicy.verboseEnabled(
            debugBuild = false,
            developerOptionsEnabled = developerOptionsEnabled,
        )
    }

    // Keep the originating task when a window reports its geometry on the next draw.
    internal fun coordinateDiagnosticReporter(): (String) -> Unit {
        val task = resolveTask(Category.CAPTURE, null)
        return { message ->
            add(Level.INFO, Category.CAPTURE, message, elapsedMs = null, task = task)
        }
    }

    /**
     * @param source clean recognized text (OCR blocks / ASR segment) shown as the task result.
     * @param task explicit owner; defaults to the coroutine's task or the matching open session.
     */
    fun info(
        category: Category,
        message: String,
        elapsedMs: Long? = null,
        imagePath: String? = null,
        timestamp: Long = System.currentTimeMillis(),
        source: String? = null,
        task: Task? = null,
        segmentId: Long? = null,
    ) {
        if (!verboseEnabled) return
        add(Level.INFO, category, message, elapsedMs, imagePath, timestamp, source, task, segmentId)
    }

    fun warn(
        category: Category,
        message: String,
        elapsedMs: Long? = null,
        imagePath: String? = null,
        timestamp: Long = System.currentTimeMillis(),
        task: Task? = null,
    ) = add(Level.WARN, category, message, elapsedMs, imagePath, timestamp, task = task)

    fun error(
        category: Category,
        message: String,
        t: Throwable? = null,
        elapsedMs: Long? = null,
        timestamp: Long = System.currentTimeMillis(),
        task: Task? = null,
        segmentId: Long? = null,
    ) {
        val full = if (t != null) "$message: ${t.javaClass.simpleName}: ${t.message}" else message
        add(Level.ERROR, category, full, elapsedMs, timestamp = timestamp, task = task, segmentId = segmentId)
    }

    /** 记录一对"原文 → 译文"（翻译场景）。 */
    fun pair(
        category: Category,
        source: String,
        translated: String,
        elapsedMs: Long? = null,
        task: Task? = null,
        segmentId: Long? = null,
        processedSource: String? = null,
        translationBeforePostProcessing: String? = null,
    ) {
        if (!verboseEnabled) return
        val e = Entry(
            id = idGen.incrementAndGet(),
            timestamp = System.currentTimeMillis(),
            level = Level.INFO,
            category = category,
            elapsedMs = elapsedMs,
            message = "原文 → 译文",
            source = source,
            translated = translated,
            task = resolveTask(category, task),
            segmentId = segmentId,
            processedSource = processedSource?.takeUnless { it == source },
            translationBeforePostProcessing = translationBeforePostProcessing?.takeUnless { it == translated },
        )
        push(e)
    }

    /**
     * Runs [block] as one task: every entry logged from this coroutine and its children is grouped
     * under it. A nested call reuses the outer task so one trigger always stays one log entry.
     */
    suspend fun <T> withTask(kind: TaskKind, textOnly: Boolean = false, block: suspend () -> T): T {
        if (currentTask.get() != null) return block()
        val task = newTask(kind, textOnly)
        markActive(task.id, true)
        return try {
            withContext(currentTask.asContextElement(task)) { block() }
        } finally {
            markActive(task.id, false)
        }
    }

    /** [withTask] for fire-and-forget jobs: launches [block] in [scope] as one new task. */
    fun launchTask(
        scope: CoroutineScope,
        kind: TaskKind,
        textOnly: Boolean = false,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        return launchTracked(scope, newTask(kind, textOnly), CoroutineStart.DEFAULT, block)
    }

    /** Continue a capture's log task without changing the service job's cancellation ownership. */
    fun launchInCurrentTask(
        scope: CoroutineScope,
        start: CoroutineStart = CoroutineStart.DEFAULT,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        val task = resolveTask(Category.TRANSLATE, null) ?: return scope.launch(start = start, block = block)
        return launchTracked(scope, task, start, block)
    }

    private fun launchTracked(
        scope: CoroutineScope,
        task: Task,
        start: CoroutineStart,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        markActive(task.id, true)
        return scope.launch(currentTask.asContextElement(task), start = start, block = block).also { job ->
            // Also runs when a lazy job is cancelled before its body starts.
            job.invokeOnCompletion { markActive(task.id, false) }
        }
    }

    /**
     * Opens a long-lived session (speech, loop). Entries without a coroutine task attach to it
     * until [endSession]: SPEECH entries to the speech session, capture/OCR/translate to the loop.
     * Reopening returns the session that is already running.
     */
    @Synchronized
    fun beginSession(kind: TaskKind): Task {
        sessions[kind]?.let { return it }
        val task = newTask(kind)
        sessions[kind] = task
        markActive(task.id, true)
        return task
    }

    @Synchronized
    fun endSession(kind: TaskKind) {
        val task = sessions.remove(kind) ?: return
        markActive(task.id, false)
    }

    @Synchronized
    fun session(kind: TaskKind): Task? = sessions[kind]

    private fun newTask(kind: TaskKind, textOnly: Boolean = false) =
        Task(taskIdGen.incrementAndGet(), kind, System.currentTimeMillis(), textOnly)

    @Synchronized
    private fun markActive(id: Long, active: Boolean) {
        val owners = (activeOwners[id] ?: 0) + if (active) 1 else -1
        if (owners > 0) activeOwners[id] = owners else activeOwners.remove(id)
        _activeTaskIds.value = activeOwners.keys.toSet()
    }

    @Synchronized
    private fun resolveTask(category: Category, explicit: Task?): Task? {
        if (explicit != null) return explicit
        currentTask.get()?.let { return it }
        return when (category) {
            Category.CRASH -> null
            Category.SPEECH -> sessions[TaskKind.SPEECH]
            else -> sessions[TaskKind.LOOP]
        }
    }

    fun clear() {
        val queue = commands
        if (queue == null) clearCrashesAndMemory() else queue.trySend(StorageCommand.Clear)
    }

    @Synchronized
    private fun clearCrashesAndMemory() {
        // A failed disk operation must not claim to have cleared durable history.
        if (runCatching { crashStore?.clear() }.isFailure) return
        _entries.value = emptyList()
    }

    @Synchronized
    internal fun restoreCrashes(store: CrashLogStore): Long? {
        crashStore = store
        val current = _entries.value
        val previous = current.filter { it.crashKey != null }.associateBy { it.crashKey }
        val crashes = store.read().map { record ->
            Entry(
                id = previous[record.key]?.id ?: idGen.incrementAndGet(),
                timestamp = record.timestamp,
                level = Level.ERROR,
                category = Category.CRASH,
                message = record.message,
                crashKey = record.key,
                crashTracePath = record.tracePath,
            )
        }
        _entries.value = (current.filter { it.crashKey == null } + crashes)
            .sortedWith(compareBy<Entry> { it.timestamp }.thenBy { it.id })
        return crashes.maxOfOrNull { it.timestamp }
    }

    private fun add(
        level: Level,
        category: Category,
        message: String,
        elapsedMs: Long?,
        imagePath: String? = null,
        timestamp: Long = System.currentTimeMillis(),
        source: String? = null,
        task: Task? = null,
        segmentId: Long? = null,
    ) {
        push(
            Entry(
                id = idGen.incrementAndGet(),
                timestamp = timestamp,
                level = level,
                category = category,
                message = message,
                elapsedMs = elapsedMs,
                imagePath = imagePath,
                source = source,
                task = resolveTask(category, task),
                segmentId = segmentId,
            )
        )
    }

    @Synchronized
    private fun push(e: Entry) {
        val queue = commands
        if (queue == null) {
            _entries.value = (_entries.value + e).sortedWith(compareBy<Entry> { it.timestamp }.thenBy { it.id })
        } else {
            queue.trySend(StorageCommand.Append(e))
        }
    }
}

internal object RuntimeLogPolicy {
    @Suppress("UNUSED_PARAMETER")
    fun verboseEnabled(
        debugBuild: Boolean,
        developerOptionsEnabled: Boolean,
    ): Boolean = true
}
