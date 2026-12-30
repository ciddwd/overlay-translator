package com.gameocr.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gameocr.app.billing.BillingPeriod
import com.gameocr.app.billing.BillingRange
import com.gameocr.app.billing.BillingSummary
import com.gameocr.app.billing.BillingSummaryBuilder
import com.gameocr.app.billing.ModelPricing
import com.gameocr.app.billing.TokenPrice
import com.gameocr.app.billing.TokenPricingConfig
import com.gameocr.app.billing.TokenPricingDefaults
import com.gameocr.app.billing.TokenPricingResolver
import com.gameocr.app.billing.TokenPricingStore
import com.gameocr.app.billing.TokenUsageDao
import com.gameocr.app.data.SettingsRepository
import com.gameocr.app.translate.RoutingTranslator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

data class BillingSelection(
    val period: BillingPeriod = BillingPeriod.WEEK,
    /** 0 = the period containing today, -1 = the one before, ... */
    val offset: Int = 0,
    val currency: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BillingViewModel @Inject constructor(
    private val dao: TokenUsageDao,
    private val pricingStore: TokenPricingStore,
    private val settingsRepository: SettingsRepository,
    private val translator: RoutingTranslator,
) : ViewModel() {

    private val mutableSelection = MutableStateFlow(BillingSelection())
    val selection: StateFlow<BillingSelection> = mutableSelection.asStateFlow()

    val pricing: StateFlow<TokenPricingConfig> = pricingStore.config

    val summary: StateFlow<BillingSummary?> = combine(
        mutableSelection,
        dao.observeChanges(),
        pricingStore.config,
    ) { selection, _, _ -> selection }
        .mapLatest(::load)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setPeriod(period: BillingPeriod) {
        mutableSelection.value = mutableSelection.value.copy(period = period, offset = 0)
    }

    fun shift(delta: Int) {
        val next = (mutableSelection.value.offset + delta).coerceAtMost(0)
        mutableSelection.value = mutableSelection.value.copy(offset = next)
    }

    fun selectCurrency(currency: String?) {
        mutableSelection.value = mutableSelection.value.copy(currency = currency)
    }

    fun resetStatistics() {
        viewModelScope.launch { dao.clearAll() }
    }

    // ---- pricing ----

    fun currency(): String = pricingStore.currency()

    fun fallbackCurrency(): String = pricingStore.fallbackCurrency()

    fun defaultUtcOffsetMinutes(): Int = TokenPricingDefaults.utcOffsetMinutesForLanguage(pricingStore.languageTag())

    fun effectiveModels(config: TokenPricingConfig): List<ModelPricing> = TokenPricingResolver.effectiveModels(config)

    internal suspend fun fetchModelIds(): List<String>? =
        translator.fetchModelIds(settingsRepository.get())

    fun setCurrency(code: String?) = pricingStore.update { it.copy(currency = code) }

    fun setPricePerThousand(perThousand: Boolean) = pricingStore.update { it.copy(pricePerThousand = perThousand) }

    fun saveDefaultPrice(price: TokenPrice?) = pricingStore.update { it.copy(defaultPrice = price) }

    /** Replaces the entry named [originalModel] (or adds one). */
    fun saveModel(originalModel: String?, entry: ModelPricing) = pricingStore.update { config ->
        val key = (originalModel ?: entry.model).trim().lowercase()
        val others = config.models.filterNot { it.model.trim().lowercase() == key }
        config.copy(
            models = others + entry,
            removedPresetIds = entry.presetId?.let { config.removedPresetIds - it } ?: config.removedPresetIds,
        )
    }

    fun removeModel(entry: ModelPricing) = pricingStore.update { config ->
        val key = entry.model.trim().lowercase()
        config.copy(
            models = config.models.filterNot { it.model.trim().lowercase() == key },
            removedPresetIds = entry.presetId?.let { config.removedPresetIds + it } ?: config.removedPresetIds,
        )
    }

    private suspend fun load(selection: BillingSelection): BillingSummary {
        val now = LocalDateTime.now()
        val range = BillingRange.of(
            period = selection.period,
            today = now.toLocalDate(),
            currentHour = now.hour,
            offset = selection.offset,
            firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
        )
        val from = range.start.toEpochDay()
        val to = range.endInclusive.toEpochDay()
        val preferred = pricingStore.currency()
        if (selection.period == BillingPeriod.DAY) {
            val hourly = dao.detailedByHour(from)
            // Days past the detail retention only have daily totals: no hourly bars, totals still shown.
            if (hourly.isNotEmpty()) return BillingSummaryBuilder.build(range, hourly, hourly = true, preferred)
            return BillingSummaryBuilder.build(range, dao.rolledUpByDay(from, to), hourly = false, preferred)
        }
        val rows = dao.detailedByDay(from, to) + dao.rolledUpByDay(from, to)
        return BillingSummaryBuilder.build(range, rows, hourly = false, preferred)
    }
}
