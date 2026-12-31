package com.gameocr.app.billing

import android.content.Context
import com.gameocr.app.data.AppLocalePrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Token prices, kept in their own SharedPreferences file so the existing `sharedpref` backup rule
 * covers them.
 */
@Singleton
class TokenPricingStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())

    val config: StateFlow<TokenPricingConfig> = state.asStateFlow()

    fun update(transform: (TokenPricingConfig) -> TokenPricingConfig) {
        synchronized(this) {
            val next = transform(state.value)
            prefs.edit().putString(KEY_CONFIG, json.encodeToString(TokenPricingConfig.serializer(), next)).apply()
            state.value = next
        }
    }

    /** App language tag, or the system locale when the app follows the system. */
    fun languageTag(): String = AppLocalePrefs.read(context).ifBlank { Locale.getDefault().toLanguageTag() }

    fun fallbackCurrency(): String = TokenPricingDefaults.currencyForLanguage(languageTag())

    fun currency(): String = state.value.currency ?: fallbackCurrency()

    private fun load(): TokenPricingConfig {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return TokenPricingConfig()
        return runCatching { json.decodeFromString(TokenPricingConfig.serializer(), raw) }
            .onFailure { Timber.w(it, "Token pricing config unreadable; using defaults") }
            .getOrDefault(TokenPricingConfig())
    }

    private companion object {
        const val FILE = "token_pricing"
        const val KEY_CONFIG = "config"
    }
}
