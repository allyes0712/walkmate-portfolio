package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.capture.CaptureStatus
import com.example.chatagent.capability.music.capture.CaptureRequestDecision
import com.example.chatagent.capability.music.capture.PlaybackCaptureRequestSession
import com.example.chatagent.capability.music.capture.RecaptureCaptureDecision
import com.example.chatagent.capability.music.capture.RecaptureCaptureLifecycle
import com.example.chatagent.capability.music.capture.shouldRequestPlaybackCaptureForWalk
import org.junit.Assert.*
import org.junit.Test

class PlaybackCaptureLifecycleTest {
    @Test fun recreatedActivityKeepsPendingOrRunningCaptureIntent() {
        assertTrue(PlaybackCaptureRequestSession(CaptureStatus.REQUESTING_PERMISSION).isWanted)
        assertTrue(PlaybackCaptureRequestSession(CaptureStatus.RUNNING).isWanted)
        assertFalse(PlaybackCaptureRequestSession(CaptureStatus.STOPPED).isWanted)
    }

    @Test fun duplicateRequestIsIgnoredUntilCaptureEnds() {
        val session = PlaybackCaptureRequestSession(CaptureStatus.IDLE)

        assertEquals(CaptureRequestDecision.START_PERMISSION_FLOW, session.begin(CaptureStatus.IDLE))
        assertEquals(CaptureRequestDecision.IGNORE_ACTIVE, session.begin(CaptureStatus.REQUESTING_PERMISSION))
        assertEquals(CaptureRequestDecision.IGNORE_ACTIVE, session.begin(CaptureStatus.RUNNING))
        session.cancel()
        assertFalse(session.isWanted)
        assertEquals(CaptureRequestDecision.START_PERMISSION_FLOW, session.begin(CaptureStatus.STOPPED))
    }

    @Test fun restartRequestedDuringServiceShutdownStartsAfterStopped() {
        val session = PlaybackCaptureRequestSession(CaptureStatus.RUNNING)
        session.cancel()

        assertEquals(CaptureRequestDecision.WAIT_FOR_STOP, session.begin(CaptureStatus.STOPPING))
        assertFalse(session.onStatusChanged(CaptureStatus.STOPPING))
        assertTrue(session.onStatusChanged(CaptureStatus.STOPPED))
        assertTrue(session.isWanted)
        assertFalse(session.onStatusChanged(CaptureStatus.STOPPED))
    }

    @Test fun recaptureWaitsForApprovalThenCollectsUntilServiceStops() {
        val lifecycle = RecaptureCaptureLifecycle()

        assertEquals(RecaptureCaptureDecision.WAITING, lifecycle.update(CaptureStatus.IDLE))
        assertEquals(RecaptureCaptureDecision.WAITING, lifecycle.update(CaptureStatus.REQUESTING_PERMISSION))
        assertEquals(RecaptureCaptureDecision.COLLECTING, lifecycle.update(CaptureStatus.RUNNING))
        assertEquals(RecaptureCaptureDecision.FINISHED, lifecycle.update(CaptureStatus.STOPPED))
    }

    @Test fun recaptureTerminatesWhenPermissionOrServiceFailsBeforeRunning() {
        assertEquals(
            RecaptureCaptureDecision.FINISHED,
            RecaptureCaptureLifecycle().update(CaptureStatus.PERMISSION_DENIED)
        )
        assertEquals(
            RecaptureCaptureDecision.FINISHED,
            RecaptureCaptureLifecycle().update(CaptureStatus.ERROR)
        )
    }

    @Test fun walkRequestsCaptureAtStartWithoutWaitingForMediaDetection() {
        assertTrue(
            shouldRequestPlaybackCaptureForWalk(
                isTrackingActive = true,
                isAppForeground = true,
                captureRequested = false,
                status = CaptureStatus.IDLE
            )
        )
        assertFalse(
            shouldRequestPlaybackCaptureForWalk(true, true, false, CaptureStatus.RUNNING)
        )
    }
}
