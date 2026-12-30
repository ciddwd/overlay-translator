package com.gameocr.app.billing

import java.net.URI

/** Extracts the API host stored with each billing record. */
object TokenUsageProviders {
    fun fromBaseUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim()
        val host = runCatching { URI(trimmed).host }.getOrNull()
            ?: runCatching { URI("https://$trimmed").host }.getOrNull()
        return host?.lowercase()?.removePrefix("www.").orEmpty().ifEmpty { trimmed.take(64) }
    }
}
