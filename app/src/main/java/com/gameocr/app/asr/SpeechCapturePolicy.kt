package com.gameocr.app.asr

import com.gameocr.app.data.AsrAudioSource

internal data class SpeechCaptureConsent(val needsHost: Boolean, val needsProjection: Boolean)

internal object SpeechCapturePolicy {
    fun consent(source: AsrAudioSource, audioGranted: Boolean, hasProjection: Boolean): SpeechCaptureConsent =
        when (source) {
            // A visible activity is needed to acquire microphone while-in-use foreground access,
            // even if the recording permission was granted on a previous run.
            AsrAudioSource.MICROPHONE -> SpeechCaptureConsent(needsHost = true, needsProjection = false)
            AsrAudioSource.SYSTEM_AUDIO -> SpeechCaptureConsent(!audioGranted || !hasProjection, !hasProjection)
        }
}
