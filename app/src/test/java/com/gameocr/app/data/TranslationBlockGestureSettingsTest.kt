package com.gameocr.app.data

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.gameocr.app.data.TranslationBlockInteractionMode.COPY_BUTTON
import com.gameocr.app.data.TranslationBlockInteractionMode.OPEN_COPY_PANEL
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationBlockGestureSettingsTest {
    @Test
    fun lastSelectionWinsAndSurvivesReadingFromSettingsStore() = runBlocking {
        val (repo, _) = fixture()
        data class Selection(
            val zoom: Boolean,
            val copyMode: TranslationBlockInteractionMode,
            val save: suspend () -> Settings,
        )
        for ((zoom, copyMode, save) in listOf(
            Selection(false, OPEN_COPY_PANEL) { repo.selectTranslationBlockInteraction(OPEN_COPY_PANEL) },
            Selection(true, COPY_BUTTON) { repo.selectBubbleZoom(true) },
            Selection(false, OPEN_COPY_PANEL) { repo.selectTranslationBlockInteraction(OPEN_COPY_PANEL) },
            Selection(false, OPEN_COPY_PANEL) { repo.selectBubbleZoom(false) },
            Selection(false, COPY_BUTTON) { repo.selectTranslationBlockInteraction(COPY_BUTTON) },
            Selection(true, COPY_BUTTON) { repo.selectBubbleZoom(true) },
            Selection(true, COPY_BUTTON) { repo.selectTranslationBlockInteraction(COPY_BUTTON) },
            Selection(false, COPY_BUTTON) { repo.selectBubbleZoom(false) },
        )) {
            val saved = save()
            assertEquals(zoom to copyMode, saved.bubbleZoomEnabled to saved.translationBlockInteractionMode)
            val stored = repo.get()
            assertEquals(zoom to copyMode, stored.bubbleZoomEnabled to stored.translationBlockInteractionMode)
        }
    }

    @Test
    fun conflictingLegacySettingsFavorTapToCopy() = runBlocking {
        val (repo, store) = fixture()
        val zoomKey = booleanPreferencesKey("bubble_zoom_enabled")
        val copyKey = stringPreferencesKey("translation_block_interaction_mode")
        store.edit {
            it[zoomKey] = true
            it[copyKey] = OPEN_COPY_PANEL.name
        }

        val loaded = repo.get()
        assertEquals(false, loaded.bubbleZoomEnabled)
        assertEquals(OPEN_COPY_PANEL, loaded.translationBlockInteractionMode)
        val saved = repo.selectTranslationBlockInteraction(COPY_BUTTON)
        assertEquals(false, saved.bubbleZoomEnabled)
        assertEquals(COPY_BUTTON, repo.get().translationBlockInteractionMode)
    }

    @Test
    fun importedSettingsAndAppliedPresetFavorTapToCopy() {
        val current = Settings(bubbleZoomEnabled = true)
        val conflicting = current.copy(translationBlockInteractionMode = OPEN_COPY_PANEL)
        val imported = SettingsFieldPolicy.decodePortable(JsonObject(mapOf(
            "bubbleZoomEnabled" to JsonPrimitive(true),
            "translationBlockInteractionMode" to JsonPrimitive(OPEN_COPY_PANEL.name),
        ))).settings
        val preset = TranslationPreset(id = "tap-copy", name = "Tap copy", translationBlockInteractionMode = OPEN_COPY_PANEL)

        for (settings in listOf(imported, SettingsFieldPolicy.applyPortable(current, conflicting), preset.applyTo(current))) {
            assertEquals(false, settings.bubbleZoomEnabled)
            assertEquals(OPEN_COPY_PANEL, settings.translationBlockInteractionMode)
        }
    }

    private fun fixture(): Pair<SettingsRepository, DataStore<Preferences>> {
        val root = Files.createTempDirectory("translation-block-gesture").toFile()
        val store = PreferenceDataStoreFactory.create { File(root, "test.preferences_pb") }
        val context = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = root
            override fun getPackageName(): String = "com.gameocr.app.repositorytest"
        }
        val cipher = object : SettingsSecretCipher {
            override fun encrypt(plainText: String): String = "test:$plainText"
            override fun decrypt(cipherText: String): String = cipherText.removePrefix("test:")
        }
        val repo = SettingsRepository(context, cipher, store).apply {
            setDefaultPromptProvidersForTest({ "default prompt" }, { "dictionary prompt" })
        }
        return repo to store
    }
}
