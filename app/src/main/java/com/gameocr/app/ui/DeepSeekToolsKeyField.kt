package com.gameocr.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.gameocr.app.R

/** "Configured" only describes the persisted key; an unsaved edit is just a draft. */
internal fun deepSeekToolsKeyConfigured(draft: String, saved: String): Boolean =
    saved.isNotBlank() && draft.trim() == saved.trim()

/**
 * The single DeepSeek tools key shown under speech recognition and TTS. Every screen edits
 * the same form value, so a key entered on one is used by both after Save.
 */
@Composable
internal fun DeepSeekToolsKeyField(value: String, savedValue: String, onValueChange: (String) -> Unit) {
    SecretTextField(
        value = value,
        onValueChange = onValueChange,
        label = stringResource(R.string.settings_api_key),
        modifier = Modifier.fillMaxWidth(),
    )
    if (deepSeekToolsKeyConfigured(value, savedValue)) {
        Text(
            stringResource(R.string.settings_deepseek_tools_key_configured),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
