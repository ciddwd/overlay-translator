package com.gameocr.app.shizuku

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal const val SHIZUKU_PERMISSION_TIMEOUT_MS = 10_000L

/** A dismissed permission dialog may never report a result. Always release its listener. */
internal suspend fun awaitShizukuPermissionResult(
    requestCode: Int,
    registerListener: ((Int, Boolean) -> Unit) -> (() -> Unit),
    requestPermission: (Int) -> Unit,
    timeoutMs: Long = SHIZUKU_PERMISSION_TIMEOUT_MS,
): Boolean {
    val result = CompletableDeferred<Boolean>()
    var unregister: (() -> Unit)? = null
    try {
        return withTimeoutOrNull(timeoutMs) {
            currentCoroutineContext().ensureActive()
            unregister = registerListener { code, granted ->
                if (code == requestCode) result.complete(granted)
            }
            currentCoroutineContext().ensureActive()
            requestPermission(requestCode)
            result.await()
        } ?: false
    } finally {
        // Completing a cancelled result is harmless, including callbacks already queued by Binder.
        result.cancel()
        unregister?.invoke()
    }
}
