package com.gameocr.app.ocr

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PaddleColumnSplitWiringTest {
    private fun source(name: String): String {
        val path = "src/main/java/com/gameocr/app/ocr/$name.kt"
        return listOf(File(path), File("app/$path")).first { it.isFile }.readText()
    }
    @Test fun only_verified_paddle_recognition_calls_enable_splitting_before_ids_and_mask_analysis() {
        val s = source("PaddleOcrEngine")
        val detectionOnly = s.substringAfter("internal fun detectQuads(").substringBefore("): List<DBPostprocessor.Quad>")
        assertTrue(detectionOnly.contains("splitTextColumns: Boolean = false"))
        val plan = s.substringAfter("private fun detectQuadsForRecognition(").substringBefore("private fun recoverLargeTextQuads(")
        assertTrue(plan.contains("splitTextColumns = loadedVersion == PaddleModelVersion.V6_SMALL"))
        val run = s.substringAfter("private suspend fun runFull(").substringBefore("private fun detectQuadsForRecognition(")
        assertTrue(run.indexOf("detectQuadsForRecognition(") < run.indexOf("val sorted ="))
        assertTrue(run.indexOf("val sorted =") < run.indexOf("dumpMangaMaskDebugSet("))
        assertTrue(run.contains("PaddleRecognitionAcceptancePolicy.accepts(text, recognition.confidence)"))
        assertTrue(run.contains("memberDetectionIndices[memberIndex]"))
        assertTrue(run.indexOf("val acceptedIndices") < run.indexOf("shapeAwareSessionStore.publish"))
        assertTrue(run.contains("input.copy(protectedSourceBounds = protected)"))
    }

    @Test fun maskPreparationStartsBeforeLineRecognitionAndIsJoinedBeforeEitherConsumer() {
        val run = source("PaddleOcrEngine").substringAfter("private suspend fun runFull(")
            .substringBefore("private data class PreparedShapeAwareFrame")
        val start = run.indexOf("val maskPreparation = probabilityMask?.let")
        val noQuads = run.indexOf("if (quads.isEmpty())", start)
        val recognize = run.indexOf("val recognizedByIndex", noQuads)
        val accept = run.indexOf("val indexedResults", recognize)
        val join = run.indexOf("val preparedFrame", accept)
        val publish = run.indexOf("shapeAwareSessionStore.publish", join)
        val regroup = run.indexOf("BubbleTextBlockRegrouper.regroup", publish)
        assertTrue(listOf(start, noQuads, recognize, accept, join, publish, regroup).zipWithNext().all { (a, b) ->
            a >= 0 && a < b
        })
        assertTrue(run.substring(start, noQuads).contains("async(Dispatchers.Default)"))
        assertTrue(run.substring(noQuads, recognize).contains("maskPreparation.await()"))
        assertTrue(run.substring(join, publish).contains("maskPreparation.await()"))
        assertTrue(run.contains("= coroutineScope {"))
    }
    @Test fun background_and_whole_bubble_paths_protect_rejected_text_in_ocr_coordinates() {
        val s = source("MangaDelayedMaskDebugSession")
        assertTrue(s.contains("protectSourceRegions(input.protectedSourceBounds)"))
        val layout = s.substringAfter("private fun renderShapeAwareLayoutPreview(").substringBefore("private fun resolveShapeLayoutOrientation(")
        assertTrue(layout.contains("overlapsProtectedSource(input.protectedSourceBounds)"))
        assertTrue(layout.indexOf("REJECTED_OCR_SOURCE_PROTECTED") < layout.indexOf("ShapeAwareTextLayout.layout("))
    }
}
