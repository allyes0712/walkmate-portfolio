package com.example.chatagent.capability.music.capture

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.chatagent.capability.music.capture.service.AudioCaptureService
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Activity-owned permission gateway. It only launches system UI and starts/stops the service;
 * [AudioCaptureService] owns MediaProjection and PCM after approval.
 */
class PlaybackCaptureActivityCoordinator(
    private val activity: ComponentActivity,
    private val onCaptureApproved: () -> Unit
) {
    private val requestSession = PlaybackCaptureRequestSession(PlaybackCaptureManager.state.value.status)
    private val projectionManager by lazy {
        activity.getSystemService(MediaProjectionManager::class.java)
    }

    private val projectionLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (!requestSession.isWanted) {
            PlaybackCaptureManager.markStopped()
            return@registerForActivityResult
        }
        val resultData = result.data
        if (result.resultCode != Activity.RESULT_OK || resultData == null) {
            Log.d(AudioCaptureService.LOG_TAG, "MediaProjection denied")
            requestSession.cancel()
            PlaybackCaptureManager.markPermissionDenied("MediaProjection permission denied")
            return@registerForActivityResult
        }

        onCaptureApproved()
        ContextCompat.startForegroundService(
            activity,
            AudioCaptureService.startIntent(activity, result.resultCode, resultData)
        )
    }

    private val audioPermissionLauncher = activity.registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!requestSession.isWanted) {
            PlaybackCaptureManager.markStopped()
            return@registerForActivityResult
        }
        if (granted) {
            launchProjectionPermission()
        } else {
            Log.d(AudioCaptureService.LOG_TAG, "RECORD_AUDIO denied")
            requestSession.cancel()
            PlaybackCaptureManager.markPermissionDenied("RECORD_AUDIO permission denied")
        }
    }

    init {
        activity.lifecycleScope.launch {
            PlaybackCaptureManager.state
                .map { it.status }
                .distinctUntilChanged()
                .collect { status ->
                    if (requestSession.onStatusChanged(status)) startPermissionFlow()
                }
        }
    }

    fun request() {
        when (requestSession.begin(PlaybackCaptureManager.state.value.status)) {
            CaptureRequestDecision.START_PERMISSION_FLOW -> startPermissionFlow()
            CaptureRequestDecision.WAIT_FOR_STOP,
            CaptureRequestDecision.IGNORE_ACTIVE -> Unit
        }
    }

    private fun startPermissionFlow() {
        PlaybackCaptureManager.markPermissionRequestStarted()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.d(AudioCaptureService.LOG_TAG, "Playback capture requires Android 10+")
            requestSession.cancel()
            PlaybackCaptureManager.markError("Playback capture requires Android 10+")
            return
        }
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        launchProjectionPermission()
    }

    fun stop() {
        requestSession.cancel()
        PlaybackCaptureManager.markStopping()
        val wasRunning = activity.stopService(Intent(activity, AudioCaptureService::class.java))
        if (!wasRunning) PlaybackCaptureManager.markStopped()
    }

    private fun launchProjectionPermission() {
        projectionLauncher.launch(projectionManager.createScreenCaptureIntent())
    }
}
