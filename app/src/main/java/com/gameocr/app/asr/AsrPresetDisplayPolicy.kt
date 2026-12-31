package com.gameocr.app.asr

import android.content.Context
import com.gameocr.app.R
import com.gameocr.app.data.AsrCloudProvider
import com.gameocr.app.data.AsrEngineKind
import com.gameocr.app.data.AsrPresetSettings
import com.gameocr.app.data.AsrWhisperVariant

internal fun asrPresetSummaryLabel(context: Context, preset: AsrPresetSettings): String =
    asrPresetSummaryLabel(preset) { context.getString(it) }

internal fun asrPresetSummaryLabel(preset: AsrPresetSettings, label: (Int) -> String): String {
    return when (preset.engine) {
        AsrEngineKind.SENSE_VOICE -> "SenseVoice"
        AsrEngineKind.ZIPFORMER -> "Zipformer"
        AsrEngineKind.WHISPER -> when (preset.whisperVariant) {
            AsrWhisperVariant.TINY -> "Whisper tiny"
            AsrWhisperVariant.BASE -> "Whisper base"
        }
        AsrEngineKind.PARAFORMER_CLOUD -> when (preset.cloudProvider) {
            AsrCloudProvider.ALIYUN -> preset.cloudModel.modelId
            AsrCloudProvider.TENCENT -> preset.tencentModel.modelId
            AsrCloudProvider.VOLCENGINE -> label(R.string.settings_engine_volc)
            AsrCloudProvider.DEEPSEEK -> label(R.string.deepseek_provider_name)
            AsrCloudProvider.OPENAI_COMPATIBLE -> preset.openAiModel.trim()
                .ifBlank { label(R.string.settings_asr_openai) }
        }
    }
}
