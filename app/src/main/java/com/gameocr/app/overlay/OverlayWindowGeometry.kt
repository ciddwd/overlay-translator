package com.gameocr.app.overlay

import android.graphics.Matrix
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import com.gameocr.app.capture.diagnoseCaptureGeometry

/** Window-manager/client measurements only. These APIs do not expose the compositor's global scale. */
internal fun describeOverlayWindowGeometry(root: ViewGroup): String = buildString {
    val visibleFrame = Rect().also(root::getWindowVisibleDisplayFrame)
    append("view=${root.describeCoordinateGeometry()} windowRoot=${root.rootView.width}x${root.rootView.height}")
    append(" visibleFrame=${visibleFrame.toShortString()} displayId=${root.display?.displayId}")
    append(" density=${root.resources.displayMetrics.densityDpi}")
    val insets = root.rootWindowInsets
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets != null) {
        append(" systemInsets=${insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())}")
    }
    val indices = listOf(0, root.childCount / 2, root.childCount - 1).distinct()
    for (index in indices) {
        val child = root.getChildAt(index) ?: continue
        append("\n  anchor[$index]=${child.describeCoordinateGeometry()}")
    }
}

private fun View.describeCoordinateGeometry(): String {
    val screen = IntArray(2).also(::getLocationOnScreen)
    val window = IntArray(2).also(::getLocationInWindow)
    val bounds = Rect()
    val node = createAccessibilityNodeInfo()
    @Suppress("DEPRECATION")
    try {
        node.getBoundsInScreen(bounds)
    } finally {
        node.recycle()
    }
    val ratio = diagnoseCaptureGeometry(width, height, bounds.width(), bounds.height())
    val matrix = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Matrix().also(::transformMatrixToGlobal).toShortString()
    } else {
        "unavailable"
    }
    return "measured=${measuredWidth}x$measuredHeight laidOut=${width}x$height local=[$left,$top][$right,$bottom] " +
        "screen=${screen.contentToString()} window=${window.contentToString()} " +
        "accessibilityBounds=${bounds.toShortString()} accessibilityToLayout=(${ratio.scaleX},${ratio.scaleY}) " +
        "viewScale=($scaleX,$scaleY) globalViewMatrix=$matrix"
}
