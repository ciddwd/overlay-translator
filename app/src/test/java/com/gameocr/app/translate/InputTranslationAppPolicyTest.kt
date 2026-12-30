package com.gameocr.app.translate

import org.junit.Assert.assertEquals
import org.junit.Test

class InputTranslationAppPolicyTest {
    @Test
    fun activeWeChatWindowIsCheckedEvenWhenForegroundEstimateLags() {
        val weChat = "com.tencent.mm"
        for (estimate in listOf(null, "keyboard", "com.tencent.wework", weChat)) {
            assertEquals(true, InputTranslationAppPolicy.useInputConnection(estimate, 33, weChat))
            assertEquals(false, InputTranslationAppPolicy.useInputConnection(estimate, 32, weChat))
        }
        assertEquals(false, InputTranslationAppPolicy.useInputConnection("keyboard", 34, "com.tencent.mm.plugin"))
        assertEquals(true, InputTranslationAppPolicy.useInputConnection(weChat, 34, "keyboard"))
    }

    @Test
    fun packageBlacklist_isExactAndTableDriven() {
        data class Case(val packageName: String?, val blocked: Boolean)

        listOf(
            Case("com.tencent.mm", true),
            Case("com.tencent.wework", false),
            Case("com.tencent.mm.plugin", false),
            Case("", false),
            Case(null, false),
        ).forEach { case ->
            assertEquals(
                case.packageName ?: "null",
                case.blocked,
                InputTranslationAppPolicy.isBlocked(case.packageName, 32),
            )
            assertEquals(false, InputTranslationAppPolicy.isBlocked(case.packageName, 33))
            assertEquals(false, InputTranslationAppPolicy.useInputConnection(case.packageName, 32))
            assertEquals(case.blocked, InputTranslationAppPolicy.useInputConnection(case.packageName, 33))
            assertEquals(case.blocked, InputTranslationAppPolicy.useInputConnection(case.packageName, 34))
        }
    }
}
