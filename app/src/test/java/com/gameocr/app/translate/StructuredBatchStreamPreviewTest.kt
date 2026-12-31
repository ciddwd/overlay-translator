package com.gameocr.app.translate

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class StructuredBatchStreamPreviewTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun previews(expectedIds: Set<Int>, chunks: List<String>): List<Pair<Int, String>> {
        val seen = mutableListOf<Pair<Int, String>>()
        val preview = StructuredBatchStreamPreview(expectedIds, json) { index, text -> seen += index to text }
        chunks.forEach(preview::append)
        return seen
    }

    /** Splits [text] into chunks of [size] characters, cutting through strings and escapes. */
    private fun chunked(text: String, size: Int) = text.chunked(size)

    @Test
    fun append_tableDriven_previewsEachValidItemOnceAsItsObjectCompletes() {
        data class Case(
            val name: String,
            val reply: String,
            val expectedIds: Set<Int>,
            val expected: List<Pair<Int, String>>,
        )
        val cases = listOf(
            Case(
                "normal reply maps id to index",
                """{"translations":[{"id":1,"translation":"Un"},{"id":2,"translation":"Deux"}]}""",
                setOf(1, 2),
                listOf(0 to "Un", 1 to "Deux"),
            ),
            Case(
                "key order and whitespace do not matter",
                "{\n \"translations\" : [ { \"translation\" : \" Trois \" , \"id\" : \"3\" } ]\n}",
                setOf(3),
                listOf(2 to "Trois"),
            ),
            Case(
                "braces, quotes and escapes inside strings",
                """{"translations":[{"id":1,"translation":"a } { \" b \\ c"},{"id":2,"translation":"d"}]}""",
                setOf(1, 2),
                listOf(0 to "a } { \" b \\ c", 1 to "d"),
            ),
            Case(
                "markdown fence around the reply",
                "```json\n{\"translations\":[{\"id\":1,\"translation\":\"x\"}]}\n```",
                setOf(1),
                listOf(0 to "x"),
            ),
            Case(
                "unknown id is not previewed",
                """{"translations":[{"id":9,"translation":"x"},{"id":1,"translation":"y"}]}""",
                setOf(1),
                listOf(0 to "y"),
            ),
            Case(
                "duplicate id is previewed only once and left to the final check",
                """{"translations":[{"id":1,"translation":"first"},{"id":1,"translation":"second"}]}""",
                setOf(1),
                listOf(0 to "first"),
            ),
            Case(
                "blank, non-string and extra-key items are not previewed",
                """{"translations":[{"id":1,"translation":"  "},{"id":2,"translation":5},""" +
                    """{"id":3,"translation":"x","note":"y"},{"id":4,"translation":"ok"}]}""",
                setOf(1, 2, 3, 4),
                listOf(3 to "ok"),
            ),
            Case(
                "truncated reply previews only completed items",
                """{"translations":[{"id":1,"translation":"done"},{"id":2,"translation":"half""",
                setOf(1, 2),
                listOf(0 to "done"),
            ),
            Case("empty reply", "", setOf(1), emptyList()),
        )

        cases.forEach { case ->
            listOf(1, 3, 7, Int.MAX_VALUE).forEach { size ->
                val chunks = if (size == Int.MAX_VALUE) listOf(case.reply) else chunked(case.reply, size)
                assertEquals("${case.name} chunk=$size", case.expected, previews(case.expectedIds, chunks))
            }
        }
    }

    @Test
    fun append_validCompleteReply_previewsExactlyWhatTheFinalParserAccepts() {
        val reply = """{"translations":[{"id":2,"translation":"B"},{"id":1,"translation":"A"},{"id":3,"translation":"C"}]}"""
        val indexes = listOf(0, 1, 2)
        val final = StructuredBatchResponseParser.parse(reply, indexes, json)
        val previewed = previews(indexes.mapTo(linkedSetOf()) { it + 1 }, chunked(reply, 5)).toMap()

        assertEquals(true, final.batchComplete)
        assertEquals(final.translationsByIndex, previewed)
    }
}
