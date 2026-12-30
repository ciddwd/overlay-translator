package com.gameocr.app.translate

import com.gameocr.app.network.DebugHttpLogSanitizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val bearerToken = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
private val apiToken = Regex("""(?i)\bsk-[A-Za-z0-9_-]+""")
private val whitespace = Regex("""\s+""")

internal fun translationFailureDetail(error: Throwable, vararg secrets: String): String {
    val message = error.message?.takeIf(String::isNotBlank)
    val detail = when {
        message == null -> error.javaClass.simpleName
        message.startsWith("HTTP ") -> message
        else -> "${error.javaClass.simpleName}: $message"
    }
    return safeTranslationFailureDetail(detail, *secrets)
}

internal fun safeTranslationFailureDetail(detail: String, vararg secrets: String): String {
    val withoutKnownSecrets = secrets.filter(String::isNotBlank).distinct()
        .sortedByDescending(String::length)
        .fold(detail) { text, secret -> text.replace(secret, "***") }
    return DebugHttpLogSanitizer.payload(withoutKnownSecrets)
        .replace(bearerToken, "Bearer ***")
        .replace(apiToken, "***")
        .replace(whitespace, " ")
        .trim()
        .take(350)
}

internal fun openAiHttpFailureDetail(
    status: Int,
    body: String,
    reasonPhrase: String,
    apiKey: String,
    json: Json,
): String {
    val raw = body.trim()
    val obj = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
    val error = obj?.get("error")
    val reason = when (error) {
        is JsonObject -> (error["message"] as? JsonPrimitive)?.content
            ?: (error["code"] as? JsonPrimitive)?.content
        is JsonPrimitive -> error.content
        else -> (obj?.get("message") as? JsonPrimitive)?.content
    }?.takeIf(String::isNotBlank)
        ?: raw.takeIf { it.isNotEmpty() && it.first() !in "<[{" }
        ?: reasonPhrase.takeIf(String::isNotBlank)
        ?: "Request rejected"
    return "HTTP $status: ${safeTranslationFailureDetail(reason, apiKey)}"
}

internal fun structuredBatchFailureDetail(
    status: Int,
    expectedCount: Int,
    parsed: StructuredBatchParseResult,
): String {
    val reason = if (!parsed.structuredPayloadFound) {
        "Response did not contain a valid structured translation payload"
    } else {
        "Invalid structured translation batch (valid items ${parsed.candidateCount}/$expectedCount, " +
            "duplicate IDs ${parsed.duplicateIds.size}, unknown IDs ${parsed.unknownIds.size})"
    }
    return "HTTP $status: $reason"
}
