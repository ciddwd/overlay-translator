package com.gameocr.app.data

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechMenuSettingsTest {
    private val storeScopes = mutableListOf<CoroutineScope>()

    @After fun closeStores() = runBlocking {
        storeScopes.forEach { it.coroutineContext.job.cancelAndJoin() }
    }

    @Test fun speechPositionSurvivesReopeningAndUnrelatedSaves_tableDriven() = runBlocking {
        val fixture = Fixture()
        val repository = fixture.repo()
        val others = FloatingMenu.DEFAULT_ORDER - MenuItemId.SPEECH_SKILL
        (0..others.size).forEach { position ->
            val order = others.toMutableList().apply { add(position, MenuItemId.SPEECH_SKILL) }
            repository.update { it.copy(floatingMenuItemOrder = order, arcMenuPageSize = 3) }
            val reopened = fixture.repo()
            assertEquals("speech at $position", order, reopened.get().floatingMenuItemOrder)
            reopened.update { it.copy(quickPanelEnabled = true) }
            val restored = fixture.repo().get()
            assertEquals(order, restored.floatingMenuItemOrder)
            assertEquals(3, restored.arcMenuPageSize)
            assertEquals(true, restored.quickPanelEnabled)
        }
    }

    @Test fun legacyAndDirtyStoredOrdersGainSpeechWithoutLosingCustomOrder_tableDriven() = runBlocking {
        val old = (FloatingMenu.DEFAULT_ORDER - MenuItemId.SPEECH_SKILL).reversed()
        listOf(old.map { it.name }, old.map { it.name } + listOf("UNKNOWN_ACTION", old.first().name))
            .forEach { raw ->
                val fixture = Fixture()
                fixture.store.edit { it[stringPreferencesKey("floating_menu_item_order")] = raw.joinToString(",") }
                val repository = fixture.repo()
                val migrated = repository.get().floatingMenuItemOrder
                assertEquals(old, migrated - MenuItemId.SPEECH_SKILL)
                assertEquals(MenuItemId.entries.size, migrated.size)
                assertEquals(1, migrated.count { it == MenuItemId.SPEECH_SKILL })
                repository.update { it.copy(apiTimeoutSeconds = 43) }
                assertEquals(migrated, fixture.repo().get().floatingMenuItemOrder)
            }
    }

    private inner class Fixture {
        private val root = Files.createTempDirectory("speech-menu-settings").toFile()
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(storeScopes::add),
        ) { File(root, "menu.preferences_pb") }

        fun repo() = SettingsRepository(object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = root
            override fun getPackageName(): String = "com.gameocr.app.menutest"
        }, object : SettingsSecretCipher {
            override fun encrypt(plainText: String) = "test:$plainText"
            override fun decrypt(cipherText: String) = cipherText.removePrefix("test:")
        }, store).apply {
            setDefaultPromptProvidersForTest({ "default prompt" }, { "default dictionary" })
        }
    }
}
