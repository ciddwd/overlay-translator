package com.gameocr.app.ui

import com.gameocr.app.data.Settings
import com.gameocr.app.data.SettingsFieldPolicy
import com.gameocr.app.data.QuickPanelModes
import com.gameocr.app.data.FloatingSkill.FULL_SCREEN
import com.gameocr.app.data.FloatingSkill.SPEECH
import com.gameocr.app.data.FloatingSkill.WORD_SELECT
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class QuickPanelSettingsTest {
    @Test fun preferenceDefaultsOffAndRoundTripsWithoutChangingOtherMenuSettings_tableDriven() {
        assertFalse(Settings().quickPanelEnabled)
        assertFalse(SettingsFieldPolicy.decodePortable(JsonObject(emptyMap())).settings.quickPanelEnabled)
        for (enabled in listOf(false, true)) {
            val original = Settings(quickPanelEnabled = enabled, arcMenuPageSize = 3)
            val decoded = SettingsFieldPolicy.decodePortable(SettingsFieldPolicy.encodePortable(original)).settings
            assertEquals(enabled, decoded.quickPanelEnabled)
            assertEquals(original.floatingMenuItemOrder, decoded.floatingMenuItemOrder)
            assertEquals(3, decoded.arcMenuPageSize)
            assertEquals(original.gestureBindings, decoded.gestureBindings)
        }
    }

    @Test fun rapidSwitchesStayOrderedAndLeavingUiDoesNotCancelPendingWrites() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val writes = mutableListOf<Boolean>()
        val saver = QuickPanelSettingsSaver<Boolean>(this) { value ->
            if (writes.isEmpty()) release.await()
            writes += value
        }
        val values = listOf(true, false, true, false)
        val saves = values.map(saver::save)
        val ui = async { saves.last().await() }
        ui.cancelAndJoin()
        assertTrue(saves.none { it.isCancelled })
        release.complete(Unit)
        saves.forEachIndexed { index, saved -> assertEquals(values[index], saved.await()) }
        assertEquals(values, writes)
    }

    @Test fun aFailedWriteDoesNotBlockTheNextChoice() = runBlocking {
        val supervisor = SupervisorJob(coroutineContext[Job])
        val owner = CoroutineScope(coroutineContext + supervisor)
        var attempts = 0
        val saver = QuickPanelSettingsSaver<Boolean>(owner) { if (++attempts == 1) error("disk unavailable") }
        val failed = saver.save(true)
        val next = saver.save(false)
        assertTrue(runCatching { failed.await() }.isFailure)
        assertFalse(next.await())
        supervisor.cancelAndJoin()
    }

    @Test fun emptySlotCanHideAVisibleModeWithoutAddingARow() {
        val slots = QuickPanelModes.defaultSlots
        val moved = swapQuickPanelPreviewSlots(slots, QuickPanelModes.VISIBLE_SLOT_COUNT, from = 5, to = 6)

        assertEquals(QuickPanelModes.defaults.take(5), QuickPanelModes.visible(moved))
        assertEquals(SPEECH, moved[6])
        assertEquals(slots.size, moved.size)
        assertEquals(moved, QuickPanelModes.normalize(moved))
    }

    @Test fun swapsAndMovesModesWhileKeepingAtLeastOneVisible() {
        val twoVisible = listOf(FULL_SCREEN, WORD_SELECT, null, SPEECH, null, null)
        val oneVisible = listOf(FULL_SCREEN, null, null, SPEECH, WORD_SELECT, null)
        val cases = listOf(
            Triple(twoVisible, 0 to 1, listOf(WORD_SELECT, FULL_SCREEN, null, SPEECH, null, null)),
            Triple(twoVisible, 1 to 4, oneVisible),
            Triple(oneVisible, 0 to 5, oneVisible),
            Triple(oneVisible, 0 to 3, listOf(SPEECH, null, null, FULL_SCREEN, WORD_SELECT, null)),
            Triple(oneVisible, 4 to 1, twoVisible),
            Triple(oneVisible, 4 to 5, listOf(FULL_SCREEN, null, null, SPEECH, null, WORD_SELECT)),
            Triple(oneVisible, 1 to 0, oneVisible),
            Triple(oneVisible, 0 to -1, oneVisible),
            Triple(oneVisible, 0 to 6, oneVisible),
            Triple(oneVisible, 0 to 0, oneVisible),
        )
        for ((slots, move, expected) in cases) {
            assertEquals("$slots / $move", expected, swapQuickPanelPreviewSlots(slots, 3, move.first, move.second))
        }
    }
}
