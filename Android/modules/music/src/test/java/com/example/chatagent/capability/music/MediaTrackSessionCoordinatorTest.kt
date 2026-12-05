package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.data.*
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MediaTrackSessionCoordinatorTest {
    @Test fun stableCandidateStartsOnlyAfterConfirmationWindow() = runTest {
        val store = FakeAnalysisStore()
        var elapsed = 1_000L
        val coordinator = MediaTrackSessionCoordinator(store, { elapsed }, { 10_000L })
        val media = playing("Song")

        assertNull(coordinator.update(media, true, false, 7).opened)
        elapsed += 2_000L
        val result = coordinator.update(media, true, true, 7)

        assertEquals("session-1", result.opened?.sessionId)
        assertTrue(result.resetAnalysisCycle)
        assertEquals(1, store.openCount)
    }

    @Test fun replayFinishesOldSessionAndStartsAnother() = runTest {
        val store = FakeAnalysisStore()
        var elapsed = 0L
        val coordinator = MediaTrackSessionCoordinator(store, { elapsed }, { 20_000L })
        val nearEnd = playing("Song").copy(durationMs = 200_000L, playbackPositionMs = 198_000L)
        coordinator.update(nearEnd, true, false, 1)
        elapsed = 2_000L
        coordinator.update(nearEnd, true, true, 1)

        val restarted = nearEnd.copy(playbackPositionMs = 500L)
        val result = coordinator.update(restarted, true, true, 1)

        assertEquals(2, store.openCount)
        assertEquals(listOf("track_replayed"), store.finishReasons)
        assertEquals("session-2", coordinator.activeSessionId)
        assertTrue(result.resetAutomaticCount)
    }

    @Test fun explicitlyDeletedCurrentTrackIsNotRecreatedByLateAnalysis() = runTest {
        val store = FakeAnalysisStore()
        var elapsed = 0L
        val coordinator = MediaTrackSessionCoordinator(store, { elapsed }, { 30_000L })
        val media = playing("Song")
        coordinator.update(media, true, false, 1)
        elapsed = 2_000L
        coordinator.update(media, true, true, 1)
        val id = checkNotNull(coordinator.activeSessionId)
        val key = checkNotNull(coordinator.activeTrackKey)

        coordinator.markDeleted(id, key)

        assertNull(coordinator.ensureSession(media, 1))
        assertEquals(1, store.openCount)
    }

    @Test fun outsideWalkCannotCreateSessionsFromPollingOrLateAnalysis() = runTest {
        val store = FakeAnalysisStore()
        var elapsed = 0L
        val coordinator = MediaTrackSessionCoordinator(store, { elapsed }, { 10_000L }, { false })
        coordinator.update(playing("Song"), true, false, 1)
        elapsed = 5_000L
        coordinator.update(playing("Song"), true, true, 1)
        assertNull(coordinator.ensureSession(playing("Song"), 1))
        assertEquals(0, store.openCount)
    }

    @Test fun endingWalkClosesPlaybackAndResumeRequiresNewConfirmation() = runTest {
        val store = FakeAnalysisStore()
        var elapsed = 0L
        var allowed = true
        val coordinator = MediaTrackSessionCoordinator(store, { elapsed }, { 10_000L }, { allowed })
        val media = playing("Song")
        coordinator.update(media, true, false, 1)
        elapsed = 2_000L
        coordinator.update(media, true, true, 1)
        assertEquals(1, store.openCount)
        allowed = false
        coordinator.finishOutsideWalk()
        assertNull(coordinator.activeSessionId)
        assertNull(coordinator.ensureSession(media, 1))
        assertEquals(listOf("walk_recording_ended"), store.finishReasons)
        allowed = true
        assertNull(coordinator.update(media, true, false, 2).opened)
        elapsed += 2_000L
        assertNotNull(coordinator.update(media, true, true, 2).opened)
        assertEquals(2, store.openCount)
    }

    @Test fun pendingCandidateDoesNotSurviveWalkEnd() = runTest {
        val store = FakeAnalysisStore()
        var elapsed = 0L
        var allowed = true
        val coordinator = MediaTrackSessionCoordinator(store, { elapsed }, { 10_000L }, { allowed })
        coordinator.update(playing("Song"), true, false, 1)
        allowed = false
        elapsed = 5_000L
        coordinator.update(playing("Song"), true, true, 1)
        allowed = true
        assertNull(coordinator.update(playing("Song"), true, true, 2).opened)
        assertEquals(0, store.openCount)
    }

    private fun playing(title: String) = CurrentMediaInfo(
        sourcePackage = "player", title = title, artist = "Artist",
        playbackState = "PLAYING", hasMedia = true
    )
}

private class FakeAnalysisStore : MediaAnalysisHistoryStore {
    var openCount = 0
    val finishReasons = mutableListOf<String>()
    override suspend fun openTrackSession(media: CurrentMediaInfo, trackKey: String, nowEpochMs: Long, maxAgeMs: Long) =
        TrackSessionOpenResult("session-${++openCount}", openCount, false)
    override suspend fun finishTrack(sessionId: String, endedAtEpochMs: Long, reason: String): Boolean {
        finishReasons += reason; return true
    }
    override suspend fun appendAnalysis(sessionId: String, result: YamnetAnalysisResult, trigger: AnalysisTrigger,
        moodWindow: MoodAnalysisWindow?, analyzedAtEpochMs: Long, songElapsedMs: Long) = Unit
    override suspend fun deleteAnalysis(sessionId: String, analysisId: String, analyzedAtEpochMs: Long) = false
    override suspend fun deleteTrackSession(sessionId: String) = false
    override suspend fun saveTempo(sessionId: String, status: TempoAnalysisStatus, bpm: Float?, confidence: Float,
        analyzedSeconds: Float, message: String?, measurementId: String, measuredAtEpochMs: Long) = Unit
    override suspend fun saveItunesSupplement(sessionId: String, supplement: ItunesTrackSupplement) = Unit
    override suspend fun saveMediaSessionMetadata(sessionId: String, media: CurrentMediaInfo) = Unit
    override suspend fun summary() = YamnetStorageSummary(0, 0)
    override suspend fun history(includeMetadataOnly: Boolean) = emptyList<YamnetTrackSession>()
}
