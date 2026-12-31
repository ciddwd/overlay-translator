package com.gameocr.app.ocr

import android.content.Context
import android.graphics.Bitmap
import com.gameocr.app.BuildConfig
import com.gameocr.app.ocr.BubbleClusterer.IntRect
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

internal data class BubbleRegionClassification(val blocks: List<TextBlock>, val usesBubblePop: Boolean)

/**
 * Reuses verified bubble interiors without changing OCR boxes or render geometry.
 *
 * The RT-DETR detector only returns boxes, so its bubble outlines are traced heuristically and
 * irregular bubbles are often rejected. BubblePop supplies additional shape evidence, and
 * its pixel masks get a second say over every block the first pass would leave as free text.
 */
@Singleton
class FreeTextRegionClassifier @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    internal suspend fun classify(
        bitmap: Bitmap,
        blocks: List<TextBlock>,
        enabled: Boolean,
        frame: PageOcrFrame?,
        onSegmentation: ((BubblePopEngine.Output) -> Unit)? = null,
        trace: OcrPerfTrace? = null,
    ): List<TextBlock> {
        if (!enabled || blocks.isEmpty()) return blocks
        // A Paddle/Manga frame can already own the same masks needed for this decision.
        val frameClassification = trace.measure("handoff.prepare.classifyRegions.reuseFrame") {
            frame?.classifyRegions(blocks)
        }
        if (frameClassification?.usesBubblePop == true) return frameClassification.blocks
        val baseline = frameClassification?.blocks ?: trace.measure("handoff.prepare.classifyRegions.boxDetector") {
            classifyWithBoxDetector(bitmap, blocks)
        }
        val segmentationNeeded = baseline == null ||
            baseline.any { it.regionGranularity == TextRegionGranularity.FREE_TEXT }
        if (!segmentationNeeded) return baseline ?: blocks
        return trace.measure("handoff.prepare.classifyRegions.bubblePop") {
            refineWithSegmentation(bitmap, blocks, baseline, onSegmentation)
        } ?: baseline ?: blocks
    }

    private suspend fun classifyWithBoxDetector(
        bitmap: Bitmap,
        blocks: List<TextBlock>,
    ): List<TextBlock>? = try {
        val detection = MangaBubbleDetectionDebugEngine.runIfInstalled(context, bitmap)
        if (detection == null) {
            null
        } else withContext(Dispatchers.Default) {
            if (detection.detections.isEmpty()) {
                return@withContext classifyTextBlocksByBubbleMasks(blocks, emptyList(), emptyList())
            }
            val polygons = blocks.flatMap { block ->
                block.sourceBoxesOrBoundingBox().map { box ->
                    MangaMaskDebugAnalyzer.Polygon(listOf(
                        MangaMaskDebugAnalyzer.Point(box.left.toFloat(), box.top.toFloat()),
                        MangaMaskDebugAnalyzer.Point(box.right.toFloat(), box.top.toFloat()),
                        MangaMaskDebugAnalyzer.Point(box.right.toFloat(), box.bottom.toFloat()),
                        MangaMaskDebugAnalyzer.Point(box.left.toFloat(), box.bottom.toFloat()),
                    ))
                }
            }
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val result = DetectorGuidedBubbleMaskExtractor.extract(
                width = bitmap.width,
                height = bitmap.height,
                argb = pixels,
                polygons = polygons,
                boxDetections = detection.detections,
            )
            val decisions = result.decisions.associateBy { it.detectionIndex }
            classifyTextBlocksByBubbleMasks(
                blocks,
                result.instanceMasks,
                result.instanceMasks.indices.map { decisions[it]?.shapeMaskQuality ?: BubbleShapeMaskQuality.REJECTED },
            ).also { classified ->
                Timber.i("Text region classification blocks=%d bubbles=%d freeText=%d",
                    classified.size,
                    classified.count { it.regionGranularity == TextRegionGranularity.BUBBLE },
                    classified.count { it.regionGranularity == TextRegionGranularity.FREE_TEXT })
            }
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        // Missing evidence must not turn ordinary LINE/PARAGRAPH/UNKNOWN text into free text.
        Timber.w(error, "Unable to classify OCR bubble regions; keep existing region labels")
        null
    }

    private suspend fun refineWithSegmentation(
        bitmap: Bitmap,
        blocks: List<TextBlock>,
        baseline: List<TextBlock>?,
        onSegmentation: ((BubblePopEngine.Output) -> Unit)?,
    ): List<TextBlock>? = try {
        val captureDiagnostics = BuildConfig.DEV_BUILD && BubblePopFrameDiagnostics.needsCapture
        val segmentation = BubblePopEngine.segment(context, bitmap, captureDiagnostics)
        onSegmentation?.invoke(
            if (segmentation.diagnosticTensors == null) segmentation else segmentation.copy(diagnosticTensors = null),
        )
        val refined = withContext(Dispatchers.Default) {
            refineTextBlocksBySegmentationMasks(blocks, baseline, segmentation.instanceMasks).also { refined ->
                if (BuildConfig.DEV_BUILD) logUnmatchedBubbleCoverage(refined, baseline, segmentation)
                Timber.i(
                    "BubblePop text regions bubbles=%d freeText=%d masks=%d inferenceMs=%d totalMs=%d",
                    refined.count { it.regionGranularity == TextRegionGranularity.BUBBLE },
                    refined.count { it.regionGranularity == TextRegionGranularity.FREE_TEXT },
                    segmentation.instanceMasks.size,
                    segmentation.inferenceMs,
                    segmentation.totalMs,
                )
            }
        }
        if (captureDiagnostics && refined.all { it.regionGranularity == TextRegionGranularity.FREE_TEXT }) {
            withContext(Dispatchers.IO) {
                BubblePopFrameDiagnostics.export(context, bitmap, refined, baseline, segmentation)
            }
        }
        refined
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        Timber.w(error, "Bubble segmentation refinement failed; keep detector classification")
        null
    }
}

// Temporary Logcat diagnostics for text excluded by the bubble-preservation filter.
private fun logUnmatchedBubbleCoverage(
    blocks: List<TextBlock>,
    baseline: List<TextBlock>?,
    segmentation: BubblePopEngine.Output,
) {
    blocks.forEachIndexed { index, block ->
        if (block.regionGranularity != TextRegionGranularity.FREE_TEXT) return@forEachIndexed
        val boxes = block.sourceBoxesOrBoundingBox().map { IntRect(it.left, it.top, it.right, it.bottom) }
        Timber.tag("BubbleCoverage").i(
            "block=%d frame=%dx%d baseline=%s threshold=%.3f masks=%d boxes=%s",
            index + 1, segmentation.width, segmentation.height,
            baseline?.get(index)?.regionGranularity ?: "none", SEGMENTATION_MIN_BUBBLE_COVERAGE,
            segmentation.instanceMasks.size, boxes,
        )
        if (boxes.isEmpty() || boxes.any { it.width <= 0 || it.height <= 0 }) return@forEachIndexed
        segmentation.instanceMasks.forEachIndexed { maskIndex, mask ->
            val lineCoverage = boxes.map { box -> segmentationCoverage(listOf(box), mask) }
            Timber.tag("BubbleCoverage").i(
                "block=%d mask=%d bounds=(%d,%d,%d,%d) coverage=%.4f lineCoverage=%s",
                index + 1, maskIndex + 1, mask.left, mask.top, mask.right, mask.bottom,
                segmentationCoverage(boxes, mask), lineCoverage,
            )
        }
    }
}

/** A block counts as inside a segmentation mask when most of it is covered. */
internal const val SEGMENTATION_MIN_BUBBLE_COVERAGE = 0.8f

/**
 * Upgrades free text to BUBBLE when one segmentation mask covers enough of the block. Without a
 * [baseline] the masks decide alone. Segmentation never demotes a block the detector accepted:
 * mistaking dialogue for free text leaves it untranslated, which is the worse error.
 */
internal fun refineTextBlocksBySegmentationMasks(
    blocks: List<TextBlock>,
    baseline: List<TextBlock>?,
    masks: List<BubbleSegmentationPostprocessor.InstanceMask>,
    minCoverage: Float = SEGMENTATION_MIN_BUBBLE_COVERAGE,
): List<TextBlock> {
    require(baseline == null || baseline.size == blocks.size)
    return blocks.mapIndexed { index, block ->
        val prior = baseline?.get(index)
        if (prior != null && prior.regionGranularity != TextRegionGranularity.FREE_TEXT) return@mapIndexed prior
        val boxes = block.sourceBoxesOrBoundingBox().map { IntRect(it.left, it.top, it.right, it.bottom) }
        if (boxes.isEmpty() || boxes.any { it.width <= 0 || it.height <= 0 }) return@mapIndexed prior ?: block
        val inside = masks.any { mask -> segmentationCoverage(boxes, mask) >= minCoverage }
        val granularity = if (inside) TextRegionGranularity.BUBBLE else TextRegionGranularity.FREE_TEXT
        (prior ?: block).copy(regionGranularity = granularity)
    }
}

internal fun segmentationCoverage(
    boxes: List<IntRect>,
    mask: BubbleSegmentationPostprocessor.InstanceMask,
): Float {
    var total = 0L
    var covered = 0L
    boxes.forEach { box ->
        total += box.width.toLong() * box.height
        val top = maxOf(box.top, mask.top)
        val bottom = minOf(box.bottom, mask.bottom)
        val left = maxOf(box.left, mask.left)
        val right = minOf(box.right, mask.right)
        for (y in top until bottom) {
            val row = (y - mask.top) * mask.width - mask.left
            for (x in left until right) if (mask.pixels[row + x]) covered++
        }
    }
    return if (total == 0L) 0f else covered.toFloat() / total
}

internal fun classifyTextBlocksByBubbleMasks(
    blocks: List<TextBlock>,
    masks: List<BubbleSegmentationPostprocessor.InstanceMask>,
    qualities: List<BubbleShapeMaskQuality>,
    coordinateScale: Float = 1f,
): List<TextBlock> {
    require(coordinateScale.isFinite() && coordinateScale > 0f)
    return blocks.map { block ->
        val boxes = block.sourceBoxesOrBoundingBox().map { box ->
            IntRect(
                floor(box.left * coordinateScale).toInt(),
                floor(box.top * coordinateScale).toInt(),
                ceil(box.right * coordinateScale).toInt(),
                ceil(box.bottom * coordinateScale).toInt(),
            )
        }
        // Some HTTP OCR endpoints return text without usable positions. Missing geometry is
        // not evidence that the text lies outside a bubble.
        if (boxes.any { it.width <= 0 || it.height <= 0 }) return@map block
        block.copy(regionGranularity = RecognizedTextBoxPolicy.classify(boxes, masks, qualities))
    }
}
