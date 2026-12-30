package com.gameocr.app.service

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTranslationPipelineWiringTest {

    @Test
    fun pendingStartsBeforeMaskIsReadyAndCleanupPrecedesHistory() = runBlocking {
        for (fail in listOf(false, true)) {
            val mask = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            try {
                withTimeout(2000) {
                    runPageWork(renderReuse = {
                        try {
                            mask.await()
                            events += "reuse"
                        } finally {
                            events += "cleanup"
                        }
                    }) {
                        events += "pending"
                        if (fail) error("failed translation")
                        mask.complete(Unit)
                    }
                }
                events += "history"
            } catch (e: IllegalStateException) {
                assertEquals("failed translation", e.message)
            }
            assertEquals(if (fail) listOf("pending", "cleanup")
                else listOf("pending", "reuse", "cleanup", "history"), events)
        }
    }

    @Test
    fun renderers_shareOnePlanningAndExecutionPipeline_tableDriven() {
        val source = source("app/src/main/java/com/gameocr/app/service/CaptureService.kt")

        data class Case(
            val name: String,
            val marker: String,
            val expectedOccurrences: Int,
        )

        listOf(
            Case("one page planner declaration", "private suspend fun preparePageTranslationPlan(", 1),
            Case("both renderers consume the page planner", "preparePageTranslationPlan(", 3),
            Case("one shared page executor declaration", "private suspend fun launchPageTranslationExecution(", 1),
            Case("both renderers consume the shared page executor", "launchPageTranslationExecution(", 3),
            Case("one batch executor declaration", "private suspend fun batchTranslatePage(", 1),
            Case("shared page executor alone consumes batch executor", "batchTranslatePage(", 2),
            Case("one translator batch invocation", "translator.translateBatchIncremental(", 1),
            Case("one individual executor declaration", "private suspend fun translatePageIndividually(", 1),
            Case("shared page executor alone consumes individual executor", "translatePageIndividually(", 2),
        ).forEach { case ->
            assertEquals(case.name, case.expectedOccurrences, source.count(case.marker))
        }

        listOf(
            "batchTranslateBlocks(",
            "batchTranslateFloatingWindow(",
            "publishBatchTranslation(",
            "publishFloatingBatchTranslation(",
        ).forEach { legacyPath ->
            assertFalse("legacy renderer-specific path removed: $legacyPath", source.contains(legacyPath))
        }

        assertTrue(
            "floating rows use the presentation-shaped sources from the shared page plan",
            source.contains("overlay?.prepareFloatingWindow(sourceTexts)"),
        )
        assertTrue(
            "the shared executor applies the presentation policy before rendering and history",
            source.contains("PageTranslationPresentationTextPolicy.normalize(pagePlan.presentation, text)"),
        )
        val planner = source("app/src/main/java/com/gameocr/app/translate/PageTranslationUnit.kt")
        assertTrue(
            "the planner gates merge-all by presentation before building units",
            source.contains("val plan = planPageTranslation(") &&
                planner.contains("singleMergedFloating = PageTranslationGroupingPolicy.shouldMergeAll("),
        )

        val sakura = source("app/src/main/java/com/gameocr/app/translate/SakuraGalTranslator.kt")
        val routing = source("app/src/main/java/com/gameocr/app/translate/RoutingTranslator.kt")
        listOf(
            "promptScope == BatchPromptScope.ISOLATED_ITEMS",
            "return super.translateBatchIncremental(sources, budgetedSettings, onUpdate)",
            "SakuraOutputPolicy.validateLineDetailed(",
        ).forEach { marker ->
            assertTrue("Sakura fast path is isolated and validated: $marker", sakura.contains(marker))
        }
        assertTrue(
            "translation memory preserves a full source list only for shared prompts",
            routing.contains("promptScope == BatchPromptScope.SHARED_PAGE"),
        )
    }

    private fun String.count(value: String): Int = windowed(value.length).count { it == value }

    private fun source(path: String): String = listOf(
        File("../$path"),
        File(path),
    ).firstOrNull(File::isFile)?.readText() ?: error("Source not found: $path")
}
