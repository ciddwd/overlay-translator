package com.gameocr.app.billing

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Token pricing model for the Logs billing tab.
 *
 * Prices are stored as integer micro-units of the currency per 1M tokens (1.00 -> 1_000_000), so a
 * price of $0.003 / 1M is exact. Costs are integer nano-units of the currency.
 */
@Serializable
data class TokenPrice(
    val inputMicros: Long,
    val outputMicros: Long,
    /** Price for cache-hit input tokens; null bills them as normal input. */
    val cachedInputMicros: Long? = null,
)

/** Minutes of day, `[startMinute, endMinute)`. `end <= start` crosses midnight; `start == end` is the whole day. */
@Serializable
data class DailyWindow(val startMinute: Int, val endMinute: Int)

@Serializable
data class RateWindows(
    val windows: List<DailyWindow>,
    /** Bit `dayOfWeek.value - 1`; a window that crosses midnight belongs to the day it starts on. */
    val daysMask: Int = ALL_DAYS_MASK,
    val price: TokenPrice,
)

@Serializable
data class TimeOfUsePricing(
    /** Fixed UTC offset the windows are written in; no daylight saving on purpose. */
    val utcOffsetMinutes: Int,
    val peak: RateWindows? = null,
    val low: RateWindows? = null,
    val offPeak: TokenPrice,
    /** ISO dates (in [utcOffsetMinutes]) billed fully at off-peak, e.g. public holidays. */
    val offPeakDates: List<String> = emptyList(),
)

/** Higher price once the prompt (input including cached) exceeds [thresholdTokens]. */
@Serializable
data class LongPromptPricing(val thresholdTokens: Long, val price: TokenPrice)

@Serializable
data class ModelPricing(
    val model: String,
    val provider: String = "",
    /** Null uses the global currency. Official presets always set it. */
    val currency: String? = null,
    val flat: TokenPrice? = null,
    val timeOfUse: TimeOfUsePricing? = null,
    val timeOfUseEnabled: Boolean = false,
    val longPrompt: LongPromptPricing? = null,
    /** Set when the entry came from an official preset. */
    val presetId: String? = null,
    /** True while unedited: the preset's current definition is used, so app updates refresh it. */
    val followsPreset: Boolean = false,
)

@Serializable
data class TokenPricingConfig(
    /** Null follows the app language (see [TokenPricingDefaults.currencyForLanguage]). */
    val currency: String? = null,
    val defaultPrice: TokenPrice? = null,
    val models: List<ModelPricing> = emptyList(),
    /** Official presets the user removed from the list. */
    val removedPresetIds: Set<String> = emptySet(),
    /** Display and entry unit only; prices are always stored per 1M tokens. */
    val pricePerThousand: Boolean = false,
)

enum class RateTier { PEAK, OFF_PEAK, LOW, FLAT }

data class PricingResolution(
    val currency: String,
    val tier: RateTier,
    val price: TokenPrice,
)

/** Normalised usage: [inputTokens] includes [cachedInputTokens]. */
data class TokenUsage(
    val inputTokens: Long,
    val cachedInputTokens: Long,
    val outputTokens: Long,
) {
    val isEmpty: Boolean get() = inputTokens <= 0L && outputTokens <= 0L
}

const val ALL_DAYS_MASK = 0b111_1111
const val WEEKDAYS_MASK = 0b001_1111

fun daysMaskOf(vararg days: DayOfWeek): Int = days.fold(0) { mask, day -> mask or (1 shl (day.value - 1)) }

fun Int.hasDay(day: DayOfWeek): Boolean = this and (1 shl (day.value - 1)) != 0

object TokenPricingDefaults {
    const val USD = "USD"
    const val CNY = "CNY"

    /** Currencies offered in the picker, in display order. */
    val CURRENCIES = listOf("CNY", "USD", "EUR", "JPY", "GBP", "KRW", "HKD", "TWD")

    /** Simplified Chinese gets CNY; every other app language (and follow-system elsewhere) gets USD. */
    fun currencyForLanguage(languageTag: String): String =
        if (isSimplifiedChinese(languageTag)) CNY else USD

    /** Default fixed offset for user-created time-of-use schedules. */
    fun utcOffsetMinutesForLanguage(languageTag: String): Int =
        if (isSimplifiedChinese(languageTag)) 8 * 60 else -8 * 60

    private fun isSimplifiedChinese(tag: String): Boolean {
        val parts = tag.trim().replace('_', '-').lowercase().split('-').filter(String::isNotEmpty)
        if (parts.firstOrNull() != "zh") return false
        if ("hant" in parts || "tw" in parts || "hk" in parts || "mo" in parts) return false
        return true
    }
}

/**
 * Official prices bundled with the app. Verified against the providers' pricing pages on
 * 2026-11-14; refreshed with app releases. Unedited entries follow these, edited ones keep the
 * user's values. Past records are never repriced.
 */
object OfficialTokenPrices {
    const val AS_OF = "2026-11"

    val presets: List<ModelPricing> = listOf(
        ModelPricing(
            model = "deepseek-flash",
            provider = "DeepSeek",
            currency = TokenPricingDefaults.CNY,
            timeOfUseEnabled = true,
            timeOfUse = TimeOfUsePricing(
                utcOffsetMinutes = 8 * 60,
                peak = RateWindows(
                    windows = listOf(DailyWindow(9 * 60, 12 * 60), DailyWindow(14 * 60, 18 * 60)),
                    daysMask = WEEKDAYS_MASK,
                    price = TokenPrice(inputMicros = 2_000_000, outputMicros = 8_000_000, cachedInputMicros = 40_000),
                ),
                offPeak = TokenPrice(inputMicros = 1_000_000, outputMicros = 4_000_000, cachedInputMicros = 20_000),
            ),
            presetId = "deepseek-flash",
            followsPreset = true,
        ),
        ModelPricing(
            model = "claude-haiku-5-5",
            provider = "Anthropic",
            currency = TokenPricingDefaults.USD,
            flat = TokenPrice(inputMicros = 100_000, outputMicros = 500_000),
            longPrompt = LongPromptPricing(
                thresholdTokens = 100_000,
                price = TokenPrice(inputMicros = 500_000, outputMicros = 2_500_000),
            ),
            presetId = "claude-haiku-5-5",
            followsPreset = true,
        ),
        ModelPricing(
            model = "gpt-6-luna",
            provider = "OpenAI",
            currency = TokenPricingDefaults.USD,
            flat = TokenPrice(inputMicros = 100_000, outputMicros = 500_000, cachedInputMicros = 10_000),
            longPrompt = LongPromptPricing(
                thresholdTokens = 272_000,
                price = TokenPrice(inputMicros = 200_000, outputMicros = 750_000, cachedInputMicros = 20_000),
            ),
            presetId = "gpt-6-luna",
            followsPreset = true,
        ),
    )

    fun byId(id: String): ModelPricing? = presets.firstOrNull { it.presetId == id }
}

object TokenPricingResolver {

    /** Model list as the pricing page shows it: user entries, then presets the user hasn't overridden or removed. */
    fun effectiveModels(config: TokenPricingConfig): List<ModelPricing> {
        val own = config.models.map(::withCurrentPreset)
        val ownNames = own.map { normalize(it.model) }.toSet()
        val presets = OfficialTokenPrices.presets.filter { preset ->
            preset.presetId !in config.removedPresetIds && normalize(preset.model) !in ownNames
        }
        return own + presets
    }

    /**
     * Price for one request, or null when nothing is configured for [model] and there is no
     * default price (tokens are still recorded, unpriced).
     */
    fun resolve(
        config: TokenPricingConfig,
        model: String,
        startedAtMs: Long,
        promptTokens: Long,
        fallbackCurrency: String,
    ): PricingResolution? {
        val globalCurrency = config.currency ?: fallbackCurrency
        val models = effectiveModels(config)
        val name = normalize(model)
        val entry = models.firstOrNull { normalize(it.model) == name }
            ?: when (name) {
                "deepseek-v4-flash", "deepseek-v4-flash-vision-exp" ->
                    models.firstOrNull { normalize(it.model) == "deepseek-flash" }
                else -> null
            }
            ?: return config.defaultPrice?.let { PricingResolution(globalCurrency, RateTier.FLAT, it) }
        val currency = entry.currency ?: globalCurrency
        val timeOfUse = entry.timeOfUse?.takeIf { entry.timeOfUseEnabled }
        val (tier, base) = when {
            timeOfUse != null -> tierAt(timeOfUse, startedAtMs).let { it to priceFor(timeOfUse, it) }
            entry.flat != null -> RateTier.FLAT to entry.flat
            entry.timeOfUse != null -> RateTier.FLAT to entry.timeOfUse.offPeak
            else -> return config.defaultPrice?.let { PricingResolution(globalCurrency, RateTier.FLAT, it) }
        }
        val price = entry.longPrompt
            ?.takeIf { promptTokens > it.thresholdTokens }
            ?.price
            ?: base
        return PricingResolution(currency, tier, price)
    }

    fun tierAt(pricing: TimeOfUsePricing, atMs: Long): RateTier {
        val local = Instant.ofEpochMilli(atMs)
            .atOffset(ZoneOffset.ofTotalSeconds(pricing.utcOffsetMinutes * 60))
        val date = local.toLocalDate()
        if (date.toString() in pricing.offPeakDates) return RateTier.OFF_PEAK
        return tierAt(pricing, date, local.hour * 60 + local.minute)
    }

    /** Tier for a local date and minute of day in the schedule's own offset (off-peak dates not applied). */
    fun tierAt(pricing: TimeOfUsePricing, date: LocalDate, minute: Int): RateTier {
        return when {
            pricing.peak?.covers(date, minute) == true -> RateTier.PEAK
            pricing.low?.covers(date, minute) == true -> RateTier.LOW
            else -> RateTier.OFF_PEAK
        }
    }

    fun priceFor(pricing: TimeOfUsePricing, tier: RateTier): TokenPrice = when (tier) {
        RateTier.PEAK -> pricing.peak?.price ?: pricing.offPeak
        RateTier.LOW -> pricing.low?.price ?: pricing.offPeak
        RateTier.OFF_PEAK, RateTier.FLAT -> pricing.offPeak
    }

    /** Null means the charge cannot be stored as a non-negative 64-bit nano-unit amount. */
    fun costNanos(usage: TokenUsage, price: TokenPrice): Long? {
        val input = usage.inputTokens.coerceAtLeast(0L)
        val cached = usage.cachedInputTokens.coerceIn(0L, input)
        val uncached = input - cached
        val cachedPrice = price.cachedInputMicros ?: price.inputMicros
        if (price.inputMicros < 0 || cachedPrice < 0 || price.outputMicros < 0) return null
        // The products can exceed Long even when the result fits. Truncate only the combined charge.
        val total = uncached.toBigInteger() * price.inputMicros.toBigInteger() +
            cached.toBigInteger() * cachedPrice.toBigInteger() +
            usage.outputTokens.coerceAtLeast(0L).toBigInteger() * price.outputMicros.toBigInteger()
        val nanos = total / 1_000L.toBigInteger()
        return nanos.takeIf { it.bitLength() <= 63 }?.toLong()
    }

    private fun RateWindows.covers(date: LocalDate, minute: Int): Boolean = windows.any { window ->
        val start = window.startMinute.coerceIn(0, MINUTES_PER_DAY)
        val end = window.endMinute.coerceIn(0, MINUTES_PER_DAY)
        when {
            start == end -> daysMask.hasDay(date.dayOfWeek)
            start < end -> minute in start until end && daysMask.hasDay(date.dayOfWeek)
            else -> (minute >= start && daysMask.hasDay(date.dayOfWeek)) ||
                (minute < end && daysMask.hasDay(date.minusDays(1).dayOfWeek))
        }
    }

    private fun withCurrentPreset(entry: ModelPricing): ModelPricing {
        if (!entry.followsPreset) return entry
        val preset = entry.presetId?.let(OfficialTokenPrices::byId) ?: return entry
        return preset
    }

    private fun normalize(model: String): String = model.trim().lowercase()

    private const val MINUTES_PER_DAY = 24 * 60
}
