package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.*
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.data.*
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MediaAnalysisStorageCoordinatorTest {
    @Test fun deleteRefreshesCountsAndReportsChange() = runTest {
        val store = StorageFake(trackCount = 2, analysisCount = 3)
        val coordinator = MediaAnalysisStorageCoordinator(store)

        val result = coordinator.deleteAnalysis("track", "analysis", 1L)

        assertTrue(result.changed)
        assertEquals(2, result.trackCount)
        assertEquals(2, result.analysisCount)
        assertEquals("Selected analysis deleted", result.message)
    }

    @Test fun failedDeleteKeepsSnapshotAndReturnsFailureMessage() = runTest {
        val store = StorageFake(trackCount = 1, analysisCount = 1, deleteFailure = true)

        val result = MediaAnalysisStorageCoordinator(store).deleteTrack("track")

        assertFalse(result.changed)
        assertEquals(1, result.trackCount)
        assertTrue(result.message.startsWith("Track session deletion failed:"))
    }
}

private class StorageFake(
    var trackCount: Int,
    var analysisCount: Int,
    private val deleteFailure: Boolean = false
) : MediaAnalysisHistoryStore {
    override suspend fun deleteAnalysis(sessionId: String, analysisId: String, analyzedAtEpochMs: Long): Boolean {
        analysisCount--; return true
    }
    override suspend fun deleteTrackSession(sessionId: String): Boolean {
        if (deleteFailure) error("storage unavailable")
        analysisCount = 0; return true
    }
    override suspend fun summary() = YamnetStorageSummary(trackCount, analysisCount)
    override suspend fun history(includeMetadataOnly: Boolean) = emptyList<YamnetTrackSession>()
    override suspend fun openTrackSession(media: CurrentMediaInfo, trackKey: String, nowEpochMs: Long, maxAgeMs: Long) =
        TrackSessionOpenResult("id", 1, false)
    override suspend fun appendAnalysis(sessionId: String, result: YamnetAnalysisResult, trigger: AnalysisTrigger,
        moodWindow: MoodAnalysisWindow?, analyzedAtEpochMs: Long, songElapsedMs: Long) = Unit
    override suspend fun finishTrack(sessionId: String, endedAtEpochMs: Long, reason: String) = true
    override suspend fun saveTempo(sessionId: String, status: TempoAnalysisStatus, bpm: Float?, confidence: Float,
        analyzedSeconds: Float, message: String?, measurementId: String, measuredAtEpochMs: Long) = Unit
    override suspend fun saveItunesSupplement(sessionId: String, supplement: ItunesTrackSupplement) = Unit
    override suspend fun saveMediaSessionMetadata(sessionId: String, media: CurrentMediaInfo) = Unit
}
