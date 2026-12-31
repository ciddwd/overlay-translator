package com.gameocr.app.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class BillingSummaryTest {
    private val today = LocalDate.of(2026, 11, 14) // Saturday

    private fun row(
        day: LocalDate,
        model: String,
        currency: String,
        tier: String,
        cost: Long,
        input: Long = 100,
        output: Long = 50,
    ) = TokenUsageSum(day.toEpochDay(), "api.example.com", model, currency, tier, 1, input, 10, output, cost)

    @Test
    fun `week starts on the locale first day and marks today`() {
        val range = BillingRange.of(BillingPeriod.WEEK, today, 10, 0, DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 11, 9), range.start)
        assertEquals(LocalDate.of(2026, 11, 15), range.endInclusive)
        assertEquals(5, range.currentBucket)
        assertEquals(6, range.firstFutureBucket)
        val previous = BillingRange.of(BillingPeriod.WEEK, today, 10, -1, DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 11, 2), previous.start)
        assertNull(previous.currentBucket)
    }

    @Test
    fun `axis labels point to the intended hour day or month buckets`() {
        val expected = mapOf(
            BillingPeriod.DAY to listOf(0, 12, 23),
            BillingPeriod.WEEK to listOf(0, 2, 4, 6),
            BillingPeriod.MONTH to listOf(0, 14, 29),
            BillingPeriod.YEAR to listOf(0, 2, 4, 6, 8, 10),
        )
        expected.forEach { (period, labels) ->
            val range = BillingRange.of(period, today, 10, 0, DayOfWeek.MONDAY)
            assertEquals(period.name, labels, range.axisLabelBuckets())
        }

        val february = BillingRange.of(BillingPeriod.MONTH, LocalDate.of(2028, 2, 1), 10, 0, DayOfWeek.MONDAY)
        assertEquals(listOf(0, 14, 28), february.axisLabelBuckets())
    }

    @Test
    fun `month and year ranges`() {
        val month = BillingRange.of(BillingPeriod.MONTH, today, 10, 0, DayOfWeek.MONDAY)
        assertEquals(30, month.bucketCount)
        assertEquals(13, month.currentBucket)
        val year = BillingRange.of(BillingPeriod.YEAR, today, 10, -1, DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2025, 1, 1), year.start)
        assertEquals(12, year.bucketCount)
        assertEquals(10, year.bucketOfDay(LocalDate.of(2025, 11, 3).toEpochDay()))
    }

    @Test
    fun `one view per currency, preferred first, unpriced rows join the first view`() {
        val range = BillingRange.of(BillingPeriod.WEEK, today, 10, 0, DayOfWeek.MONDAY)
        val rows = listOf(
            row(today, "deepseek-flash", "USD", "PEAK", 2_000),
            row(today, "deepseek-flash", "USD", "OFF_PEAK", 1_000),
            row(today.minusDays(1), "gpt6-luna", "CNY", "FLAT", 5_000),
            row(today, "local-proxy", "", "", 0),
        )
        val summary = BillingSummaryBuilder.build(range, rows, hourly = false, preferredCurrency = "CNY")
        assertFalse(summary.usage.mixedSources)
        assertEquals(600L, summary.usage.totalTokens)
        assertEquals(4L, summary.usage.requests)
        assertEquals(listOf(100L, 300L), summary.usage.inputBars.slice(4..5))
        assertEquals(listOf(50L, 150L), summary.usage.outputBars.slice(4..5))
        assertEquals(listOf("CNY", "USD"), summary.views.map { it.currency })
        val cny = summary.views[0]
        assertEquals(5_000L, cny.costNanos)
        assertEquals(listOf("gpt6-luna", "local-proxy"), cny.models.map { it.model })
        assertFalse(cny.showRates)
        val usd = summary.views[1]
        assertEquals(3_000L, usd.costNanos)
        assertTrue(usd.showRates)
        assertEquals(listOf(RateTier.PEAK, RateTier.OFF_PEAK), usd.rates.map { it.tier })
        assertEquals(3_000L, usd.bars[5])
    }

    @Test
    fun `nothing priced gives one token-only view`() {
        val range = BillingRange.of(BillingPeriod.DAY, today, 10, 0, DayOfWeek.MONDAY)
        val rows = listOf(TokenUsageSum(9, "h", "m", "", "", 1, 30, 0, 20, 0))
        val summary = BillingSummaryBuilder.build(range, rows, hourly = true, preferredCurrency = "USD")
        assertNull(summary.views.single().currency)
        assertEquals(50L, summary.views.single().bars[9])
        assertEquals(50L, summary.usage.totalTokens)
        assertEquals(1L, summary.usage.requests)
        assertFalse(summary.usage.mixedSources)
        assertFalse(summary.usage.models.single().local)
    }

    @Test
    fun `billing menu sorts models and adds together rows from the same endpoint`() {
        val range = BillingRange.of(BillingPeriod.WEEK, today, 10, 0, DayOfWeek.MONDAY)
        val rows = listOf(
            row(today, "z-model", "CNY", "FLAT", 4, input = 100).copy(provider = "api.example"),
            row(today, "alpha", "CNY", "FLAT", 5, input = 200).copy(provider = "api.example"),
            row(today, "alpha", "CNY", "FLAT", 8, input = 20).copy(provider = "other.example"),
            row(today, "free-model", "", "", 0, input = 500).copy(provider = ""),
        )
        val view = BillingSummaryBuilder.build(range, rows, hourly = false, preferredCurrency = "CNY").views.single()
        mapOf(
            BillingOrder.TOKENS to listOf("free-model", "alpha", "z-model", "alpha"),
            BillingOrder.COST to listOf("alpha", "alpha", "z-model", "free-model"),
            BillingOrder.NAME to listOf("alpha", "alpha", "free-model", "z-model"),
        ).forEach { (order, names) ->
            assertEquals(names, view.breakdown(BillingGrouping.MODEL, order).map { it.name })
        }
        val sameModel = view.breakdown(BillingGrouping.MODEL, BillingOrder.NAME).filter { it.name == "alpha" }
        assertEquals(listOf("api.example", "other.example"), sameModel.map { it.provider })
        val endpoints = view.breakdown(BillingGrouping.ENDPOINT, BillingOrder.COST)
        assertEquals(listOf("api.example", "other.example", ""), endpoints.map { it.name })
        assertEquals(BillingBreakdownRow("api.example", null, 9, 400, true), endpoints.first())
        assertFalse(endpoints.last().priced)
        assertEquals("", view.breakdown(BillingGrouping.ENDPOINT, BillingOrder.TOKENS).first().name)
    }

    @Test
    fun `local calls have zero cost even if cloud pricing matches the name or has a default`() {
        val price = TokenPrice(2_000_000, 8_000_000)
        val config = TokenPricingConfig(
            defaultPrice = price,
            models = listOf(ModelPricing("Sakura", flat = price)),
        )
        fun record(provider: String, model: String) = TokenUsageRecorder.buildRecord(
            provider, model, TokenUsage(150, 0, 50), 0L, config, "CNY", java.time.ZoneOffset.UTC,
        )
        for (model in listOf("Sakura", "Imported model")) {
            val local = record(TokenUsageProviders.LOCAL, model)
            assertEquals(150L, local.inputTokens)
            assertEquals(50L, local.outputTokens)
            assertEquals("", local.currency)
            assertEquals("", local.tier)
            assertEquals(0L, local.costNanos)
            assertEquals(0L, local.inputPriceMicros)
            assertEquals(0L, local.outputPriceMicros)
            assertTrue(record("api.example", model).costNanos > 0)
        }
    }

    @Test
    fun `usage combines both sources by hour but cloud charges exclude local calls`() {
        val range = BillingRange.of(BillingPeriod.DAY, today, 12, 0, DayOfWeek.MONDAY)
        val local = row(today, "Sakura", "", "", 0).copy(
            provider = TokenUsageProviders.LOCAL, bucket = 9L, cachedInputTokens = 0L, requests = 3L,
        )
        val rows = listOf(
            local, local.copy(bucket = 10L, requests = 1L),
            local.copy(model = "Hy-MT2", inputTokens = 25, outputTokens = 10, requests = 1),
            local.copy(provider = "api.example", inputTokens = 1, outputTokens = 1),
            row(today, "Sakura", "CNY", "FLAT", 12).copy(bucket = 10L),
        )
        val result = BillingSummaryBuilder.build(range, rows, hourly = true, preferredCurrency = "CNY")
        val cloud = result.views.single()
        assertEquals(152L, cloud.totalTokens)
        assertEquals(12L, cloud.costNanos)
        assertEquals(0L, cloud.bars[9])
        assertEquals(12L, cloud.bars[10])
        val usage = result.usage
        assertTrue(usage.mixedSources)
        assertEquals(326L, usage.inputTokens)
        assertEquals(161L, usage.outputTokens)
        assertEquals(9L, usage.requests)
        assertEquals(listOf(126L, 200L), usage.inputBars.slice(9..10))
        assertEquals(listOf(61L, 100L), usage.outputBars.slice(9..10))
        assertEquals(
            listOf(
                ModelUsage("Sakura", true, 200, 100, 4),
                ModelUsage("Sakura", false, 101, 51, 4),
                ModelUsage("Hy-MT2", true, 25, 10, 1),
            ),
            usage.models,
        )
    }

    @Test
    fun `usage is independent of preferred currency and includes unpriced calls once`() {
        val range = BillingRange.of(BillingPeriod.MONTH, today, 12, 0, DayOfWeek.MONDAY)
        val rows = listOf(
            row(today, "local", "", "", 0).copy(provider = TokenUsageProviders.LOCAL),
            row(today, "api", "CNY", "FLAT", 12),
            row(today, "api", "USD", "FLAT", 6),
            row(today, "api", "", "", 0).copy(provider = "other.example"),
        )
        val cny = BillingSummaryBuilder.build(range, rows, hourly = false, preferredCurrency = "CNY")
        val usd = BillingSummaryBuilder.build(range, rows, hourly = false, preferredCurrency = "USD")
        assertEquals(cny.usage, usd.usage)
        assertEquals(600L, cny.usage.totalTokens)
        assertEquals(4L, cny.usage.requests)
        assertEquals(listOf(450L, 150L), cny.usage.models.map { it.totalTokens })
        assertEquals(mapOf("CNY" to 12L, "USD" to 6L), cny.views.associate { it.currency to it.costNanos })
        assertEquals(450L, usd.views.sumOf { it.totalTokens })
    }

    @Test
    fun `empty period has neither model rows nor a cloud breakdown`() {
        val range = BillingRange.of(BillingPeriod.WEEK, today, 12, 0, DayOfWeek.MONDAY)
        val result = BillingSummaryBuilder.build(range, emptyList(), hourly = false, preferredCurrency = "CNY")
        assertTrue(result.views.isEmpty())
        assertTrue(result.usage.models.isEmpty())
        assertFalse(result.usage.mixedSources)
        assertEquals(0L, result.usage.totalTokens)
        assertEquals(0L, result.usage.requests)
    }

    @Test
    fun `daily local rollups retain call counts and do not fabricate hourly bars`() {
        val row = row(today, "Sakura", "", "", 0).copy(provider = TokenUsageProviders.LOCAL, requests = 8)
        BillingPeriod.entries.forEach { period ->
            val range = BillingRange.of(period, today, 12, 0, DayOfWeek.MONDAY)
            val result = BillingSummaryBuilder.build(range, listOf(row), hourly = false, preferredCurrency = "USD")
            assertTrue(result.views.isEmpty())
            assertFalse(result.usage.mixedSources)
            assertTrue(result.usage.models.single().local)
            assertEquals(8L, result.usage.requests)
            assertEquals(150L, result.usage.totalTokens)
            assertEquals(if (period == BillingPeriod.DAY) 0L else 100L, result.usage.inputBars.sum())
            assertEquals(if (period == BillingPeriod.DAY) 0L else 50L, result.usage.outputBars.sum())
        }
    }

    @Test
    fun `day chart details show the complete hour`() {
        mapOf(0 to "00", 9 to "09", 12 to "12", 23 to "23").forEach { (hour, label) ->
            assertEquals("${label}:00", BillingFormat.hourBucketLabel(hour, showRange = false))
            assertEquals("${label}:00～${label}:59", BillingFormat.hourBucketLabel(hour, showRange = true))
        }
    }

    @Test
    fun `formatting`() {
        assertEquals("$0.0016", BillingFormat.cost(1_600_000, "USD"))
        assertEquals("¥3.86", BillingFormat.cost(3_860_000_000, "CNY"))
        assertEquals("0.006", BillingFormat.price(6_000, perThousand = false))
        assertEquals("1.00", BillingFormat.price(1_000_000, perThousand = false))
        assertEquals("0.001", BillingFormat.price(1_000_000, perThousand = true))
        assertEquals(300_000L, BillingFormat.parsePrice("0.30", perThousand = false))
        assertEquals(1_000_000L, BillingFormat.parsePrice("0,001", perThousand = true))
        assertNull(BillingFormat.parsePrice("-1", perThousand = false))
        assertNull(BillingFormat.parsePrice("0.0000001", perThousand = false))
        assertEquals("38.6k", BillingFormat.tokens(38_600, java.util.Locale.US))
        assertEquals(24 * 60, BillingFormat.parseMinute("24:00"))
        assertNull(BillingFormat.parseMinute("24:30"))
        assertEquals("UTC-8", BillingFormat.utcOffset(-480))
        assertEquals("UTC+5:30", BillingFormat.utcOffset(330))
    }
}
