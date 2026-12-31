package com.gameocr.app.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Source wiring complements pure draft tests without adding a separate device/test APK. */
class ModelInitializationUiWiringTest {

    @Test
    fun `prompt variables replace the selected range and leave the caret after the insertion`() {
        data class Case(
            val text: String,
            val selection: TextRange,
            val variable: String,
            val expected: String,
            val cursor: Int,
        )
        listOf(
            Case("译为，\n{text}", TextRange(2), "{target}", "译为{target}，\n{text}", 10),
            Case("source", TextRange(6, 0), "{source}", "{source}", 8),
            Case("Hello world", TextRange(6, 11), "{text}", "Hello {text}", 12),
            Case("  keep\n", TextRange(7), "{text}", "  keep\n{text}", 13),
            Case("", TextRange.Zero, "{source}", "{source}", 8),
        ).forEach { case ->
            val inserted = insertModelPromptVariable(TextFieldValue(case.text, case.selection), case.variable)
            assertEquals(case.expected, inserted.text)
            assertEquals(TextRange(case.cursor), inserted.selection)
        }
    }

    @Test
    fun `save persists the model configuration then applies it to the runtime before reporting success`() {
        val source = source("ModelManagementViewModel")
        val save = source.substringAfter("fun save(entry: LocalModelEntry").substringBefore("fun delete(entry: LocalModelEntry")
        val persist = save.indexOf("catalog.updateConfig(entry.id, config.normalized())")
        val apply = save.indexOf("holder.applyManagedConfiguration(entry.id)")
        val refresh = save.indexOf("refreshModels()")
        val success = save.indexOf("onSaved()")
        listOf("persist before apply" to (persist >= 0 && apply > persist),
            "apply before refresh" to (refresh > apply), "refresh before success" to (success > refresh))
            .forEach { (name, valid) -> assertTrue(name, valid) }
    }

    private fun source(name: String): String = sequenceOf(
        File("src/main/java/com/gameocr/app/ui/$name.kt"),
        File("app/src/main/java/com/gameocr/app/ui/$name.kt"),
    ).first { it.isFile }.readText()
}
