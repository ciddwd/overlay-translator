package com.gameocr.app.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.os.ConfigurationCompat
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.gameocr.app.R
import com.gameocr.app.billing.BillingFormat
import com.gameocr.app.billing.BillingGrouping
import com.gameocr.app.billing.BillingOrder
import com.gameocr.app.billing.BillingPeriod
import com.gameocr.app.billing.BillingRange
import com.gameocr.app.billing.BillingView
import com.gameocr.app.billing.RateTier
import com.gameocr.app.billing.breakdown
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Usage covers all models. The existing cloud cost breakdown stays scoped to its currency. */
@Composable
internal fun LogBillingTab(viewModel: BillingViewModel) {
    val selection by viewModel.selection.collectAsState()
    val summary by viewModel.summary.collectAsState()
    val context = LocalContext.current
    val language = ConfigurationCompat.getLocales(LocalConfiguration.current)[0]?.language
    val periods = if (language == "zh") BillingPeriod.entries.asReversed() else BillingPeriod.entries
    var selectedGrouping by rememberSaveable { mutableStateOf<BillingGrouping?>(null) }
    var selectedOrder by rememberSaveable { mutableStateOf<BillingOrder?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "period") {
            SettingsChoiceRow(modifier = Modifier.fillMaxWidth()) {
                periods.forEach { period ->
                    SettingsChoiceButton(
                        selected = selection.period == period,
                        onClick = { viewModel.setPeriod(period) },
                    ) { Text(stringResource(period.labelRes())) }
                }
            }
        }
        val current = summary ?: return@LazyColumn
        item(key = "range") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { viewModel.shift(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.billing_previous_period))
                }
                Text(
                    rangeLabel(context, current.range),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = { viewModel.shift(1) }, enabled = selection.offset < 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.billing_next_period))
                }
            }
        }
        if (current.usage.models.isEmpty()) {
            item(key = "empty") {
                BillingCard {
                    Text(
                        stringResource(R.string.billing_empty),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            return@LazyColumn
        }
        val views = current.views
        val view = views.firstOrNull { it.currency == selection.currency } ?: views.firstOrNull()
        val mixed = current.usage.mixedSources
        val hasLocal = view == null || mixed
        item(key = "summary") {
            BillingCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (view != null) {
                        CloudCostHeader(view, views, mixed, viewModel::selectCurrency)
                    }
                    if (mixed) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (hasLocal) {
                        UsageSummary(current.usage, current.range)
                    } else {
                        CloudStats(view, current.range)
                    }
                }
            }
        }
        if (hasLocal) usageModelItems(current.usage)
        if (view == null) return@LazyColumn
        if (mixed) {
            item(key = "cloud-details") { LogSectionHeader(stringResource(R.string.billing_cloud_models)) }
        }
        if (view.showRates) {
            item(key = "rates") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogSectionHeader(stringResource(R.string.billing_by_rate))
                    BillingCard { RateBreakdown(view) }
                }
            }
        }
        item(key = "models") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val grouping = selectedGrouping ?: if (mixed) BillingGrouping.ENDPOINT else BillingGrouping.MODEL
                val order = selectedOrder ?: if (view.currency == null) BillingOrder.TOKENS else BillingOrder.COST
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.weight(1f)) { LogSectionHeader(stringResource(grouping.labelRes())) }
                    BillingBreakdownMenu(grouping, order, onGrouping = { selectedGrouping = it }, onOrder = { selectedOrder = it })
                }
                BillingCard(padded = false) { ModelList(view, grouping, order) }
            }
        }
    }
}

@Composable
private fun CloudCostHeader(
    view: BillingView,
    views: List<BillingView>,
    mixed: Boolean,
    onCurrencySelected: (String) -> Unit,
) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val label = MaterialTheme.typography.labelMedium
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val title = when {
                !mixed -> stringResource(R.string.billing_estimated_cost)
                view.currency == null -> stringResource(R.string.billing_cloud_estimated_cost)
                else -> stringResource(R.string.billing_cloud_estimated_cost_format, view.currency)
            }
            Text(title, style = label, color = secondary)
            val amount = view.currency?.let { BillingFormat.cost(view.costNanos, it) }
            Text(
                amount ?: stringResource(R.string.billing_unpriced),
                style = when {
                    amount == null -> MaterialTheme.typography.titleLarge
                    mixed && amount.length > 8 -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                    else -> MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold)
                },
            )
            val others = views.filter { it !== view && it.currency != null }
            if (others.isNotEmpty()) {
                Text(
                    stringResource(
                        R.string.billing_also_format,
                        others.joinToString(", ") { BillingFormat.cost(it.costNanos, it.currency!!) },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                )
            }
        }
        if (mixed) {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.billing_cloud_cached_input), style = label, color = secondary)
                Text(view.cacheHitRate(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            }
        } else if (views.size == 1 && view.currency != null) {
            Text(view.currency, style = label, color = secondary)
        }
    }
    if (views.size > 1) {
        SettingsChoiceRow(Modifier.fillMaxWidth()) {
            views.mapNotNull { it.currency }.forEach { code ->
                SettingsChoiceButton(
                    selected = code == view.currency,
                    onClick = { onCurrencySelected(code) },
                ) { Text(code) }
            }
        }
    }
}

private fun BillingView.cacheHitRate(): String {
    if (inputTokens <= 0L) return "0%"
    val percent = cachedInputTokens.toBigInteger() * 100.toBigInteger() / inputTokens.toBigInteger()
    return "$percent%"
}

@Composable
private fun CloudStats(view: BillingView, range: BillingRange) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stat(stringResource(R.string.billing_tokens), BillingFormat.tokens(view.totalTokens), Modifier.weight(1f))
        Stat(
            stringResource(R.string.billing_input_output),
            BillingFormat.tokens(view.inputTokens) + " / " + BillingFormat.tokens(view.outputTokens),
            Modifier.weight(1.3f),
        )
        Stat(stringResource(R.string.billing_cached_input), view.cacheHitRate(), Modifier.weight(1f))
    }
    if (view.bars.any { it > 0L }) {
        BillingChart(LocalContext.current, range, view.bars, view.currency)
    }
}

@Composable
internal fun BillingCard(padded: Boolean = true, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(if (padded) Modifier.padding(16.dp) else Modifier) { content() }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Text(value, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
internal fun BillingChart(
    context: Context,
    range: BillingRange,
    bars: List<Long>,
    currency: String? = null,
    outputBars: List<Long>? = null,
) {
    var selectedBucket by remember(range.period, range.start, currency) {
        mutableStateOf<Int?>(null)
    }
    val mainBarColor = MaterialTheme.colorScheme.onSurface
    val mutedBarColor = MaterialTheme.colorScheme.outline
    val future = MaterialTheme.colorScheme.surfaceVariant
    val baseline = MaterialTheme.colorScheme.outlineVariant
    val selectionColor = MaterialTheme.colorScheme.primary
    val max = (bars.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val gap = when {
        bars.size <= 7 -> 10.dp
        bars.size <= 12 -> 6.dp
        else -> 3.dp
    }
    val bucketDetails = remember(range, bars, outputBars, currency, LocalConfiguration.current) {
        val numbers = java.text.NumberFormat.getIntegerInstance()
        bars.mapIndexed { index, value ->
            val label = bucketLabel(context, range, index, axis = false)
            val amount = when {
                outputBars != null -> context.getString(
                    R.string.pricing_in_out_format,
                    numbers.format(value - outputBars[index]), numbers.format(outputBars[index]),
                )
                currency != null -> BillingFormat.cost(value, currency)
                else -> context.getString(R.string.billing_bucket_tokens_format, BillingFormat.tokens(value))
            }
            label to amount
        }
    }

    Row(
        Modifier.fillMaxWidth().height(84.dp).drawBehind {
            drawLine(baseline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
        },
    ) {
        bars.forEachIndexed { index, value ->
            val isSelected = selectedBucket == index
            val isFuture = range.firstFutureBucket?.let { index >= it } == true
            val color = when {
                outputBars != null -> mainBarColor
                isSelected -> selectionColor
                isFuture -> future
                index == range.currentBucket -> mainBarColor
                else -> mutedBarColor
            }
            val (label, amount) = bucketDetails[index]
            Box(
                Modifier.weight(1f).fillMaxHeight()
                    .background(if (isSelected) selectionColor.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { selectedBucket = if (isSelected) null else index }
                    .semantics {
                        contentDescription = "$label, $amount"
                        selected = isSelected
                    }
                    .drawBehind {
                        if (outputBars != null && value == 0L) return@drawBehind
                        val minHeight = 2.dp.toPx()
                        val height = if (isFuture) minHeight
                            else (value.toFloat() / max * (size.height - 4f)).coerceAtLeast(minHeight)
                        val barWidth = (size.width - gap.toPx()).coerceIn(0f, size.width)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset((size.width - barWidth) / 2f, size.height - height),
                            size = Size(barWidth, height),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                        )
                        if (outputBars != null && outputBars[index] > 0) {
                            val outputHeight = height * outputBars[index].toFloat() / value
                            clipRect(bottom = size.height - height + outputHeight) {
                                drawRoundRect(
                                    color = mutedBarColor,
                                    topLeft = Offset((size.width - barWidth) / 2f, size.height - height),
                                    size = Size(barWidth, height),
                                    cornerRadius = CornerRadius(3.dp.toPx()),
                                )
                            }
                        }
                    },
            ) {
                if (isSelected) BillingBucketPopup(label, amount)
            }
        }
    }
    AxisLabels(context, range)
}

@Composable
private fun BillingBucketPopup(label: String, amount: String) {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    val positionProvider = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
                val centerX = anchorBounds.left + anchorBounds.width / 2
                val above = anchorBounds.top - gap - popupContentSize.height
                val below = anchorBounds.bottom + gap
                return IntOffset(
                    x = (centerX - popupContentSize.width / 2).coerceIn(0, maxX),
                    y = (if (above >= 0) above else below).coerceIn(0, maxY),
                )
            }
        }
    }
    Popup(
        popupPositionProvider = positionProvider,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = false),
    ) {
        Surface(shape = RoundedCornerShape(8.dp), shadowElevation = 4.dp) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(amount, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AxisLabels(context: Context, range: BillingRange) {
    val buckets = range.axisLabelBuckets()
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            buckets.forEach { index ->
                Text(
                    bucketLabel(context, range, index, axis = true),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) { measurables, constraints ->
        val bucketWidth = constraints.maxWidth.toFloat() / range.bucketCount
        val smallestGap = buckets.zipWithNext().minOf { (first, second) -> second - first }
        val labelConstraints = constraints.copy(minWidth = 0, maxWidth = (bucketWidth * smallestGap).toInt())
        val labels = measurables.map { it.measure(labelConstraints) }
        layout(constraints.maxWidth, labels.maxOf { it.height }) {
            labels.forEachIndexed { index, label ->
                val center = (buckets[index] + 0.5f) * bucketWidth
                val left = (center - label.width / 2f).roundToInt().coerceIn(0, constraints.maxWidth - label.width)
                label.placeRelative(left, 0)
            }
        }
    }
}

@Composable
private fun RateBreakdown(view: BillingView) {
    val currency = view.currency ?: return
    val total = view.rates.sumOf { it.costNanos }.coerceAtLeast(1L)
    val colors = rateColors()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .semantics {
                    contentDescription = view.rates.joinToString { it.tier.name + " " + BillingFormat.cost(it.costNanos, currency) }
                },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            view.rates.filter { it.costNanos > 0 }.forEach { rate ->
                Box(
                    Modifier
                        .weight(rate.costNanos.toFloat() / total)
                        .height(10.dp)
                        .background(colors.getValue(rate.tier), RoundedCornerShape(3.dp)),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            view.rates.forEach { rate ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(10.dp).background(colors.getValue(rate.tier), RoundedCornerShape(3.dp)))
                        Text(
                            stringResource(rate.tier.labelRes()),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(BillingFormat.cost(rate.costNanos, currency), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(BillingFormat.tokens(rate.tokens), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BillingBreakdownMenu(
    grouping: BillingGrouping,
    order: BillingOrder,
    onGrouping: (BillingGrouping) -> Unit,
    onOrder: (BillingOrder) -> Unit,
) {
    InlineSortDropdown(
        labelRes = grouping.labelRes(),
        valueRes = order.shortLabelRes(),
    ) { dismiss ->
        Column(Modifier.selectableGroup()) {
            BillingMenuHeading(R.string.billing_grouping)
            BillingGrouping.entries.forEach { option ->
                InlineSortDropdownOption(option.labelRes(), selected = option == grouping) {
                    onGrouping(option)
                    dismiss()
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        Column(Modifier.selectableGroup()) {
            BillingMenuHeading(R.string.billing_sort)
            BillingOrder.entries.forEach { option ->
                InlineSortDropdownOption(option.labelRes(), selected = option == order) {
                    onOrder(option)
                    dismiss()
                }
            }
        }
    }
}

@Composable
internal fun InlineSortDropdown(
    labelRes: Int,
    valueRes: Int,
    enabled: Boolean = true,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            onClick = { expanded = true },
            enabled = enabled,
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier.heightIn(min = 36.dp).padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall)
                Box(Modifier.width(1.dp).height(12.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Text(stringResource(valueRes), style = MaterialTheme.typography.labelSmall)
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(15.dp))
            }
        }
        DropdownMenu(
            expanded = enabled && expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 164.dp, max = 216.dp),
            shape = RoundedCornerShape(12.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            content { expanded = false }
        }
    }
}

@Composable
private fun BillingMenuHeading(labelRes: Int) {
    Text(
        stringResource(labelRes),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun InlineSortDropdownOption(
    labelRes: Int,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val background = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        else Color.Transparent
    Box(
        modifier = Modifier
            .padding(horizontal = 5.dp)
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(background)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            stringResource(labelRes),
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

private fun BillingGrouping.labelRes(): Int = when (this) {
    BillingGrouping.MODEL -> R.string.billing_by_model
    BillingGrouping.ENDPOINT -> R.string.billing_by_endpoint
}

internal fun BillingOrder.labelRes(): Int = when (this) {
    BillingOrder.TOKENS -> R.string.billing_sort_tokens
    BillingOrder.COST -> R.string.billing_sort_cost
    BillingOrder.NAME -> R.string.billing_sort_name
}

internal fun BillingOrder.shortLabelRes(): Int = when (this) {
    BillingOrder.TOKENS -> R.string.billing_sort_tokens_short
    BillingOrder.COST -> R.string.billing_sort_cost_short
    BillingOrder.NAME -> R.string.billing_sort_name
}

@Composable
private fun ModelList(view: BillingView, grouping: BillingGrouping, order: BillingOrder) {
    val rows = remember(view, grouping, order) { view.breakdown(grouping, order) }
    val byCost = order == BillingOrder.COST || (order == BillingOrder.NAME && view.currency != null)
    val max = rows.maxOfOrNull { if (byCost) it.costNanos else it.tokens }?.coerceAtLeast(1L) ?: 1L
    Column {
        rows.forEachIndexed { index, model ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        model.name.ifBlank { stringResource(R.string.billing_unknown_endpoint) },
                        modifier = if (model.provider == null) Modifier.weight(1f) else Modifier,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    model.provider?.let { provider ->
                        Text(
                            provider,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        when {
                            !model.priced -> stringResource(R.string.billing_unpriced)
                            else -> BillingFormat.cost(model.costNanos, view.currency!!)
                        },
                        fontFamily = if (model.priced) FontFamily.Monospace else null,
                        fontWeight = if (model.priced) FontWeight.SemiBold else null,
                        fontSize = 13.sp,
                        color = if (model.priced) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val fraction = (if (byCost) model.costNanos else model.tokens).toFloat() / max
                    Box(Modifier.weight(1f).height(4.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp))) {
                        if (fraction > 0f) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .height(4.dp)
                                    .background(MaterialTheme.colorScheme.onSurface, RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                    Text(
                        BillingFormat.tokens(model.tokens),
                        modifier = Modifier.width(64.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }
    }
}

/** Peak darkest, then off-peak, low and flat; lightness differs so they read without hue. */
@Composable
internal fun rateColors(): Map<RateTier, Color> = mapOf(
    RateTier.PEAK to MaterialTheme.colorScheme.onSurface,
    RateTier.OFF_PEAK to MaterialTheme.colorScheme.onSurfaceVariant,
    RateTier.LOW to MaterialTheme.colorScheme.outline,
    RateTier.FLAT to MaterialTheme.colorScheme.outlineVariant,
)

internal fun BillingPeriod.labelRes(): Int = when (this) {
    BillingPeriod.DAY -> R.string.billing_period_day
    BillingPeriod.WEEK -> R.string.billing_period_week
    BillingPeriod.MONTH -> R.string.billing_period_month
    BillingPeriod.YEAR -> R.string.billing_period_year
}

internal fun RateTier.labelRes(): Int = when (this) {
    RateTier.PEAK -> R.string.billing_rate_peak
    RateTier.OFF_PEAK -> R.string.billing_rate_off_peak
    RateTier.LOW -> R.string.billing_rate_low
    RateTier.FLAT -> R.string.billing_rate_flat
}

private fun LocalDate.noonMillis(): Long = atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun rangeLabel(context: Context, range: BillingRange): String {
    val sameYear = range.start.year == LocalDate.now().year
    val yearFlag = if (sameYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR
    return when (range.period) {
        BillingPeriod.DAY -> {
            val date = DateUtils.formatDateTime(
                context, range.start.noonMillis(),
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or yearFlag,
            )
            if (range.isCurrent) context.getString(R.string.billing_today_format, date) else date
        }
        BillingPeriod.WEEK -> DateUtils.formatDateRange(
            context, range.start.noonMillis(), range.endInclusive.noonMillis(),
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_YEAR,
        )
        BillingPeriod.MONTH -> DateUtils.formatDateTime(
            context, range.start.noonMillis(),
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR,
        )
        BillingPeriod.YEAR -> range.start.year.toString()
    }
}

private fun bucketLabel(context: Context, range: BillingRange, index: Int, axis: Boolean): String {
    val monthDay = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH
    val weekday = DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
    val month = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or
        (if (axis) DateUtils.FORMAT_NO_YEAR or DateUtils.FORMAT_ABBREV_MONTH else DateUtils.FORMAT_SHOW_YEAR)
    return when (range.period) {
        BillingPeriod.DAY -> BillingFormat.hourBucketLabel(index, showRange = !axis)
        BillingPeriod.WEEK, BillingPeriod.MONTH -> {
            val flags = when {
                !axis -> monthDay or weekday
                range.period == BillingPeriod.WEEK -> weekday
                else -> monthDay
            }
            DateUtils.formatDateTime(context, range.start.plusDays(index.toLong()).noonMillis(), flags)
        }
        BillingPeriod.YEAR -> DateUtils.formatDateTime(context, range.start.plusMonths(index.toLong()).noonMillis(), month)
    }
}
