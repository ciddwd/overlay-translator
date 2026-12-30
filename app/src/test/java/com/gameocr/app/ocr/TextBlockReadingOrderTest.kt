package com.gameocr.app.ocr

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class TextBlockReadingOrderTest {
    @Test
    fun joinedBubbleReadsRightToLeftWithinAHorizontalPage() {
        val blocks = listOf(
            block("before", 20, 0, 140, 40),
            block("left", 30, 100, 85, 245).copy(compoundBubbleId = 0),
            block("middle", 110, 110, 165, 255).copy(compoundBubbleId = 0),
            block("right", 190, 90, 245, 250).copy(compoundBubbleId = 0),
            block("after", 20, 300, 140, 340),
        )
        val result = sortTextBlocksForReading(blocks, TextOrientation.HORIZONTAL_LTR)

        assertEquals(listOf("before", "right", "middle", "left", "after"), result.map { it.text })
    }


    @Test
    fun sort_horizontal_blocks_groups_same_line_before_sorting_left_to_right() {
        val blocks = listOf(
            block("7/2更新:", 39, 24, 252, 92),
            block("因為沒有可更新的資訊所以小小回報現況", 41, 109, 1019, 180),
            block("6/17左右我們收到代理提供的Focus PX1000，", 38, 195, 1153, 270),
            block("我們也交", 1170, 202, 1391, 264),
            block("換線材測試Vortex依舊是不能啟動(海韻官網確認pin out", 38, 286, 1402, 355),
            block("相同)", 40, 376, 172, 443),
            block("但至今還沒收到", 973, 462, 1354, 530),
            block("隔天寄回給海韻到6/23海韻說已收到，", 39, 460, 952, 532),
            block("任何報告", 41, 552, 260, 617),
            block("Focus安裝後目前一切安好", 37, 637, 685, 705)
        )

        val sorted = sortTextBlocksForReading(blocks).map { it.text }

        assertEquals(
            listOf(
                "7/2更新:",
                "因為沒有可更新的資訊所以小小回報現況",
                "6/17左右我們收到代理提供的Focus PX1000，",
                "我們也交",
                "換線材測試Vortex依舊是不能啟動(海韻官網確認pin out",
                "相同)",
                "隔天寄回給海韻到6/23海韻說已收到，",
                "但至今還沒收到",
                "任何報告",
                "Focus安裝後目前一切安好"
            ),
            sorted
        )
    }

    @Test
    fun sort_vertical_rtl_blocks_reads_right_column_before_left_column() {
        val blocks = listOf(
            block("左上", 80, 10, 110, 80, TextOrientation.VERTICAL_RTL),
            block("右下", 180, 90, 210, 160, TextOrientation.VERTICAL_RTL),
            block("右上", 180, 10, 210, 80, TextOrientation.VERTICAL_RTL),
            block("左下", 80, 90, 110, 160, TextOrientation.VERTICAL_RTL)
        )

        val sorted = sortTextBlocksForReading(blocks).map { it.text }

        assertEquals(listOf("右上", "右下", "左上", "左下"), sorted)
    }

    @Test
    fun resolveTextBlockReadingOrientation_andSort_coverUnknownAndExplicitDirections() {
        data class Case(
            val name: String,
            val blocks: List<TextBlock>,
            val hint: TextOrientation?,
            val expectedOrientation: TextOrientation,
            val expectedOrder: List<String>,
        )

        val portraitBlocks = listOf(
            block("left", 20, 10, 50, 120),
            block("right", 100, 10, 130, 120),
        )
        val horizontalBlocks = listOf(
            block("left", 10, 10, 70, 40),
            block("right", 90, 10, 150, 40),
        )
        val cases = listOf(
            Case(
                "unknown portrait blocks infer Japanese vertical rtl",
                portraitBlocks,
                TextOrientation.UNKNOWN,
                TextOrientation.VERTICAL_RTL,
                listOf("right", "left"),
            ),
            Case(
                "explicit horizontal rtl sorts right first",
                horizontalBlocks,
                TextOrientation.HORIZONTAL_RTL,
                TextOrientation.HORIZONTAL_RTL,
                listOf("right", "left"),
            ),
            Case(
                "explicit horizontal ltr sorts left first",
                horizontalBlocks,
                TextOrientation.HORIZONTAL_LTR,
                TextOrientation.HORIZONTAL_LTR,
                listOf("left", "right"),
            ),
        )

        cases.forEach { case ->
            assertEquals(
                case.name,
                case.expectedOrientation,
                resolveTextBlockReadingOrientation(case.blocks, case.hint),
            )
            assertEquals(
                case.name,
                case.expectedOrder,
                sortTextBlocksForReading(case.blocks, case.hint).map { it.text },
            )
        }
    }

    @Test
    fun sort_verticalRtlManga_tableDriven_prioritizesPageRowsWithoutChangingLegacyOcr() {
        data class Box(
            val text: String,
            val left: Int,
            val top: Int,
            val right: Int,
            val bottom: Int,
            val granularity: TextRegionGranularity = TextRegionGranularity.BUBBLE,
        )

        data class Case(
            val name: String,
            val boxes: List<Box>,
            val expectedBands: List<Set<String>>,
            val expectedOrder: List<String>,
        )

        val separatedRows = listOf(
            Box("top-left", 20, 10, 50, 80),
            Box("bottom-right", 120, 140, 150, 210),
            Box("top-right", 120, 10, 150, 80),
            Box("bottom-left", 20, 140, 50, 210),
        )
        val closeColumns = listOf(
            Box("right-top", 120, 10, 150, 80),
            Box("left-top", 20, 10, 50, 80),
            Box("right-next", 120, 90, 150, 160),
            Box("left-next", 20, 90, 50, 160),
        )
        val cases = listOf(
            Case(
                name = "two panel rows read the full upper row before lower-right content",
                boxes = separatedRows,
                expectedBands = listOf(
                    setOf("top-left", "top-right"),
                    setOf("bottom-right", "bottom-left"),
                ),
                expectedOrder = listOf("top-right", "top-left", "bottom-right", "bottom-left"),
            ),
            Case(
                name = "small inter-line gap stays one row and preserves vertical columns",
                boxes = closeColumns,
                expectedBands = listOf(
                    setOf("right-top", "left-top", "right-next", "left-next"),
                ),
                expectedOrder = listOf("right-top", "right-next", "left-top", "left-next"),
            ),
            Case(
                name = "a tall bridging region prevents speculative row splitting",
                boxes = listOf(
                    Box("right-bridge", 120, 0, 150, 220),
                    Box("left-top", 20, 10, 50, 80),
                    Box("left-bottom", 20, 140, 50, 210),
                ),
                expectedBands = listOf(setOf("right-bridge", "left-top", "left-bottom")),
                expectedOrder = listOf("right-bridge", "left-top", "left-bottom"),
            ),
            Case(
                name = "free text semantic also enables manga row ordering",
                boxes = separatedRows.map { it.copy(granularity = TextRegionGranularity.FREE_TEXT) },
                expectedBands = listOf(
                    setOf("top-left", "top-right"),
                    setOf("bottom-right", "bottom-left"),
                ),
                expectedOrder = listOf("top-right", "top-left", "bottom-right", "bottom-left"),
            ),
            Case(
                name = "unknown OCR regions keep the legacy global column order",
                boxes = separatedRows.map { it.copy(granularity = TextRegionGranularity.UNKNOWN) },
                expectedBands = listOf(
                    setOf("top-left", "top-right"),
                    setOf("bottom-right", "bottom-left"),
                ),
                expectedOrder = listOf("top-right", "bottom-right", "top-left", "bottom-left"),
            ),
        )

        cases.forEach { case ->
            val blocks = case.boxes.map { box ->
                block(
                    text = box.text,
                    left = box.left,
                    top = box.top,
                    right = box.right,
                    bottom = box.bottom,
                    orientation = TextOrientation.VERTICAL_RTL,
                    granularity = box.granularity,
                )
            }
            assertEquals(
                "${case.name} bands",
                case.expectedBands,
                splitMangaHorizontalBands(blocks).map { band -> band.map { it.text }.toSet() },
            )
            assertEquals(
                case.name,
                case.expectedOrder,
                sortTextBlocksForReading(blocks).map { it.text },
            )
        }
    }

    @Test
    fun mangaHorizontalBandGapThreshold_tableDriven_scalesWithSourceTextThickness() {
        data class Case(
            val name: String,
            val sourceThicknesses: List<Int>,
            val expectedThreshold: Int,
        )

        val cases = listOf(
            Case(
                name = "device page uses half of a seventy eight pixel median text line",
                sourceThicknesses = listOf(78, 78, 78),
                expectedThreshold = 39,
            ),
            Case(
                name = "even sample count uses the numeric median",
                sourceThicknesses = listOf(20, 40),
                expectedThreshold = 15,
            ),
            Case(
                name = "tiny geometry still requires a positive gap",
                sourceThicknesses = listOf(1),
                expectedThreshold = 1,
            ),
        )

        cases.forEach { case ->
            val blocks = case.sourceThicknesses.mapIndexed { index, thickness ->
                block(
                    text = "block-$index",
                    left = index * 100,
                    top = 0,
                    right = index * 100 + thickness,
                    bottom = thickness * 3,
                    orientation = TextOrientation.VERTICAL_RTL,
                    granularity = TextRegionGranularity.BUBBLE,
                ).copy(
                    sourceBoxes = listOf(
                        Rect().apply {
                            left = index * 100
                            top = 0
                            right = index * 100 + thickness
                            bottom = thickness * 3
                        }
                    )
                )
            }
            assertEquals(
                case.name,
                case.expectedThreshold,
                mangaHorizontalBandGapThresholdPx(blocks),
            )
        }
    }

    @Test
    fun sortMergedPage_tableDrivenUsesGeometryOnlyAndIsScaleInvariant() {
        data class Box(
            val id: String,
            val left: Int,
            val top: Int,
            val right: Int,
            val bottom: Int,
        )
        data class Case(
            val name: String,
            val boxes: List<Box>,
            val orientation: TextOrientation,
            val expected: List<String>,
        )

        val twoTiers = listOf(
            Box("top-left", 20, 10, 50, 80),
            Box("bottom-right", 120, 140, 150, 210),
            Box("top-right", 120, 10, 150, 80),
            Box("bottom-left", 20, 140, 50, 210),
        )
        val observedPageGeometry = listOf(
            Box("1", 924, 422, 958, 536),
            Box("2", 863, 53, 904, 172),
            Box("3", 849, 463, 882, 628),
            Box("4", 878, 463, 911, 577),
            Box("5", 836, 55, 872, 120),
            Box("6", 824, 465, 853, 651),
            Box("7", 792, 463, 826, 628),
            Box("8", 635, 397, 670, 588),
            Box("9", 605, 395, 639, 536),
            Box("10", 353, 40, 388, 201),
            Box("11", 292, 70, 325, 232),
            Box("12", 266, 72, 296, 282),
            Box("13", 282, 386, 317, 577),
            Box("14", 258, 389, 287, 525),
            Box("15", 223, 386, 262, 551),
            Box("16", 179, 455, 212, 595),
            Box("17", 129, 114, 162, 277),
            Box("18", 148, 453, 184, 696),
            Box("19", 121, 455, 156, 545),
        )
        val observedExpected = listOf(
            "2", "5", "10", "11", "12", "17",
            "1", "4", "3", "6", "7", "8", "9", "13", "14", "15", "16", "18", "19",
        )
        val cases = listOf(
            Case(
                "unknown regions use a full-width whitespace tier before columns",
                twoTiers,
                TextOrientation.VERTICAL_RTL,
                listOf("top-right", "top-left", "bottom-right", "bottom-left"),
            ),
            Case(
                "close vertical columns do not invent a page tier",
                listOf(
                    Box("right-top", 120, 10, 150, 80),
                    Box("left-top", 20, 10, 50, 80),
                    Box("right-next", 120, 90, 150, 160),
                    Box("left-next", 20, 90, 50, 160),
                ),
                TextOrientation.VERTICAL_RTL,
                listOf("right-top", "right-next", "left-top", "left-next"),
            ),
            Case(
                "a spanning region prevents an unsupported horizontal cut",
                listOf(
                    Box("right-bridge", 120, 0, 150, 220),
                    Box("left-top", 20, 10, 50, 80),
                    Box("left-bottom", 20, 140, 50, 210),
                ),
                TextOrientation.VERTICAL_RTL,
                listOf("right-bridge", "left-top", "left-bottom"),
            ),
            Case(
                "captured nineteen-box geometry puts every upper section before lower section",
                observedPageGeometry.reversed(),
                TextOrientation.VERTICAL_RTL,
                observedExpected,
            ),
            Case(
                "same geometry at three times the resolution keeps the same order",
                observedPageGeometry.shuffled(kotlin.random.Random(7)).map { box ->
                    box.copy(
                        left = box.left * 3,
                        top = box.top * 3,
                        right = box.right * 3,
                        bottom = box.bottom * 3,
                    )
                },
                TextOrientation.VERTICAL_RTL,
                observedExpected,
            ),
            Case(
                "horizontal text keeps ordinary line order",
                listOf(
                    Box("line-two", 10, 70, 90, 100),
                    Box("line-one-right", 100, 10, 180, 40),
                    Box("line-one-left", 10, 10, 90, 40),
                ),
                TextOrientation.HORIZONTAL_LTR,
                listOf("line-one-left", "line-one-right", "line-two"),
            ),
        )

        cases.forEach { case ->
            val actual = sortTextBlocksForMergedPage(
                blocks = case.boxes.map { box ->
                    block(
                        text = box.id,
                        left = box.left,
                        top = box.top,
                        right = box.right,
                        bottom = box.bottom,
                        orientation = case.orientation,
                        granularity = TextRegionGranularity.UNKNOWN,
                    )
                },
                orientationHint = case.orientation,
            ).map(TextBlock::text)
            assertEquals(case.name, case.expected, actual)
        }
    }

    private fun block(
        text: String,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        orientation: TextOrientation? = null,
        granularity: TextRegionGranularity = TextRegionGranularity.UNKNOWN,
    ): TextBlock =
        TextBlock(
            text = text,
            boundingBox = Rect().apply {
                this.left = left
                this.top = top
                this.right = right
                this.bottom = bottom
            },
            layoutOrientation = orientation,
            regionGranularity = granularity,
        )
}
