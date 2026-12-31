package com.gameocr.app.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTranslationSettingsUiTest {

    @Test
    fun inputTranslationCard_usesExistingSegmentedControlAndPersistsSelection() {
        val source = moduleFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt").readText()
        val start = source.indexOf("item(key = SectionKeys.INPUT_TRANSLATION)")
        val trigger = source.indexOf("item(key = SectionKeys.TRIGGER)")
        val end = source.indexOf("item(key = SectionKeys.TRIGGER)", start)
        val card = source.substring(start, end)

        assertTrue("double action stays in the form", !card.contains("viewModel.saveInputTranslationDoubleAction"))
        assertTrue("input translation card must be before loop settings", start in 0 until trigger)

        listOf(
            "SectionCard(title = stringResource(R.string.settings_section_input_translation))",
            "SettingsChoiceRow(",
            "InputTranslationDoubleAction.FULL_SCREEN",
            "InputTranslationDoubleAction.WORD_SELECT",
            "inputTranslationDoubleAction = action",
            "AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS",
            "enabled = !accessibilityServiceEnabled",
            "R.string.settings_btn_a11y_enabled",
        ).forEach { marker ->
            assertTrue("missing $marker", card.contains(marker))
        }
    }

    private fun moduleFile(path: String): File = listOf(File(path), File("app", path))
        .firstOrNull(File::isFile)
        ?: error("Module file not found: $path")
}
