package com.gameocr.app.ocr

import com.gameocr.app.ocr.BubbleClusterer.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTextBackgroundRepairerTest {
    @Test fun recognizedBubbleRecoversWideHaloWhileTexturedPathKeepsItsExistingPolicy() {
        val width=100;val height=90;val background=0xffeaf6ff.toInt()
        val box=IntRect(20,15,75,70)
        val source=IntArray(width*height) { background }
        for(y in 26..55)for(x in 29..49)source[y*width+x]=-1
        for(y in 31..50)for(x in 34..44)source[y*width+x]=0xff111111.toInt()
        for(y in 0 until height)source[y*width+74]=0xff111111.toInt()
        val before=source.copyOf()
        val core=BooleanArray(source.size) { it%width in box.left until box.right && it/width in box.top until box.bottom }
        val mask=TextPixelMaskBuilder.BlockMask(0,IntRect(0,0,width,height),core,core.count { it },
            recognizedBoxPixels=core,recognizedSourceBoxes=listOf(box))
        val bubble=LocalTextBackgroundRepairer.repair(width,height,source,listOf(mask)).blocks.single()
        assertEquals(background,requireNotNull(bubble.patchPixels)[26*width+29])
        for(y in 0 until height)assertEquals("frame",0,requireNotNull(bubble.patchPixels)[y*width+74])
        val textured=LocalTextBackgroundRepairer.repair(width,height,source,listOf(mask),texturedBlockIndices=setOf(0)).blocks.single()
        assertEquals("the new halo policy must not change free-text repair",0,requireNotNull(textured.patchPixels)[26*width+29])
        assertTrue(before.contentEquals(source))
    }

    @Test
    fun repair_coloredOutlinedTextRemovesEveryStrokeWithoutFloodingTheOutside_tableDriven() {
        for (background in listOf(0xffe7f4fd.toInt(), 0xfffde9e7.toInt()))
            for (scale in listOf(1, 2)) for (transpose in listOf(false, true)) {
                val size = 96 * scale
                fun inside(i: Int, l: Int, t: Int, r: Int, b: Int): Boolean {
                    val x = if (transpose) i / size else i % size
                    val y = if (transpose) i % size else i / size
                    return x in l * scale until r * scale && y in t * scale until b * scale
                }
                val semantic = BooleanArray(size * size) { inside(it, 25, 8, 88, 88) }
                // The expanded OCR support extends outside the text extent and the balloon.
                // Those pixels do not participate in the foreground component audit.
                val support = BooleanArray(semantic.size) { inside(it, 6, 8, 88, 88) }
                val core = BooleanArray(semantic.size) { inside(it, 36, 29, 42, 57) }
                val glyph = BooleanArray(core.size) { inside(it, 35, 28, 43, 58) }
                val outline = BooleanArray(core.size) { inside(it, 32, 25, 46, 61) && !glyph[it] }
                val outside = BooleanArray(core.size) { inside(it, 0, 0, 20, 96) }
                val source = IntArray(core.size) { when {
                    outside[it] -> gray(255)
                    glyph[it] -> gray(15)
                    outline[it] -> gray(253)
                    else -> background
                } }
                val before = source.copyOf()
                val block = LocalTextBackgroundRepairer.repair(size, size, source, listOf(
                    TextPixelMaskBuilder.BlockMask(0, IntRect(0, 0, size, size), core,
                        core.count { it }, core, support, semantic),
                )).blocks.single()
                assertTrue(block.displayable)
                val patch = requireNotNull(block.patchPixels)
                for (i in source.indices) {
                    if (outside[i]) assertEquals("outside pixel=$i", 0, patch[i])
                    if (glyph[i] || outline[i]) assertEquals("glyph/outline pixel=$i", background, patch[i])
                }
                assertTrue("source is immutable", before.contentEquals(source))
                assertEquals(0, block.residualPixels)
            }
    }

    @Test
    fun repair_tableDriven_erasesDisconnectedInkInExpandedTextExtent() {
        for (darkText in listOf(false, true)) {
            val bg = gray(if (darkText) 248 else 18)
            val ink = gray(if (darkText) 8 else 245)
            val erase = centeredMask()
            val support = BooleanArray(SIZE).apply { fill(this, IntRect(11, 11, 22, 22)) }
            val semantic = BooleanArray(SIZE).apply { fill(this, IntRect(3, 3, 29, 29)) }
            val source = IntArray(SIZE) { bg }.apply {
                erase.indices.filter { erase[it] }.forEach { this[it] = ink }
                // Completely disconnected from every DBNet pixel.
                for (y in 6..9) for (x in 25..26) this[y * WIDTH + x] = ink
                // A nearby balloon border prevents blanket rectangle completion.
                for (i in 2..29) {
                    this[2 * WIDTH + i] = ink
                    this[29 * WIDTH + i] = ink
                    this[i * WIDTH + 2] = ink
                    this[i * WIDTH + 29] = ink
                }
            }
            val block = LocalTextBackgroundRepairer.repair(WIDTH, HEIGHT, source, listOf(
                blockMask(erase, erase, support, semantic),
            )).blocks.single()
            assertTrue(block.displayable)
            assertFalse("border blocks blanket fill", block.completion.reliable)
            assertTrue("detached ink recovered from image", block.regionForegroundAddedPixels >= 8)
            assertTrue("detached ink is planned before repair", block.firstPassAddedPixels >= 8)
            assertFalse("verified flat foreground no longer needs a second repair", block.residualRepairAttempted)
            assertEquals(0, block.residualPixels)
            for (y in 6..9) for (x in 25..26) {
                assertEquals(bg, requireNotNull(block.patchPixels)[y * WIDTH + x])
            }
            assertEquals(block.requiredErasePixels, block.repairedRequiredErasePixels)
            assertEquals("balloon border preserved", 0, requireNotNull(block.patchPixels)[2 * WIDTH + 10])
        }
    }

    @Test
    fun repair_tableDriven_completeGlyphPatchDoesNotHaveToPaintBackgroundGaps() {
        for (lightText in listOf(false, true)) {
            val glyphs = centeredMask()
            val semantic = BooleanArray(SIZE).apply { fill(this, IntRect(5, 5, 28, 28)) }
            val source = IntArray(SIZE) { index ->
                gray(if ((index % WIDTH + index / WIDTH) % 2 == 0) 40 else 215)
            }.apply {
                glyphs.indices.filter { glyphs[it] }.forEach { this[it] = gray(if (lightText) 250 else 5) }
            }
            val result = LocalTextBackgroundRepairer.repair(
                WIDTH, HEIGHT, source, listOf(blockMask(glyphs, glyphs, glyphs, semantic)),
            ).blocks.single()
            assertEquals(0, result.residualPixels)
            assertTrue("glyphs repaired; unpainted background is not missing ink", result.displayable)
            assertEquals("distant artwork remains untouched", 0, requireNotNull(result.patchPixels)[5 * WIDTH + 5])
        }
    }


    @Test
    fun repairTiming_tableDriven_accountsForEveryPipelineShape() {
        data class Case(
            val name: String,
            val masks: List<TextPixelMaskBuilder.BlockMask>,
            val recognizedAttempts: Int = 0,
        )

        val erase = centeredMask()
        val cases = listOf(
            Case("no text masks", emptyList()),
            Case("single text mask", listOf(blockMask(erase))),
            Case("multiple text masks", listOf(blockMask(erase), blockMask(erase))),
            Case("recognized and fallback masks", listOf(
                blockMask(erase).copy(
                    recognizedBoxPixels = erase,
                    recognizedSourceBoxes = listOf(IntRect(5, 5, 28, 28)),
                ),
                blockMask(erase),
            ), recognizedAttempts = 1),
        )

        cases.forEach { case ->
            val source = IntArray(SIZE) { gray(248) }.apply {
                erase.indices.filter { erase[it] }.forEach { this[it] = gray(8) }
            }
            val result = LocalTextBackgroundRepairer.repair(
                imageWidth = WIDTH,
                imageHeight = HEIGHT,
                sourceArgb = source,
                masks = case.masks,
            )
            val timing = result.timing

            assertEquals(case.name, case.masks.size, result.blocks.size)
            assertTrue(case.name, timing.totalUs >= 0L)
            assertTrue(case.name, timing.measuredStageUs >= 0L)
            assertTrue(case.name, timing.otherUs >= 0L)
            assertEquals(case.name, timing.totalUs, timing.measuredStageUs + timing.otherUs)
            assertEquals(case.name, case.recognizedAttempts, timing.recognizedBoxesAttempts)
            assertTrue(case.name, timing.recognizedBoxesAccepted in 0..case.recognizedAttempts)
            assertTrue(case.name, timing.toLogString().contains("supportMasks="))
            assertTrue(case.name, timing.toLogString().startsWith("total="))
        }
    }

    @Test
    fun repair_tableDriven_createsGlyphOnlyPatchesForFlatBackgrounds() {
        data class Case(val name: String, val background: Int, val foreground: Int)
        val cases = listOf(
            Case("light bubble", argb(255, 248, 248, 248), argb(255, 8, 8, 8)),
            Case("dark bubble", argb(255, 24, 24, 27), argb(255, 244, 244, 245)),
            Case("colored bubble", argb(255, 186, 230, 253), argb(255, 30, 64, 175)),
        )

        cases.forEach { case ->
            val erase = centeredMask()
            val source = IntArray(SIZE) { case.background }
            erase.indices.filter { erase[it] }.forEach { source[it] = case.foreground }
            val result = LocalTextBackgroundRepairer.repair(
                imageWidth = WIDTH,
                imageHeight = HEIGHT,
                sourceArgb = source,
                masks = listOf(blockMask(erase)),
            )

            val block = result.blocks.single()
            val patch = requireNotNull(block.patchPixels)
            assertTrue(case.name, block.fullyRepaired)
            assertEquals(case.name, 1, block.acceptedComponentCount)
            patch.indices.forEach { index ->
                when {
                    block.coverage.repairMask[index] -> {
                        assertEquals("${case.name}: solid coverage is opaque", 255, patch[index] ushr 24)
                        assertEquals(
                            "${case.name}: hard coverage uses repaired background",
                            case.background and 0x00ffffff,
                            patch[index] and 0x00ffffff,
                        )
                    }
                    else -> assertEquals("${case.name}: pixels outside repair stay transparent", 0, patch[index])
                }
            }
        }
    }

    @Test
    fun repair_tableDriven_flatBackgroundCompletesOcrSupportWithoutAffectingComplexBackgrounds() {
        data class Case(
            val name: String,
            val source: IntArray,
            val foreground: Int,
            val expectedSupportCompletion: Boolean,
        )
        val flatBackground = gray(248)
        val flatSource = IntArray(SIZE) { flatBackground }
        val complexSource = IntArray(SIZE) { index ->
            val x = index % WIDTH
            val y = index / WIDTH
            gray(if ((x + y) % 2 == 0) 42 else 214)
        }
        listOf(
            Case("light speech bubble", flatSource, gray(8), true),
            Case("busy illustration", complexSource, gray(8), false),
        ).forEach { case ->
            val erase = centeredMask()
            val support = BooleanArray(SIZE).apply { fill(this, IntRect(8, 8, 25, 25)) }
            erase.indices.filter { erase[it] }.forEach { case.source[it] = case.foreground }
            val detachedCorner = 8 * WIDTH + 8
            case.source[detachedCorner] = case.foreground

            val block = LocalTextBackgroundRepairer.repair(
                imageWidth = WIDTH,
                imageHeight = HEIGHT,
                sourceArgb = case.source,
                masks = listOf(blockMask(erase, erase, support)),
            ).blocks.single()
            val patch = requireNotNull(block.patchPixels)

            assertEquals(
                case.name,
                case.expectedSupportCompletion,
                patch[detachedCorner] != 0,
            )
            if (case.expectedSupportCompletion) {
                assertEquals(case.name, flatBackground, patch[detachedCorner])
            }
        }
    }

    @Test
    fun repair_tableDriven_flatCompletionIsOptionalButEraseCoverageIsRequired() {
        data class Case(
            val name: String,
            val source: IntArray,
            val expectedFlatCompletion: Boolean,
        )
        val erase = centeredMask()
        val support = BooleanArray(SIZE).apply { fill(this, IntRect(10, 10, 23, 23)) }
        val semantic = BooleanArray(SIZE).apply { fill(this, IntRect(6, 6, 27, 27)) }
        val flat = IntArray(SIZE) { gray(248) }.apply {
            erase.indices.filter { erase[it] }.forEach { this[it] = gray(8) }
        }
        val complex = IntArray(SIZE) { index ->
            val x = index % WIDTH
            val y = index / WIDTH
            gray(if ((x + y) % 2 == 0) 24 else 230)
        }.apply {
            erase.indices.filter { erase[it] }.forEach { this[it] = gray(8) }
        }

        listOf(
            Case("flat bubble publishes verified semantic completion", flat, true),
            Case("complex artwork keeps unmasked background intact", complex, false),
        ).forEach { case ->
            val block = LocalTextBackgroundRepairer.repair(
                imageWidth = WIDTH,
                imageHeight = HEIGHT,
                sourceArgb = case.source,
                masks = listOf(blockMask(erase, erase, support, semantic)),
            ).blocks.single()

            assertTrue(case.name, block.displayable)
            assertEquals(case.name, block.requiredErasePixels, block.repairedRequiredErasePixels)
            if (case.expectedFlatCompletion) {
                assertTrue(case.name, block.completion.reliable)
                assertTrue(case.name, block.repairedSemanticPixels >= semantic.count { it } * 0.98f)
                assertTrue(
                    case.name,
                    requireNotNull(block.patchPixels)[6 * WIDTH + 6] != 0,
                )
            } else {
                assertFalse(case.name, block.completion.reliable)
                assertEquals(case.name, 0, requireNotNull(block.patchPixels)[6 * WIDTH + 6])
            }
        }
    }

    @Test
    fun repair_tableDriven_neverMarksAnIncompleteGlyphPatchDisplayable() {
        val erase = centeredMask()
        val source = IntArray(SIZE) { gray(248) }.apply {
            erase.indices.filter { erase[it] }.forEach { this[it] = gray(8) }
        }
        val complete = LocalTextBackgroundRepairer.repair(
            WIDTH, HEIGHT, source, listOf(blockMask(erase)),
        ).blocks.single()
        assertTrue(complete.displayable)
        listOf(
            "residual ink" to complete.copy(residualPixels = 1),
            "missing target pixel" to complete.copy(repairedRequiredErasePixels = complete.requiredErasePixels - 1),
            "component rejected" to complete.copy(acceptedComponentCount = 0),
            "no patch" to complete.copy(patchPixels = null),
        ).forEach { (name, partial) ->
            assertFalse(name, partial.displayable)
            assertFalse(name, partial.fullyRepaired)
        }
    }

    @Test
    fun repair_tableDriven_coverageFirstRepairsComplexBackgroundsWithoutMutatingInput() {
        data class Case(
            val name: String,
            val foreground: Int,
            val expectedLightBackground: Boolean,
        )
        val cases = listOf(
            Case(
                name = "dark text excludes black line-art samples",
                foreground = argb(255, 8, 8, 8),
                expectedLightBackground = true,
            ),
            Case(
                name = "light text excludes white highlight samples",
                foreground = argb(255, 248, 248, 248),
                expectedLightBackground = false,
            ),
        )
        val erase = centeredMask()
        val core = BooleanArray(SIZE).apply {
            fill(this, IntRect(15, 15, 18, 18))
        }

        cases.forEach { case ->
            val source = IntArray(SIZE) { index ->
                val x = index % WIDTH
                val y = index / WIDTH
                if ((x + y) % 2 == 0) argb(255, 12, 12, 12) else argb(255, 242, 242, 242)
            }
            core.indices.filter { core[it] }.forEach { source[it] = case.foreground }
            val before = source.copyOf()
            val result = LocalTextBackgroundRepairer.repair(
                imageWidth = WIDTH,
                imageHeight = HEIGHT,
                sourceArgb = source,
                masks = listOf(blockMask(erase, core)),
            )

            val block = result.blocks.single()
            assertTrue(case.name, block.fullyRepaired)
            val patch = requireNotNull(block.patchPixels)
            erase.indices.filter { erase[it] }.forEach { index ->
                assertTrue("${case.name}: every glyph pixel is painted", patch[index] != 0)
            }
            block.coverage.repairMask.indices.filter { block.coverage.repairMask[it] }.forEach { index ->
                assertEquals("${case.name}: coverage-first area stays opaque", 255, patch[index] ushr 24)
            }
            block.coverage.repairMask.indices.filterNot { block.coverage.repairMask[it] }.forEach { index ->
                assertEquals("${case.name}: pixels outside repair stay transparent", 0, patch[index])
            }
            assertTrue("${case.name}: no partial alpha", patch.none { color -> color ushr 24 in 1..254 })
            core.indices.filter { core[it] }.forEach { index ->
                val luminance = patch[index] and 0xff
                if (case.expectedLightBackground) {
                    assertTrue("${case.name}: dark ink is not painted back", luminance >= 200)
                } else {
                    assertTrue("${case.name}: light ink is not painted back", luminance <= 48)
                }
            }
            assertTrue("${case.name}: source is immutable", before.contentEquals(source))
            assertTrue(case.name, LocalTextBackgroundRepairer.rejectionDiagnostics(result).isEmpty())
        }
    }

    @Test
    fun repair_complexAndFlatComponents_publishesEveryGlyphPixel() {
        val white = argb(255, 250, 250, 250)
        val source = IntArray(SIZE) { index ->
            val x = index % WIDTH
            val y = index / WIDTH
            if (x < WIDTH / 2) white else if ((x + y) % 2 == 0) {
                argb(255, 10, 10, 10)
            } else {
                argb(255, 245, 245, 245)
            }
        }
        val erase = BooleanArray(SIZE)
        fill(erase, IntRect(6, 14, 10, 18))
        fill(erase, IntRect(22, 14, 26, 18))
        erase.indices.filter { erase[it] }.forEach {
            source[it] = argb(255, 8, 8, 8)
        }

        val block = LocalTextBackgroundRepairer.repair(
            imageWidth = WIDTH,
            imageHeight = HEIGHT,
            sourceArgb = source,
            masks = listOf(blockMask(erase)),
        ).blocks.single()

        assertEquals(block.componentCount, block.acceptedComponentCount)
        assertTrue(block.fullyRepaired)
        assertTrue(block.publishable)
        val patch = requireNotNull(block.patchPixels)
        assertTrue("accepted flat component is published", patch[16 * WIDTH + 8] != 0)
        assertTrue("complex component is also published", patch[16 * WIDTH + 24] != 0)
        assertTrue("dark glyph is not restored on complex light background", patch[16 * WIDTH + 24] and 0xff >= 200)
        assertTrue(
            LocalTextBackgroundRepairer.rejectionDiagnostics(
                LocalTextBackgroundRepairer.Result(listOf(block)),
            ).isEmpty(),
        )
    }

    @Test
    fun repair_tableDriven_repairsRelatedResidualPixelsInSecondPass() {
        data class Case(
            val name: String,
            val background: Int,
            val foreground: Int,
            val missedInsideSupport: Boolean,
            val expectedSecondPass: Boolean,
        )
        listOf(
            Case("dark corner on light bubble", gray(248), gray(8), true, false),
            Case("light corner on dark panel", gray(18), gray(245), true, false),
            Case("foreground outside OCR support", gray(248), gray(8), false, false),
        ).forEach { case ->
            val erase = centeredMask()
            val support = BooleanArray(SIZE).apply { fill(this, IntRect(8, 8, 25, 25)) }
            val source = IntArray(SIZE) { case.background }
            erase.indices.filter { erase[it] }.forEach { source[it] = case.foreground }
            val missedX = if (case.missedInsideSupport) 22 else 27
            source[16 * WIDTH + missedX] = case.foreground

            val block = LocalTextBackgroundRepairer.repair(
                imageWidth = WIDTH,
                imageHeight = HEIGHT,
                sourceArgb = source,
                masks = listOf(blockMask(erase, erase, support)),
            ).blocks.single()

            assertEquals(case.name, case.expectedSecondPass, block.residualRepairAttempted)
            assertEquals(case.name, 0, block.residualPixels)
            assertTrue(case.name, block.fullyRepaired)
            assertEquals(
                case.name,
                case.missedInsideSupport,
                requireNotNull(block.patchPixels)[16 * WIDTH + missedX] != 0,
            )
            assertTrue("${case.name}: diagnostics do not suppress a valid patch", block.publishable)
        }
    }

    @Test
    fun repair_glyphTouchingPanelFrame_isErasedWithoutRemovingTheFrame_tableDriven() {
        for (dark in listOf(false,true)) for (scale in listOf(1,2)) for (transpose in listOf(false,true)) {
            val width = (if (transpose) 112 else 80) * scale
            val height = (if (transpose) 80 else 112) * scale
            fun x(i: Int) = (if (transpose) i / width else i % width) / scale
            fun y(i: Int) = (if (transpose) i % width else i / width) / scale
            val bg = if (dark) gray(20) else gray(250)
            val ink = if (dark) gray(246) else gray(8)
            val semantic = BooleanArray(width * height) { x(it) in 8..71 && y(it) in 8..103 }
            val frame = BooleanArray(semantic.size) { x(it) in 11..13 }
            val joinedGlyph = BooleanArray(semantic.size) { x(it) in 14..25 && y(it) in 32..41 }
            val known = BooleanArray(semantic.size) { x(it) in 44..48 && y(it) in 55..66 }
            val core = BooleanArray(semantic.size) { known[it] || joinedGlyph[it] || (frame[it] && y(it) in 25..45) }
            val source = IntArray(semantic.size) { if (frame[it] || joinedGlyph[it] || known[it]) ink else bg }
            val before = source.copyOf()
            val pixels = BinarySquareDilation.dilate(core,width,height,2*scale)
            val repair = LocalTextBackgroundRepairer.repair(width,height,source,listOf(
                TextPixelMaskBuilder.BlockMask(0,IntRect(0,0,width,height),pixels,core.count { it },core,semantic,semantic)),scale.toFloat()).blocks.single()
            assertTrue("dark=$dark scale=$scale transposed=$transpose", repair.displayable)
            assertTrue(repair.regionAuditBorderPixels > 0)
            val patch = requireNotNull(repair.patchPixels)
            for (i in source.indices) {
                if (frame[i]) assertEquals("frame=$i",0,patch[i])
                if (x(i) in 18..25 && y(i) in 33..40) assertEquals("joined glyph=$i",bg,patch[i])
            }
            assertTrue(before.contentEquals(source))
        }
    }

    @Test
    fun repair_onlyArtworkWasDetected_recoversTheRecognizedParagraphWithoutPaintingTheArtwork_tableDriven() {
        for (dark in listOf(false, true)) for (scale in listOf(1, 2)) {
            val width = 72 * scale; val height = 96 * scale
            val bg = if (dark) gray(20) else gray(250)
            val ink = if (dark) gray(246) else gray(8)
            val semantic = BooleanArray(width * height) {
                it % width in 8 * scale until 64 * scale && it / width in 8 * scale until 88 * scale
            }
            val core = BooleanArray(semantic.size) {
                it % width in 60 * scale until 63 * scale && it / width in 35 * scale until 45 * scale
            }
            val art = BooleanArray(semantic.size) {
                it % width >= 59 * scale && it / width in 30 * scale until 52 * scale
            }
            val glyphs = BooleanArray(semantic.size) {
                (it % width / scale in 18..21 || it % width / scale in 43..46) &&
                    it / width / scale in 15..74 && it / width / scale % 15 < 10
            }
            val source = IntArray(semantic.size) {
                when { art[it] -> 0xff6080b0.toInt(); glyphs[it] -> ink; else -> bg }
            }
            val before = source.copyOf()
            val pixels = BinarySquareDilation.dilate(core, width, height, 2 * scale)
            val result = LocalTextBackgroundRepairer.repair(width,height,source,listOf(
                TextPixelMaskBuilder.BlockMask(0,IntRect(0,0,width,height),pixels,
                    core.count { it },core,semantic,semantic)),scale.toFloat()).blocks.single()
            assertTrue(result.displayable)
            assertEquals(ink, result.regionAuditInkColor)
            assertEquals(0, result.residualPixels)
            val patch = requireNotNull(result.patchPixels)
            for (i in source.indices) {
                if (glyphs[i]) assertEquals("glyph=$i dark=$dark scale=$scale", bg, patch[i])
                if (art[i]) assertEquals("art=$i dark=$dark scale=$scale", 0, patch[i])
                if (patch[i] != 0 && !glyphs[i]) assertEquals("no artifact halo=$i", source[i], patch[i])
            }
            assertTrue(before.contentEquals(source))
        }
    }

    @Test
    fun repair_aContaminatedComponentDoesNotSuppressDetachedGlyphsAcrossTheTextRegion() {
        val size = 96
        val known = BooleanArray(size * size) { it % size in 20..24 && it / size in 25..45 }
        val missing = BooleanArray(known.size) { it % size in 68..72 && it / size in 28..48 }
        val semantic = BooleanArray(known.size) { it % size in 12..84 && it / size in 8..82 }
        val source = IntArray(known.size) { if (known[it] || missing[it]) gray(8) else gray(250) }
        val planned = TextRepairSolidCoverage.plan(size, size, known, known, 1f)
        val edgeY = planned.repairMask.indices.filter { planned.repairMask[it] }.minOf { it / size } - 1
        for (x in 0..25) source[edgeY * size + x] = 0xff80a040.toInt()
        val result = LocalTextBackgroundRepairer.repair(size, size, source, listOf(
            TextPixelMaskBuilder.BlockMask(0, IntRect(0, 0, size, size), known,
                known.count { it }, known, semantic, semantic),
        )).blocks.single()
        assertEquals(TextInitialForegroundPolicy.Reason.BACKGROUND_NOT_FLAT, result.firstPassReason)
        assertTrue(result.regionAuditAddedPixels >= missing.count { it })
        assertTrue(result.displayable)
        val patch = requireNotNull(result.patchPixels)
        for (i in missing.indices) if (missing[i]) assertEquals("detached glyph pixel=$i", gray(250), patch[i])
        assertEquals("the crossing colored edge stays untouched", 0, patch[edgeY * size + 22])
        assertEquals(0, result.residualPixels)
    }

    @Test
    fun repair_displayableSelectedPixelsDoNotMeanTheWholeTextRegionWasVerified() {
        val semantic = BooleanArray(SIZE) { it % WIDTH in 3..28 && it / WIDTH in 3..28 }
        val known = centeredMask()
        val source = IntArray(SIZE) { if (known[it]) gray(8) else gray(250) }
        for (y in 5..7) for (x in 23..25) source[y * WIDTH + x] = 0xffe02020.toInt()
        val result = LocalTextBackgroundRepairer.repair(WIDTH, HEIGHT, source,
            listOf(blockMask(known, known, known, semantic))).blocks.single()
        assertTrue(result.displayable)
        assertEquals(0, result.residualPixels)
        assertEquals(TextRegionInkAudit.Reason.PARTIAL, result.regionAuditReason)
        assertFalse("unknown ink cannot be reported fully erased", result.fullyRepaired)
        assertEquals(0, requireNotNull(result.patchPixels)[6 * WIDTH + 24])
    }

    private fun blockMask(
        mask: BooleanArray,
        core: BooleanArray = mask,
        support: BooleanArray = mask,
        semantic: BooleanArray = support,
    ) = TextPixelMaskBuilder.BlockMask(
        blockIndex = 0,
        bounds = IntRect(0, 0, WIDTH, HEIGHT),
        pixels = mask,
        corePixels = core,
        selectedCorePixels = core.count { it },
        supportPixels = support,
        semanticPixels = semantic,
    )

    private fun centeredMask() = BooleanArray(SIZE).apply {
        fill(this, IntRect(13, 13, 20, 20))
    }

    private fun fill(mask: BooleanArray, bounds: IntRect) {
        for (y in bounds.top until bounds.bottom) {
            for (x in bounds.left until bounds.right) mask[y * WIDTH + x] = true
        }
    }

    private fun argb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        (alpha shl 24) or (red shl 16) or (green shl 8) or blue

    private fun gray(value: Int): Int = argb(255, value, value, value)

    private companion object {
        const val WIDTH = 32
        const val HEIGHT = 32
        const val SIZE = WIDTH * HEIGHT
    }
}
