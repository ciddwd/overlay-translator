package com.gameocr.app.data

import kotlinx.serialization.Serializable

/** Portable speech preferences. Service addresses and credentials remain device-local. */
@Serializable
data class AsrPresetSettings(
    val engine: AsrEngineKind = AsrEngineKind.SENSE_VOICE,
    val whisperVariant: AsrWhisperVariant = AsrWhisperVariant.TINY,
    val cloudProvider: AsrCloudProvider = AsrCloudProvider.ALIYUN,
    val cloudModel: AsrCloudModel = AsrCloudModel.PARAFORMER,
    val openAiModel: String = "",
    val openAiTransport: OpenAiAsrTransport = OpenAiAsrTransport.HTTP_TRANSCRIPTION,
    val tencentModel: TencentAsrModel = TencentAsrModel.GENERAL,
    val volcResource: VolcAsrResource = VolcAsrResource.V2_DURATION,
    val audioSource: AsrAudioSource = AsrAudioSource.SYSTEM_AUDIO,
    val transcriptionOnly: Boolean = false,
    val language: AsrLanguage = AsrLanguage.AUTO,
    val segmentation: AsrSegmentationSettings = AsrSegmentationSettings(),
    val hints: AsrHintSettings = AsrHintSettings(),
    val maxDisplayedRecords: Int = AsrDisplayPolicy.DEFAULT_RECORDS,
) {
    fun normalized(): AsrPresetSettings = copy(
        segmentation = segmentation.normalized(),
        hints = hints.copy(vocabularyIds = hints.vocabularyIds.toSortedMap()),
        maxDisplayedRecords = AsrDisplayPolicy.clampRecords(maxDisplayedRecords),
    )

    fun applyTo(settings: Settings): Settings = normalized().let { speech ->
        settings.copy(
            asrEngine = speech.engine,
            asrWhisperVariant = speech.whisperVariant,
            asrCloudProvider = speech.cloudProvider,
            asrCloudModel = speech.cloudModel,
            asrCloudConnections = settings.asrCloudConnections.copy(
                openAiModel = speech.openAiModel,
                openAiTransport = speech.openAiTransport,
                tencentModel = speech.tencentModel,
                volcResource = speech.volcResource,
            ),
            asrAudioSource = speech.audioSource,
            asrTranscriptionOnly = speech.transcriptionOnly,
            asrLanguage = speech.language,
            asrSegmentation = speech.segmentation,
            asrHints = speech.hints,
            asrMaxDisplayedRecords = speech.maxDisplayedRecords,
        )
    }

    companion object {
        fun fromSettings(settings: Settings): AsrPresetSettings = with(settings) {
            AsrPresetSettings(
                engine = asrEngine,
                whisperVariant = asrWhisperVariant,
                cloudProvider = asrCloudProvider,
                cloudModel = asrCloudModel,
                openAiModel = asrCloudConnections.openAiModel,
                openAiTransport = asrCloudConnections.openAiTransport,
                tencentModel = asrCloudConnections.tencentModel,
                volcResource = asrCloudConnections.volcResource,
                audioSource = asrAudioSource,
                transcriptionOnly = asrTranscriptionOnly,
                language = asrLanguage,
                segmentation = asrSegmentation,
                hints = asrHints,
                maxDisplayedRecords = asrMaxDisplayedRecords,
            ).normalized()
        }
    }
}
