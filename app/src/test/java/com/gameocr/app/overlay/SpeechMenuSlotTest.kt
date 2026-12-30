package com.gameocr.app.overlay

import com.gameocr.app.data.FloatingMenu
import com.gameocr.app.data.FloatingSkill
import com.gameocr.app.data.MenuItemId
import com.gameocr.app.data.Settings
import com.gameocr.app.data.SettingsFieldPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechMenuSlotTest {
    @Test fun oldOrdersGainSpeechWithoutChangingExistingRelativeOrder_tableDriven() {
        val previousDefault = FloatingMenu.DEFAULT_ORDER - MenuItemId.SPEECH_SKILL
        val previousPresetFirst = previousDefault.toMutableList().apply {
            remove(MenuItemId.PRESET_SWITCH)
            add(indexOf(MenuItemId.LANGUAGE_PAIR), MenuItemId.PRESET_SWITCH)
        }
        (previousDefault.indices.map { previousDefault.drop(it) + previousDefault.take(it) } +
            listOf(previousDefault.reversed(), previousPresetFirst)).forEach { old ->
            val migrated = FloatingMenu.normalizeOrder(old)
            assertEquals(old.toString(), old, migrated - MenuItemId.SPEECH_SKILL)
            assertEquals(1, migrated.count { it == MenuItemId.SPEECH_SKILL })
            assertEquals(old.indexOfLast { it.skill != null && it != MenuItemId.LOOP } + 1,
                migrated.indexOf(MenuItemId.SPEECH_SKILL))
            assertEquals(migrated, FloatingMenu.normalizeOrder(migrated))
        }
    }

    @Test fun speechCanBeReorderedAndRoundTripsInPortableSettings_tableDriven() {
        assertTrue(MenuItemId.SPEECH_SKILL in FloatingMenu.ALL_ORDER)
        val others = FloatingMenu.DEFAULT_ORDER - MenuItemId.SPEECH_SKILL
        (0..others.size).forEach { index ->
            val reordered = others.toMutableList().apply { add(index, MenuItemId.SPEECH_SKILL) }
            assertEquals(reordered, FloatingMenu.normalizeOrder(reordered))
            val portable = SettingsFieldPolicy.encodePortable(Settings(floatingMenuItemOrder = reordered))
            val restored = SettingsFieldPolicy.decodePortable(portable).settings
            assertEquals("speech at $index", reordered, restored.floatingMenuItemOrder)
        }
    }

    @Test fun emptyPartialAndDuplicateOrdersProduceEveryActionExactlyOnce_tableDriven() {
        listOf(emptyList(), listOf(MenuItemId.SPEECH_SKILL),
            listOf(MenuItemId.SPEECH_SKILL, MenuItemId.REGION, MenuItemId.SPEECH_SKILL),
            FloatingMenu.DEFAULT_ORDER + FloatingMenu.DEFAULT_ORDER).forEach { input ->
            val normalized = FloatingMenu.normalizeOrder(input)
            assertEquals(input.toString(), MenuItemId.entries.toSet(), normalized.toSet())
            assertEquals(MenuItemId.entries.size, normalized.size)
            assertEquals(normalized, FloatingMenu.normalizeOrder(normalized))
        }
        listOf(FloatingMenu.LEGACY_DEFAULT_ORDER_BEFORE_SKILL_SWAP,
            FloatingMenu.LEGACY_DEFAULT_ORDER_BEFORE_PRESET_SKILL_SWAP,
            FloatingMenu.LEGACY_DEFAULT_ORDER_BEFORE_PRESET_LANGUAGE_SWAP).forEach { legacy ->
            assertEquals(FloatingMenu.DEFAULT_ORDER, FloatingMenu.normalizeOrder(legacy))
        }
    }

    @Test fun modeSlotsTargetSpeechAndLeaveIt_tableDriven() {
        data class Case(val slot: MenuItemId, val current: FloatingSkill, val expected: FloatingSkill)
        listOf(
            Case(MenuItemId.SPEECH_SKILL, FloatingSkill.FULL_SCREEN, FloatingSkill.SPEECH),
            Case(MenuItemId.SPEECH_SKILL, FloatingSkill.GESTURE, FloatingSkill.SPEECH),
            Case(MenuItemId.SPEECH_SKILL, FloatingSkill.SPEECH, FloatingSkill.WORD_SELECT),
            Case(MenuItemId.FULL_SCREEN_SKILL, FloatingSkill.SPEECH, FloatingSkill.FULL_SCREEN),
            Case(MenuItemId.INPUT_TRANSLATE_SKILL, FloatingSkill.SPEECH, FloatingSkill.INPUT_TRANSLATE),
            Case(MenuItemId.GESTURE_SKILL, FloatingSkill.SPEECH, FloatingSkill.GESTURE),
            Case(MenuItemId.LOOP, FloatingSkill.SPEECH, FloatingSkill.LOOP),
        ).forEach { case ->
            assertEquals("${case.slot} from ${case.current}", case.expected, MenuItemRegistry.targetSkill(case.slot, case.current))
        }
    }

    @Test fun speechMenuItemDispatchesSpeechCallback() {
        var tapped = false
        val callbacks = MenuItemRegistry.Callbacks(
            onSwitchToLoop = {}, onRegion = {}, onLanguagePair = {}, onOpenMain = {}, onOpenSettings = {},
            onPresetSwitch = {}, onSwitchToFullScreen = {}, onSwitchToWordSelect = {},
            onSwitchToInputTranslate = {}, onSwitchToGesture = {}, onSwitchToSpeech = { tapped = true },
        )
        MenuItemRegistry.build(listOf(MenuItemId.SPEECH_SKILL), FloatingSkill.FULL_SCREEN, callbacks).single().onTap()
        assertEquals(true, tapped)
    }
}
