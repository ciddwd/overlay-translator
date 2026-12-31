package com.gameocr.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.billing.BillingOrder
import com.gameocr.app.billing.BillingRange
import com.gameocr.app.billing.ModelUsage
import com.gameocr.app.billing.PeriodUsage
import java.text.NumberFormat

private fun formatUsageCount(value: Long): String = NumberFormat.getIntegerInstance().format(value)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsageSummary(usage: PeriodUsage, range: BillingRange) {
    if (!usage.mixedSources) {
        Column {
            Text(stringResource(R.string.billing_total_tokens), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val count = formatUsageCount(usage.totalTokens)
            Text(count, fontWeight = FontWeight.Bold, style = if (count.length <= 8)
                MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep exact counts readable when the phone is narrow or the period covers billions of tokens.
        val longest = formatUsageCount(maxOf(usage.totalTokens, usage.requests)).length
        val cellWidth = maxOf(62, longest * 9).dp * LocalDensity.current.fontScale
        val columns = if (usage.mixedSources) 4 else 3
        val perRow = when {
            maxWidth >= cellWidth * columns + 6.dp * (columns - 1) -> columns
            maxWidth >= cellWidth * 2 + 6.dp -> 2
            else -> 1
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = perRow,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (usage.mixedSources) {
                UsageStat(R.string.billing_total_tokens, usage.totalTokens, Modifier.weight(1f))
            }
            val tokenWeight = if (usage.mixedSources) 1f else 1.2f
            UsageStat(R.string.price_input, usage.inputTokens, Modifier.weight(tokenWeight), MaterialTheme.colorScheme.onSurface)
            UsageStat(R.string.price_output, usage.outputTokens, Modifier.weight(tokenWeight), MaterialTheme.colorScheme.outline)
            UsageStat(R.string.billing_requests, usage.requests, Modifier.weight(1f))
        }
    }
    val bars = remember(usage) { usage.inputBars.zip(usage.outputBars, Long::plus) }
    // A rolled-up day has totals, but no hourly distribution to draw.
    if (bars.any { it > 0L }) {
        BillingChart(LocalContext.current, range, bars, outputBars = usage.outputBars)
    }
}

internal fun LazyListScope.usageModelItems(usage: PeriodUsage) {
    item(key = "usage-models") {
        var order by rememberSaveable { mutableStateOf(BillingOrder.TOKENS) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { LogSectionHeader(stringResource(R.string.billing_by_model)) }
                if (usage.models.size > 1) {
                    InlineSortDropdown(R.string.billing_sort, order.shortLabelRes()) { dismiss ->
                        Column(Modifier.selectableGroup()) {
                            listOf(BillingOrder.TOKENS, BillingOrder.NAME).forEach { option ->
                                InlineSortDropdownOption(option.labelRes(), selected = order == option) {
                                    order = option
                                    dismiss()
                                }
                            }
                        }
                    }
                }
            }
            val models = remember(usage.models, order) {
                if (order == BillingOrder.NAME) usage.models.sortedBy { it.name.lowercase() } else usage.models
            }
            BillingCard(padded = false) {
                Column {
                    models.forEachIndexed { index, model ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ModelUsageRow(model, usage.totalTokens, usage.mixedSources)
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageStat(label: Int, count: Long, modifier: Modifier, marker: Color? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (marker != null) Box(Modifier.size(8.dp).background(marker, RoundedCornerShape(2.dp)))
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(formatUsageCount(count), fontWeight = FontWeight.Medium, fontSize = 16.sp)
    }
}

@Composable
private fun ModelUsageRow(model: ModelUsage, total: Long, showSource: Boolean) {
    val fraction = model.totalTokens.toFloat() / total.coerceAtLeast(1L)
    val percentage = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(fraction)
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showSource) {
                Icon(
                    imageVector = if (model.local) Icons.Outlined.Smartphone else Icons.Outlined.Cloud,
                    contentDescription = stringResource(if (model.local) R.string.billing_local_models else R.string.billing_cloud_models),
                    modifier = Modifier.size(16.dp),
                    tint = sub,
                )
            }
            Text(model.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(formatUsageCount(model.totalTokens), style = MaterialTheme.typography.titleSmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.pricing_in_out_format, formatUsageCount(model.inputTokens),
                formatUsageCount(model.outputTokens)), modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = sub)
            Text(stringResource(R.string.billing_request_count, formatUsageCount(model.requests)),
                style = MaterialTheme.typography.bodySmall, color = sub)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val shape = RoundedCornerShape(2.dp)
            Box(Modifier.weight(1f).height(4.dp).background(MaterialTheme.colorScheme.surfaceVariant, shape)) {
                Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(MaterialTheme.colorScheme.onSurface, shape))
            }
            Text(percentage, style = MaterialTheme.typography.labelSmall, color = sub)
        }
    }
}
