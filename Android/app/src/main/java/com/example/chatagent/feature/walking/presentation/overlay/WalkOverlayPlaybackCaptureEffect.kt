package com.example.chatagent.feature.walking.presentation.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.chatagent.app.lifecycle.AppVisibilityState
import com.example.chatagent.capability.music.capture.PlaybackCaptureManager
import com.example.chatagent.capability.music.capture.shouldRequestPlaybackCaptureForWalk
import com.example.chatagent.feature.walking.domain.WalkState

/** Owns capture consent for this walk independently of whether the monitoring panel is visible. */
@Composable
internal fun WalkOverlayPlaybackCaptureEffect(
    walkState: WalkState,
    onStartAudioCapture: () -> Unit,
    onStopAudioCapture: () -> Unit
) {
    val playbackCapture by PlaybackCaptureManager.state.collectAsState()
    val isAppForeground by AppVisibilityState.isForeground.collectAsState()
    var captureRequestedForWalk by rememberSaveable { mutableStateOf(false) }
    var walkOwnsPlaybackCapture by rememberSaveable { mutableStateOf(false) }
    var previousTrackingActive by remember { mutableStateOf(walkState.isTrackingActive) }

    LaunchedEffect(walkState.isTrackingActive) {
        if (walkState.isTrackingActive && !previousTrackingActive) {
            captureRequestedForWalk = false
            walkOwnsPlaybackCapture = false
        } else if (!walkState.isTrackingActive && previousTrackingActive) {
            if (walkOwnsPlaybackCapture) onStopAudioCapture()
            captureRequestedForWalk = false
            walkOwnsPlaybackCapture = false
        }
        previousTrackingActive = walkState.isTrackingActive
    }

    LaunchedEffect(
        walkState.isTrackingActive,
        walkState.needsResumeConfirmation,
        isAppForeground,
        playbackCapture.status,
        captureRequestedForWalk
    ) {
        if (shouldRequestPlaybackCaptureForWalk(
                isTrackingActive = walkState.isTrackingActive && !walkState.needsResumeConfirmation,
                isAppForeground = isAppForeground,
                captureRequested = captureRequestedForWalk,
                status = playbackCapture.status
            )
        ) {
            captureRequestedForWalk = true
            walkOwnsPlaybackCapture = true
            onStartAudioCapture()
        }
    }
}
