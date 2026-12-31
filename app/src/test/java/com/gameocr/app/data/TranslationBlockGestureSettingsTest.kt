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
import com.gameocr.app.ui.SelectionSettingsDraft
import com.gameocr.app.ui.withFormControls
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationBlockGestureSettingsTest {
    @Test
    fun switchesAndCopyModeStayInDraftUntilExplicitSave() = runBlocking {
        val (repo, _) = fixture()
        val initial = repo.get()
        val draft = SelectionSettingsDraft().apply { load(initial) }
        draft.skipFreeTextTranslation = true
        draft.translationSwitchButtonEnabled = true
        draft.selectBlockInteraction(OPEN_COPY_PANEL)
        draft.selectBubbleZoom(true)
        assertEquals(COPY_BUTTON, draft.translationBlockInteractionMode)
        draft.selectBlockInteraction(OPEN_COPY_PANEL)
        assertEquals(false, draft.bubbleZoomEnabled)
        draft.selectBubbleZoom(false)
        assertEquals(OPEN_COPY_PANEL, draft.translationBlockInteractionMode)
        assertEquals(initial, repo.get())

        draft.load(initial)
        assertEquals(initial, draft.applyBlockOptionsTo(initial))
        draft.skipFreeTextTranslation = true
        draft.translationSwitchButtonEnabled = true
        draft.selectBubbleZoom(true)
        draft.selectBlockInteraction(COPY_BUTTON)
        val snapshot = draft.applyBlockOptionsTo(initial)
        repo.update { it.withFormControls(snapshot) }
        val stored = repo.get()
        assertEquals(true, stored.skipFreeTextTranslation)
        assertEquals(true, stored.translationSwitchButtonEnabled)
        assertEquals(true, stored.bubbleZoomEnabled)
        assertEquals(COPY_BUTTON, stored.translationBlockInteractionMode)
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
        val draft = SelectionSettingsDraft().apply { load(loaded) }
        draft.selectBlockInteraction(COPY_BUTTON)
        val snapshot = draft.applyBlockOptionsTo(loaded)
        repo.update { it.withFormControls(snapshot) }
        assertEquals(false, repo.get().bubbleZoomEnabled)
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
