package com.gameocr.app.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class TokenPricingTest {

    private fun utc(text: String): Long = OffsetDateTime.parse(text).toInstant().toEpochMilli()

    @Test
    fun `deepseek-flash preset is peak only on weekday windows in UTC`() {
        val tou = OfficialTokenPrices.byId("deepseek-flash")!!.timeOfUse!!
        // 2026-11-13 is a Friday, 2026-11-14 a Saturday.
        assertEquals(RateTier.PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-13T01:00:00Z")))
        assertEquals(RateTier.PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-13T09:59:00Z")))
        assertEquals(RateTier.OFF_PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-13T04:00:00Z")))
        assertEquals(RateTier.OFF_PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-13T10:00:00Z")))
        assertEquals(RateTier.OFF_PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-14T02:00:00Z")))
    }

    @Test
    fun `off-peak dates override peak windows`() {
        val tou = OfficialTokenPrices.byId("deepseek-flash")!!.timeOfUse!!
            .copy(offPeakDates = listOf("2026-11-13"))
        assertEquals(RateTier.OFF_PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-13T02:00:00Z")))
    }

    @Test
    fun `windows use the fixed offset and may cross midnight`() {
        val price = TokenPrice(1, 1)
        val tou = TimeOfUsePricing(
            utcOffsetMinutes = -8 * 60,
            low = RateWindows(listOf(DailyWindow(23 * 60, 7 * 60)), daysMask = daysMaskOf(java.time.DayOfWeek.MONDAY), price = price),
            offPeak = price,
        )
        // Monday 23:30 at UTC-8 = Tuesday 07:30 UTC.
        assertEquals(RateTier.LOW, TokenPricingResolver.tierAt(tou, utc("2026-11-17T07:30:00Z")))
        // Tuesday 06:00 at UTC-8 still belongs to Monday's window.
        assertEquals(RateTier.LOW, TokenPricingResolver.tierAt(tou, utc("2026-11-17T14:00:00Z")))
        // Tuesday 23:30 at UTC-8: Tuesday is not selected.
        assertEquals(RateTier.OFF_PEAK, TokenPricingResolver.tierAt(tou, utc("2026-11-18T07:30:00Z")))
    }

    @Test
    fun `cost charges cached input at the cached price`() {
        val price = TokenPrice(inputMicros = 300_000, outputMicros = 1_200_000, cachedInputMicros = 6_000)
        val usage = TokenUsage(inputTokens = 1_000_000, cachedInputTokens = 400_000, outputTokens = 100_000)
        // 600k * 0.30 + 400k * 0.006 + 100k * 1.20 = 0.18 + 0.0024 + 0.12 = 0.3024
        assertEquals(302_400_000L, TokenPricingResolver.costNanos(usage, price))
    }

    @Test
    fun `large products and sums are divided only after adding all token charges`() {
        val price = TokenPrice(500_000_000L, 2_000_000_000L, 100_000_000L)
        assertEquals(10_000_000_000_000_000L,
            TokenPricingResolver.costNanos(TokenUsage(20_000_000_000L, 0, 0), price))
        assertEquals(14_400_000_000_000_000L,
            TokenPricingResolver.costNanos(TokenUsage(16_000_000_000L, 4_000_000_000L, 4_000_000_000L), price))
        assertEquals(1L, TokenPricingResolver.costNanos(TokenUsage(2, 1, 1), TokenPrice(400, 400, 400)))
    }

    @Test
    fun `only unrepresentable charges become unpriced and tokens are retained`() {
        val price = TokenPrice(Long.MAX_VALUE, 0)
        assertEquals(Long.MAX_VALUE, TokenPricingResolver.costNanos(TokenUsage(1_000, 0, 0), price))
        val usage = TokenUsage(20_000_000_000L, 10_000_000_000L, 500)
        assertNull(TokenPricingResolver.costNanos(usage, price))
        val record = TokenUsageRecorder.buildRecord(
            "example.com", "large-model", usage, 0L, TokenPricingConfig(defaultPrice = price), "CNY", ZoneOffset.UTC,
        )
        assertEquals(usage.inputTokens, record.inputTokens)
        assertEquals(usage.cachedInputTokens, record.cachedInputTokens)
        assertEquals(usage.outputTokens, record.outputTokens)
        assertEquals("", record.currency)
        assertEquals("", record.tier)
        assertEquals(0L, record.costNanos)
    }

    @Test
    fun `haiku preset switches to long prompt price above 100K tokens`() {
        val config = TokenPricingConfig()
        val short = TokenPricingResolver.resolve(config, "claude-haiku-5-5", 0, 100_000, "CNY")!!
        val long = TokenPricingResolver.resolve(config, "claude-haiku-5-5", 0, 100_001, "CNY")!!
        assertEquals("USD", short.currency)
        assertEquals(100_000L, short.price.inputMicros)
        assertEquals(500_000L, long.price.inputMicros)
        assertEquals(2_500_000L, long.price.outputMicros)
    }

    @Test
    fun `luna preset switches to standard long context pricing above 272K tokens`() {
        val config = TokenPricingConfig()
        val short = TokenPricingResolver.resolve(config, "gpt-6-luna", 0, 272_000, "CNY")!!
        val long = TokenPricingResolver.resolve(config, "gpt-6-luna", 0, 272_001, "CNY")!!
        assertEquals("USD", short.currency)
        assertEquals(TokenPrice(100_000, 500_000, 10_000), short.price)
        assertEquals(TokenPrice(200_000, 750_000, 20_000), long.price)
    }

    @Test
    fun `legacy DeepSeek Flash model IDs resolve to the CNY preset`() {
        val config = TokenPricingConfig()
        val hour = utc("2026-11-13T04:00:00Z")
        val expected = PricingResolution("CNY", RateTier.OFF_PEAK, TokenPrice(1_000_000, 4_000_000, 20_000))
        for (model in listOf("deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp")) {
            assertEquals(model, expected, TokenPricingResolver.resolve(config, model, hour, 1_000, "USD"))
        }
    }

    @Test
    fun `unknown models use the default price in the global currency or stay unpriced`() {
        assertNull(TokenPricingResolver.resolve(TokenPricingConfig(), "gpt6-luna", 0, 10, "USD"))
        val withDefault = TokenPricingConfig(defaultPrice = TokenPrice(1_000_000, 2_000_000))
        val resolved = TokenPricingResolver.resolve(withDefault, "GPT6-Luna", 0, 10, "CNY")!!
        assertEquals("CNY", resolved.currency)
        assertEquals(RateTier.FLAT, resolved.tier)
    }

    @Test
    fun `edited preset keeps user values and stops following the preset`() {
        val edited = OfficialTokenPrices.byId("claude-haiku-5-5")!!.copy(
            flat = TokenPrice(1, 2),
            followsPreset = false,
        )
        val resolved = TokenPricingResolver.resolve(TokenPricingConfig(models = listOf(edited)), "claude-haiku-5-5", 0, 10, "USD")!!
        assertEquals(1L, resolved.price.inputMicros)
    }

    @Test
    fun `removed presets are not priced`() {
        val config = TokenPricingConfig(removedPresetIds = setOf("deepseek-flash"))
        assertNull(TokenPricingResolver.resolve(config, "deepseek-flash", 0, 10, "USD"))
    }

    @Test
    fun `currency and offset defaults follow the app language`() {
        assertEquals("CNY", TokenPricingDefaults.currencyForLanguage("zh-CN"))
        assertEquals("CNY", TokenPricingDefaults.currencyForLanguage("zh-Hans-SG"))
        assertEquals("USD", TokenPricingDefaults.currencyForLanguage("zh-TW"))
        assertEquals("USD", TokenPricingDefaults.currencyForLanguage("en"))
        assertEquals("USD", TokenPricingDefaults.currencyForLanguage("ar"))
        assertEquals(8 * 60, TokenPricingDefaults.utcOffsetMinutesForLanguage("zh-CN"))
        assertEquals(-8 * 60, TokenPricingDefaults.utcOffsetMinutesForLanguage("en-US"))
    }

    @Test
    fun `record stores the price snapshot and local day`() {
        val record = TokenUsageRecorder.buildRecord(
            provider = "api.deepseek.com",
            model = "deepseek-flash",
            usage = TokenUsage(inputTokens = 1_000, cachedInputTokens = 200, outputTokens = 500),
            startedAtMs = utc("2026-11-13T02:00:00Z"),
            config = TokenPricingConfig(),
            fallbackCurrency = "CNY",
            zone = ZoneId.of("Asia/Shanghai"),
        )
        assertEquals("CNY", record.currency)
        assertEquals("PEAK", record.tier)
        assertEquals(2_000_000L, record.inputPriceMicros)
        assertEquals(40_000L, record.cachedInputPriceMicros)
        assertEquals(10, record.localHour)
        assertEquals(java.time.LocalDate.of(2026, 11, 13).toEpochDay(), record.localEpochDay)
        // 800 * 2 + 200 * 0.04 + 500 * 8 per 1M = 0.005608 CNY
        assertEquals(5_608_000L, record.costNanos)
    }

    @Test
    fun `unpriced record keeps tokens with empty currency`() {
        val record = TokenUsageRecorder.buildRecord(
            provider = "example.com",
            model = "gpt6-luna",
            usage = TokenUsage(10, 0, 5),
            startedAtMs = 0,
            config = TokenPricingConfig(),
            fallbackCurrency = "USD",
            zone = ZoneOffset.UTC,
        )
        assertEquals("", record.currency)
        assertEquals("", record.tier)
        assertEquals(0L, record.costNanos)
        assertEquals(10L, record.inputTokens)
    }
}
