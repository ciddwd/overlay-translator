package com.gameocr.app.billing

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists reported cloud usage and native local generation counts, without prompt text.
 * Writes happen off the caller's thread; a failed write is logged and never affects translation.
 */
@Singleton
class TokenUsageRecorder @Inject constructor(
    private val dao: TokenUsageDao,
    private val pricingStore: TokenPricingStore,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var lastRollUpDay: Long = Long.MIN_VALUE

    fun record(provider: String, model: String, usage: TokenUsage?, startedAtMs: Long) {
        if (usage == null || usage.isEmpty || model.isBlank()) return
        val entity = buildRecord(
            provider = provider,
            model = model.trim(),
            usage = usage,
            startedAtMs = startedAtMs,
            config = pricingStore.config.value,
            fallbackCurrency = if (provider == TokenUsageProviders.LOCAL) "" else pricingStore.fallbackCurrency(),
            zone = ZoneId.systemDefault(),
        )
        scope.launch {
            runCatching {
                dao.insert(entity)
                rollUpIfDue(entity.localEpochDay)
            }.onFailure { Timber.w(it, "Token usage write failed model=%s", model) }
        }
    }

    private suspend fun rollUpIfDue(today: Long) {
        if (lastRollUpDay == today) return
        lastRollUpDay = today
        dao.rollUpBefore(today - DETAILED_RETENTION_DAYS)
    }

    companion object {
        /** Detailed records older than this become per-day totals (hourly view needs details). */
        const val DETAILED_RETENTION_DAYS = 90L

        internal fun buildRecord(
            provider: String,
            model: String,
            usage: TokenUsage,
            startedAtMs: Long,
            config: TokenPricingConfig,
            fallbackCurrency: String,
            zone: ZoneId,
        ): TokenUsageEntity {
            val local = Instant.ofEpochMilli(startedAtMs).atZone(zone)
            val resolved = if (provider == TokenUsageProviders.LOCAL) null else TokenPricingResolver.resolve(
                config = config,
                model = model,
                startedAtMs = startedAtMs,
                promptTokens = usage.inputTokens,
                fallbackCurrency = fallbackCurrency,
            )
            val cost = resolved?.let { TokenPricingResolver.costNanos(usage, it.price) }
            // Preserve token counts as an unpriced request if the amount cannot be represented.
            val pricing = resolved?.takeIf { cost != null }
            return TokenUsageEntity(
                startedAtMs = startedAtMs,
                localEpochDay = LocalDate.from(local).toEpochDay(),
                localHour = local.hour,
                provider = provider,
                model = model,
                inputTokens = usage.inputTokens.coerceAtLeast(0L),
                cachedInputTokens = usage.cachedInputTokens.coerceIn(0L, usage.inputTokens.coerceAtLeast(0L)),
                outputTokens = usage.outputTokens.coerceAtLeast(0L),
                currency = pricing?.currency.orEmpty(),
                tier = pricing?.tier?.name.orEmpty(),
                inputPriceMicros = pricing?.price?.inputMicros ?: 0L,
                cachedInputPriceMicros = pricing?.price?.let { it.cachedInputMicros ?: it.inputMicros } ?: 0L,
                outputPriceMicros = pricing?.price?.outputMicros ?: 0L,
                costNanos = cost ?: 0L,
            )
        }
    }
}
