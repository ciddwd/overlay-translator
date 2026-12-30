package com.gameocr.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.data.FloatingSkill
import com.gameocr.app.data.QuickPanelModes
import com.gameocr.app.overlay.FloatingPanelColors
import com.gameocr.app.overlay.FloatingPanelPalette
import com.gameocr.app.overlay.FloatingQuickPanelPolicy
import com.gameocr.app.overlay.MenuItemRegistry
import kotlin.math.roundToInt

internal fun swapQuickPanelPreviewSlots(
    slots: List<FloatingSkill?>,
    visibleSlotCount: Int,
    from: Int,
    to: Int,
): List<FloatingSkill?> {
    if (from !in slots.indices || to !in slots.indices || from == to || slots[from] == null) return slots
    if (from < visibleSlotCount && to >= visibleSlotCount && slots[to] == null &&
        slots.take(visibleSlotCount).count { it != null } == 1
    ) return slots
    return slots.toMutableList().apply {
        this[from] = slots[to]
        this[to] = slots[from]
    }
}

@Composable
internal fun QuickPanelOrderPreview(
    currentSkill: FloatingSkill,
    slots: List<FloatingSkill?>,
    enabled: Boolean,
    onSlotsChange: (List<FloatingSkill?>) -> Unit,
) {
    val visibleSlotCount = QuickPanelModes.VISIBLE_SLOT_COUNT
    val updateSlots by rememberUpdatedState(onSlotsChange)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    var draggedSlot by remember { mutableStateOf<Int?>(null) }
    var dragStart by remember { mutableStateOf(Offset.Zero) }
    var dragPosition by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val tileHeight = maxOf(78.dp, 46.dp + with(density) { 34.sp.toDp() })
    val colors = FloatingPanelPalette.colors(LocalContext.current)
    val visibleLabel = stringResource(R.string.settings_quick_panel_visible_modes)
    val hiddenLabel = stringResource(R.string.settings_quick_panel_hidden_modes)
    fun slotAt(position: Offset): Int? = bounds.entries.firstOrNull { position in it.value }?.key
    val target = draggedSlot?.let { from ->
        slotAt(dragPosition)?.takeIf { to -> swapQuickPanelPreviewSlots(slots, visibleSlotCount, from, to) !== slots }
    }

    Box(
        Modifier.fillMaxWidth()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .pointerInput(slots, enabled) {
                if (!enabled) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { position ->
                        draggedSlot = slotAt(position)?.takeIf { slots[it] != null }
                        dragStart = position
                        dragPosition = position
                    },
                    onDrag = { change, _ -> dragPosition = change.position },
                    onDragEnd = {
                        val from = draggedSlot
                        val to = slotAt(dragPosition)
                        draggedSlot = null
                        if (from != null && to != null) {
                            val next = swapQuickPanelPreviewSlots(slots, visibleSlotCount, from, to)
                            if (next !== slots) updateSlots(next)
                        }
                    },
                    onDragCancel = { draggedSlot = null },
                )
            },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((indices, label) in listOf(
                (0 until visibleSlotCount) to visibleLabel,
                (visibleSlotCount until slots.size) to hiddenLabel,
            )) {
                SectionCard(title = label) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        indices.chunked(FloatingQuickPanelPolicy.MODE_COLUMNS).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                row.forEach { slot ->
                                    val skill = slots[slot]
                                    val accessibilityActions = if (skill == null || !enabled) emptyList() else {
                                        val otherZone = if (slot < visibleSlotCount) visibleSlotCount until slots.size
                                            else 0 until visibleSlotCount
                                        val firstEmpty = otherZone.firstOrNull { slots[it] == null }
                                        slots.indices.filter { it == firstEmpty || slots[it] != null }.mapNotNull { to ->
                                            val next = swapQuickPanelPreviewSlots(slots, visibleSlotCount, slot, to)
                                            if (next === slots) return@mapNotNull null
                                            val actionLabel = slots[to]?.let {
                                                stringResource(MenuItemRegistry.skillPresentation(it).labelRes)
                                            } ?: if (to < visibleSlotCount) visibleLabel else hiddenLabel
                                            CustomAccessibilityAction(actionLabel) { updateSlots(next); true }
                                        }
                                    }
                                    QuickPanelPreviewTile(
                                        skill = skill.takeUnless { slot == draggedSlot },
                                        selected = skill == currentSkill,
                                        targeted = slot == target,
                                        colors = colors,
                                        modifier = Modifier.weight(1f).height(tileHeight)
                                            .onGloballyPositioned {
                                                bounds[slot] = Rect(
                                                    it.positionInRoot() - origin,
                                                    Size(it.size.width.toFloat(), it.size.height.toFloat()),
                                                )
                                            }
                                            .semantics(mergeDescendants = true) { customActions = accessibilityActions },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        draggedSlot?.let { slot ->
            bounds[slot]?.let { tile ->
                val position = tile.topLeft + dragPosition - dragStart
                QuickPanelPreviewTile(
                    skill = slots[slot],
                    selected = slots[slot] == currentSkill,
                    targeted = false,
                    colors = colors,
                    modifier = Modifier.absoluteOffset {
                        IntOffset(position.x.roundToInt(), position.y.roundToInt())
                    }.width(with(density) { tile.width.toDp() }).height(tileHeight)
                        .alpha(0.94f).clearAndSetSemantics {},
                )
            }
        }
    }
}

@Composable
private fun QuickPanelPreviewTile(
    skill: FloatingSkill?,
    selected: Boolean,
    targeted: Boolean,
    colors: FloatingPanelColors,
    modifier: Modifier,
) {
    val presentation = skill?.let(MenuItemRegistry::skillPresentation)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = when {
            skill == null -> Color.Transparent
            selected -> Color(colors.selectedSurface)
            else -> Color(colors.actionSurface)
        },
        border = when {
            targeted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            skill == null -> BorderStroke(1.dp, Color(colors.border))
            else -> null
        },
    ) {
        if (presentation != null) {
            Column(
                Modifier.padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                Icon(
                    painterResource(presentation.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(23.dp),
                    tint = Color(if (selected) colors.selectedText else colors.secondaryText),
                )
                Text(
                    stringResource(presentation.labelRes),
                    color = Color(if (selected) colors.selectedText else colors.text),
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
