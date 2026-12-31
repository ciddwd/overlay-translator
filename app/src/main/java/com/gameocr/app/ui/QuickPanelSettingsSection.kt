package com.gameocr.app.ui

import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.gameocr.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The ViewModel owns pending writes, just as it does for the floating-ball settings. */
internal class QuickPanelSettingsSaver<T>(private val scope: CoroutineScope, private val write: suspend (T) -> Unit) {
    private val mutex = Mutex()
    fun save(value: T): Deferred<T> = scope.async(start = CoroutineStart.UNDISPATCHED) {
        mutex.withLock {
            write(value)
            value
        }
    }
}

@Composable
internal fun QuickPanelSettingsControl(
    enabled: Boolean,
    loaded: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.settings_quick_panel_enabled))
        SettingsChoiceRow(Modifier.fillMaxWidth()) {
            listOf(false, true).forEach { next ->
                SettingsChoiceButton(selected = enabled == next, enabled = loaded,
                    onClick = { onChange(next) }, label = {
                        Text(stringResource(if (next) R.string.settings_quick_panel_title else R.string.settings_section_arc_menu))
                    })
            }
        }
    }
}
