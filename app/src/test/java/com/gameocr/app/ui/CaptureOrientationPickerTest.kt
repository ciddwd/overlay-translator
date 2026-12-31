package com.gameocr.app.ui

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureOrientationPickerTest {
    @Test
    fun usesTargetLanguageIncludingRegionalVariants() {
        for ((target, sample) in mapOf(
            "auto" to "ABC", "" to "ABC",
            "ko" to "안녕!", "ko-KR" to "안녕!", "ja" to "こんにちは",
            "en-US" to "Hello", "zh-CN" to "你好", "zh_TW" to "你好",
            "de" to Locale.GERMAN.getDisplayLanguage(Locale.GERMAN),
        )) {
            assertEquals(target, sample, orientationSample(target))
        }
    }
}
