package com.gameocr.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.gameocr.app.R
import com.gameocr.app.BuildConfig
import com.gameocr.app.data.LogRepository
import com.gameocr.app.data.RuntimeLogCursor
import com.gameocr.app.data.RuntimeLogFilter
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

/**
 * 运行日志页：按任务分组倒序读取当天的日志摘要。
 *
 * - 每次触发（全屏 / 框选 / 输入框 / 选中文字）或会话（语音 / 自动翻译）是一张固定形状的卡片：
 *   结果摘要 + 耗时瀑布图 + 页脚，不展开不折叠；点卡片进入详情页看完整结果与逐步日志。
 * - 没有任务归属的条目（崩溃、服务级提示）仍用原来的单条卡片。
 * - 顶部 chip 过滤（全部 / 屏幕 / 仅提取文字 / 语音 / 错误）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(
    onBack: () -> Unit,
    viewModel: LogViewModel = hiltViewModel(),
    billingViewModel: BillingViewModel = hiltViewModel(),
) {
    var selectedTab by rememberSaveable { mutableStateOf(TASKS_TAB) }
    var pricingPage by remember { mutableStateOf<PricingPage?>(null) }
    var confirmResetStatistics by remember { mutableStateOf(false) }
    val activeTaskIds by viewModel.activeTaskIds.collectAsState()
    var filter by rememberSaveable { mutableStateOf(LogTaskFilter.ALL) }
    var openTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showExportOptions by remember { mutableStateOf(false) }
    var includeImagesInExport by remember { mutableStateOf(false) }
    var page by remember(filter) { mutableStateOf(LogScreenPage()) }
    var olderLoaded by remember(filter) { mutableStateOf(false) }
    var loadingOlder by remember(filter) { mutableStateOf(false) }
    var loadFailed by remember(filter) { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel) { viewModel.prune() }
    LaunchedEffect(filter) { listState.scrollToItem(0) }

    // Live tasks show a growing duration; tick only while one is running.
    val hasLiveTask = activeTaskIds.isNotEmpty()
    val nowMs by produceState(System.currentTimeMillis(), hasLiveTask) {
        value = System.currentTimeMillis()
        while (hasLiveTask) {
            delay(1_000L)
            value = System.currentTimeMillis()
        }
    }

    fun exportLogs(
        includeImages: Boolean,
        selectedEntries: List<LogRepository.Entry>? = null,
        messageOnly: Boolean = false,
    ) {
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val visitor: LogEntrySource = if (selectedEntries == null) {
                        { action -> viewModel.visit(filter, action) }
                    } else {
                        { action -> selectedEntries.all(action); Unit }
                    }
                    val count = selectedEntries?.size ?: viewModel.entryCount(filter)
                    val hasTrace = selectedEntries?.any { it.crashTracePath != null }
                        ?: viewModel.hasCrashTrace(filter)
                    writeStreamingLogExport(context, count, visitor, includeImages, hasTrace, messageOnly) {
                        ensureActive()
                    }
                }
                shareFile(context, file.first, file.second)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                snackbarHostState.showSnackbar(context.getString(
                    R.string.gallery_export_failed, error.message ?: error.javaClass.simpleName,
                ))
            }
        }
    }

    fun copyText(text: String, successMessage: String) {
        val copiedFull = copyToClipboardSafely(context, text)
        val msg = if (copiedFull) successMessage else context.getString(R.string.log_snack_copied_summary)
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    pricingPage?.let { page ->
        TokenPricingFlow(page = page, viewModel = billingViewModel, onNavigate = { pricingPage = it })
        return
    }

    if (confirmResetStatistics) {
        CatalystAlertDialog(
            onDismissRequest = { confirmResetStatistics = false },
            title = { Text(stringResource(R.string.billing_reset_title)) },
            text = { Text(stringResource(R.string.billing_reset_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmResetStatistics = false
                    billingViewModel.resetStatistics()
                }) {
                    Text(stringResource(R.string.billing_reset_stats), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResetStatistics = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    openTaskId?.let { taskId ->
        val detail by produceState<Pair<Boolean, LogTaskSummary?>>(false to null, taskId) {
            viewModel.changes.collect { value = true to viewModel.detail(taskId) }
        }
        val summary = detail.second?.withActivity(taskId in activeTaskIds, nowMs)
        LogTaskDetailScreen(
            summary = summary,
            snackbarHostState = snackbarHostState,
            onBack = { openTaskId = null },
            onCopyTask = { task ->
                scope.launch {
                    val text = withContext(Dispatchers.Default) {
                        clipLogText(context, task.entries.size) { action -> task.entries.asReversed().all(action); Unit }
                    }
                    copyText(text, context.getString(R.string.log_snack_copied_format, task.entries.size))
                }
            },
            onShareTask = { task ->
                exportLogs(includeImages = false, selectedEntries = task.entries.asReversed())
            },
            onCopyResult = { task ->
                scope.launch {
                    val text = withContext(Dispatchers.Default) { task.resultText() }
                    copyText(text, context.getString(R.string.log_task_snack_result_copied))
                }
            },
            loading = !detail.first,
        )
        return
    }

    // 不拦系统返回手势 / 物理键的话会走 ComponentActivity 默认行为 = 退出 App。
    // 跟 SettingsScreen 的 BackHandler 保持一致：回主屏。
    BackHandler { onBack() }

    LaunchedEffect(filter, selectedTab) {
        if (selectedTab == TASKS_TAB) {
            viewModel.changes.collect {
                val latest = viewModel.page(filter, LOG_PAGE_SIZE)
                if (!olderLoaded || latest.dayStart != page.dayStart || latest.total < page.total || latest.total == 0) {
                    page = latest
                    olderLoaded = false
                    loadFailed = false
                } else {
                    page = latest.copy(items = mergeLogItems(latest.items, page.items), next = page.next)
                }
            }
        }
    }
    val footerVisible by remember {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == LOG_LOAD_FOOTER }
        }
    }
    val loadMore = selectedTab == TASKS_TAB && footerVisible && !loadFailed
    val cursor = page.next
    LaunchedEffect(filter, loadMore, cursor) {
        if (!loadMore || cursor == null) return@LaunchedEffect
        loadingOlder = true
        try {
            val older = viewModel.page(filter, LOG_PAGE_SIZE, cursor)
            if (older.dayStart != page.dayStart || older.total < page.total) {
                page = viewModel.page(filter, LOG_PAGE_SIZE)
                olderLoaded = false
            } else {
                page = older.copy(items = mergeLogItems(page.items, older.items))
                olderLoaded = true
            }
        } catch (_: SQLiteException) {
            loadFailed = true
        } finally {
            loadingOlder = false
        }
    }
    val displayed = page.items
    val running = remember(displayed, activeTaskIds) {
        displayed.filter { it is LogListItem.Task && it.summary.id in activeTaskIds }
    }
    val recent = remember(displayed, running) { displayed - running.toSet() }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.main_logs)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    if (selectedTab == BILLING_TAB) {
                        IconButton(onClick = { pricingPage = PricingPage.Overview }) {
                            Icon(Icons.Default.Tune, contentDescription = stringResource(R.string.pricing_title))
                        }
                        IconButton(onClick = { confirmResetStatistics = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.billing_reset_stats))
                        }
                        return@TopAppBar
                    }
                    IconButton(
                        enabled = displayed.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                val (count, text) = withContext(Dispatchers.IO) {
                                    val count = viewModel.entryCount(filter)
                                    count to clipLogText(context, count) { action -> viewModel.visit(filter, action) }
                                }
                                copyText(text, context.getString(R.string.log_snack_copied_format, count))
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = stringResource(R.string.log_copy))
                    }
                    IconButton(
                        enabled = displayed.isNotEmpty(),
                        onClick = {
                            includeImagesInExport = false
                            showExportOptions = true
                        }
                    ) {
                        Icon(Icons.Default.Share, contentDescription = stringResource(R.string.log_share))
                    }
                    IconButton(onClick = { viewModel.clear() }) {
                        Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.log_clear))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                listOf(R.string.log_tab_tasks, R.string.log_tab_billing).forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(stringResource(label)) },
                    )
                }
            }
            if (selectedTab == BILLING_TAB) {
                LogBillingTab(billingViewModel)
                return@Column
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LogTaskFilter.entries.forEach { option ->
                    FilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = {
                            Text(
                                when (option) {
                                    LogTaskFilter.ALL -> stringResource(R.string.log_filter_all_format, page.allCount)
                                    LogTaskFilter.SCREEN -> stringResource(R.string.log_filter_screen)
                                    LogTaskFilter.TEXT_ONLY -> stringResource(R.string.log_filter_text_only)
                                    LogTaskFilter.SPEECH -> stringResource(R.string.log_filter_speech)
                                    LogTaskFilter.ERRORS -> stringResource(R.string.log_filter_errors)
                                }
                            )
                        }
                    )
                }
            }
            if (displayed.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(if (page.allCount == 0) R.string.log_empty_no_logs else R.string.log_empty_no_match),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 12.dp,
                        vertical = 4.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fun section(titleRes: Int, key: String, items: List<LogListItem>) {
                        if (items.isEmpty()) return
                        item(key = key) { LogSectionHeader(stringResource(titleRes)) }
                        items(items, key = { it.key }) { item ->
                            when (item) {
                                is LogListItem.Task -> LogTaskCard(
                                    summary = if (item.summary.id in activeTaskIds) item.summary.withActivity(true, nowMs)
                                    else item.summary,
                                    onOpen = { openTaskId = item.summary.id },
                                )
                                is LogListItem.Single -> LogCard(
                                    e = item.entry,
                                    messageTruncated = item.messageTruncated,
                                    loadFull = { viewModel.readEntry(item.entry.id) ?: item.entry },
                                    onCopyFull = { message ->
                                        copyText(message, context.getString(R.string.log_snack_copied_full))
                                    },
                                    onShareFull = { entry ->
                                        exportLogs(includeImages = false, selectedEntries = listOf(entry), messageOnly = true)
                                    }
                                )
                            }
                        }
                    }
                    section(R.string.log_section_running, "section_running", running)
                    section(R.string.log_section_recent, "section_recent", recent)
                    item(key = LOG_LOAD_FOOTER) {
                        LogListFooter(
                            hasMore = page.next != null,
                            totalCount = page.total,
                            loading = loadingOlder,
                            failed = loadFailed,
                            onRetry = { loadFailed = false },
                        )
                    }
                    item(key = "footer_spacer") { Box(modifier = Modifier.size(24.dp)) }
                }
            }
        }
    }
    if (showExportOptions) {
        ExportLogDialog(
            hasImages = page.hasImages,
            includeImages = includeImagesInExport,
            onIncludeImagesChange = { includeImagesInExport = it },
            onDismiss = { showExportOptions = false },
            onExport = { includeImages ->
                showExportOptions = false
                exportLogs(includeImages = includeImages)
            }
        )
    }
}

/** Inline screenshot for a log line, opening the full-size dialog on tap. */
@Composable
internal fun LogEntryImage(path: String) {
    var expanded by remember(path) { mutableStateOf(false) }
    LogImagePreview(path = path, onOpen = { expanded = true })
    if (expanded) LogImageDialog(path = path, onDismiss = { expanded = false })
}

@Composable
private fun LogListFooter(
    hasMore: Boolean,
    totalCount: Int,
    loading: Boolean,
    failed: Boolean,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            failed -> TextButton(onClick = onRetry) { Text(stringResource(R.string.log_load_retry)) }
            loading -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            !hasMore -> Text(
                stringResource(R.string.log_all_loaded_format, totalCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExportLogDialog(
    hasImages: Boolean,
    includeImages: Boolean,
    onIncludeImagesChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onExport: (includeImages: Boolean) -> Unit,
) {
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.log_export_options_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.log_export_options_message),
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = hasImages) {
                            onIncludeImagesChange(!includeImages)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = includeImages && hasImages,
                        enabled = hasImages,
                        onCheckedChange = { checked -> onIncludeImagesChange(checked) }
                    )
                    Text(
                        stringResource(
                            if (hasImages) {
                                R.string.log_export_include_images
                            } else {
                                R.string.log_export_include_images_unavailable
                            }
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (hasImages) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onExport(includeImages && hasImages) }) {
                Text(stringResource(R.string.log_export_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.log_export_cancel))
            }
        }
    )
}

@Composable
private fun LogCard(
    e: LogRepository.Entry,
    messageTruncated: Boolean,
    loadFull: suspend () -> LogRepository.Entry,
    onCopyFull: (String) -> Unit,
    onShareFull: (LogRepository.Entry) -> Unit,
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    var expanded by remember(e.id) { mutableStateOf(false) }
    var fullMessage by remember(e.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var expandedImagePath by remember(e.imagePath) { mutableStateOf<String?>(null) }
    val levelColor = when (e.level) {
        LogRepository.Level.ERROR -> MaterialTheme.colorScheme.error
        LogRepository.Level.WARN -> Color(0xFFE6A23C)
        LogRepository.Level.INFO -> MaterialTheme.colorScheme.primary
    }
    val categoryLabel = stringResource(
        when (e.category) {
            LogRepository.Category.CAPTURE -> R.string.log_category_capture
            LogRepository.Category.OCR -> R.string.log_category_ocr
            LogRepository.Category.TRANSLATE -> R.string.log_category_translate
            LogRepository.Category.CRASH -> R.string.log_category_crash
            LogRepository.Category.SPEECH -> R.string.log_category_speech
        }
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    timeFmt.format(Date(e.timestamp)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
                Box(
                    modifier = Modifier
                        .background(
                            levelColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        categoryLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = levelColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                e.elapsedMs?.let { elapsed ->
                    Text(
                        formatLogElapsedMs(elapsed),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            if (e.source != null && e.translated != null) {
                Text(
                    stringResource(R.string.log_card_source_format, e.source),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.log_card_translated_format, e.translated),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            } else {
                val preview = remember(e.message, expanded, fullMessage) {
                    if (expanded) {
                        LogPreview(fullMessage ?: e.message, truncated = false, omittedChars = 0)
                    } else {
                        previewLogText(e.message)
                    }
                }
                Text(
                    preview.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (e.level == LogRepository.Level.ERROR)
                        MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface
                )
                if (preview.truncated || messageTruncated || expanded) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = {
                            if (expanded) {
                                expanded = false
                                fullMessage = null
                            } else {
                                scope.launch {
                                    fullMessage = loadFull().message
                                    expanded = true
                                }
                            }
                        }) {
                            Text(
                                stringResource(
                                    if (expanded) R.string.log_action_collapse else R.string.log_action_expand_full
                                )
                            )
                        }
                        TextButton(onClick = { scope.launch { onCopyFull(loadFull().message) } }) {
                            Text(stringResource(R.string.log_action_copy_full))
                        }
                        TextButton(onClick = { scope.launch { onShareFull(loadFull()) } }) {
                            Text(stringResource(R.string.log_action_share_full))
                        }
                    }
                }
            }
            e.imagePath?.let { path ->
                LogImagePreview(
                    path = path,
                    onOpen = { expandedImagePath = path }
                )
            }
        }
    }
    expandedImagePath?.let { path ->
        LogImageDialog(
            path = path,
            onDismiss = { expandedImagePath = null }
        )
    }
}

@Composable
private fun LogImagePreview(
    path: String,
    onOpen: () -> Unit,
) {
    val image = remember(path) { decodeLogImagePreview(path) }
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = stringResource(R.string.log_capture_image_content_description),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .clickable(onClick = onOpen),
            contentScale = ContentScale.Fit
        )
    } else {
        Text(
            stringResource(R.string.log_capture_image_missing_format, path),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LogImageDialog(
    path: String,
    onDismiss: () -> Unit,
) {
    val image = remember(path) {
        decodeLogImagePreview(path, maxDimension = LOG_IMAGE_DIALOG_MAX_DIMENSION)
    }
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.log_capture_image_dialog_title)) },
        text = {
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = stringResource(R.string.log_capture_image_content_description),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Text(
                    stringResource(R.string.log_capture_image_missing_format, path),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close))
            }
        }
    )
}

@HiltViewModel
class LogViewModel @Inject constructor(
    private val repo: LogRepository
) : ViewModel() {
    val activeTaskIds = repo.activeTaskIds
    internal val changes = repo.changes
    fun clear() = repo.clear()
    internal fun prune() = repo.pruneRuntimeLogs()

    internal suspend fun page(filter: LogTaskFilter, limit: Int, after: RuntimeLogCursor? = null): LogScreenPage {
        val crashes = crashItems(filter)
        val stored = repo.page(filter.storageFilter, limit + 1, after)
        return withContext(Dispatchers.Default) {
            val runtime = stored.cards.mapNotNull { card ->
                val entry = card.preview.firstOrNull() ?: return@mapNotNull null
                if (entry.task == null) LogListItem.Single(entry, card.messageTruncated)
                else LogListItem.Task(
                    summarizeLogTask(card.preview, live = false, nowMs = card.lastAt, originOverride = card.origin)
                        .copy(storedLevel = card.level, pairCount = card.pairCount),
                )
            }
            val eligibleCrashes = crashes.filter { after == null || after.includes(it.sortTimestamp, it.key) }
            val sorted = mergeLogItems(runtime, eligibleCrashes)
            val displayed = sorted.take(limit)
            LogScreenPage(
                displayed,
                stored.total + crashes.size,
                stored.allCount + crashItems(LogTaskFilter.ALL).size,
                stored.hasImages,
                stored.dayStart,
                displayed.lastOrNull()?.takeIf { sorted.size > limit }?.let {
                    RuntimeLogCursor(it.sortTimestamp, it.key)
                },
            )
        }
    }

    internal suspend fun detail(id: Long): LogTaskSummary? {
        val records = repo.readTask(id)
        if (records.isEmpty()) return null
        return withContext(Dispatchers.Default) {
            summarizeLogTask(records, live = false, nowMs = records.last().timestamp)
        }
    }

    internal suspend fun readEntry(id: Long) = repo.readEntry(id)

    internal fun entryCount(filter: LogTaskFilter) =
        repo.countRuntimeEntries(filter.storageFilter) + crashItems(filter).size

    internal fun hasCrashTrace(filter: LogTaskFilter) = crashItems(filter).any { it.entry.crashTracePath != null }

    internal fun visit(filter: LogTaskFilter, visitor: (LogRepository.Entry) -> Boolean) {
        val crashes = crashItems(filter).asReversed().iterator()
        var crash = if (crashes.hasNext()) crashes.next().entry else null
        var keepReading = true
        repo.visitRuntimeEntries(filter.storageFilter) { entry ->
            while (keepReading && crash != null && crash!!.timestamp >= entry.timestamp) {
                keepReading = visitor(crash!!)
                crash = if (crashes.hasNext()) crashes.next().entry else null
            }
            keepReading = keepReading && visitor(entry)
            keepReading
        }
        while (keepReading && crash != null) {
            keepReading = visitor(checkNotNull(crash))
            crash = if (crashes.hasNext()) crashes.next().entry else null
        }
    }

    private fun crashItems(filter: LogTaskFilter) =
        repo.entries.value.map { LogListItem.Single(it) }.filter { it.matches(filter) }
}

internal data class LogScreenPage(
    val items: List<LogListItem> = emptyList(),
    val total: Int = 0,
    val allCount: Int = 0,
    val hasImages: Boolean = false,
    val dayStart: Long? = null,
    val next: RuntimeLogCursor? = null,
)

internal fun mergeLogItems(preferred: List<LogListItem>, other: List<LogListItem>): List<LogListItem> =
    (preferred + other).distinctBy { it.key }.sortedWith(
        compareByDescending<LogListItem> { it.sortTimestamp }.thenByDescending { it.key },
    )

private val LogTaskFilter.storageFilter: RuntimeLogFilter
    get() = when (this) {
        LogTaskFilter.ALL -> RuntimeLogFilter.ALL
        LogTaskFilter.SCREEN -> RuntimeLogFilter.SCREEN
        LogTaskFilter.TEXT_ONLY -> RuntimeLogFilter.TEXT_ONLY
        LogTaskFilter.SPEECH -> RuntimeLogFilter.SPEECH
        LogTaskFilter.ERRORS -> RuntimeLogFilter.ERRORS
    }

private fun LogTaskSummary.withActivity(active: Boolean, now: Long): LogTaskSummary =
    if (active) copy(live = true, durationMs = maxOf(durationMs, now - originMs)) else this

/**
 * 把当前显示的日志渲染为纯文本，方便复制 / 分享。
 * 格式（每条一段）：
 *   2026-06-23 15:21:08 [OCR/INFO] 识别到 3 段 [PADDLE_ONNX]: #1 ... | #2 ...
 *   原文：你好
 *   译文：Hello
 *
 * 顺序按传入的 entries 顺序（UI 已经按倒序展示，导出时也保持倒序）。
 */
private typealias LogEntrySource = ((LogRepository.Entry) -> Boolean) -> Unit

private class LogTextWriter(
    private val context: Context,
    private val output: Appendable,
) {
    val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun header(count: Int) {
        output.append(context.getString(R.string.log_export_header_format, count)).append('\n')
        output.append(context.getString(R.string.log_export_export_time)).append(ts.format(Date())).append('\n')
        output.append("─".repeat(40)).append('\n')
    }

    fun entry(e: LogRepository.Entry) {
        val cat = context.getString(
            when (e.category) {
                LogRepository.Category.CAPTURE -> R.string.log_category_capture
                LogRepository.Category.OCR -> R.string.log_category_ocr
                LogRepository.Category.TRANSLATE -> R.string.log_category_translate
                LogRepository.Category.CRASH -> R.string.log_category_crash
                LogRepository.Category.SPEECH -> R.string.log_category_speech
            }
        )
        output.append(ts.format(Date(e.timestamp)))
            .append(" [").append(cat).append('/').append(e.level.name).append(']')
        e.task?.let { output.append(" [task ").append(it.id.toString()).append(' ').append(it.kind.name).append(']') }
        e.elapsedMs?.let { output.append(" [").append(formatLogElapsedMs(it)).append(']') }
        output.append(' ')
            .append(e.message).append('\n')
        if (e.source != null) output.append("  ").append(context.getString(R.string.log_export_source)).append(e.source).append('\n')
        if (e.translated != null) output.append("  ").append(context.getString(R.string.log_export_translated)).append(e.translated).append('\n')
        if (e.imagePath != null) output.append("  ").append(context.getString(R.string.log_export_image)).append(e.imagePath).append('\n')
    }
}

private fun clipLogText(context: Context, count: Int, visit: LogEntrySource): String {
    val limit = CLIPBOARD_SUMMARY_THRESHOLD_CHARS + 1
    val text = StringBuilder()
    val output = object : Appendable {
        override fun append(value: CharSequence?): Appendable {
            val chars = value ?: "null"
            return append(chars, 0, chars.length)
        }

        override fun append(value: CharSequence?, start: Int, end: Int): Appendable {
            val chars = value ?: "null"
            text.append(chars, start, start + minOf(end - start, limit - text.length))
            return this
        }

        override fun append(value: Char): Appendable {
            if (text.length < limit) text.append(value)
            return this
        }
    }
    val writer = LogTextWriter(context, output)
    writer.header(count)
    visit { entry ->
        writer.entry(entry)
        text.length < limit
    }
    return text.toString()
}

internal data class LogPreview(
    val text: String,
    val truncated: Boolean,
    val omittedChars: Int,
)

internal fun previewLogText(
    text: String,
    maxChars: Int = LOG_PREVIEW_MAX_CHARS,
    maxLines: Int = LOG_PREVIEW_MAX_LINES,
): LogPreview {
    if (text.length <= maxChars && text.count { it == '\n' } < maxLines) {
        return LogPreview(text, truncated = false, omittedChars = 0)
    }

    var end = 0
    var lines = 1
    while (end < text.length && end < maxChars && lines <= maxLines) {
        if (text[end] == '\n') {
            lines++
            if (lines > maxLines) break
        }
        end++
    }
    val preview = text.take(end).trimEnd()
    return LogPreview(
        text = preview,
        truncated = true,
        omittedChars = text.length - preview.length,
    )
}

internal fun shouldTruncateLogForClipboard(text: String): Boolean =
    text.length > CLIPBOARD_SUMMARY_THRESHOLD_CHARS

internal fun formatLogElapsedMs(elapsedMs: Long): String {
    val safe = elapsedMs.coerceAtLeast(0L)
    return when {
        safe < 1_000L -> "${safe}ms"
        safe < 10_000L -> String.format(Locale.US, "%.1fs", safe / 1_000.0)
        else -> "${(safe + 500L) / 1_000L}s"
    }
}

internal fun calculateImagePreviewSampleSize(width: Int, height: Int, maxDimension: Int): Int {
    if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
    val largest = maxOf(width, height)
    var sampleSize = 1
    while (largest / (sampleSize * 2) >= maxDimension) {
        sampleSize *= 2
    }
    return sampleSize
}

private fun decodeLogImagePreview(
    path: String,
    maxDimension: Int = LOG_IMAGE_PREVIEW_MAX_DIMENSION
): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }
    BitmapFactory.decodeFile(path, bounds)
    val options = BitmapFactory.Options().apply {
        inSampleSize = calculateImagePreviewSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            maxDimension = maxDimension
        )
    }
    BitmapFactory.decodeFile(path, options)?.asImageBitmap()
}.getOrNull()

private fun copyToClipboardSafely(context: Context, text: String): Boolean {
    val clipboardText = if (shouldTruncateLogForClipboard(text)) {
        previewLogText(text, maxChars = MAX_SAFE_CLIPBOARD_CHARS, maxLines = Int.MAX_VALUE).text
    } else {
        text
    }
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val copied = runCatching {
        cm.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.log_clipboard_label), clipboardText))
    }.isSuccess
    return copied && clipboardText === text
}

private fun writeStreamingLogExport(
    context: Context,
    count: Int,
    visit: LogEntrySource,
    includeImages: Boolean,
    hasTrace: Boolean,
    messageOnly: Boolean,
    checkCancelled: () -> Unit,
): Pair<File, String> {
    val directory = File(context.cacheDir, "log_exports")
    fun writeText(output: Appendable) {
        val writer = LogTextWriter(context, output)
        if (!messageOnly) writer.header(count)
        visit { entry ->
            checkCancelled()
            if (messageOnly) output.append(entry.message) else writer.entry(entry)
            true
        }
    }
    if (!includeImages && !hasTrace) {
        return writeLogTextFile(directory, BuildConfig.VERSION_NAME) { writeText(it) } to "text/plain"
    }
    check(directory.mkdirs() || directory.isDirectory)
    val file = File.createTempFile("screen-translator-log-", ".zip", directory)
    try {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("screen-translator-log.txt"))
            val output = OutputStreamWriter(zip, Charsets.UTF_8).buffered()
            writeText(output)
            output.flush()
            zip.closeEntry()
            writeLogAttachments(zip, visit, includeImages, checkCancelled)
        }
        return file to "application/zip"
    } catch (error: Exception) {
        file.delete()
        throw error
    }
}

internal enum class LogExportKind { TEXT_FILE, ARCHIVE }

internal fun logExportKind(entries: List<LogRepository.Entry>, includeImages: Boolean): LogExportKind = when {
    includeImages || entries.any { it.crashTracePath != null } -> LogExportKind.ARCHIVE
    else -> LogExportKind.TEXT_FILE
}

internal fun writeLogZip(
    output: OutputStream,
    text: String,
    entries: List<LogRepository.Entry>,
    includeImages: Boolean,
) {
    ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry("screen-translator-log.txt"))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()

        writeLogAttachments(zip, { action -> entries.all(action); Unit }, includeImages)
    }
}

private fun writeLogAttachments(
    zip: ZipOutputStream,
    visit: LogEntrySource,
    includeImages: Boolean,
    checkCancelled: () -> Unit = {},
) {
    val usedNames = mutableSetOf("screen-translator-log.txt")
    val addedTraces = mutableSetOf<String>()
    fun add(path: String, name: String) {
        val file = File(path)
        if (!file.isFile) return
        zip.putNextEntry(ZipEntry(uniqueZipEntryName(name, usedNames)))
        file.inputStream().buffered().use { it.copyTo(zip) }
        zip.closeEntry()
    }
    visit { entry ->
        checkCancelled()
        entry.crashTracePath?.takeIf(addedTraces::add)?.let { path ->
            add(path, "crash/${sanitizeZipFileName(File(path).name)}")
        }
        if (includeImages) entry.imagePath?.let { add(it, zipImageEntryName(entry.id, it)) }
        true
    }
}

internal fun zipImageEntryName(logId: Long, imagePath: String): String {
    val rawName = imagePath.substringAfterLast('/').substringAfterLast('\\')
    return "images/$logId-${sanitizeZipFileName(rawName)}"
}

internal fun sanitizeZipFileName(rawName: String): String {
    val safe = rawName
        .trim()
        .map { ch ->
            if (ch.isLetterOrDigit() || ch == '.' || ch == '-' || ch == '_') ch else '-'
        }
        .joinToString("")
        .trim('-')
    return safe.ifBlank { "image.png" }
}

internal fun uniqueZipEntryName(preferred: String, usedNames: MutableSet<String>): String {
    if (usedNames.add(preferred)) return preferred
    val nameStart = preferred.lastIndexOf('/') + 1
    val dot = preferred.lastIndexOf('.').takeIf { it > nameStart }
    val stem = if (dot != null) preferred.substring(0, dot) else preferred
    val ext = if (dot != null) preferred.substring(dot) else ""
    var index = 2
    while (true) {
        val candidate = "$stem-$index$ext"
        if (usedNames.add(candidate)) return candidate
        index++
    }
}

private fun shareFile(context: Context, file: File, mimeType: String) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.logfileprovider",
        file
    )
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, context.getString(R.string.log_clipboard_label), uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, context.getString(R.string.log_share_chooser))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(chooser)
}

private const val LOG_PREVIEW_MAX_CHARS = 2 * 1024
private const val LOG_PREVIEW_MAX_LINES = 80
private const val LOG_PAGE_SIZE = 50
private const val LOG_LOAD_FOOTER = "log_load_footer"
private const val LOG_IMAGE_PREVIEW_MAX_DIMENSION = 720
private const val LOG_IMAGE_DIALOG_MAX_DIMENSION = 1600
private const val CLIPBOARD_SUMMARY_THRESHOLD_CHARS = 256 * 1024
private const val MAX_SAFE_CLIPBOARD_CHARS = 64 * 1024
private const val TASKS_TAB = 0
private const val BILLING_TAB = 1
