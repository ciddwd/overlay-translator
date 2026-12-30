package com.gameocr.app.translate

object InputTranslationAppPolicy {
    const val WECHAT = "com.tencent.mm"

    fun isBlocked(packageName: String?, sdk: Int): Boolean = packageName == WECHAT && sdk < 33

    // The foreground estimate can lag the window. A match routes to the strict editor
    // checks only, it never authorizes a read on its own.
    fun useInputConnection(packageName: String?, sdk: Int, activeWindow: String? = null): Boolean =
        sdk >= 33 && (activeWindow == WECHAT || packageName == WECHAT)
}
