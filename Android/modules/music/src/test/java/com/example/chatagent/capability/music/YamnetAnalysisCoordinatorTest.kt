package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class YamnetAnalysisCoordinatorTest {
    @Test fun automaticAnalysisPersistsAndCompletesScheduledWindow() = runTest {
        val persisted = mutableListOf<AnalysisTrigger>()
        val messages = mutableListOf<String>()
        var scheduledCompleted = false
        val result = result()
        val coordinator = YamnetAnalysisCoordinator(
            scope = this,
            classifier = classifier { result },
            ensureSession = { _, _ -> "session" },
            appendAnalysis = { _, _, trigger, _, _, _ -> persisted += trigger },
            onStorageMessage = messages::add,
            onScheduledCompleted = { scheduledCompleted = true }
        )

        coordinator.analyze(request(AnalysisTrigger.AUTOMATIC, MoodAnalysisWindow.PERCENT_20))
        advanceUntilIdle()

        assertEquals(listOf(AnalysisTrigger.AUTOMATIC), persisted)
        assertEquals(YamnetAnalysisStatus.COMPLETE, coordinator.state.value.status)
        assertSame(result, coordinator.state.value.result)
        assertEquals(1, coordinator.state.value.automaticCount)
        assertTrue(scheduledCompleted)
        assertTrue(messages.single().startsWith("Analysis saved"))
    }

    @Test fun resetRejectsStaleInferenceResult() = runTest {
        val gate = CompletableDeferred<YamnetAnalysisResult>()
        var persisted = false
        val coordinator = YamnetAnalysisCoordinator(
            scope = this,
            classifier = classifier { withContext(NonCancellable) { gate.await() } },
            ensureSession = { _, _ -> "session" },
            appendAnalysis = { _, _, _, _, _, _ -> persisted = true },
            onStorageMessage = {},
            onScheduledCompleted = {}
        )

        coordinator.analyze(request(AnalysisTrigger.MANUAL, null))
        runCurrent()
        coordinator.reset(resetAutomaticCount = true)
        gate.complete(result())
        advanceUntilIdle()

        assertFalse(persisted)
        assertEquals(YamnetAnalysisStatus.INPUT_INSUFFICIENT, coordinator.state.value.status)
        assertNull(coordinator.state.value.result)
    }

    @Test fun walkEndAllowsStartedResultButRejectsNewAnalysis() = runTest {
        var allowed = true
        var session = "walk-original"
        var starts = 0
        val saved = mutableListOf<String>()
        val gate = CompletableDeferred<YamnetAnalysisResult>()
        val coordinator = YamnetAnalysisCoordinator(
            scope = this, classifier = classifier { starts++; gate.await() },
            ensureSession = { _, _ -> session },
            appendAnalysis = { id, _, _, _, _, _ -> saved += id },
            onStorageMessage = {}, onScheduledCompleted = {}, analysisAllowed = { allowed }
        )
        coordinator.analyze(request(AnalysisTrigger.AUTOMATIC, null))
        runCurrent()
        allowed = false
        session = "different-session"
        gate.complete(result())
        advanceUntilIdle()
        coordinator.analyze(request(AnalysisTrigger.MANUAL, null))
        advanceUntilIdle()
        assertEquals(listOf("walk-original"), saved)
        assertEquals(1, starts)
    }

    private fun request(trigger: AnalysisTrigger, window: MoodAnalysisWindow?) = YamnetAnalysisRequest(
        media = CurrentMediaInfo(title = "Song", artist = "Artist", hasMedia = true),
        captureSessionId = 1L,
        trigger = trigger,
        moodWindow = window,
        songElapsedMs = 20_000L,
        pcmProvider = { ShortArray(16_000) }
    )

    private fun result() = YamnetAnalysisResult(
        topClasses = listOf(AudioClassScore(0, "Music", 0.9f)),
        musicMoodScores = emptyList(),
        analyzedSeconds = 1f,
        analysisTimeMs = 5L,
        segmentCount = 1
    )

    private fun classifier(block: suspend () -> YamnetAnalysisResult) = object : PlaybackAudioClassifier {
        override suspend fun classify(pcm: ShortArray, sampleRate: Int) = block()
        override fun close() = Unit
    }
}
