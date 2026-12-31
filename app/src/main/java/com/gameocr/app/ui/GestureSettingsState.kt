package com.gameocr.app.ui

import androidx.compose.runtime.*
import com.gameocr.app.data.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

/** Keep gesture state and callbacks out of the already-large SettingsScreen composable. */
@Stable
internal class GestureSettingsUiState {
    var globalEnabled by mutableStateOf(false)
    var bindings by mutableStateOf(GestureBindings.defaults)
    var edgeEnabled by mutableStateOf(false)
    var edgeRight by mutableStateOf(false)
    var edgeHeight by mutableIntStateOf(22)
    var twistEnabled by mutableStateOf(false)
    var twistSensitivity by mutableIntStateOf(3)
    var twistAction by mutableStateOf<GestureAction?>(null)
    var tiltEnabled by mutableStateOf(false)
    var tiltSensitivity by mutableIntStateOf(3)
    var tiltAction by mutableStateOf<GestureAction?>(null)

    fun load(settings: Settings) {
        globalEnabled = settings.gestureGlobalEnabled
        bindings = settings.gestureBindings
        edgeEnabled = settings.gestureEdgeEnabled
        edgeRight = settings.gestureEdgeRight
        edgeHeight = settings.gestureEdgeHeightPercent
        twistEnabled = settings.gestureTwistEnabled
        twistSensitivity = settings.gestureTwistSensitivity
        twistAction = settings.gestureTwistAction
        tiltEnabled = settings.gestureTiltEnabled
        tiltSensitivity = settings.gestureTiltSensitivity
        tiltAction = settings.gestureTiltAction
    }
}

@Composable
internal fun GestureSettingsSection(
    page: FloatingSettingsPage,
    scope: CoroutineScope,
    state: GestureSettingsUiState,
    viewModel: SettingsViewModel,
    onSaved: ((Settings) -> Settings) -> Unit,
) {
    GestureSettingsEditor(
        page = page,
        bindings = state.bindings,
        edgeEnabled = state.edgeEnabled, edgeRight = state.edgeRight, edgeHeight = state.edgeHeight,
        twistEnabled = state.twistEnabled, twistSensitivity = state.twistSensitivity, twistAction = state.twistAction,
        tiltEnabled = state.tiltEnabled, tiltSensitivity = state.tiltSensitivity, tiltAction = state.tiltAction,
        onEdgeEnabledChange = { state.edgeEnabled = it },
        onEdgeRightChange = { state.edgeRight = it },
        onMotionEnabledChange = { twist, enabled ->
            if (twist) state.twistEnabled = enabled else state.tiltEnabled = enabled
        },
        onMotionChange = { twist, sensitivity, action ->
            if (twist) {
                state.twistSensitivity = sensitivity
                state.twistAction = action
            } else {
                state.tiltSensitivity = sensitivity
                state.tiltAction = action
            }
            scope.launch {
                viewModel.saveGestureMotion(twist, sensitivity, action)
                onSaved {
                    if (twist) it.copy(gestureTwistSensitivity = sensitivity, gestureTwistAction = action)
                    else it.copy(gestureTiltSensitivity = sensitivity, gestureTiltAction = action)
                }
            }
        },
        onEdgeHeightChange = { height ->
            state.edgeHeight = height
            scope.launch {
                viewModel.saveGestureEdgeHeight(height)
                onSaved { it.copy(gestureEdgeHeightPercent = height) }
            }
        },
        onBindingChange = { gesture, action ->
            state.bindings = state.bindings + (gesture to action)
            scope.launch {
                viewModel.saveGestureBinding(gesture, action)
                onSaved { it.copy(gestureBindings = state.bindings) }
            }
        },
    )
}
