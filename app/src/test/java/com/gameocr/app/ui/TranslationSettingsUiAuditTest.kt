package com.gameocr.app.ui

import com.gameocr.app.data.RenderMode
import com.gameocr.app.data.MergeStrength
import com.gameocr.app.data.OpenAiRequestOptions
import com.gameocr.app.data.RemoteImageDetail
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationSettingsUiAuditTest {
    private val source by lazy {
        sourceFile("src/main/java/com/gameocr/app/ui/SettingsScreen.kt")
            .readText()
            .replace("\r\n", "\n")
    }

    @Test
    fun adjacentBoxMerge_isAvailableInEveryRenderMode_tableDriven() {
        data class Case(val name: String, val renderMode: RenderMode)

        listOf(
            Case("overlay blocks", RenderMode.BLOCKS),
            Case("floating window", RenderMode.FLOATING_WINDOW),
        ).forEach { case ->
            assertTrue(case.name, adjacentBoxMergeAvailableIn(case.renderMode))
        }
    }

    @Test
    fun persistedRequestOptions_areHydratedBeforeSettingsBecomeLoaded() {
        val loadStart = source.indexOf("LaunchedEffect(Unit) {")
        val loadEnd = source.indexOf("initialSettings = s", startIndex = loadStart)
        assertTrue("settings load block", loadStart >= 0 && loadEnd > loadStart)

        val loadBlock = source.substring(loadStart, loadEnd)
        assertTrue(
            "request options must be restored from persisted settings",
            loadBlock.contains("openAiRequestOptions = s.openAiRequestOptions"),
        )
    }

    @Test
    fun compatibleRequestDefaultsReset_requiresExplicitConfirmation_tableDriven() {
        val promptStart = source.indexOf("private fun OpenAiPromptSettings(")
        val promptEnd = source.indexOf("private fun ", startIndex = promptStart + 1)
        assertTrue("prompt settings start", promptStart >= 0)
        assertTrue("prompt settings end", promptEnd > promptStart)
        val promptSection = source.substring(promptStart, promptEnd)

        data class Case(val name: String, val marker: String)
        listOf(
            Case("button opens confirmation", "onClick = { showResetRequestOptionsDialog = true }"),
            Case("dismiss keeps current values", "onDismissRequest = { showResetRequestOptionsDialog = false }"),
            Case("dialog has dedicated title", "settings_openai_request_options_reset_confirm_title"),
            Case("dialog explains reset scope", "settings_openai_request_options_reset_confirm_message"),
            Case("confirm performs reset", "onRequestOptionsChange(OpenAiRequestOptions())"),
            Case("cancel closes confirmation", "TextButton(onClick = { showResetRequestOptionsDialog = false })"),
        ).forEach { case ->
            assertTrue(case.name, promptSection.contains(case.marker))
        }

        assertFalse(
            "reset button must not mutate values before confirmation",
            promptSection.contains(
                "TextButton(onClick = { onRequestOptionsChange(OpenAiRequestOptions()) })"
            ),
        )

        data class ResourceCase(val locale: String, val path: String)
        listOf(
            ResourceCase("English", "src/main/res/values/strings.xml"),
            ResourceCase("Simplified Chinese", "src/main/res/values-zh-rCN/strings.xml"),
        ).forEach { case ->
            val xml = sourceFile(case.path).readText()
            assertTrue(
                "${case.locale}: reset confirmation title",
                xml.contains("settings_openai_request_options_reset_confirm_title"),
            )
            assertTrue(
                "${case.locale}: reset confirmation message",
                xml.contains("settings_openai_request_options_reset_confirm_message"),
            )
        }
    }

    @Test
    fun mergeAllOption_tableDriven_isVisibleOnlyForFloatingWindow() {
        data class Case(
            val name: String,
            val renderMode: RenderMode,
            val expectedOptions: List<MergeStrength>,
            val expectedDisplayedWhenStoredAll: MergeStrength,
        )
        listOf(
            Case(
                "Blocks keeps three geometric strengths",
                RenderMode.BLOCKS,
                listOf(MergeStrength.CONSERVATIVE, MergeStrength.STANDARD, MergeStrength.AGGRESSIVE),
                MergeStrength.STANDARD,
            ),
            Case(
                "floating window exposes all",
                RenderMode.FLOATING_WINDOW,
                listOf(
                    MergeStrength.CONSERVATIVE,
                    MergeStrength.STANDARD,
                    MergeStrength.AGGRESSIVE,
                    MergeStrength.ALL,
                ),
                MergeStrength.ALL,
            ),
        ).forEach { case ->
            assertEquals(case.name, case.expectedOptions, mergeStrengthOptionsFor(case.renderMode))
            assertEquals(
                case.name,
                case.expectedDisplayedWhenStoredAll,
                displayedMergeStrength(case.renderMode, MergeStrength.ALL),
            )
        }
    }

    @Test
    fun reasoningEffortSlider_roundTripsEveryStepAndClampsOutOfRange_tableDriven() {
        com.gameocr.app.data.RemoteReasoningEffort.entries.forEachIndexed { index, effort ->
            assertEquals("step for $effort", index.toFloat(), reasoningEffortStep(effort))
            assertEquals("round trip for $effort", effort, reasoningEffortAtStep(index.toFloat()))
        }

        data class ClampCase(
            val name: String,
            val step: Float,
            val expected: com.gameocr.app.data.RemoteReasoningEffort,
        )
        listOf(
            ClampCase("below minimum", -10f, com.gameocr.app.data.RemoteReasoningEffort.AUTO),
            ClampCase(
                "above maximum",
                100f,
                com.gameocr.app.data.RemoteReasoningEffort.CUSTOM,
            ),
            ClampCase("rounds down", 1.49f, com.gameocr.app.data.RemoteReasoningEffort.LOW),
            ClampCase("rounds up", 1.51f, com.gameocr.app.data.RemoteReasoningEffort.MEDIUM),
        ).forEach { case ->
            assertEquals(case.name, case.expected, reasoningEffortAtStep(case.step))
        }

        assertEquals(
            "one tick per enum value",
            com.gameocr.app.data.RemoteReasoningEffort.entries.size - 2,
            reasoningEffortSliderSteps,
        )
    }

    @Test
    fun imageDetailSlider_roundTripsEveryStepAndKeepsCustomProviderValue_tableDriven() {
        RemoteImageDetail.entries.forEachIndexed { index, detail ->
            assertEquals("step for $detail", index.toFloat(), imageDetailStep(detail))
            assertEquals("round trip for $detail", detail, imageDetailAtStep(index.toFloat()))
        }

        data class ClampCase(val name: String, val step: Float, val expected: RemoteImageDetail)
        listOf(
            ClampCase("below minimum", -10f, RemoteImageDetail.OMIT),
            ClampCase("above maximum", 100f, RemoteImageDetail.CUSTOM),
            ClampCase("rounds down", 1.49f, RemoteImageDetail.LOW),
            ClampCase("rounds up", 1.51f, RemoteImageDetail.AUTO),
        ).forEach { case ->
            assertEquals(case.name, case.expected, imageDetailAtStep(case.step))
        }
        assertEquals(RemoteImageDetail.entries.size - 2, imageDetailSliderSteps)
    }

    @Test
    fun usageAccessIntent_targetsTheCurrentPackageAndKeepsGenericFallback() {
        data class UriCase(val packageName: String, val expected: String)

        listOf(
            UriCase("com.gameocr.app", "package:com.gameocr.app"),
            UriCase("com.gameocr.app.debug", "package:com.gameocr.app.debug"),
            UriCase("example.variant", "package:example.variant"),
        ).forEach { case ->
            assertEquals(case.packageName, case.expected, usageAccessPackageUri(case.packageName))
        }

        data class SourceCase(val name: String, val marker: String)

        listOf(
            SourceCase("current package URI", "usageAccessPackageUri(context.packageName)"),
            SourceCase("package-specific intent", "context.startActivity(packageIntent)"),
            SourceCase(
                "generic OEM fallback",
                "Intent(AndroidSettings.ACTION_USAGE_ACCESS_SETTINGS)",
            ),
            SourceCase("resume refresh", "Lifecycle.Event.ON_RESUME"),
        ).forEach { case ->
            assertTrue("${case.name}: missing ${case.marker}", source.contains(case.marker))
        }
    }

    private fun sourceFile(path: String): File = listOf(File(path), File("app", path))
        .firstOrNull(File::isFile)
        ?: error("Source file not found: $path")
}
