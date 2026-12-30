package com.gameocr.app.translate

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationFailureDetailsTest {
    @Test
    fun httpFailuresKeepTheActualStatusAndReasonWithoutCredentials() {
        data class Case(val status: Int, val body: String, val phrase: String, val reason: String)
        listOf(
            Case(401, """{"error":{"message":"Invalid key test-secret"}}""", "", "Invalid key ***"),
            Case(429, """{"error":{"code":"rate_limit_exceeded"}}""", "", "rate_limit_exceeded"),
            Case(403, "Denied Bearer private-token", "", "Denied Bearer ***"),
            Case(502, "<html>proxy error</html>", "Bad Gateway", "Bad Gateway"),
            Case(503, "", "", "Request rejected"),
        ).forEach { case ->
            val detail = openAiHttpFailureDetail(case.status, case.body, case.phrase, "test-secret", Json)
            assertEquals("HTTP ${case.status}: ${case.reason}", detail)
            assertFalse(detail.contains("test-secret"))
        }
    }

    @Test
    fun successfulHttpResponseCanStillFailTheStructuredBatchContract() {
        val items = (1..6).joinToString(",") { """{"id":$it,"translation":"ok"}""" }
        val incomplete = StructuredBatchResponseParser.parse("""{"translations":[$items]}""", (0..7).toList(), Json)
        val invalid = StructuredBatchResponseParser.parse("plain output", listOf(0), Json)
        assertEquals(0, incomplete.translationsByIndex.size)
        assertEquals(
            "HTTP 200: Invalid structured translation batch (valid items 6/8, duplicate IDs 0, unknown IDs 0)",
            structuredBatchFailureDetail(200, 8, incomplete),
        )
        assertEquals(
            "HTTP 201: Response did not contain a valid structured translation payload",
            structuredBatchFailureDetail(201, 1, invalid),
        )
        val timeout = translationFailureDetail(java.net.SocketTimeoutException("Read timed out"))
        assertTrue(timeout.contains("Read timed out"))
        assertFalse(timeout.contains("HTTP"))
    }
}
