package com.gameocr.app.translate

import com.gameocr.app.billing.TokenUsage
import com.gameocr.app.billing.TokenUsageProviders
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenUsageParsingTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Test
    fun `openai cached tokens come from prompt_tokens_details`() {
        val usage = json.decodeFromString<ChatResponse>(
            """{"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":20,"prompt_tokens_details":{"cached_tokens":64}}}"""
        ).usage!!.toTokenUsage()
        assertEquals(TokenUsage(100, 64, 20), usage)
    }

    @Test
    fun `deepseek cache hits come from prompt_cache_hit_tokens`() {
        val usage = json.decodeFromString<ChatResponse>(
            """{"choices":[],"usage":{"prompt_tokens":100,"completion_tokens":20,"prompt_cache_hit_tokens":30,"prompt_cache_miss_tokens":70}}"""
        ).usage!!.toTokenUsage()
        assertEquals(TokenUsage(100, 30, 20), usage)
    }

    @Test
    fun `final stream chunk carries usage`() {
        val event = parseOpenAiStreamLine(
            """data: {"choices":[],"usage":{"prompt_tokens":5,"completion_tokens":3}}""",
            json,
        ) as OpenAiStreamEvent.Data
        assertEquals(TokenUsage(5, 0, 3), event.usage!!.toTokenUsage())
    }

    @Test
    fun `empty usage is not recorded`() {
        assertNull(ChatUsage().toTokenUsage())
        assertNull(AnthropicUsage().toTokenUsage())
    }

    @Test
    fun `anthropic input adds cache reads and writes`() {
        val start = AnthropicUsage(inputTokens = 10, outputTokens = 1, cacheReadInputTokens = 50, cacheCreationInputTokens = 5)
        val merged = mergeAnthropicUsage(start, AnthropicUsage(outputTokens = 40))
        assertEquals(TokenUsage(inputTokens = 65, cachedInputTokens = 50, outputTokens = 40), merged.toTokenUsage())
    }

    @Test
    fun `stream_options is sent only for streaming requests`() {
        val streaming = json.encodeToString(
            ChatRequest.serializer(),
            ChatRequest(model = "m", messages = emptyList(), stream = true, streamOptions = ChatStreamOptions()),
        )
        val plain = json.encodeToString(ChatRequest.serializer(), ChatRequest(model = "m", messages = emptyList()))
        assertTrue(streaming.contains("\"stream_options\":{\"include_usage\":true}"))
        assertFalse(plain.contains("stream_options"))
    }

    @Test
    fun `stream_options rejection is detected from the error body`() {
        assertTrue(StreamUsageOptionCapability.isRejection(400, """{"error":"Unrecognized request argument supplied: stream_options"}"""))
        assertFalse(StreamUsageOptionCapability.isRejection(500, "stream_options"))
        assertFalse(StreamUsageOptionCapability.isRejection(400, "model not found"))
    }

    @Test
    fun `provider is the api host`() {
        mapOf(
            "https://api.deepseek.com/v1/" to "api.deepseek.com",
            "https://api.anthropic.com/v1/messages" to "api.anthropic.com",
            "https://api.openai.com/v1/" to "api.openai.com",
            "https://open.bigmodel.cn/api/paas/v4/" to "open.bigmodel.cn",
            "https://api.minimax.io/v1/" to "api.minimax.io",
            "http://192.168.1.5:11434/v1" to "192.168.1.5",
        ).forEach { (url, host) ->
            assertEquals(url, host, TokenUsageProviders.fromBaseUrl(url))
        }
    }
}
