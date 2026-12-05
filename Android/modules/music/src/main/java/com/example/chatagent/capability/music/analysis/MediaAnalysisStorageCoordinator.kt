package com.example.chatagent.capability.music.analysis

import com.example.chatagent.capability.music.data.MediaAnalysisHistoryStore
import com.example.chatagent.capability.music.data.YamnetTrackSession

data class MediaStorageSnapshot(
    val trackCount: Int,
    val analysisCount: Int,
    val sessions: List<YamnetTrackSession>,
    val message: String,
    val changed: Boolean = false
)

/** Combines storage commands with the refreshed history snapshot shown by the UI. */
class MediaAnalysisStorageCoordinator(private val store: MediaAnalysisHistoryStore) {
    suspend fun refresh(message: String): MediaStorageSnapshot {
        val summary = store.summary()
        return MediaStorageSnapshot(summary.trackSessionCount, summary.analysisCount, store.history(), message)
    }

    suspend fun deleteAnalysis(sessionId: String, analysisId: String, analyzedAtEpochMs: Long): MediaStorageSnapshot {
        val outcome = runCatching { store.deleteAnalysis(sessionId, analysisId, analyzedAtEpochMs) }
        val message = when {
            outcome.isFailure -> "Analysis deletion failed: ${outcome.exceptionOrNull()?.message}"
            outcome.getOrDefault(false) -> "Selected analysis deleted"
            else -> "Analysis was already removed"
        }
        return refresh(message).copy(changed = outcome.getOrDefault(false))
    }

    suspend fun deleteTrack(sessionId: String): MediaStorageSnapshot {
        val outcome = runCatching { store.deleteTrackSession(sessionId) }
        val message = when {
            outcome.isFailure -> "Track session deletion failed: ${outcome.exceptionOrNull()?.message}"
            outcome.getOrDefault(false) -> "Track analyses deleted; music master retained"
            else -> "Track analysis was already removed"
        }
        return refresh(message).copy(changed = outcome.getOrDefault(false))
    }
}
