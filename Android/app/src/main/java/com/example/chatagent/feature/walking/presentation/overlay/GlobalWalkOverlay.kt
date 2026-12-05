package com.example.chatagent.feature.walking.presentation.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.example.chatagent.app.navigation.AppScreen
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.domain.DailyColorFind

/** Connects the global walk actions to their UI; action state outlives the monitoring panel. */
@Composable
fun GlobalWalkOverlay(
    historyRepository: HistoryRepository,
    walkTracker: WalkTracker,
    currentScreen: AppScreen,
    onNavigateToTab: (AppScreen) -> Unit,
    onPrepareForWalk: suspend () -> Unit,
    onStartAudioCapture: () -> Unit,
    onStopAudioCapture: () -> Unit,
    startWalkRequest: Long = 0L,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val walkState by walkTracker.state.collectAsState()
    val todayColor by DailyColorFind.color.collectAsState()
    var showOverlay by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(context) { DailyColorFind.refresh(context) }
    LaunchedEffect(currentScreen) {
        if (currentScreen == AppScreen.STATUS) showOverlay = false
    }

    WalkOverlayPlaybackCaptureEffect(
        walkState = walkState,
        onStartAudioCapture = onStartAudioCapture,
        onStopAudioCapture = onStopAudioCapture
    )
    val sessionActions = rememberWalkOverlaySessionActions(
        historyRepository = historyRepository,
        walkTracker = walkTracker,
        coroutineScope = coroutineScope,
        onPrepareForWalk = onPrepareForWalk,
        onDismissOverlay = { showOverlay = false }
    )
    var handledStartRequest by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(startWalkRequest) {
        if (startWalkRequest > handledStartRequest) {
            handledStartRequest = startWalkRequest
            if (!walkState.isTrackingActive && !walkState.needsResumeConfirmation && !sessionActions.isPreparingWalk)
                sessionActions.requestStart(false)
        }
    }
    val photoActions = rememberWalkOverlayPhotoActions(
        walkTracker = walkTracker,
        currentPosition = walkState.currentPosition,
        coroutineScope = coroutineScope
    )

    WalkOverlayDialogs(
        needsResumeConfirmation = walkState.needsResumeConfirmation,
        actions = sessionActions
    )

    Box(modifier = modifier.fillMaxSize()) {
        WalkOverlayFloatingButton(
            walkState = walkState,
            currentScreen = currentScreen,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                showOverlay = !showOverlay
            }
        )
        WalkOverlayPanel(
            visible = showOverlay,
            walkState = walkState,
            todayColor = todayColor,
            isSavingPhoto = photoActions.isSavingPhoto,
            onDismiss = { showOverlay = false },
            onTakePhoto = photoActions.takePhoto,
            onPickPhoto = photoActions.pickPhoto,
            onFinishWalk = sessionActions.finishWalk,
            onStartWalk = sessionActions.requestStart,
            onStopSimulation = walkTracker::toggleSimulation,
            onOpenMap = {
                showOverlay = false
                onNavigateToTab(AppScreen.HOME)
            }
        )
    }
}
