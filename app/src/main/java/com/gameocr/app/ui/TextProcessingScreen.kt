package com.gameocr.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.gameocr.app.R
import com.gameocr.app.textprocessing.TextProcessingAction
import com.gameocr.app.textprocessing.TextProcessingStage
import com.gameocr.app.textprocessing.TextProcessingStageConfig

/** Settings › 翻译引擎 entry, directly below the translation library. */
@Composable
internal fun TextProcessingSettingsLink(onClick: () -> Unit) {
    SettingsLinkCell(
        label = stringResource(R.string.settings_text_processing),
        onClick = onClick,
    )
}

private enum class NewActionType { REPLACE, LUA }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextProcessingScreen(
    onBack: () -> Unit,
    viewModel: TextProcessingViewModel = hiltViewModel(),
) {
    val config by viewModel.config.collectAsState()
    var selectedTab by rememberSaveable { mutableStateOf(TextProcessingStage.PRE_TRANSLATION) }
    var addMenuExpanded by rememberSaveable { mutableStateOf(false) }
    // Editor route: an existing action id, or a new action of the given type.
    var editingActionId by rememberSaveable { mutableStateOf<String?>(null) }
    var newActionType by rememberSaveable { mutableStateOf<NewActionType?>(null) }
    var editingStage by rememberSaveable { mutableStateOf(TextProcessingStage.PRE_TRANSLATION) }
    var pendingDelete by remember { mutableStateOf<TextProcessingAction?>(null) }

    val loaded = config
    val closeEditor = {
        editingActionId = null
        newActionType = null
    }
    if (loaded != null && (editingActionId != null || newActionType != null)) {
        val existing = editingActionId?.let { id -> loaded.stage(editingStage).actions.firstOrNull { it.id == id } }
        val initial: TextProcessingAction? = existing ?: when (newActionType) {
            NewActionType.REPLACE -> TextProcessingAction.StringReplacement(
                name = stringResource(R.string.text_processing_type_replace),
                rules = listOf(com.gameocr.app.textprocessing.ReplacementRule()),
            )
            NewActionType.LUA -> TextProcessingAction.LuaScript(
                name = stringResource(R.string.text_processing_type_lua),
                script = stringResource(R.string.text_processing_lua_template),
            )
            null -> null
        }
        when (val action = remember(editingActionId, newActionType) { initial }) {
            is TextProcessingAction.StringReplacement -> {
                ReplacementActionEditor(
                    initial = action,
                    viewModel = viewModel,
                    onSave = { saved ->
                        viewModel.saveAction(editingStage, saved)
                        closeEditor()
                    },
                    onBack = closeEditor,
                )
                return
            }
            is TextProcessingAction.LuaScript -> {
                LuaActionEditor(
                    initial = action,
                    viewModel = viewModel,
                    onSave = { saved ->
                        viewModel.saveAction(editingStage, saved)
                        closeEditor()
                    },
                    onBack = closeEditor,
                )
                return
            }
            null -> closeEditor()
        }
    }

    BackHandler {
        if (addMenuExpanded) addMenuExpanded = false else onBack()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.text_processing_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            AddActionFabMenu(
                expanded = addMenuExpanded,
                onExpandedChange = { addMenuExpanded = it },
                onAdd = { type ->
                    addMenuExpanded = false
                    editingStage = selectedTab
                    editingActionId = null
                    newActionType = type
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                SecondaryTabRow(selectedTabIndex = selectedTab.ordinal) {
                    TextProcessingStage.entries.forEach { stage ->
                        Tab(
                            selected = selectedTab == stage,
                            onClick = { selectedTab = stage },
                            text = { Text(stringResource(stageTabLabel(stage))) },
                        )
                    }
                }
                if (loaded != null) {
                    StageActionList(
                        stage = selectedTab,
                        config = loaded.stage(selectedTab),
                        onStageEnabledChange = { viewModel.setStageEnabled(selectedTab, it) },
                        onActionEnabledChange = { id, enabled -> viewModel.setActionEnabled(selectedTab, id, enabled) },
                        onMove = { from, to -> viewModel.moveAction(selectedTab, from, to) },
                        onEdit = { action ->
                            editingStage = selectedTab
                            newActionType = null
                            editingActionId = action.id
                        },
                        onDelete = { pendingDelete = it },
                    )
                }
            }
            if (addMenuExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { addMenuExpanded = false },
                )
            }
        }
    }

    pendingDelete?.let { action ->
        ProcessingDeleteDialog(
            title = stringResource(R.string.text_processing_delete_confirm_title),
            name = action.name,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                viewModel.deleteAction(selectedTab, action.id)
                pendingDelete = null
            },
        )
    }
}

@Composable
internal fun ProcessingDeleteDialog(
    title: String,
    name: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(stringResource(R.string.text_processing_delete_confirm_message, name)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.text_processing_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.text_processing_cancel))
            }
        },
    )
}

private fun stageTabLabel(stage: TextProcessingStage): Int = when (stage) {
    TextProcessingStage.PRE_TRANSLATION -> R.string.text_processing_tab_pre
    TextProcessingStage.POST_TRANSLATION -> R.string.text_processing_tab_post
}

@Composable
private fun StageActionList(
    stage: TextProcessingStage,
    config: TextProcessingStageConfig,
    onStageEnabledChange: (Boolean) -> Unit,
    onActionEnabledChange: (String, Boolean) -> Unit,
    onMove: (Int, Int) -> Unit,
    onEdit: (TextProcessingAction) -> Unit,
    onDelete: (TextProcessingAction) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "stage-switch-${stage.name}") {
            StageSwitchCard(stage = stage, enabled = config.enabled, onChange = onStageEnabledChange)
        }
        if (config.actions.isEmpty()) {
            item(key = "empty") { EmptyActions() }
        }
        itemsIndexed(config.actions, key = { _, action -> action.id }) { index, action ->
            ActionCard(
                number = index + 1,
                action = action,
                active = config.enabled && action.enabled,
                canMoveUp = index > 0,
                canMoveDown = index < config.actions.lastIndex,
                onEnabledChange = { onActionEnabledChange(action.id, it) },
                onMoveUp = { onMove(index, index - 1) },
                onMoveDown = { onMove(index, index + 1) },
                onEdit = { onEdit(action) },
                onDelete = { onDelete(action) },
            )
        }
    }
}

@Composable
private fun StageSwitchCard(stage: TextProcessingStage, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(
                    if (stage == TextProcessingStage.PRE_TRANSLATION) R.string.text_processing_stage_pre_switch
                    else R.string.text_processing_stage_post_switch
                ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            SettingsSwitch(checked = enabled, onChange = onChange)
        }
    }
}

@Composable
private fun EmptyActions() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.AccountTree,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = stringResource(R.string.text_processing_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionCard(
    number: Int,
    action: TextProcessingAction,
    active: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(onClick = onEdit, onLongClick = { menuExpanded = true }),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ActionNumber(number = number, active = active)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = action.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            imageVector = if (action is TextProcessingAction.LuaScript) Icons.Default.Code else Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = when (action) {
                                is TextProcessingAction.StringReplacement ->
                                    stringResource(R.string.text_processing_replace_summary, action.rules.size)
                                is TextProcessingAction.LuaScript -> stringResource(R.string.text_processing_lua_summary)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column {
                    IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Default.KeyboardArrowUp,
                            stringResource(R.string.text_processing_move_up),
                            modifier = Modifier.alpha(if (canMoveUp) 1f else 0.3f),
                        )
                    }
                    IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            stringResource(R.string.text_processing_move_down),
                            modifier = Modifier.alpha(if (canMoveDown) 1f else 0.3f),
                        )
                    }
                }
                SettingsSwitch(checked = action.enabled, onChange = onEnabledChange)
            }
        }
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.text_processing_edit)) },
                onClick = { menuExpanded = false; onEdit() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.text_processing_move_up)) },
                enabled = canMoveUp,
                onClick = { menuExpanded = false; onMoveUp() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.text_processing_move_down)) },
                enabled = canMoveDown,
                onClick = { menuExpanded = false; onMoveDown() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.text_processing_delete), color = MaterialTheme.colorScheme.error) },
                onClick = { menuExpanded = false; onDelete() },
            )
        }
    }
}

@Composable
private fun ActionNumber(number: Int, active: Boolean) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .border(
                1.dp,
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number.toString(),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AddActionFabMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onAdd: (NewActionType) -> Unit,
) {
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
            exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 }),
        ) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExtendedFloatingActionButton(
                    text = { Text(stringResource(R.string.text_processing_type_replace)) },
                    icon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
                    onClick = { onAdd(NewActionType.REPLACE) },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                ExtendedFloatingActionButton(
                    text = { Text(stringResource(R.string.text_processing_type_lua)) },
                    icon = { Icon(Icons.Default.Code, contentDescription = null) },
                    onClick = { onAdd(NewActionType.LUA) },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (expanded) {
            FloatingActionButton(
                onClick = { onExpandedChange(false) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Close, stringResource(R.string.text_processing_cancel))
            }
        } else {
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.text_processing_add)) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = { onExpandedChange(true) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}
