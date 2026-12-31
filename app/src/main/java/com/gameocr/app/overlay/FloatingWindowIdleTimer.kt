package com.gameocr.app.overlay

/** Main-thread idle timer for the translation window. A held touch is still an interaction. */
internal class FloatingWindowIdleTimer(
    private val schedule: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
    onTimeout: () -> Unit,
) {
    private var seconds = 0
    private var visible = false
    private var touching = false
    private val close = Runnable {
        if (visible && !touching && seconds > 0) {
            visible = false
            onTimeout()
        }
    }

    fun setTimeoutSeconds(value: Int) {
        val next = value.coerceAtLeast(0)
        if (seconds == next) return
        seconds = next
        onActivity()
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        if (!visible) touching = false
        onActivity()
    }

    fun setTouching(touching: Boolean) {
        if (!visible || this.touching == touching) return
        this.touching = touching
        onActivity()
    }

    fun onActivity() {
        cancel(close)
        if (visible && !touching && seconds > 0) schedule(close, seconds * 1_000L)
    }
}
