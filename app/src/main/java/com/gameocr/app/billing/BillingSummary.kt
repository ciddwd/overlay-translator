package com.gameocr.app.billing

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

enum class BillingPeriod { DAY, WEEK, MONTH, YEAR }

/**
 * One period on the Usage tab. Buckets are hours (DAY), days (WEEK, MONTH) or months (YEAR).
 * [currentBucket] / [firstFutureBucket] are set only for the period that contains today.
 */
data class BillingRange(
    val period: BillingPeriod,
    val start: LocalDate,
    val endInclusive: LocalDate,
    val bucketCount: Int,
    val currentBucket: Int?,
    val firstFutureBucket: Int?,
) {
    val isCurrent: Boolean get() = currentBucket != null

    internal fun axisLabelBuckets(): List<Int> = when (period) {
        BillingPeriod.DAY -> listOf(0, 12, bucketCount - 1)
        BillingPeriod.WEEK, BillingPeriod.YEAR -> (0 until bucketCount step 2).toList()
        BillingPeriod.MONTH -> listOf(0, 14, bucketCount - 1)
    }

    /** Bucket for a day-level row; DAY ranges have hour buckets, so a day total fits none (-1). */
    fun bucketOfDay(epochDay: Long): Int = when (period) {
        BillingPeriod.DAY -> -1
        BillingPeriod.WEEK, BillingPeriod.MONTH -> (epochDay - start.toEpochDay()).toInt()
        BillingPeriod.YEAR -> LocalDate.ofEpochDay(epochDay).monthValue - 1
    }

    companion object {
        fun of(
            period: BillingPeriod,
            today: LocalDate,
            currentHour: Int,
            offset: Int,
            firstDayOfWeek: DayOfWeek,
        ): BillingRange = when (period) {
            BillingPeriod.DAY -> {
                val day = today.plusDays(offset.toLong())
                val current = day == today
                BillingRange(period, day, day, 24, currentHour.takeIf { current }, (currentHour + 1).takeIf { current })
            }
            BillingPeriod.WEEK -> {
                val start = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek)).plusWeeks(offset.toLong())
                dayBuckets(period, start, start.plusDays(6), today)
            }
            BillingPeriod.MONTH -> {
                val start = today.withDayOfMonth(1).plusMonths(offset.toLong())
                dayBuckets(period, start, start.plusMonths(1).minusDays(1), today)
            }
            BillingPeriod.YEAR -> {
                val start = today.withDayOfYear(1).plusYears(offset.toLong())
                val current = start.year == today.year
                val month = today.monthValue - 1
                BillingRange(period, start, start.plusYears(1).minusDays(1), 12, month.takeIf { current }, (month + 1).takeIf { current })
            }
        }

        private fun dayBuckets(period: BillingPeriod, start: LocalDate, end: LocalDate, today: LocalDate): BillingRange {
            val current = !today.isBefore(start) && !today.isAfter(end)
            val index = (today.toEpochDay() - start.toEpochDay()).toInt()
            return BillingRange(
                period, start, end, (end.toEpochDay() - start.toEpochDay() + 1).toInt(),
                index.takeIf { current }, (index + 1).takeIf { current },
            )
        }
    }
}

data class RateTotal(val tier: RateTier, val costNanos: Long, val tokens: Long)

data class ModelTotal(
    val model: String,
    val provider: String,
    val costNanos: Long,
    val tokens: Long,
    val priced: Boolean,
)

/** Everything for one currency; [currency] is null when nothing in the period was priced. */
data class BillingView(
    val currency: String?,
    val costNanos: Long,
    val inputTokens: Long,
    val cachedInputTokens: Long,
    val outputTokens: Long,
    /** Cost per bucket, or tokens per bucket when [currency] is null. */
    val bars: List<Long>,
    val rates: List<RateTotal>,
    val models: List<ModelTotal>,
) {
    val totalTokens: Long get() = inputTokens + outputTokens
    /** Breakdown is shown only when time-of-use pricing was actually used. */
    val showRates: Boolean get() = rates.any { it.tier != RateTier.FLAT }
}

internal enum class BillingGrouping { MODEL, ENDPOINT }

internal enum class BillingOrder { TOKENS, COST, NAME }

internal data class BillingBreakdownRow(
    val name: String,
    val provider: String?,
    val costNanos: Long,
    val tokens: Long,
    val priced: Boolean,
)

internal fun BillingView.breakdown(grouping: BillingGrouping, order: BillingOrder): List<BillingBreakdownRow> {
    val rows = when (grouping) {
        BillingGrouping.MODEL -> models.map { model ->
            BillingBreakdownRow(model.model, model.provider, model.costNanos, model.tokens, model.priced)
        }
        BillingGrouping.ENDPOINT -> models.groupBy { it.provider }.map { (endpoint, entries) ->
            BillingBreakdownRow(
                name = endpoint,
                provider = null,
                costNanos = entries.sumOf { it.costNanos },
                tokens = entries.sumOf { it.tokens },
                priced = entries.any { it.priced },
            )
        }
    }
    val ordering = when (order) {
        BillingOrder.TOKENS -> compareByDescending<BillingBreakdownRow> { it.tokens }.thenByDescending { it.costNanos }
        BillingOrder.COST -> compareByDescending<BillingBreakdownRow> { it.costNanos }.thenByDescending { it.tokens }
        BillingOrder.NAME -> compareBy<BillingBreakdownRow, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
            .thenBy { it.provider.orEmpty() }
    }
    return rows.sortedWith(ordering)
}

data class ModelUsage(
    val name: String,
    val local: Boolean,
    val inputTokens: Long,
    val outputTokens: Long,
    val requests: Long,
) {
    val totalTokens: Long get() = inputTokens + outputTokens
}

/** All calls in the period, independent of the currency selected for cloud pricing. */
data class PeriodUsage(
    val models: List<ModelUsage>,
    val inputBars: List<Long>,
    val outputBars: List<Long>,
) {
    val inputTokens = models.sumOf { it.inputTokens }
    val outputTokens = models.sumOf { it.outputTokens }
    val totalTokens = inputTokens + outputTokens
    val requests = models.sumOf { it.requests }
    val mixedSources = models.any { it.local } && models.any { !it.local }
}

/** [views] only contains cloud calls, and is empty for periods without cloud usage. */
data class BillingSummary(val range: BillingRange, val views: List<BillingView>, val usage: PeriodUsage)

object BillingSummaryBuilder {

    /**
     * Groups rows into one view per priced currency ([preferredCurrency] first). Unpriced rows join
     * the first view so their tokens are counted once.
     */
    fun build(
        range: BillingRange,
        rows: List<TokenUsageSum>,
        hourly: Boolean,
        preferredCurrency: String,
    ): BillingSummary {
        val usage = periodUsage(range, rows, hourly)
        val cloud = rows.filterNot { it.provider == TokenUsageProviders.LOCAL }
        if (cloud.isEmpty()) return BillingSummary(range, emptyList(), usage)
        val currencies = cloud.map { it.currency }.filter(String::isNotEmpty).distinct()
            .sortedWith(compareBy<String> { it != preferredCurrency }.thenBy { it })
        val groups: List<Pair<String?, List<TokenUsageSum>>> = if (currencies.isEmpty()) {
            listOf(null to cloud)
        } else {
            val unpriced = cloud.filter { it.currency.isEmpty() }
            currencies.mapIndexed { index, currency ->
                currency to (cloud.filter { it.currency == currency } + if (index == 0) unpriced else emptyList())
            }
        }
        return BillingSummary(
            range,
            groups.map { (currency, groupRows) -> view(range, currency, groupRows, hourly) },
            usage,
        )
    }

    private fun periodUsage(range: BillingRange, rows: List<TokenUsageSum>, hourly: Boolean): PeriodUsage {
        val input = LongArray(range.bucketCount)
        val output = LongArray(range.bucketCount)
        rows.forEach { row ->
            val bucket = if (hourly) row.bucket.toInt() else range.bucketOfDay(row.bucket)
            if (bucket in input.indices) {
                input[bucket] += row.inputTokens
                output[bucket] += row.outputTokens
            }
        }
        // Combine providers and currencies, but keep a same-named on-device model distinguishable.
        val models = rows.groupBy { it.model to (it.provider == TokenUsageProviders.LOCAL) }.map { (key, entries) ->
            val (name, local) = key
            ModelUsage(
                name = name,
                local = local,
                inputTokens = entries.sumOf { it.inputTokens },
                outputTokens = entries.sumOf { it.outputTokens },
                requests = entries.sumOf { it.requests },
            )
        }.sortedWith(compareByDescending<ModelUsage> { it.totalTokens }.thenBy { it.name }.thenByDescending { it.local })
        return PeriodUsage(models, input.toList(), output.toList())
    }

    private fun view(range: BillingRange, currency: String?, rows: List<TokenUsageSum>, hourly: Boolean): BillingView {
        val bars = LongArray(range.bucketCount)
        rows.forEach { row ->
            val bucket = if (hourly) row.bucket.toInt() else range.bucketOfDay(row.bucket)
            if (bucket in bars.indices) {
                bars[bucket] += if (currency != null) row.costNanos else row.inputTokens + row.outputTokens
            }
        }
        val priced = rows.filter { it.currency.isNotEmpty() }
        val rates = RateTier.entries.mapNotNull { tier ->
            val tierRows = priced.filter { it.tier == tier.name }
            if (tierRows.isEmpty()) null
            else RateTotal(tier, tierRows.sumOf { it.costNanos }, tierRows.sumOf { it.inputTokens + it.outputTokens })
        }
        val models = rows.groupBy { it.model to it.provider }.map { (key, modelRows) ->
            ModelTotal(
                model = key.first,
                provider = key.second,
                costNanos = modelRows.sumOf { it.costNanos },
                tokens = modelRows.sumOf { it.inputTokens + it.outputTokens },
                priced = modelRows.any { it.currency.isNotEmpty() },
            )
        }.sortedWith(compareByDescending<ModelTotal> { it.costNanos }.thenByDescending { it.tokens })
        return BillingView(
            currency = currency,
            costNanos = priced.sumOf { it.costNanos },
            inputTokens = rows.sumOf { it.inputTokens },
            cachedInputTokens = rows.sumOf { it.cachedInputTokens },
            outputTokens = rows.sumOf { it.outputTokens },
            bars = bars.toList(),
            rates = rates,
            models = models,
        )
    }
}
