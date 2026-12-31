package com.gameocr.app.ocr

import android.graphics.Rect
import com.gameocr.app.data.OcrEngineKind
import com.gameocr.app.glossary.SourcePreservationMatcher
import org.junit.Assert.*
import org.junit.Test

class FreeTextRegionClassifierTest {
    @Test
    fun everyOcrRegionTypeIsClassifiedBeforeFreeTextFiltering() {
        val mask = BubbleSegmentationPostprocessor.InstanceMask(10, 10, 30, 30, BooleanArray(900) { true })
        for (engine in OcrEngineKind.entries) {
            for (granularity in TextRegionGranularity.entries) {
                val source = listOf(
                    TextBlock("$engine dialogue", Rect(12, 12, 28, 28), regionGranularity = granularity),
                    TextBlock("$engine sign", Rect(45, 12, 65, 28), regionGranularity = granularity),
                )
                val classified = classifyTextBlocksByBubbleMasks(source, listOf(mask), listOf(BubbleShapeMaskQuality.TRUSTED))
                assertEquals("$engine / $granularity", listOf(TextRegionGranularity.BUBBLE, TextRegionGranularity.FREE_TEXT),
                    classified.map { it.regionGranularity })
                assertEquals(setOf(1), SourcePreservationMatcher.freeTextIndexes(classified, true))
                assertEquals(emptySet<Int>(), SourcePreservationMatcher.freeTextIndexes(classified, false))
                assertEquals(source.map { it.boundingBox }, classified.map { it.boundingBox })
                assertEquals(source.map { it.text }, classified.map { it.text })
            }
        }
    }

    @Test
    fun aParagraphCrossingTheBubbleBoundaryIsKeptWhole() {
        val bubble = BubbleSegmentationPostprocessor.InstanceMask(10, 10, 30, 30, BooleanArray(900) { true })
        val paragraph = TextBlock("whole paragraph", Rect(12, 12, 48, 28),
            sourceBoxes = listOf(Rect(12, 12, 28, 18), Rect(35, 20, 48, 28)))
        val classified = classifyTextBlocksByBubbleMasks(listOf(paragraph), listOf(bubble), listOf(BubbleShapeMaskQuality.TRUSTED))
        assertEquals(TextRegionGranularity.FREE_TEXT, classified.single().regionGranularity)
        assertEquals(paragraph.sourceBoxes, classified.single().sourceBoxes)
    }

    @Test
    fun detectorBoxesAndApproximateMasksCannotProveBubbleContainment() {
        val bubble = BubbleSegmentationPostprocessor.InstanceMask(10, 10, 30, 30, BooleanArray(900) { true })
        val inside = TextBlock("dialogue", Rect(12, 12, 28, 28))
        for (quality in listOf(BubbleShapeMaskQuality.APPROXIMATE, BubbleShapeMaskQuality.REJECTED)) {
            assertEquals(TextRegionGranularity.FREE_TEXT,
                classifyTextBlocksByBubbleMasks(listOf(inside), listOf(bubble), listOf(quality)).single().regionGranularity)
        }
        val notch = bubble.copy(pixels = bubble.pixels.copyOf().also { it[5 * 30 + 5] = false })
        assertEquals(TextRegionGranularity.FREE_TEXT,
            classifyTextBlocksByBubbleMasks(listOf(inside), listOf(notch), listOf(BubbleShapeMaskQuality.TRUSTED)).single().regionGranularity)
    }

    @Test
    fun cachedFramesRespectRotationAndUpscalingAndRemainAvailableForRendering() {
        val expectedOcrBounds = listOf(
            0 to Rect(20, 10, 40, 30),
            90 to Rect(10, 60, 30, 80),
            180 to Rect(60, 50, 80, 70),
            270 to Rect(50, 20, 70, 40),
        )
        for ((angle, bounds) in expectedOcrBounds) for (scale in listOf(1, 2)) {
            val w = (if (angle % 180 == 0) 100 else 80) * scale
            val h = (if (angle % 180 == 0) 80 else 100) * scale
            val mask = BubbleSegmentationPostprocessor.InstanceMask(
                bounds.left * scale, bounds.top * scale, bounds.width() * scale, bounds.height() * scale,
                BooleanArray(bounds.width() * bounds.height() * scale * scale) { true })
            val manager = MangaDelayedMaskDebugSessionManager()
            manager.publish(input(w, h, listOf(mask)))
            val frame = PageOcrFrame(manager, 100, 80, scale.toFloat(), angle, OcrEngineKind.ML_KIT_AUTO, TextOrientation.HORIZONTAL_LTR)
            val original = TextBlock("dialogue", Rect(20, 10, 40, 30), sourceBoxes = listOf(Rect(20, 10, 40, 30)))
            val classified = requireNotNull(frame.classifyRegions(listOf(original))).blocks.single()
            assertEquals("angle=$angle scale=$scale", TextRegionGranularity.BUBBLE, classified.regionGranularity)
            assertEquals(original.boundingBox, classified.boundingBox)
            assertEquals(original.sourceBoxes, classified.sourceBoxes)
            assertNotNull(frame.classifyRegions(listOf(original)))
            assertNotNull(frame.claim(listOf(classified)))
            assertNull(frame.classifyRegions(listOf(original)))
        }
    }

    @Test
    fun absentOrMismatchedFramesDoNotInventClassification() {
        val manager = MangaDelayedMaskDebugSessionManager()
        val blocks = listOf(TextBlock("unclassified", Rect(1, 1, 4, 4)))
        assertNull(manager.classifyRegions(10, 10, 1f, blocks))
        manager.publish(input(20, 20, emptyList()))
        assertNull(manager.classifyRegions(10, 10, 1f, blocks))
        assertNotNull(manager.claim(20, 20, 1f, blocks))
    }

    @Test
    fun aSuccessfullyAnalyzedPageWithoutBubblesKeepsAllTextAsSource() {
        val blocks = listOf(TextBlock("sign", Rect(1, 1, 4, 4)))
        assertEquals(TextRegionGranularity.FREE_TEXT,
            classifyTextBlocksByBubbleMasks(blocks, emptyList(), emptyList()).single().regionGranularity)
    }

    @Test
    fun missingCloudOcrCoordinatesAreNotMistakenForFreeText() {
        for (box in listOf(Rect(), Rect(5, 5, 5, 9), Rect(8, 5, 3, 9))) {
            val source = TextBlock("unpositioned text", box, regionGranularity = TextRegionGranularity.UNKNOWN)
            val result = classifyTextBlocksByBubbleMasks(listOf(source), emptyList(), emptyList())
            assertEquals(source, result.single())
            assertTrue(SourcePreservationMatcher.freeTextIndexes(result, true).isEmpty())
        }
    }

    @Test
    fun segmentationMasksPromoteIrregularBubbleTextTheDetectorRejected() {
        // A spiky balloon: the mask has notches and a wavy edge clipping one corner of the text.
        val spiky = BooleanArray(40 * 40) { i -> val x = i % 40; val y = i / 40; (x + y) % 9 != 0 || x !in 12..28 }
        val mask = BubbleSegmentationPostprocessor.InstanceMask(0, 0, 40, 40, spiky)
        val blocks = listOf(
            TextBlock("dialogue", Rect(10, 10, 30, 30)),
            TextBlock("sign", Rect(50, 10, 70, 30)),
        )
        val detector = blocks.map { it.copy(regionGranularity = TextRegionGranularity.FREE_TEXT) }
        val refined = refineTextBlocksBySegmentationMasks(blocks, detector, listOf(mask))
        assertEquals(listOf(TextRegionGranularity.BUBBLE, TextRegionGranularity.FREE_TEXT),
            refined.map { it.regionGranularity })
        assertEquals(blocks.map { it.boundingBox }, refined.map { it.boundingBox })
    }

    @Test
    fun segmentationNeverDemotesDetectorBubblesOrInventsFreeTextFromMissingGeometry() {
        val detectorBubble = TextBlock("dialogue", Rect(10, 10, 30, 30), regionGranularity = TextRegionGranularity.BUBBLE)
        val noGeometry = TextBlock("api text", Rect(0, 0, 0, 0), regionGranularity = TextRegionGranularity.LINE)
        val refined = refineTextBlocksBySegmentationMasks(
            listOf(detectorBubble, noGeometry), listOf(detectorBubble, noGeometry), emptyList())
        assertEquals(listOf(TextRegionGranularity.BUBBLE, TextRegionGranularity.LINE), refined.map { it.regionGranularity })
    }

    @Test
    fun segmentationAloneDecidesWhenNoDetectorResultExists() {
        val mask = BubbleSegmentationPostprocessor.InstanceMask(0, 0, 40, 40, BooleanArray(1600) { true })
        val blocks = listOf(TextBlock("inside", Rect(5, 5, 35, 35)), TextBlock("straddles", Rect(30, 5, 60, 35)))
        assertEquals(listOf(TextRegionGranularity.BUBBLE, TextRegionGranularity.FREE_TEXT),
            refineTextBlocksBySegmentationMasks(blocks, null, listOf(mask)).map { it.regionGranularity })
    }

    @Test
    fun coverageCountsOnlyPixelsOfOneMaskAcrossAllSourceBoxes() {
        val mask = BubbleSegmentationPostprocessor.InstanceMask(10, 0, 10, 10, BooleanArray(100) { true })
        val boxes = listOf(BubbleClusterer.IntRect(0, 0, 20, 10))
        assertEquals(0.5f, segmentationCoverage(boxes, mask), 1e-6f)
        val justBelow = BubbleSegmentationPostprocessor.InstanceMask(0, 0, 10, 10, BooleanArray(100) { it < 79 })
        assertEquals(TextRegionGranularity.FREE_TEXT, refineTextBlocksBySegmentationMasks(
            listOf(TextBlock("t", Rect(0, 0, 10, 10))), null, listOf(justBelow)).single().regionGranularity)
    }

    private fun input(width: Int, height: Int, masks: List<BubbleSegmentationPostprocessor.InstanceMask>) =
        MangaDelayedMaskDebugSessionManager.Input(width, height, IntArray(width * height), BooleanArray(width * height),
            emptyList(), emptyList(), masks)
}
