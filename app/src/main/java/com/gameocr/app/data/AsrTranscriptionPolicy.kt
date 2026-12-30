package com.gameocr.app.data

/** Speech-translation models remain selected and keep their native translation behavior. */
internal object AsrTranscriptionPolicy {
    fun supported(settings: Settings): Boolean = !settings.asrEngine.isCloud || when (settings.asrCloudProvider) {
        AsrCloudProvider.ALIYUN -> !settings.asrCloudModel.translatesSpeech
        AsrCloudProvider.TENCENT -> !settings.asrCloudConnections.tencentModel.translatesSpeech
        else -> true
    }

    fun enabled(settings: Settings): Boolean = settings.asrTranscriptionOnly && supported(settings)
}
