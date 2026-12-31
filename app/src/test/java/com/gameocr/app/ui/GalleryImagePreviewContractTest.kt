package com.gameocr.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryImagePreviewContractTest {

    @Test
    fun `preview initial page is safe for every list state`() {
        data class Case(
            val name: String,
            val requestedPage: Int,
            val pageCount: Int,
            val expectedPage: Int,
        )

        listOf(
            Case("empty list", 0, 0, 0),
            Case("negative page", -1, 4, 0),
            Case("first page", 0, 4, 0),
            Case("middle page", 2, 4, 2),
            Case("last page", 3, 4, 3),
            Case("page beyond the end", 8, 4, 3),
            Case("invalid page count", 2, -1, 0),
        ).forEach { case ->
            assertEquals(
                case.name,
                case.expectedPage,
                galleryPreviewInitialPage(case.requestedPage, case.pageCount),
            )
        }
    }

    @Test
    fun `preview zoom is clamped for every scale change`() {
        data class Case(
            val name: String,
            val currentScale: Float,
            val zoomChange: Float,
            val expectedScale: Float,
        )

        listOf(
            Case("no zoom", 1f, 1f, 1f),
            Case("zoom in", 1f, 2f, 2f),
            Case("incremental zoom", 2f, 1.5f, 3f),
            Case("clamp below minimum", 2f, 0.1f, 1f),
            Case("clamp above maximum", 4f, 2f, 5f),
        ).forEach { case ->
            assertEquals(
                case.name,
                case.expectedScale,
                galleryPreviewScale(case.currentScale, case.zoomChange),
                0.0001f,
            )
        }
    }

    @Test
    fun `long comic opens at reading width with vertical pan available`() {
        val viewportWidth = 720f
        val viewportHeight = 1440f
        val scale = galleryPreviewBaseScale(viewportWidth, viewportHeight, 720f, 9470f)
        val limit = galleryPreviewPanLimit(viewportWidth, viewportHeight, 720f, 9470f, scale)

        assertEquals(9470f / 1440f, scale, 0.0001f)
        assertEquals(0f, limit.x, 0.001f)
        assertEquals((9470f - 1440f) / 2f, limit.y, 0.001f)
        assertEquals(1f, galleryPreviewBaseScale(viewportWidth, viewportHeight, 720f, 1920f), 0f)
        assertEquals(1f, galleryPreviewBaseScale(0f, 0f, 720f, 9470f), 0f)
    }

    @Test
    fun `preview pan limits avoid blank space for every image shape`() {
        data class Case(
            val name: String,
            val viewportWidth: Float,
            val viewportHeight: Float,
            val imageWidth: Float,
            val imageHeight: Float,
            val scale: Float,
            val expectedX: Float,
            val expectedY: Float,
        )

        listOf(
            Case("square at minimum scale", 100f, 100f, 100f, 100f, 1f, 0f, 0f),
            Case("square zoomed", 100f, 100f, 100f, 100f, 2f, 50f, 50f),
            Case("landscape zoomed", 100f, 100f, 200f, 100f, 2f, 50f, 0f),
            Case("portrait zoomed", 100f, 100f, 100f, 200f, 2f, 0f, 50f),
            Case("missing viewport", 0f, 100f, 100f, 100f, 2f, 0f, 0f),
            Case("missing image size", 100f, 100f, 0f, 100f, 2f, 0f, 0f),
        ).forEach { case ->
            val limit = galleryPreviewPanLimit(
                viewportWidth = case.viewportWidth,
                viewportHeight = case.viewportHeight,
                imageWidth = case.imageWidth,
                imageHeight = case.imageHeight,
                scale = case.scale,
            )
            assertEquals("${case.name} x", case.expectedX, limit.x, 0.0001f)
            assertEquals("${case.name} y", case.expectedY, limit.y, 0.0001f)
        }
    }

    @Test
    fun `selected image grid adapts its column count to phone and tablet widths`() {
        data class Case(
            val name: String,
            val availableWidthDp: Float,
            val expectedColumns: Int,
        )

        listOf(
            Case("narrow phone", 280f, 2),
            Case("regular phone", 328f, 3),
            Case("large phone", 400f, 3),
            Case("small tablet", 600f, 5),
            Case("large tablet", 840f, 8),
            Case("invalid width", 0f, 1),
        ).forEach { case ->
            val columns = galleryThumbnailColumnCount(case.availableWidthDp)
            assertEquals(case.name, case.expectedColumns, columns)
        }
    }
}
