package com.gameocr.app.trigger

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeChatEditorPolicyTest {
    @Test fun onlyRegularText() {
        val text = InputType.TYPE_CLASS_TEXT
        assertTrue(WeChatEditorPolicy.allows(text or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(WeChatEditorPolicy.allows(text or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertFalse(WeChatEditorPolicy.allows(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertFalse(WeChatEditorPolicy.allows(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertFalse(WeChatEditorPolicy.allows(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(WeChatEditorPolicy.allows(InputType.TYPE_NULL))
    }

    @Test fun requiresWholeUnchangedSelection() {
        val value = "hello 🌏"
        assertTrue(WeChatEditorPolicy.readable(0, value.length, 0, value.length))
        assertFalse(WeChatEditorPolicy.readable(2, value.length, 0, 0))
        assertFalse(WeChatEditorPolicy.readable(0, WeChatEditorPolicy.LIMIT, 0, 0))
        assertTrue(WeChatEditorPolicy.selected(value, value, 0, value.length))
        assertFalse(WeChatEditorPolicy.selected(value, value, 1, value.length))
        assertFalse(WeChatEditorPolicy.selected(value, "changed", 0, value.length))
    }

    @Test fun unknownOffsetNeedsMatchingFullSelection() {
        val value = "你好🌏\n第二行"
        assertTrue(WeChatEditorPolicy.readable(-1, value.length, value.length, value.length))
        assertFalse(WeChatEditorPolicy.readable(-2, value.length, 0, 0))
        assertFalse(WeChatEditorPolicy.readable(-1, value.length, -1, 0))
        assertFalse(WeChatEditorPolicy.readable(-1, value.length, 0, value.length + 1))
        assertFalse(WeChatEditorPolicy.readable(-1, WeChatEditorPolicy.LIMIT, 0, 0))
        assertFalse(WeChatEditorPolicy.selected(value, value, value.length, value.length))
        assertFalse(WeChatEditorPolicy.selected(value, "第二行", 0, value.length))
        assertTrue(WeChatEditorPolicy.selected(value, value, value.length, 0))
    }
}
