package com.gameocr.app.glossary

import android.graphics.Rect
import com.gameocr.app.ocr.TextBlock
import com.gameocr.app.ocr.TextRegionGranularity
import org.junit.Assert.assertEquals
import org.junit.Test

class SourcePreservationMatcherTest {
    @Test
    fun exactMatching_tableDriven() {
        val terms = listOf(
            preserve("ドキドキ"),
            preserve("ギュッ", scope = "game.one"),
            preserve("ABC", sourceLang = "en", caseSensitive = true),
            preserve("disabled", sourceLang = "en", enabled = false),
            GlossaryTermEntity(
                sourceLang = "ja",
                targetLang = "zh-CN",
                sourceTerm = "普通",
                targetTerm = "正常",
                category = GlossaryTermCategory.TERM,
            ),
        )
        data class Case(
            val name: String,
            val source: String,
            val sourceLang: String,
            val packageName: String?,
            val expected: Boolean,
        )
        listOf(
            Case("exact", "ドキドキ", "ja", null, true),
            Case("edge punctuation", "「ドキドキ……」", "ja-JP", null, true),
            Case("whitespace", "ド キ　ド キ", "auto", null, true),
            Case("substring is rejected", "胸がドキドキする", "ja", null, false),
            Case("app scope matches", "ギュッ", "ja", "game.one", true),
            Case("app scope rejects other app", "ギュッ", "ja", "game.two", false),
            Case("case-sensitive exact", "ABC", "en", null, true),
            Case("case-sensitive mismatch", "abc", "en", null, false),
            Case("disabled", "disabled", "en", null, false),
            Case("normal glossary never preserves", "普通", "ja", null, false),
            Case("wrong language", "ドキドキ", "en", null, false),
        ).forEach { case ->
            val actual = SourcePreservationMatcher.preservedIndexes(
                sources = listOf(case.source),
                sourceLang = case.sourceLang,
                packageName = case.packageName,
                terms = terms,
            )
            assertEquals(case.name, case.expected, 0 in actual)
        }
    }

    @Test
    fun multipleBlocks_keepOriginalIndexesWithoutMerging() {
        assertEquals(
            setOf(0, 2),
            SourcePreservationMatcher.preservedIndexes(
                sources = listOf("ドキドキ", "普通の台詞", "「ドキドキ」"),
                sourceLang = "ja",
                packageName = null,
                terms = listOf(preserve("ドキドキ")),
            ),
        )
    }

    @Test
    fun masterGate_tableDriven_bypassesWithoutChangingEntryStates() {
        data class Case(
            val name: String,
            val preservationEnabled: Boolean,
            val expected: Set<Int>,
        )

        val terms = listOf(
            preserve("ドキドキ", enabled = true),
            preserve("ザーザー", enabled = false),
        )
        listOf(
            Case("default enabled", true, setOf(0)),
            Case("all disabled", false, emptySet()),
            Case("enabled again restores individual states", true, setOf(0)),
        ).forEach { case ->
            assertEquals(
                case.name,
                case.expected,
                SourcePreservationMatcher.preservedIndexes(
                    sources = listOf("ドキドキ", "ザーザー"),
                    sourceLang = "ja",
                    packageName = null,
                    terms = terms,
                    preservationEnabled = case.preservationEnabled,
                ),
            )
        }

        assertEquals("master gate never mutates entries", listOf(true, false), terms.map { it.enabled })
    }

    @Test
    fun freeTextSkip_keepsOnlyTextOutsideBubbles_tableDriven() {
        val blocks = listOf(
            TextBlock("ドドド", Rect(0, 0, 10, 10), regionGranularity = TextRegionGranularity.FREE_TEXT),
            TextBlock("行くぞ", Rect(0, 20, 10, 30), regionGranularity = TextRegionGranularity.BUBBLE),
            TextBlock("Line", Rect(0, 40, 10, 50), regionGranularity = TextRegionGranularity.LINE),
            TextBlock("看板", Rect(0, 60, 10, 70), regionGranularity = TextRegionGranularity.FREE_TEXT),
        )
        data class Case(val name: String, val enabled: Boolean, val expected: Set<Int>)
        listOf(
            Case("off translates everything", false, emptySet()),
            Case("on keeps free text as-is", true, setOf(0, 3)),
        ).forEach { case ->
            assertEquals(case.name, case.expected, SourcePreservationMatcher.freeTextIndexes(blocks, case.enabled))
        }

        val plan = sourcePreservationPlan(blocks, setOf(0, 3) + setOf(2))
        assertEquals("retained indexes stay aligned", listOf(1), plan.retainedIndexes)
        assertEquals("retained blocks", listOf("行くぞ"), plan.retainedBlocks.map(TextBlock::text))
        assertEquals("free text and glossary matches merge", setOf(0, 2, 3), plan.preservedIndexes)
    }

    private fun preserve(
        source: String,
        scope: String = "",
        sourceLang: String = "ja",
        caseSensitive: Boolean = false,
        enabled: Boolean = true,
    ) = GlossaryTermEntity(
        scopePackage = scope,
        sourceLang = sourceLang,
        targetLang = "*",
        sourceTerm = source,
        targetTerm = source,
        category = GlossaryTermCategory.PRESERVE_SOURCE,
        caseSensitive = caseSensitive,
        enabled = enabled,
    )
}
