package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.MoodCaptureBuffer
import com.example.chatagent.capability.music.capture.PlaybackCaptureState
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class MoodAnalysisCoordinatorTest {
    @After fun releaseBuffer() = MoodCaptureBuffer.release()

    @Test fun newTrackBuildsScheduleAndCompletedBufferCreatesRequest() {
        val coordinator = MoodAnalysisCoordinator()
        val media = playing(durationMs = 180_000L, positionMs = 20_000L)

        val started = coordinator.update(media, "capture|song", true, true, false)
        MoodCaptureBuffer.append(ShortArray(PlaybackCaptureState.SAMPLE_RATE * 20), PlaybackCaptureState.SAMPLE_RATE * 20)
        val request = coordinator.readyAnalysis(analysisBusy = false)

        assertTrue(started.resetAnalysis)
        assertEquals(MoodAnalysisWindow.FIXED_20_TO_40, started.ui?.activeWindow)
        assertEquals(MoodAnalysisWindow.FIXED_20_TO_40, request?.window)
        assertEquals(20_000L, request?.songElapsedMs)
    }

    @Test fun latePositionSkipsMissedWindowInsteadOfJoiningAudio() {
        val coordinator = MoodAnalysisCoordinator()
        val media = playing(durationMs = 300_000L, positionMs = 80_000L)

        val result = coordinator.update(media, "capture|long", true, true, false)

        assertEquals(MoodAnalysisWindow.PERCENT_40, result.ui?.activeWindow)
        assertNull(result.analysis)
        assertNull(MoodCaptureBuffer.state.value.activeKey)
    }

    private fun playing(durationMs: Long, positionMs: Long) = CurrentMediaInfo(
        title = "Song", artist = "Artist", durationMs = durationMs,
        playbackPositionMs = positionMs, playbackState = "PLAYING", hasMedia = true
    )
}
