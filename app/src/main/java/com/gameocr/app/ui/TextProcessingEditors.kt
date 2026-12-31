package com.gameocr.app.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.textprocessing.LuaErrorLocation
import com.gameocr.app.textprocessing.LuaFailureKind
import com.gameocr.app.textprocessing.LuaLimits
import com.gameocr.app.textprocessing.LuaRunResult
import com.gameocr.app.textprocessing.ReplacementIssue
import com.gameocr.app.textprocessing.ReplacementIssueKind
import com.gameocr.app.textprocessing.ReplacementRule
import com.gameocr.app.textprocessing.StringReplacementEngine
import com.gameocr.app.textprocessing.TextProcessingAction
import com.gameocr.app.textprocessing.TextProcessingListEdits
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val editorJson = Json { ignoreUnknownKeys = true }

private val ruleListSaver = Saver<MutableState<List<ReplacementRule>>, String>(
    save = { editorJson.encodeToString(ListSerializer(ReplacementRule.serializer()), it.value) },
    restore = { mutableStateOf(editorJson.decodeFromString(ListSerializer(ReplacementRule.serializer()), it)) },
)

private const val PREVIEW_DEBOUNCE_MS = 150L

// ---------------------------------------------------------------- string replacement

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReplacementActionEditor(
    initial: TextProcessingAction.StringReplacement,
    viewModel: TextProcessingViewModel,
    onSave: (TextProcessingAction.StringReplacement) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var rules by rememberSaveable(saver = ruleListSaver) { mutableStateOf(initial.rules) }
    var pendingRuleId by rememberSaveable(initial.id) { mutableStateOf<String?>(null) }
    var saveAttempted by rememberSaveable { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var sample by rememberSaveable { mutableStateOf("") }
    var preview by remember { mutableStateOf<String?>(null) }
    var syntaxExpanded by rememberSaveable { mutableStateOf(false) }
    var previewExpanded by rememberSaveable { mutableStateOf(true) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val issues = remember(rules) { StringReplacementEngine.validate(rules) }
    val shownIssues = if (saveAttempted) issues else emptyList()
    val dirty = name != initial.name || rules != initial.rules
    val requestBack = { if (dirty) showDiscard = true else onBack() }

    LaunchedEffect(rules, sample, issues.isEmpty()) {
        if (issues.isNotEmpty()) {
            preview = null
            return@LaunchedEffect
        }
        delay(PREVIEW_DEBOUNCE_MS)
        preview = viewModel.previewReplacement(rules, sample).text
    }

    BackHandler(onBack = requestBack)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.text_processing_type_replace)) },
                navigationIcon = {
                    IconButton(onClick = requestBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    TextButton(onClick = {
                        saveAttempted = true
                        if (issues.isEmpty()) {
                            onSave(initial.copy(name = name.trim().ifEmpty { initial.name }, rules = rules))
                        } else {
                            // Item 0 is the name, item 1 the summary banner; rules start at 2.
                            scope.launch { listState.animateScrollToItem(issues.first().ruleIndex + 2) }
                        }
                    }) { Text(stringResource(R.string.text_processing_save)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "name") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.text_processing_action_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "summary") {
                if (shownIssues.isNotEmpty()) {
                    ErrorBanner(stringResource(R.string.text_processing_error_summary, shownIssues.size))
                }
            }
            itemsIndexed(rules, key = { _, rule -> rule.id }) { index, rule ->
                RuleCard(
                    index = index,
                    rule = rule,
                    issue = shownIssues.firstOrNull { it.ruleId == rule.id },
                    canMoveUp = index > 0,
                    canMoveDown = index < rules.lastIndex,
                    onChange = { updated -> rules = rules.map { if (it.id == rule.id) updated else it } },
                    onMoveUp = { rules = TextProcessingListEdits.move(rules, index, index - 1) },
                    onMoveDown = { rules = TextProcessingListEdits.move(rules, index, index + 1) },
                    onDelete = { pendingRuleId = rule.id },
                )
            }
            item(key = "add-rule") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        .clickable { rules = rules + ReplacementRule() }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.text_processing_add_rule),
                        modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            item(key = "syntax") {
                ExpandableSection(
                    title = stringResource(R.string.text_processing_syntax_title),
                    expanded = syntaxExpanded,
                    onToggle = { syntaxExpanded = !syntaxExpanded },
                ) {
                    Text(
                        stringResource(R.string.text_processing_syntax_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(key = "preview") {
                ExpandableSection(
                    title = stringResource(R.string.text_processing_preview_title),
                    expanded = previewExpanded,
                    onToggle = { previewExpanded = !previewExpanded },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sample,
                            onValueChange = { sample = it },
                            label = { Text(stringResource(R.string.text_processing_preview_input)) },
                            textStyle = MonoBodyStyle,
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (issues.isNotEmpty()) {
                            Text(
                                stringResource(R.string.text_processing_preview_invalid),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else if (sample.isNotEmpty()) {
                            PreviewBlock(stringResource(R.string.text_processing_preview_before), sample, emphasized = false)
                            val after = preview
                            if (after != null) {
                                PreviewBlock(stringResource(R.string.text_processing_preview_after), after, emphasized = true)
                                if (after == sample) {
                                    Text(
                                        stringResource(R.string.text_processing_preview_unchanged),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRuleId?.let { id ->
        val index = rules.indexOfFirst { it.id == id }
        if (index >= 0) {
            ProcessingDeleteDialog(
                title = stringResource(R.string.text_processing_rule_delete),
                name = stringResource(R.string.text_processing_rule_label, index + 1),
                onDismiss = { pendingRuleId = null },
                onConfirm = {
                    rules = rules.filterNot { it.id == id }
                    pendingRuleId = null
                },
            )
        }
    }
    if (showDiscard) DiscardChangesDialog(onDismiss = { showDiscard = false }, onDiscard = {
        showDiscard = false
        onBack()
    })
}

@Composable
private fun RuleCard(
    index: Int,
    rule: ReplacementRule,
    issue: ReplacementIssue?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onChange: (ReplacementRule) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val findError = issue?.takeIf {
        it.kind == ReplacementIssueKind.EMPTY_FIND || it.kind == ReplacementIssueKind.INVALID_REGEX
    }
    val replaceError = issue?.takeIf {
        it.kind == ReplacementIssueKind.MISSING_GROUP || it.kind == ReplacementIssueKind.INVALID_REPLACEMENT
    }
    val fieldStyle = if (rule.regex) MonoBodyStyle else MaterialTheme.typography.bodyLarge
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(
            1.dp,
            if (issue != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.text_processing_rule_label, index + 1),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = FontFamily.Monospace,
                    color = if (issue != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.text_processing_move_up))
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.text_processing_move_down))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, stringResource(R.string.text_processing_rule_delete))
                }
            }
            Column(modifier = Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rule.find,
                    onValueChange = { onChange(rule.copy(find = it)) },
                    label = { Text(stringResource(R.string.text_processing_rule_find)) },
                    textStyle = fieldStyle,
                    isError = findError != null,
                    supportingText = findError?.let { { Text(replacementIssueMessage(it)) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rule.replacement,
                    onValueChange = { onChange(rule.copy(replacement = it)) },
                    label = { Text(stringResource(R.string.text_processing_rule_replace)) },
                    textStyle = fieldStyle,
                    isError = replaceError != null,
                    supportingText = {
                        Text(
                            replaceError?.let { replacementIssueMessage(it) }
                                ?: stringResource(R.string.text_processing_rule_replace_hint)
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RuleChip(R.string.text_processing_rule_regex, rule.regex) { onChange(rule.copy(regex = it)) }
                    RuleChip(R.string.text_processing_rule_case, rule.caseSensitive) {
                        onChange(rule.copy(caseSensitive = it))
                    }
                    RuleChip(R.string.text_processing_rule_exact, rule.exactMatch) { onChange(rule.copy(exactMatch = it)) }
                }
            }
        }
    }
}

@Composable
private fun RuleChip(label: Int, selected: Boolean, onChange: (Boolean) -> Unit) {
    FilterChip(
        selected = selected,
        onClick = { onChange(!selected) },
        label = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium) },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
        } else {
            null
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    )
}

@Composable
private fun replacementIssueMessage(issue: ReplacementIssue): String = when (issue.kind) {
    ReplacementIssueKind.EMPTY_FIND -> stringResource(R.string.text_processing_error_empty_find)
    ReplacementIssueKind.INVALID_REGEX -> stringResource(R.string.text_processing_error_regex, issue.detail)
    ReplacementIssueKind.MISSING_GROUP -> stringResource(R.string.text_processing_error_group, issue.detail)
    ReplacementIssueKind.INVALID_REPLACEMENT -> stringResource(R.string.text_processing_error_replacement, issue.detail)
}

@Composable
private fun PreviewBlock(label: String, text: String, emphasized: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(if (emphasized) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant)
                .then(
                    if (emphasized) {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                    } else {
                        Modifier
                    }
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(text, style = MonoBodyStyle)
        }
    }
}

// ---------------------------------------------------------------- Lua

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LuaActionEditor(
    initial: TextProcessingAction.LuaScript,
    viewModel: TextProcessingViewModel,
    onSave: (TextProcessingAction.LuaScript) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial.name) }
    var script by rememberSaveable { mutableStateOf(initial.script) }
    var sample by rememberSaveable { mutableStateOf("") }
    var apiExpanded by rememberSaveable { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<LuaRunResult, Long>?>(null) }
    var showDiscard by remember { mutableStateOf(false) }
    val lastFailure = remember(initial.id) { viewModel.lastLuaFailure(initial.id) }
    val scope = rememberCoroutineScope()

    val dirty = name != initial.name || script != initial.script
    val requestBack = { if (dirty) showDiscard = true else onBack() }
    val failedLine = (result?.first as? LuaRunResult.Failure)?.let { LuaErrorLocation.lineOf(it.detail) }

    BackHandler(onBack = requestBack)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.text_processing_type_lua)) },
                navigationIcon = {
                    IconButton(onClick = requestBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    TextButton(onClick = {
                        onSave(initial.copy(name = name.trim().ifEmpty { initial.name }, script = script))
                    }) { Text(stringResource(R.string.text_processing_save)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            lastFailure?.let { failure ->
                item(key = "last-failure") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.Error,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            stringResource(R.string.text_processing_lua_last_error, luaFailureMessage(failure)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            item(key = "name") {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.text_processing_action_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "code") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.text_processing_lua_code),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LuaCodeEditor(value = script, onValueChange = { script = it }, errorLine = failedLine)
                }
            }
            item(key = "api") {
                ExpandableSection(
                    title = stringResource(R.string.text_processing_lua_api_title),
                    expanded = apiExpanded,
                    onToggle = { apiExpanded = !apiExpanded },
                ) {
                    Text(
                        stringResource(
                            R.string.text_processing_lua_api_body,
                            LuaLimits.TIMEOUT_MS.toInt(),
                            LuaLimits.MEMORY_LIMIT_MB,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(key = "sample") {
                OutlinedTextField(
                    value = sample,
                    onValueChange = { sample = it },
                    label = { Text(stringResource(R.string.text_processing_preview_input)) },
                    textStyle = MonoBodyStyle,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "run") {
                Button(
                    enabled = !running,
                    onClick = {
                        running = true
                        scope.launch {
                            val startedAt = SystemClock.elapsedRealtime()
                            val outcome = viewModel.testLua(script, sample)
                            result = outcome to (SystemClock.elapsedRealtime() - startedAt)
                            running = false
                        }
                    },
                ) {
                    if (running) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Text(stringResource(R.string.text_processing_lua_run), modifier = Modifier.padding(start = 6.dp))
                }
            }
            result?.let { (outcome, elapsedMs) ->
                item(key = "result") { LuaResultCard(outcome = outcome, elapsedMs = elapsedMs, input = sample) }
            }
        }
    }

    if (showDiscard) DiscardChangesDialog(onDismiss = { showDiscard = false }, onDiscard = {
        showDiscard = false
        onBack()
    })
}

private val CodeBackground = Color(0xFF0F172A)
private val CodeText = Color(0xFFE2E8F0)
private val CodeGutter = Color(0xFF64748B)
private val CodeCursor = Color(0xFF93C5FD)
private val CodeSelectionColors = TextSelectionColors(
    handleColor = CodeCursor,
    backgroundColor = CodeCursor.copy(alpha = 0.32f),
)

internal val LuaCodeStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp, color = CodeText)

internal class LuaLineGutter(private val density: Density) {
    private val padding = with(density) { 8.dp.toPx() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = with(density) { LuaCodeStyle.fontSize.toPx() }
        textAlign = Paint.Align.RIGHT
    }
    private val digitWidth = paint.measureText("0")

    fun width(lineCount: Int) = with(density) {
        maxOf(36.dp, (digitWidth * lineCount.toString().length).toDp() + 16.dp)
    }

    fun draw(
        canvas: Canvas,
        layout: TextLayoutResult,
        left: Float,
        right: Float,
        errorLine: Int?,
        errorBackground: Color,
        errorNumber: Color,
    ) {
        for (index in 0 until layout.lineCount) {
            val isError = index + 1 == errorLine
            if (isError) {
                paint.color = errorBackground.toArgb()
                canvas.drawRect(left, layout.getLineTop(index), right, layout.getLineBottom(index), paint)
            }
            paint.color = (if (isError) errorNumber else CodeGutter).toArgb()
            paint.isFakeBoldText = isError
            canvas.drawText((index + 1).toString(), right - padding, layout.getLineBaseline(index), paint)
        }
    }
}

@Composable
private fun LuaCodeEditor(value: String, onValueChange: (String) -> Unit, errorLine: Int?) {
    var codeLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val density = LocalDensity.current
    val gutter = remember(density) { LuaLineGutter(density) }
    val gutterWidth = remember(gutter, value) { gutter.width(value.count { it == '\n' } + 1) }
    val errorBackground = MaterialTheme.colorScheme.error
    val errorNumber = MaterialTheme.colorScheme.onError
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(CodeBackground)
            .padding(vertical = 10.dp),
    ) {
        CompositionLocalProvider(LocalTextSelectionColors provides CodeSelectionColors) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                onTextLayout = { codeLayout = it },
                textStyle = LuaCodeStyle,
                cursorBrush = SolidColor(CodeCursor),
                modifier = Modifier
                    .fillMaxWidth()
                    // Keep the gutter outside horizontal scrolling and use the actual editor baselines.
                    .drawBehind {
                        val layout = codeLayout ?: return@drawBehind
                        val width = gutterWidth.roundToPx().toFloat()
                        val left = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - width
                        gutter.draw(
                            drawContext.canvas.nativeCanvas, layout, left, left + width,
                            errorLine, errorBackground, errorNumber,
                        )
                    }
                    .padding(start = gutterWidth)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 4.dp, end = 12.dp),
            )
        }
    }
}

@Composable
private fun LuaResultCard(outcome: LuaRunResult, elapsedMs: Long, input: String) {
    val failed = outcome is LuaRunResult.Failure
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (failed) MaterialTheme.colorScheme.errorContainer else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                if (failed) Icons.Default.Error else Icons.Default.CheckCircle,
                contentDescription = null,
                tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = if (failed) {
                    stringResource(R.string.text_processing_lua_result_failed)
                } else {
                    stringResource(R.string.text_processing_lua_result_ok, elapsedMs.toInt())
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (outcome is LuaRunResult.Failure) {
                Text(luaFailureMessage(outcome), style = MonoBodyStyle, color = MaterialTheme.colorScheme.error)
            }
            ResultField(
                label = stringResource(R.string.text_processing_lua_output),
                text = when (outcome) {
                    is LuaRunResult.Success -> outcome.output
                    is LuaRunResult.Failure -> input
                },
            )
            if (outcome.printed.isNotEmpty()) {
                ResultField(
                    label = stringResource(R.string.text_processing_lua_print),
                    text = outcome.printed.trimEnd('\n'),
                    muted = true,
                )
            }
        }
    }
}

@Composable
private fun ResultField(label: String, text: String, muted: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text,
            style = MonoBodyStyle,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun luaFailureMessage(failure: LuaRunResult.Failure): String = when (failure.kind) {
    LuaFailureKind.SYNTAX -> stringResource(R.string.text_processing_lua_error_syntax, failure.detail)
    LuaFailureKind.RUNTIME -> stringResource(R.string.text_processing_lua_error_runtime, failure.detail)
    LuaFailureKind.TIMEOUT -> stringResource(R.string.text_processing_lua_error_timeout, LuaLimits.TIMEOUT_MS.toInt())
    LuaFailureKind.MEMORY -> stringResource(R.string.text_processing_lua_error_memory, LuaLimits.MEMORY_LIMIT_MB)
    LuaFailureKind.BAD_RETURN -> stringResource(R.string.text_processing_lua_error_return, failure.detail)
    LuaFailureKind.MISSING_PROCESS -> stringResource(R.string.text_processing_lua_error_missing)
    LuaFailureKind.OUTPUT_TOO_LONG ->
        stringResource(R.string.text_processing_lua_error_output_too_long, LuaLimits.MAX_OUTPUT_CHARS)
    LuaFailureKind.UNAVAILABLE -> stringResource(R.string.text_processing_lua_error_unavailable)
}

// ---------------------------------------------------------------- shared

private val MonoBodyStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp)

@Composable
private fun ErrorBanner(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.errorContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
    }
}

@Composable
private fun ExpandableSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Box(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) { content() }
        }
    }
}

@Composable
private fun DiscardChangesDialog(onDismiss: () -> Unit, onDiscard: () -> Unit) {
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.text_processing_discard_title)) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(stringResource(R.string.text_processing_discard), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.text_processing_cancel)) }
        },
    )
}
