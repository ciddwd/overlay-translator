package com.gameocr.app.shizuku

import android.content.Context
import android.os.Process
import android.provider.Settings
import com.gameocr.app.capture.RootShell
import com.gameocr.app.trigger.AccessibilityServiceStatus
import com.gameocr.app.trigger.GameOcrAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/** Accessibility is changed only by explicit actions; a selected ready backend may grant overlay. */
@Singleton
class AppPermissionCoordinator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val shizuku: ShizukuManager,
    private val rootShell: RootShell,
) {
    private val mutex = Mutex()

    suspend fun configure(): AppPermissionResult = configure(requireAlreadyReady = false)

    suspend fun grantOverlayIfReady(): Boolean = mutex.withLock {
        val userId = Process.myUid() / 100_000
        prepareOverlayPermissionIfReady(
            overlayGranted = { Settings.canDrawOverlays(context) },
            shizukuReady = ::hasReadyShizuku,
            grantOverlay = { shizuku.grantOverlayPermission(context.packageName, userId.toString()) },
        )
    }

    /** A tap on an accessibility entry reuses existing authorization only. */
    suspend fun enableAccessibilityIfReady(): Boolean {
        val result = if (rootShell.isGranted) configureRootIfReady() else configureIfReady()
        return result.accessibilityConnected
    }

    suspend fun configureRootIfReady(): AppPermissionResult = configureUsing(
        ensureReady = { rootShell.isGranted },
        grantOverlay = { user ->
            rootShell.runPermissionIfGranted(overlayPermissionAppOpsCommand(context.packageName, user)) != null
        },
        settingsCommand = rootShell::runPermissionIfGranted,
    )

    suspend fun configureIfReady(): AppPermissionResult {
        // Do not wait behind another grant operation when Shizuku is already unavailable.
        if (!hasReadyShizuku()) return currentState().result()
        return configure(requireAlreadyReady = true)
    }

    private fun hasReadyShizuku() =
        shizuku.isServiceRunning() && shizuku.hasPermission() && shizuku.shellPrivilegeOk.value

    private suspend fun configure(requireAlreadyReady: Boolean) = configureUsing(
        ensureReady = {
            if (requireAlreadyReady) {
                shizuku.verifyShellPrivilegeAsync()
                hasReadyShizuku()
            } else {
                shizuku.ensureReady()
            }
        },
        grantOverlay = { user -> shizuku.grantOverlayPermission(context.packageName, user) },
        settingsCommand = shizuku::executeSettingsCommand,
    )

    private suspend fun configureUsing(
        ensureReady: suspend () -> Boolean,
        grantOverlay: suspend (String) -> Boolean,
        settingsCommand: suspend (Array<String>) -> String?,
    ): AppPermissionResult = mutex.withLock {
        val userId = Process.myUid() / 100_000
        prepareMissingAppPermissions(
            readState = ::currentState,
            ensureBackendReady = ensureReady,
            grantOverlay = { grantOverlay(userId.toString()) },
            enableAccessibility = {
                ensureAccessibilityServiceListed(
                    userId, context.packageName, GameOcrAccessibilityService::class.java.name, settingsCommand,
                )
            },
        ).also {
            Timber.i("[app-permissions] overlay=%s accessibilityConnected=%s",
                it.overlayGranted, it.accessibilityConnected)
        }
    }

    internal fun currentState() = AppPermissionState(
        overlayGranted = Settings.canDrawOverlays(context),
        accessibilityEnabled = AccessibilityServiceStatus.isEnabled(context),
        accessibilityConnected = GameOcrAccessibilityService.isConnected(),
    )
}
