package com.gameocr.app.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gameocr.app.R
import com.gameocr.app.billing.BillingFormat
import com.gameocr.app.billing.DailyWindow
import com.gameocr.app.billing.LongPromptPricing
import com.gameocr.app.billing.ModelPricing
import com.gameocr.app.billing.OfficialTokenPrices
import com.gameocr.app.billing.RateTier
import com.gameocr.app.billing.RateWindows
import com.gameocr.app.billing.TimeOfUsePricing
import com.gameocr.app.billing.TokenPrice
import com.gameocr.app.billing.TokenPricingConfig
import com.gameocr.app.billing.TokenPricingDefaults
import com.gameocr.app.billing.TokenPricingResolver
import com.gameocr.app.billing.TokenUsageProviders
import com.gameocr.app.billing.WEEKDAYS_MASK
import com.gameocr.app.billing.hasDay
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What the pricing flow inside Logs is showing. */
internal sealed interface PricingPage {
    data object Overview : PricingPage
    data object DefaultPrice : PricingPage
    /** [model] is the entry's name; a new entry carries [draft]. */
    data class Model(val model: String, val draft: ModelPricing? = null) : PricingPage
}

@Composable
internal fun TokenPricingFlow(
    page: PricingPage,
    viewModel: BillingViewModel,
    onNavigate: (PricingPage?) -> Unit,
) {
    val config by viewModel.pricing.collectAsState()
    when (page) {
        PricingPage.Overview -> TokenPricingListScreen(config, viewModel, onNavigate)
        PricingPage.DefaultPrice -> PriceEditorScreen(
            initial = null,
            defaultPrice = config.defaultPrice,
            config = config,
            currency = config.currency ?: viewModel.fallbackCurrency(),
            defaultUtcOffset = viewModel.defaultUtcOffsetMinutes(),
            onBack = { onNavigate(PricingPage.Overview) },
            onSaveModel = {},
            onSaveDefault = { viewModel.saveDefaultPrice(it); onNavigate(PricingPage.Overview) },
            onRemove = null,
        )
        is PricingPage.Model -> {
            val existing = page.draft ?: viewModel.effectiveModels(config)
                .firstOrNull { it.model.equals(page.model, ignoreCase = true) }
            if (existing == null) {
                // Removed meanwhile (e.g. restored backup); go back to the list after composition.
                androidx.compose.runtime.LaunchedEffect(page) { onNavigate(PricingPage.Overview) }
                return
            }
            PriceEditorScreen(
                initial = existing,
                defaultPrice = config.defaultPrice,
                config = config,
                currency = existing.currency ?: config.currency ?: viewModel.fallbackCurrency(),
                defaultUtcOffset = viewModel.defaultUtcOffsetMinutes(),
                onBack = { onNavigate(PricingPage.Overview) },
                onSaveModel = { viewModel.saveModel(page.model, it); onNavigate(PricingPage.Overview) },
                onSaveDefault = {},
                onRemove = if (page.draft == null) {
                    { viewModel.removeModel(existing); onNavigate(PricingPage.Overview) }
                } else null,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pricing list
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TokenPricingListScreen(
    config: TokenPricingConfig,
    viewModel: BillingViewModel,
    onNavigate: (PricingPage?) -> Unit,
) {
    BackHandler { onNavigate(null) }
    var currencyExpanded by remember { mutableStateOf(false) }
    var addingModel by remember { mutableStateOf(false) }
    val currency = config.currency ?: viewModel.fallbackCurrency()
    val perK = config.pricePerThousand
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pricing_title)) },
                navigationIcon = {
                    IconButton(onClick = { onNavigate(null) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "general") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogSectionHeader(stringResource(R.string.pricing_general))
                    PricingCard {
                        Column {
                            ListRow(
                                title = stringResource(R.string.pricing_currency),
                                summary = null,
                                onClick = { currencyExpanded = !currencyExpanded },
                            ) {
                                Text(
                                    "$currency (${BillingFormat.currencySymbol(currency).trim()})",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Icon(
                                    if (currencyExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (currencyExpanded) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Column(Modifier.selectableGroup().padding(vertical = 4.dp)) {
                                    TokenPricingDefaults.CURRENCIES.forEach { code ->
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .selectable(
                                                    selected = code == currency,
                                                    role = Role.RadioButton,
                                                    onClick = {
                                                        // Picking the language default again goes back to following the language.
                                                        viewModel.setCurrency(code.takeIf { it != viewModel.fallbackCurrency() })
                                                    },
                                                )
                                                .padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            RadioButton(selected = code == currency, onClick = null)
                                            Text(code, Modifier.padding(start = 12.dp).width(48.dp), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                java.util.Currency.getInstance(code).getDisplayName(Locale.getDefault()),
                                                Modifier.weight(1f),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(BillingFormat.currencySymbol(code).trim(), fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.pricing_price_per), Modifier.weight(1f))
                                SettingsChoiceRow(Modifier.weight(2f)) {
                                    listOf(false to R.string.pricing_per_1m, true to R.string.pricing_per_1k).forEach { (value, label) ->
                                        SettingsChoiceButton(
                                            selected = perK == value,
                                            onClick = { viewModel.setPricePerThousand(value) },
                                        ) { Text(stringResource(label)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "models") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LogSectionHeader(stringResource(R.string.pricing_models))
                    PricingCard {
                        Column {
                            ListRow(
                                title = stringResource(R.string.pricing_default_price),
                                summary = config.defaultPrice?.let { inOutSummary(it, perK, currency) }
                                    ?: stringResource(R.string.billing_unpriced),
                                onClick = { onNavigate(PricingPage.DefaultPrice) },
                            ) {
                                Tag(stringResource(R.string.pricing_default_price_tag), strong = false)
                                ChevronIcon()
                            }
                            viewModel.effectiveModels(config).forEach { entry ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                val entryCurrency = entry.currency ?: currency
                                ListRow(
                                    title = entry.model,
                                    summary = when {
                                        entry.timeOfUseEnabled && entry.timeOfUse != null -> stringResource(R.string.pricing_tou_summary)
                                        entry.flat != null -> inOutSummary(entry.flat, perK, entryCurrency)
                                        else -> stringResource(R.string.pricing_uses_default)
                                    },
                                    onClick = { onNavigate(PricingPage.Model(entry.model)) },
                                ) {
                                    val official = entry.presetId != null && entry.followsPreset
                                    Tag(
                                        stringResource(if (official) R.string.pricing_tag_official else R.string.pricing_tag_custom),
                                        strong = true,
                                    )
                                    ChevronIcon()
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clickable(role = Role.Button) { addingModel = true }
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(stringResource(R.string.pricing_add_model), fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            item(key = "bottom") { Box(Modifier.height(24.dp)) }
        }
    }
    if (addingModel) {
        var id by remember { mutableStateOf("") }
        var models by remember { mutableStateOf(emptyList<String>()) }
        var loadingModels by remember { mutableStateOf(false) }
        var modelListMessage by remember { mutableStateOf<Int?>(null) }
        val scope = rememberCoroutineScope()
        CatalystAlertDialog(
            onDismissRequest = { addingModel = false },
            title = { Text(stringResource(R.string.pricing_add_model)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = id,
                        onValueChange = { id = it },
                        label = { Text(stringResource(R.string.pricing_model_id)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        enabled = !loadingModels,
                        onClick = {
                            loadingModels = true
                            modelListMessage = null
                            models = emptyList()
                            scope.launch {
                                try {
                                    val fetched = viewModel.fetchModelIds()
                                    when {
                                        fetched == null -> modelListMessage = R.string.pricing_model_fetch_unavailable
                                        fetched.isEmpty() -> modelListMessage = R.string.pricing_model_fetch_empty
                                        else -> models = fetched
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    modelListMessage = R.string.pricing_model_fetch_failed
                                } finally {
                                    loadingModels = false
                                }
                            }
                        },
                    ) {
                        if (loadingModels) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp).padding(end = 2.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                        Text(stringResource(R.string.pricing_model_fetch))
                    }
                    modelListMessage?.let {
                        Text(stringResource(it), style = MaterialTheme.typography.bodySmall)
                    }
                    TranslatorModelPicker(models, onSelect = { id = it })
                }
            },
            confirmButton = {
                TextButton(
                    enabled = id.isNotBlank(),
                    onClick = {
                        addingModel = false
                        val name = id.trim()
                        val existing = viewModel.effectiveModels(config)
                            .firstOrNull { it.model.equals(name, ignoreCase = true) }
                        if (existing != null) {
                            onNavigate(PricingPage.Model(existing.model))
                        } else {
                            val draft = ModelPricing(
                                model = name,
                                flat = config.defaultPrice ?: TokenPrice(0, 0),
                            )
                            onNavigate(PricingPage.Model(name, draft))
                        }
                    },
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { addingModel = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun inOutSummary(price: TokenPrice, perK: Boolean, currency: String): String = stringResource(
    R.string.pricing_in_out_format,
    BillingFormat.priceWithSymbol(price.inputMicros, perK, currency),
    BillingFormat.priceWithSymbol(price.outputMicros, perK, currency),
)

// ---------------------------------------------------------------------------------------------
// Price editor (one model, or the default price when initial == null)
// ---------------------------------------------------------------------------------------------

private class PriceDraft(price: TokenPrice?, private val perK: Boolean) {
    var cached by mutableStateOf(price?.cachedInputMicros?.let { BillingFormat.price(it, perK) }.orEmpty())
    var input by mutableStateOf(price?.inputMicros?.let { BillingFormat.price(it, perK) }.orEmpty())
    var output by mutableStateOf(price?.outputMicros?.let { BillingFormat.price(it, perK) }.orEmpty())

    val inputValid get() = BillingFormat.parsePrice(input, perK) != null
    val outputValid get() = BillingFormat.parsePrice(output, perK) != null
    val cachedValid get() = cached.isBlank() || BillingFormat.parsePrice(cached, perK) != null

    fun parse(): TokenPrice? {
        val inputMicros = BillingFormat.parsePrice(input, perK) ?: return null
        val outputMicros = BillingFormat.parsePrice(output, perK) ?: return null
        if (!cachedValid) return null
        return TokenPrice(inputMicros, outputMicros, cached.takeIf(String::isNotBlank)?.let { BillingFormat.parsePrice(it, perK) })
    }
}

private class EditorState(source: ModelPricing?, defaultPrice: TokenPrice?, perK: Boolean, defaultOffset: Int) {
    private val tou = source?.timeOfUse
    val flat = PriceDraft(source?.flat ?: tou?.offPeak ?: defaultPrice, perK)
    var touEnabled by mutableStateOf(source?.timeOfUseEnabled == true && tou != null)
    var utcOffset by mutableStateOf(tou?.utcOffsetMinutes ?: defaultOffset)
    var peakWindows by mutableStateOf(tou?.peak?.windows.orEmpty())
    var peakDays by mutableStateOf(tou?.peak?.daysMask ?: WEEKDAYS_MASK)
    val peak = PriceDraft(tou?.peak?.price ?: source?.flat, perK)
    val offPeak = PriceDraft(tou?.offPeak ?: source?.flat, perK)
    var lowEnabled by mutableStateOf(tou?.low != null)
    var lowWindows by mutableStateOf(tou?.low?.windows.orEmpty())
    var lowDays by mutableStateOf(tou?.low?.daysMask ?: com.gameocr.app.billing.ALL_DAYS_MASK)
    val low = PriceDraft(tou?.low?.price ?: tou?.offPeak ?: source?.flat, perK)
    var offPeakDates by mutableStateOf(tou?.offPeakDates.orEmpty())
    val longPromptThreshold = source?.longPrompt?.thresholdTokens
    val longPrompt = source?.longPrompt?.let { PriceDraft(it.price, perK) }

    /** Schedule as it would be saved, with placeholder prices (for the preview bars). */
    fun schedule(): TimeOfUsePricing {
        val zero = TokenPrice(0, 0)
        return TimeOfUsePricing(
            utcOffsetMinutes = utcOffset,
            peak = peakWindows.takeIf { it.isNotEmpty() }?.let { RateWindows(it, peakDays, zero) },
            low = lowWindows.takeIf { lowEnabled && it.isNotEmpty() }?.let { RateWindows(it, lowDays, zero) },
            offPeak = zero,
        )
    }

    fun buildModel(source: ModelPricing): ModelPricing? {
        val longPromptPrice = longPrompt?.let { it.parse() ?: return null }
        val flatPrice = if (!touEnabled) flat.parse() ?: return null else flat.parse()
        val timeOfUse = if (touEnabled || source.timeOfUse != null) {
            if (touEnabled) {
                val peakPrice = if (peakWindows.isNotEmpty()) peak.parse() ?: return null else peak.parse()
                val lowPrice = if (lowEnabled) low.parse() ?: return null else null
                val offPeakPrice = offPeak.parse() ?: return null
                TimeOfUsePricing(
                    utcOffsetMinutes = utcOffset,
                    peak = peakPrice?.takeIf { peakWindows.isNotEmpty() }?.let { RateWindows(peakWindows, peakDays, it) },
                    low = lowPrice?.takeIf { lowWindows.isNotEmpty() }?.let { RateWindows(lowWindows, lowDays, it) },
                    offPeak = offPeakPrice,
                    offPeakDates = offPeakDates.sorted(),
                )
            } else source.timeOfUse
        } else null
        return source.copy(
            flat = flatPrice,
            timeOfUse = timeOfUse,
            timeOfUseEnabled = touEnabled,
            longPrompt = if (longPromptPrice != null && longPromptThreshold != null) LongPromptPricing(longPromptThreshold, longPromptPrice) else source.longPrompt,
            followsPreset = false,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PriceEditorScreen(
    initial: ModelPricing?,
    defaultPrice: TokenPrice?,
    config: TokenPricingConfig,
    currency: String,
    defaultUtcOffset: Int,
    onBack: () -> Unit,
    onSaveModel: (ModelPricing) -> Unit,
    onSaveDefault: (TokenPrice?) -> Unit,
    onRemove: (() -> Unit)?,
) {
    BackHandler { onBack() }
    val perK = config.pricePerThousand
    var source by remember { mutableStateOf(initial) }
    var edited by remember { mutableStateOf(false) }
    var resetKey by remember { mutableStateOf(0) }
    val state = remember(resetKey) { EditorState(source, defaultPrice, perK, defaultUtcOffset) }
    var showErrors by remember { mutableStateOf(false) }
    var editingWindow by remember { mutableStateOf<WindowEdit?>(null) }
    var pickingZone by remember { mutableStateOf(false) }
    var editingDates by remember { mutableStateOf(false) }
    var confirmingRemoval by remember { mutableStateOf(false) }
    val effectiveCurrency = source?.currency ?: currency
    val symbol = BillingFormat.currencySymbol(effectiveCurrency).trim()
    val preset = initial?.presetId?.let(OfficialTokenPrices::byId)
    fun markEdited() { edited = true }

    fun save() {
        val current = source
        if (current == null) {
            // Default price: all fields blank clears it.
            if (state.flat.input.isBlank() && state.flat.output.isBlank() && state.flat.cached.isBlank()) {
                onSaveDefault(null); return
            }
            val price = state.flat.parse()
            if (price == null) { showErrors = true; return }
            onSaveDefault(price)
            return
        }
        if (!edited && current.followsPreset) { onSaveModel(current); return }
        val built = state.buildModel(current)
        if (built == null) { showErrors = true; return }
        onSaveModel(built)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            initial?.model ?: stringResource(R.string.pricing_default_price),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val provider = initial?.provider?.takeIf(String::isNotBlank) ?: effectiveCurrency
                        Text(
                            stringResource(if (perK) R.string.price_subtitle_1k_format else R.string.price_subtitle_1m_format, provider),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back)) }
                },
                actions = {
                    TextButton(onClick = ::save) { Text(stringResource(R.string.price_save), fontWeight = FontWeight.SemiBold) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { inner ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (initial != null) {
                PricingCard {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .toggleable(state.touEnabled, role = Role.Switch, onValueChange = {
                                state.touEnabled = it
                                markEdited()
                            })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(R.string.price_tou), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.price_tou_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SettingsSwitch(checked = state.touEnabled, onChange = null)
                    }
                }
            }

            if (!state.touEnabled) {
                PricingCard {
                    PriceFields(state.flat, symbol, showErrors, ::markEdited, Modifier.padding(14.dp))
                }
            } else {
                ScheduleCard(state, onPickZone = { pickingZone = true })
                RateCard(
                    tier = RateTier.PEAK,
                    title = stringResource(R.string.billing_rate_peak),
                    windows = state.peakWindows,
                    days = state.peakDays,
                    onDaysChange = { state.peakDays = it; markEdited() },
                    onEditWindow = { index -> editingWindow = WindowEdit(RateTier.PEAK, index) },
                    price = state.peak,
                    symbol = symbol,
                    showErrors = showErrors && state.peakWindows.isNotEmpty(),
                    onEdited = ::markEdited,
                )
                RateCard(
                    tier = RateTier.OFF_PEAK,
                    title = stringResource(R.string.billing_rate_off_peak),
                    windows = null,
                    days = 0,
                    onDaysChange = {},
                    onEditWindow = {},
                    price = state.offPeak,
                    symbol = symbol,
                    showErrors = showErrors,
                    onEdited = ::markEdited,
                )
                if (state.lowEnabled) {
                    RateCard(
                        tier = RateTier.LOW,
                        title = stringResource(R.string.billing_rate_low),
                        windows = state.lowWindows,
                        days = state.lowDays,
                        onDaysChange = { state.lowDays = it; markEdited() },
                        onEditWindow = { index -> editingWindow = WindowEdit(RateTier.LOW, index) },
                        price = state.low,
                        symbol = symbol,
                        showErrors = showErrors,
                        onEdited = ::markEdited,
                        onRemove = { state.lowEnabled = false; state.lowWindows = emptyList(); markEdited() },
                    )
                } else {
                    OutlinedButton(
                        onClick = { state.lowEnabled = true; markEdited() },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Box(Modifier.size(12.dp).background(rateColors().getValue(RateTier.LOW), RoundedCornerShape(3.dp)))
                        Text(stringResource(R.string.price_low_rate), Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            stringResource(R.string.price_not_used),
                            Modifier.padding(start = 6.dp).weight(1f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(stringResource(R.string.price_add), fontWeight = FontWeight.SemiBold)
                    }
                }
                PricingCard {
                    ListRow(
                        title = stringResource(R.string.price_off_peak_dates),
                        summary = stringResource(R.string.price_off_peak_dates_summary),
                        onClick = { editingDates = true },
                    ) {
                        Text(
                            if (state.offPeakDates.isEmpty()) stringResource(R.string.price_none)
                            else NumberFormat.getIntegerInstance().format(state.offPeakDates.size),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ChevronIcon()
                    }
                }
            }

            if (state.longPrompt != null && state.longPromptThreshold != null) {
                PricingCard {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(
                                R.string.price_long_prompt_format,
                                NumberFormat.getIntegerInstance().format(state.longPromptThreshold),
                            ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        PriceFields(state.longPrompt, symbol, showErrors, ::markEdited)
                    }
                }
            }

            if (initial != null) {
                Text(
                    stringResource(R.string.price_note),
                    modifier = Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val canRestoreOfficial = preset != null && (edited || source?.followsPreset != true)
            if (onRemove != null || canRestoreOfficial) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onRemove != null) {
                        TextButton(onClick = { confirmingRemoval = true }) {
                            Text(stringResource(R.string.pricing_remove), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (canRestoreOfficial) {
                        TextButton(onClick = {
                            source = preset
                            edited = false
                            showErrors = false
                            resetKey++
                        }) { Text(stringResource(R.string.price_reset)) }
                    }
                }
            }
            Box(Modifier.height(24.dp))
        }
    }

    if (confirmingRemoval && initial != null && onRemove != null) {
        CatalystAlertDialog(
            onDismissRequest = { confirmingRemoval = false },
            title = { Text(stringResource(R.string.pricing_remove_confirm_title)) },
            text = { Text(stringResource(R.string.pricing_remove_confirm_body, initial.model)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingRemoval = false
                    onRemove()
                }) {
                    Text(stringResource(R.string.pricing_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingRemoval = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    editingWindow?.let { edit ->
        val list = if (edit.tier == RateTier.PEAK) state.peakWindows else state.lowWindows
        val window = edit.index?.let(list::getOrNull)
        TimeWindowDialog(
            initial = window ?: DailyWindow(9 * 60, 12 * 60),
            canDelete = window != null,
            onDismiss = { editingWindow = null },
            onSave = { updated ->
                val next = if (edit.index != null && window != null) list.toMutableList().also { it[edit.index] = updated } else list + updated
                if (edit.tier == RateTier.PEAK) state.peakWindows = next else state.lowWindows = next
                markEdited()
                editingWindow = null
            },
            onDelete = {
                val next = list.filterIndexed { index, _ -> index != edit.index }
                if (edit.tier == RateTier.PEAK) state.peakWindows = next else state.lowWindows = next
                markEdited()
                editingWindow = null
            },
        )
    }
    if (pickingZone) {
        UtcOffsetDialog(
            selected = state.utcOffset,
            onDismiss = { pickingZone = false },
            onSelect = { state.utcOffset = it; markEdited(); pickingZone = false },
        )
    }
    if (editingDates) {
        OffPeakDatesDialog(
            dates = state.offPeakDates,
            onChange = { state.offPeakDates = it; markEdited() },
            onDismiss = { editingDates = false },
        )
    }
}

private data class WindowEdit(val tier: RateTier, val index: Int?)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleCard(state: EditorState, onPickZone: () -> Unit) {
    val schedule = state.schedule()
    val colors = rateColors()
    val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val days = (0L until 7L).map { firstDay.plus(it) }
    // A reference week; only the weekday matters for the preview.
    val monday = LocalDate.of(2026, 11, 16)
    val rows = days.map { day ->
        val date = monday.plusDays((day.value - 1).toLong())
        day to (0 until 48).map { slot -> TokenPricingResolver.tierAt(schedule, date, slot * 30) }
    }
    val groups = rows.groupBy({ it.second }, { it.first }).toList()
    PricingCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.price_schedule).uppercase(Locale.getDefault()),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 0.8.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onPickZone) {
                    Text(BillingFormat.utcOffset(state.utcOffset), style = MaterialTheme.typography.labelMedium)
                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.price_time_zone), Modifier.size(16.dp))
                }
            }
            groups.forEach { (slots, groupDays) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        dayGroupLabel(groupDays, days),
                        modifier = Modifier.width(64.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                    Row(Modifier.weight(1f).height(18.dp), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        slots.forEach { tier ->
                            Box(Modifier.weight(1f).height(18.dp).background(colors.getValue(tier)))
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 72.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("00", "06", "12", "18", "24").forEach {
                    Text(it, fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** "Mon–Fri" for a consecutive run, "Mon, Wed" otherwise. */
private fun dayGroupLabel(group: List<DayOfWeek>, order: List<DayOfWeek>): String {
    fun name(day: DayOfWeek) = day.getDisplayName(TextStyle.SHORT, Locale.getDefault())
    val indexes = group.map(order::indexOf).sorted()
    val consecutive = indexes.zipWithNext().all { (a, b) -> b == a + 1 }
    return when {
        group.size == 1 -> name(group.single())
        consecutive -> name(order[indexes.first()]) + "–" + name(order[indexes.last()])
        else -> indexes.joinToString(", ") { name(order[it]) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RateCard(
    tier: RateTier,
    title: String,
    windows: List<DailyWindow>?,
    days: Int,
    onDaysChange: (Int) -> Unit,
    onEditWindow: (Int?) -> Unit,
    price: PriceDraft,
    symbol: String,
    showErrors: Boolean,
    onEdited: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    PricingCard {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(12.dp).background(rateColors().getValue(tier), RoundedCornerShape(3.dp)))
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                if (windows == null) {
                    Text(stringResource(R.string.price_all_other_hours), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onRemove != null) {
                    IconButton(onClick = onRemove) { Icon(Icons.Filled.Close, stringResource(R.string.pricing_remove)) }
                }
            }
            if (windows != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    windows.forEachIndexed { index, window ->
                        OutlinedButton(
                            onClick = { onEditWindow(index) },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                BillingFormat.minute(window.startMinute) + "–" + BillingFormat.minute(window.endMinute),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    TextButton(onClick = { onEditWindow(null) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(stringResource(R.string.price_add_time), Modifier.padding(start = 4.dp), fontSize = 12.sp)
                    }
                }
                val firstDay = WeekFields.of(Locale.getDefault()).firstDayOfWeek
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0L until 7L).map { firstDay.plus(it) }.forEach { day ->
                        val selected = days.hasDay(day)
                        FilterChip(
                            selected = selected,
                            onClick = { onDaysChange(days xor (1 shl (day.value - 1))) },
                            label = {
                                Text(
                                    day.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            PriceFields(price, symbol, showErrors, onEdited)
        }
    }
}

@Composable
private fun PriceFields(
    draft: PriceDraft,
    symbol: String,
    showErrors: Boolean,
    onEdited: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PriceField(stringResource(R.string.price_cached), draft.cached, showErrors && !draft.cachedValid, symbol, Modifier.weight(1f)) {
            draft.cached = it; onEdited()
        }
        PriceField(stringResource(R.string.price_input), draft.input, showErrors && !draft.inputValid, symbol, Modifier.weight(1f)) {
            draft.input = it; onEdited()
        }
        PriceField(stringResource(R.string.price_output), draft.output, showErrors && !draft.outputValid, symbol, Modifier.weight(1f)) {
            draft.output = it; onEdited()
        }
    }
}

@Composable
private fun PriceField(
    label: String,
    value: String,
    isError: Boolean,
    symbol: String,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier,
        label = { Text(label, maxLines = 1) },
        prefix = { Text(symbol) },
        isError = isError,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun TimeWindowDialog(
    initial: DailyWindow,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onSave: (DailyWindow) -> Unit,
    onDelete: () -> Unit,
) {
    var start by remember { mutableStateOf(BillingFormat.minute(initial.startMinute)) }
    var end by remember { mutableStateOf(BillingFormat.minute(initial.endMinute)) }
    val startMinute = BillingFormat.parseMinute(start)?.takeIf { it < 24 * 60 }
    val endMinute = BillingFormat.parseMinute(end)
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.price_add_time)) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = start,
                    onValueChange = { start = it },
                    label = { Text(stringResource(R.string.price_start)) },
                    placeholder = { Text("09:00") },
                    isError = startMinute == null,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(
                    value = end,
                    onValueChange = { end = it },
                    label = { Text(stringResource(R.string.price_end)) },
                    placeholder = { Text("12:00") },
                    isError = endMinute == null,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = startMinute != null && endMinute != null,
                onClick = { onSave(DailyWindow(startMinute!!, endMinute!! % (24 * 60))) },
            ) { Text(stringResource(R.string.price_save)) }
        },
        dismissButton = {
            Row {
                if (canDelete) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.price_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun UtcOffsetDialog(selected: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.price_time_zone)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp).selectableGroup()) {
                items(BillingFormat.UTC_OFFSETS) { offset ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = offset == selected, role = Role.RadioButton) { onSelect(offset) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = offset == selected, onClick = null)
                        Text(BillingFormat.utcOffset(offset), Modifier.padding(start = 12.dp), fontFamily = FontFamily.Monospace)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OffPeakDatesDialog(dates: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                            onChange((dates + date).distinct().sorted())
                        }
                        picking = false
                    },
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(android.R.string.cancel)) } },
        ) { DatePicker(state = pickerState) }
        return
    }
    val context = LocalContext.current
    CatalystAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.price_off_peak_dates)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.price_off_peak_dates_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dates.isEmpty()) {
                    Text(stringResource(R.string.price_none), Modifier.padding(vertical = 12.dp))
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(dates) { date ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                DateUtils.formatDateTime(
                                    context,
                                    LocalDate.parse(date).atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
                                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_UTC,
                                ),
                                Modifier.weight(1f),
                            )
                            IconButton(onClick = { onChange(dates - date) }) {
                                Icon(Icons.Filled.Close, stringResource(R.string.price_delete))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = true }) { Text(stringResource(R.string.price_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}

// ---------------------------------------------------------------------------------------------
// Shared bits
// ---------------------------------------------------------------------------------------------

@Composable
private fun PricingCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { content() }
}

@Composable
private fun ListRow(
    title: String,
    summary: String?,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            summary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
private fun Tag(text: String, strong: Boolean) {
    Text(
        text,
        modifier = Modifier
            .background(
                if (strong) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.surfaceVariant,
                RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (strong) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ChevronIcon() {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
    )
}
