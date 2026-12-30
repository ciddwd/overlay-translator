package com.gameocr.app.textprocessing

import android.content.Context
import com.gameocr.app.R
import com.gameocr.app.data.SettingsRepository
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlinx.coroutines.flow.onStart
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import timber.log.Timber

private val Context.textProcessingStore by preferencesDataStore("text_processing")

/**
 * Persists both action lists as one versioned JSON document in a dedicated DataStore, separate
 * from the main settings, so editing actions never rewrites unrelated settings. Not part of the
 * settings export bundle in this version.
 */
@Singleton
class TextProcessingRepository internal constructor(
    private val store: DataStore<Preferences>,
    private val initialEncoders: (suspend () -> List<TextProcessingAction.LuaScript>)? = null,
) {
    @Inject
    constructor(@ApplicationContext context: Context, settings: SettingsRepository) : this(context.textProcessingStore, {
        val old = settings.get().openAiRequestOptions.normalized()
        listOf(
            BuiltinEncoding.BASE64.action(context.getString(R.string.settings_llm_encode_text_base64), old.encodeUserTextBase64),
            BuiltinEncoding.UNICODE.action(context.getString(R.string.settings_llm_encode_text_unicode), old.encodeUserTextUnicode),
        )
    })

    @Volatile private var initialized = false

    private suspend fun initialize() {
        val load = initialEncoders ?: return
        if (initialized) return
        if (store.data.first()[ENCODERS_MIGRATED] != true) {
            val defaults = load()
            store.edit { prefs ->
                if (prefs[ENCODERS_MIGRATED] == true) return@edit
                val current = TextProcessingConfigCodec.decode(prefs[CONFIG_KEY])
                val migrated = current.withStage(TextProcessingStage.PRE_TRANSLATION) {
                    it.copy(actions = it.actions + defaults)
                }
                prefs[CONFIG_KEY] = TextProcessingConfigCodec.encode(migrated)
                prefs[ENCODERS_MIGRATED] = true
            }
        }
        initialized = true
    }

    val config: Flow<TextProcessingConfig> = store.data
        .map { prefs -> TextProcessingConfigCodec.decode(prefs[CONFIG_KEY]) }
        .onStart { initialize() }
        .distinctUntilChanged()

    suspend fun current(): TextProcessingConfig = config.first()

    suspend fun update(transform: (TextProcessingConfig) -> TextProcessingConfig) {
        initialize()
        store.edit { prefs ->
            val next = transform(TextProcessingConfigCodec.decode(prefs[CONFIG_KEY]))
            prefs[CONFIG_KEY] = TextProcessingConfigCodec.encode(next)
        }
    }

    private companion object {
        val ENCODERS_MIGRATED = booleanPreferencesKey("encoders_migrated")
        val CONFIG_KEY = stringPreferencesKey("config_json")
    }
}

internal object TextProcessingConfigCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(config: TextProcessingConfig): String =
        json.encodeToString(TextProcessingConfig.serializer(), config)

    fun decode(raw: String?): TextProcessingConfig {
        if (raw.isNullOrBlank()) return TextProcessingConfig()
        return runCatching { json.decodeFromString(TextProcessingConfig.serializer(), raw) }
            .onFailure { Timber.tag("TextProcessing").w(it, "config decode failed; using defaults") }
            .getOrDefault(TextProcessingConfig())
    }
}
