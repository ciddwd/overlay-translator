package com.gameocr.app.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenVerificationTest {
    @Test
    fun androidRuntimeAcceptsHomeAndSettingsDex() {
        // The home preset carousel loads SettingsScreenKt even before settings opens.
        // JVM unit tests never verify the DEX register types emitted by D8.
        val loader = InstrumentationRegistry.getInstrumentation().targetContext.classLoader
        Class.forName("com.gameocr.app.data.Settings", true, loader)
        Class.forName("com.gameocr.app.ui.SettingsScreenKt", true, loader)
        Class.forName("com.gameocr.app.ui.MainScreenKt", true, loader)
    }
}
