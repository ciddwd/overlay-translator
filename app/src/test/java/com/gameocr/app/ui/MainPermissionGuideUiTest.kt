package com.gameocr.app.ui

import java.io.File
import com.gameocr.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainPermissionGuideUiTest {
    @Test
    fun readyShizukuShowsFullControlsWithoutClaimingTheOverlayPermissionIsGranted() {
        val home = moduleFile("src/main/java/com/gameocr/app/ui/MainScreen.kt").readText()
        val captureSection = home.substringAfter("capturePage = { pageModifier, onNaturalHeightChanged ->")
            .substringBefore("galleryPage = {")
        listOf(
            "showCaptureStartControls(canDrawOverlay, serviceRunning, shizukuAvail)" to true,
            "canDrawOverlay = Settings.canDrawOverlays(context)" to true,
            "canDrawOverlay = true" to false,
        ).forEach { (marker, expected) -> assertEquals(marker, expected, home.contains(marker)) }
        listOf(
            "showSetup = initialCaptureSetupPending" to true,
            "showSetup = !showCaptureControls" to false,
            "startAvailable = showCaptureControls" to true,
            "if (!canDrawOverlay)" to false,
            "mainUsageTextRes(showCaptureControls)" to true,
            "mainUsageTextRes(canDrawOverlay)" to false,
            "CaptureStartRequestActivity.newIntent(context)" to true,
            "serviceRunning = serviceRunning" to true,
            "overlayGranted = canDrawOverlay" to true,
        ).forEach { (marker, expected) -> assertEquals(marker, expected, captureSection.contains(marker)) }
        assertFalse("the separate status pager is gone", home.contains("StatusPresetCarousel("))
    }

    @Test
    fun firstUseHistoryIsPassedFromTheAppRootWhileReturningUsersKeepThePermissionButton() {
        val root = moduleFile("src/main/java/com/gameocr/app/ui/MainActivity.kt").readText()
        val home = moduleFile("src/main/java/com/gameocr/app/ui/MainScreen.kt").readText()
        val card = moduleFile("src/main/java/com/gameocr/app/ui/CaptureServiceCard.kt").readText()
        assertTrue(root.contains("OnboardingPrefs.isCaptureSetupPending(context)"))
        assertTrue(root.contains("OnboardingPrefs.markCaptureSetupCompleted(context)"))
        assertTrue(root.contains("initialCaptureSetupPending = initialCaptureSetupPending"))
        assertTrue(home.contains("if (!initialCaptureSetupPending || captureSetup.busy) return"))
        assertTrue(home.contains("showSetup = initialCaptureSetupPending"))
        assertFalse(home.contains("showSetup = !showCaptureControls || captureSetupActive"))
        assertTrue(card.contains("else if (!startAvailable)"))
        assertTrue(card.contains("R.string.main_action_grant_overlay_first"))
        assertTrue(card.contains("onClick = onFixOverlay"))
    }

    private fun moduleFile(path: String): File = listOf(File(path), File("app", path))
        .firstOrNull(File::isFile)
        ?: error("Module file not found: $path")

    @Test fun usageHintFollowsOverlayPermission() {
        assertEquals(R.string.main_usage_text, mainUsageTextRes(true))
        assertEquals(R.string.main_usage_overlay_permission_required, mainUsageTextRes(false))
    }
}
