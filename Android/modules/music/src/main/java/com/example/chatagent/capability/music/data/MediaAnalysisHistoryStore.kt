package com.example.chatagent.capability.music.data

import com.example.chatagent.capability.music.analysis.AnalysisTrigger
import com.example.chatagent.capability.music.analysis.MoodAnalysisWindow
import com.example.chatagent.capability.music.analysis.TempoAnalysisStatus
import com.example.chatagent.capability.music.analysis.YamnetAnalysisResult
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement

/** Storage boundary used by media analysis orchestration. */
interface MediaAnalysisHistoryStore {
    suspend fun openTrackSession(media: CurrentMediaInfo, trackKey: String, nowEpochMs: Long, maxAgeMs: Long): TrackSessionOpenResult
    suspend fun appendAnalysis(sessionId: String, result: YamnetAnalysisResult, trigger: AnalysisTrigger,
        moodWindow: MoodAnalysisWindow?, analyzedAtEpochMs: Long, songElapsedMs: Long)
    suspend fun deleteAnalysis(sessionId: String, analysisId: String, analyzedAtEpochMs: Long): Boolean
    suspend fun deleteTrackSession(sessionId: String): Boolean
    suspend fun finishTrack(sessionId: String, endedAtEpochMs: Long, reason: String): Boolean
    suspend fun saveTempo(sessionId: String, status: TempoAnalysisStatus, bpm: Float?, confidence: Float,
        analyzedSeconds: Float, message: String?, measurementId: String, measuredAtEpochMs: Long = System.currentTimeMillis())
    suspend fun saveItunesSupplement(sessionId: String, supplement: ItunesTrackSupplement)
    suspend fun saveMediaSessionMetadata(sessionId: String, media: CurrentMediaInfo)
    suspend fun summary(): YamnetStorageSummary
    suspend fun history(includeMetadataOnly: Boolean = false): List<YamnetTrackSession>
}
