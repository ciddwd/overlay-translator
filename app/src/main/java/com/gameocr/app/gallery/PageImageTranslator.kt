package com.gameocr.app.gallery

import android.content.Context
import android.graphics.Bitmap
import com.gameocr.app.data.RenderMode
import com.gameocr.app.data.Settings
import com.gameocr.app.ocr.PageOcrFrame
import com.gameocr.app.ocr.PageOcrPipeline
import com.gameocr.app.translate.DialogueHistorySession
import com.gameocr.app.translate.DialogueTranslationContextPolicy
import com.gameocr.app.translate.PageTranslationPlan
import com.gameocr.app.translate.PageTranslationPreparer
import com.gameocr.app.translate.PreparedPageTranslation
import com.gameocr.app.translate.RoutingTranslator
import com.gameocr.app.translate.TranslationVisualDebugStore
import com.gameocr.app.translate.pageTranslationRowUpdates
import com.gameocr.app.translate.planPageTranslation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/** One still image after OCR and translation, ready for [GalleryTranslatedImageRenderer]. */
internal class PageImageTranslation(
    val segments: List<GalleryTranslationSegment>,
    val frame: PageOcrFrame?,
    val preparedPage: PreparedPageTranslation?,
    private val plan: PageTranslationPlan?,
    private val translationsByIndex: Map<Int, String>,
) {
    /** Keeps dialogue context across the images of one batch task. */
    fun commitHistory(historySession: DialogueHistorySession) {
        val plan = plan ?: return
        if (DialogueTranslationContextPolicy.shouldCommitHistory(
                plan.contextualSettings, plan.units.size, translationsByIndex)) {
            historySession.commitUnits(
                DialogueTranslationContextPolicy.contextKey(plan.contextualSettings),
                plan.units,
                translationsByIndex,
            )
        }
    }
}

internal class NoTextDetectedException : IllegalStateException("No text detected.")
internal class EmptyTranslationException : IllegalStateException("No translation returned.")
internal class TranslationRequestException(cause: Throwable) :
    IllegalStateException(cause.message ?: cause.javaClass.simpleName, cause)

/**
 * OCR and translation for one image in the gallery pipeline.
 */
@Singleton
class PageImageTranslator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pageOcrPipeline: PageOcrPipeline,
    private val pageTranslationPreparer: PageTranslationPreparer,
    private val translator: RoutingTranslator,
) {
    private val translationVisualDebugStore by lazy {
        TranslationVisualDebugStore.forContext(context)
    }

    /**
     * @throws NoTextDetectedException when the image has no text to translate.
     * @throws EmptyTranslationException when some recognized text came back untranslated.
     * @throws TranslationRequestException when the translation engine failed.
     */
    internal suspend fun translate(
        bitmap: Bitmap,
        settings: Settings,
        origin: String,
        historySession: DialogueHistorySession,
    ): PageImageTranslation {
        val intentionallyBlank = mutableSetOf<Int>()
        var frame: PageOcrFrame? = null
        var preparedPage: PreparedPageTranslation? = null
        var completedPlan: PageTranslationPlan? = null
        var completedTranslations = emptyMap<Int, String>()
        val segments = if (translator.isEndToEndFor(settings)) {
            translateOrThrow {
                translator.ocrAndTranslateGallery(bitmap, settings)
            }.mapIndexed { index, (block, text) ->
                if (text != null && text.isBlank()) intentionallyBlank += index
                GalleryTranslationSegment.from(block, text)
            }
        } else {
            val page = pageOcrPipeline.recognize(bitmap, settings)
            frame = page.frame
            if (page.blocks.isEmpty()) throw NoTextDetectedException()
            val content = pageTranslationPreparer.prepare(
                bitmap = bitmap,
                blocks = page.blocks,
                settings = settings,
                readingOrientation = page.frame.readingOrientation,
                presentation = RenderMode.BLOCKS,
                origin = origin,
                debugStore = translationVisualDebugStore,
                frame = page.frame,
            )
            preparedPage = content
            val blocks = content.blocks
            val visualPreparation = content.visual
            visualPreparation.context?.let { visual ->
                Timber.i(
                    "Page image visual context origin=%s image=%dx%d bytes=%d sha256=%s debugPath=%s",
                    origin,
                    visual.width,
                    visual.height,
                    visual.byteCount,
                    visual.sha256,
                    visualPreparation.debugArtifact?.absolutePath ?: "none",
                )
            }
            val pagePlan = planPageTranslation(
                blocks = blocks,
                settings = visualPreparation.settings,
                presentation = RenderMode.BLOCKS,
                translator = translator,
                historySession = historySession,
            )
            val pendingIndexes = pagePlan.units.indices
                .filterNot(pagePlan.reusedTranslationsByIndex::containsKey)
            val translated = translateOrThrow {
                translator.translateGalleryBatch(
                    pendingIndexes.map { pagePlan.units[it].sourceText },
                    pagePlan.contextualSettings,
                )
            }
            val translationsByIndex = pagePlan.reusedTranslationsByIndex.toMutableMap()
            pendingIndexes.forEachIndexed { pendingIndex, index ->
                translated.getOrNull(pendingIndex)?.let {
                    translationsByIndex[index] = it
                }
            }
            val translationsByBlock = translationsByIndex.flatMap { (index, text) ->
                pageTranslationRowUpdates(text, pagePlan.units[index])
            }.associate { it.blockIndex to it.text }
            completedPlan = pagePlan
            completedTranslations = translationsByIndex
            blocks.mapIndexed { index, block ->
                val text = translationsByBlock[index]
                if (text != null && text.isBlank()) intentionallyBlank += index
                GalleryTranslationSegment.from(block, text, page.frame.readingOrientation)
            }
        }
        val allSourcePreserved = preparedPage?.let {
            it.blocks.isEmpty() && it.preservation.preservedIndexes.isNotEmpty()
        } == true
        if (segments.isEmpty() && !allSourcePreserved) throw NoTextDetectedException()
        if (!allSourcePreserved &&
            GalleryTranslationWorkPolicy.hasIncompleteTranslations(segments, intentionallyBlank)
        ) {
            Timber.w(
                "Page image translation incomplete origin=%s missing=%d total=%d",
                origin,
                segments.indices.count { index ->
                    index !in intentionallyBlank &&
                        segments[index].sourceText.isNotBlank() && segments[index].translatedText.isBlank()
                },
                segments.size,
            )
            throw EmptyTranslationException()
        }
        return PageImageTranslation(
            segments = segments,
            frame = frame,
            preparedPage = preparedPage,
            plan = completedPlan,
            translationsByIndex = completedTranslations,
        )
    }

    private suspend fun <T> translateOrThrow(block: suspend () -> T): T = try {
        block()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Throwable) {
        throw TranslationRequestException(error)
    }
}
