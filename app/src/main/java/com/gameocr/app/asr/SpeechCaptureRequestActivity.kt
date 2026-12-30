package com.gameocr.app.asr

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.gameocr.app.service.CaptureService
import timber.log.Timber

/**
 * Transparent host for the system prompts speech recognition needs: the recording permission
 * (required for both system playback and microphone capture) and, when the running
 * capture session has no MediaProjection, a new projection consent. The overlay ball cannot show
 * either prompt itself. Every outcome is reported back to [CaptureService]; cancellation leaves
 * nothing running.
 */
class SpeechCaptureRequestActivity : ComponentActivity() {
    private var reported = false
    private var resumed = false
    private var delivery: Intent? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val finishHost = Runnable { closeHost() }

    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) finishWith(SpeechConsentResult.AUDIO_DENIED) else requestProjectionOrFinish()
    }

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            finishWith(SpeechConsentResult.GRANTED, result.resultCode, data)
        } else {
            finishWith(SpeechConsentResult.PROJECTION_CANCELED)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The ActivityResultRegistry restores an outstanding prompt after recreation.
        if (savedInstanceState != null) {
            delivery = androidx.core.os.BundleCompat.getParcelable(savedInstanceState, STATE_DELIVERY, Intent::class.java)
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            requestProjectionOrFinish()
        } else {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        resumed = true
        dispatchResult()
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        delivery?.let { outState.putParcelable(STATE_DELIVERY, it) }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        handler.removeCallbacks(finishHost)
        super.onDestroy()
    }

    private fun requestProjectionOrFinish() {
        if (!intent.getBooleanExtra(EXTRA_NEEDS_PROJECTION, true)) {
            finishWith(SpeechConsentResult.GRANTED)
            return
        }
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        // Same whole-display request as screenshot capture: no single-app choice on Android 14+.
        projection.launch(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            } else {
                manager.createScreenCaptureIntent()
            }
        )
    }

    private fun finishWith(result: SpeechConsentResult, resultCode: Int = 0, data: Intent? = null) {
        if (delivery != null) return
        Timber.i("[asr] consent result=%s", result)
        delivery = Intent(this, CaptureService::class.java).apply {
                action = CaptureService.ACTION_SPEECH_CONSENT
                putExtra(CaptureService.EXTRA_SPEECH_CONSENT, result.name)
                putExtra(EXTRA_REQUEST_ID, intent.getLongExtra(EXTRA_REQUEST_ID, -1L))
                if (data != null) {
                    putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(CaptureService.EXTRA_RESULT_DATA, data)
                }
        }
        dispatchResult()
    }

    private fun dispatchResult() {
        val result = delivery ?: return
        if (!resumed || reported) return
        reported = true
        result.putExtra(EXTRA_ACKNOWLEDGEMENT, object : android.os.ResultReceiver(handler) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) { closeHost() }
        })
        handler.postDelayed(finishHost, 15_000L)
        runCatching { startService(result) }.onFailure {
            Timber.w(it, "[asr] could not deliver consent result")
            closeHost()
        }
    }

    private fun closeHost() {
        handler.removeCallbacks(finishHost)
        if (!isFinishing && !isDestroyed) {
            if (isTaskRoot) finishAndRemoveTask() else finish()
        }
    }

    companion object {
        private const val STATE_DELIVERY = "speech_consent_delivery"
        const val EXTRA_ACKNOWLEDGEMENT = "com.gameocr.app.asr.ACKNOWLEDGEMENT"
        const val EXTRA_REQUEST_ID = "com.gameocr.app.asr.REQUEST_ID"
        private const val EXTRA_NEEDS_PROJECTION = "com.gameocr.app.asr.NEEDS_PROJECTION"

        fun intent(context: Context, needsProjection: Boolean, requestId: Long): Intent =
            Intent(context, SpeechCaptureRequestActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_NEEDS_PROJECTION, needsProjection)
                putExtra(EXTRA_REQUEST_ID, requestId)
            }
    }
}

enum class SpeechConsentResult {
    GRANTED,
    AUDIO_DENIED,
    PROJECTION_CANCELED,
}
