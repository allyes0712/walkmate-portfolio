package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.PlaybackCaptureState
import com.example.chatagent.capability.music.capture.TempoCaptureBuffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TempoAnalysisCoordinatorTest {
    private val cacheKeys = mutableListOf<String>()

    @After fun cleanBuffers() {
        TempoCaptureBuffer.release()
        cacheKeys.forEach(TempoSessionMemoryCache::remove)
    }

    @Test fun completedWindowPersistsAnalyzingThenFinalResult() = runTest {
        val saved = mutableListOf<TempoAnalysisStatus>()
        val coordinator = coordinator(estimator { _, _ ->
            TempoEstimate(120f, 0.9f, 60f, true, null)
        }, saved)
        val media = playing(10_000L)
        val key = "1|song".also(cacheKeys::add)
        coordinator.onCaptureStarted(media, 1, key, true)
        TempoCaptureBuffer.append(ShortArray(PlaybackCaptureState.SAMPLE_RATE * 60), PlaybackCaptureState.SAMPLE_RATE * 60)

        coordinator.onBufferProgress(60f)
        advanceUntilIdle()

        assertEquals(listOf(TempoAnalysisStatus.ANALYZING, TempoAnalysisStatus.COMPLETED), saved)
        assertEquals(120f, coordinator.state.value.bpm)
        assertEquals(TempoAnalysisStatus.COMPLETED, coordinator.state.value.status)
    }

    @Test fun restartingCancelsOldEstimateBeforeItCanPersist() = runTest {
        val gate = CompletableDeferred<TempoEstimate>()
        val saved = mutableListOf<TempoAnalysisStatus>()
        val coordinator = coordinator(estimator { _, _ -> gate.await() }, saved)
        val media = playing(0L)
        val key = "2|song".also(cacheKeys::add)
        coordinator.onCaptureStarted(media, 2, key, true)
        TempoCaptureBuffer.append(ShortArray(PlaybackCaptureState.SAMPLE_RATE * 60), PlaybackCaptureState.SAMPLE_RATE * 60)
        coordinator.onBufferProgress(60f)
        runCurrent()

        coordinator.reanalyze(key, "capture:2", true)
        gate.complete(TempoEstimate(99f, 1f, 60f, true, null))
        advanceUntilIdle()

        assertFalse(saved.drop(1).contains(TempoAnalysisStatus.COMPLETED))
        assertEquals(TempoAnalysisStatus.COLLECTING, coordinator.state.value.status)
    }

    @Test fun walkEndKeepsRunningEstimateBoundToOriginalSession() = runTest {
        var allowed = true
        var session: String? = "walk-original"
        var ensureCalls = 0
        var starts = 0
        val saved = mutableListOf<Pair<String, TempoAnalysisStatus>>()
        val gate = CompletableDeferred<TempoEstimate>()
        val coordinator = TempoAnalysisCoordinator(
            scope = this, estimator = estimator { _, _ -> starts++; gate.await() },
            activeSessionId = { session },
            ensureSession = { ensureCalls++; "unexpected-new-session" },
            saveTempo = { id, status, _, _, _, _, _ -> saved += id to status },
            onStorageMessage = {}, elapsedNow = { testScheduler.currentTime },
            processingDispatcher = StandardTestDispatcher(testScheduler), analysisAllowed = { allowed }
        )
        val key = "walk-end|song".also(cacheKeys::add)
        coordinator.onCaptureStarted(playing(0), 1, key, true)
        TempoCaptureBuffer.append(ShortArray(PlaybackCaptureState.SAMPLE_RATE * 60), PlaybackCaptureState.SAMPLE_RATE * 60)
        coordinator.onBufferProgress(60f)
        runCurrent()
        allowed = false
        session = null
        coordinator.onRecordingEnded()
        coordinator.onCaptureEnded()
        gate.complete(TempoEstimate(120f, 0.9f, 60f, true, null))
        advanceUntilIdle()
        coordinator.onBufferProgress(60f)
        coordinator.onCaptureStarted(playing(0), 2, "forbidden", true)
        advanceUntilIdle()
        assertEquals(listOf("walk-original" to TempoAnalysisStatus.ANALYZING,
            "walk-original" to TempoAnalysisStatus.COMPLETED), saved)
        assertEquals(0, ensureCalls)
        assertEquals(1, starts)
    }

    @Test fun endingWalkWithOnlyPartialBufferDoesNotStartNewEstimate() = runTest {
        var allowed = true
        var starts = 0
        val coordinator = TempoAnalysisCoordinator(
            scope = this, estimator = estimator { _, _ -> starts++; TempoEstimate(120f, 1f, 40f, true, null) },
            activeSessionId = { "session" }, ensureSession = { "session" },
            saveTempo = { _, _, _, _, _, _, _ -> fail("No analysis started during walk") },
            onStorageMessage = {}, elapsedNow = { testScheduler.currentTime },
            processingDispatcher = StandardTestDispatcher(testScheduler), analysisAllowed = { allowed }
        )
        val key = "walk-partial|song".also(cacheKeys::add)
        coordinator.onCaptureStarted(playing(0), 1, key, true)
        TempoCaptureBuffer.append(ShortArray(PlaybackCaptureState.SAMPLE_RATE * 40), PlaybackCaptureState.SAMPLE_RATE * 40)
        allowed = false
        coordinator.onCaptureEnded()
        coordinator.onBufferProgress(60f)
        advanceUntilIdle()
        assertEquals(0, starts)
    }

    private fun TestScope.coordinator(estimator: TempoEstimator, saved: MutableList<TempoAnalysisStatus>) =
        TempoAnalysisCoordinator(
            scope = this,
            estimator = estimator,
            activeSessionId = { "session" },
            ensureSession = { "session" },
            saveTempo = { _, status, _, _, _, _, _ -> saved += status },
            onStorageMessage = {},
            elapsedNow = { testScheduler.currentTime },
            processingDispatcher = StandardTestDispatcher(testScheduler)
        )

    private fun estimator(block: suspend (ShortArray, Int) -> TempoEstimate) = object : TempoEstimator {
        override suspend fun estimate(pcm: ShortArray, sampleRate: Int) = block(pcm, sampleRate)
    }

    private fun playing(position: Long) = CurrentMediaInfo(
        title = "Song", artist = "Artist", durationMs = 180_000L,
        playbackPositionMs = position, playbackState = "PLAYING", hasMedia = true
    )
}
