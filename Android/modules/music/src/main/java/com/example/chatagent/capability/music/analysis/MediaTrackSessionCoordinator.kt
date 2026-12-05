package com.example.chatagent.capability.music.analysis

import android.os.SystemClock
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.MediaTrackIdentity
import com.example.chatagent.capability.music.data.MediaAnalysisHistoryStore
import com.example.chatagent.capability.music.data.TrackSessionOpenResult

data class TrackLifecycleResult(
    val resetAnalysisCycle: Boolean = false,
    val resetAutomaticCount: Boolean = false,
    val opened: TrackSessionOpenResult? = null,
    val tempoCacheKeyToRemove: String? = null,
    val storageMessage: String? = null,
    val error: Throwable? = null
)

/** Owns active-track identity, debounce, persistence and finish/reuse policy. */
class MediaTrackSessionCoordinator(
    private val store: MediaAnalysisHistoryStore,
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime,
    private val epochNow: () -> Long = System::currentTimeMillis,
    private val recordingAllowed: () -> Boolean = { true }
) {
    var activeSessionId: String? = null
        private set
    var activeTrackKey: String? = null
        private set
    var activeTrackMedia: CurrentMediaInfo? = null
        private set
    var activeTrackStartedAtElapsedMs: Long? = null
        private set
    private var deletedActiveTrackKey: String? = null
    private var pendingTrackKey: String? = null
    private var pendingTrackMedia: CurrentMediaInfo? = null
    private var pendingTrackSinceElapsedMs: Long? = null
    private var missingMediaSinceMs: Long? = null

    val candidateTrackKey: String? get() = pendingTrackKey

    suspend fun update(media: CurrentMediaInfo, isPlaying: Boolean, wasPlaying: Boolean, captureSessionId: Long): TrackLifecycleResult {
        if (!recordingAllowed()) return finishOutsideWalk()
        val now = elapsedNow()
        if (isPlaying) {
            val trackKey = MediaTrackIdentity.keyOrNull(media)
            if (trackKey != null) {
                missingMediaSinceMs = null
                val activeMedia = activeTrackMedia
                if (activeTrackKey == null) {
                    if (!confirmCandidate(media, trackKey, now)) return TrackLifecycleResult()
                    val result = start(checkNotNull(pendingTrackMedia), checkNotNull(pendingTrackKey), captureSessionId)
                    clearCandidate()
                    return result.copy(resetAnalysisCycle = true, resetAutomaticCount = true)
                }
                if (activeMedia != null && MediaTrackIdentity.isSameTrack(activeMedia, media)) {
                    if (MediaTrackIdentity.isReplayBoundary(activeMedia, media)) {
                        finish(TRACK_REPLAYED_REASON)
                        val result = start(media, trackKey, captureSessionId)
                        clearCandidate()
                        return result.copy(resetAnalysisCycle = true, resetAutomaticCount = true)
                    }
                    activeTrackMedia = MediaTrackIdentity.merge(activeMedia, media)
                    clearCandidate()
                    return TrackLifecycleResult(resetAnalysisCycle = !wasPlaying, resetAutomaticCount = false)
                }
                if (confirmCandidate(media, trackKey, now)) {
                    val confirmedMedia = checkNotNull(pendingTrackMedia)
                    val confirmedKey = checkNotNull(pendingTrackKey)
                    finish(TRACK_CHANGED_REASON)
                    val result = start(confirmedMedia, confirmedKey, captureSessionId)
                    clearCandidate()
                    return result.copy(resetAnalysisCycle = true, resetAutomaticCount = true)
                }
                return TrackLifecycleResult(resetAnalysisCycle = !wasPlaying, resetAutomaticCount = false)
            }
        }

        clearCandidate()
        if (activeTrackKey == null) return TrackLifecycleResult()
        return when {
            media.playbackState == STOPPED_STATE -> finish(PLAYBACK_STOPPED_REASON)
            !media.hasMedia -> {
                val missingSince = missingMediaSinceMs ?: now.also { missingMediaSinceMs = it }
                if (now - missingSince >= MEDIA_SESSION_END_GRACE_MS) {
                    missingMediaSinceMs = null
                    finish(MEDIA_SESSION_ENDED_REASON)
                } else TrackLifecycleResult()
            }
            else -> TrackLifecycleResult().also { missingMediaSinceMs = null }
        }
    }

    suspend fun ensureSession(media: CurrentMediaInfo, captureSessionId: Long): String? {
        if (!recordingAllowed()) {
            finishOutsideWalk()
            return null
        }
        activeSessionId?.let { return it }
        if (MediaTrackIdentity.keyOrNull(media) == deletedActiveTrackKey) return null
        val stored = if (media.hasMedia) media else CurrentMediaInfo(
            sourceAppName = "Unknown playback", title = "Unknown playback",
            playbackState = media.playbackState, hasMedia = false
        )
        val key = MediaTrackIdentity.keyOrNull(media) ?: "unknown|${epochNow()}"
        start(stored, key, captureSessionId)
        return activeSessionId
    }

    suspend fun saveCurrentMetadata(media: CurrentMediaInfo) {
        val id = activeSessionId ?: return
        if (activeTrackMedia?.let { MediaTrackIdentity.isSameTrack(it, media) } == true) {
            store.saveMediaSessionMetadata(id, media)
        }
    }

    fun containsSession(id: String): Boolean = activeSessionId == id
    fun clearDeletedSessions(ids: Set<String>): Boolean {
        if (activeSessionId !in ids) return false
        clearActive()
        clearCandidate()
        return true
    }
    fun markDeleted(id: String, trackKey: String?) {
        if (activeSessionId == id) clearActive()
        deletedActiveTrackKey = trackKey
    }

    suspend fun finishOutsideWalk(): TrackLifecycleResult {
        clearCandidate()
        return finish("walk_recording_ended")
    }

    suspend fun finishForShutdown() {
        activeSessionId?.let { store.finishTrack(it, epochNow(), VIEW_MODEL_CLEARED_REASON) }
        clearActive()
    }

    private suspend fun start(media: CurrentMediaInfo, key: String, captureSessionId: Long): TrackLifecycleResult {
        if (!recordingAllowed()) return finishOutsideWalk()
        activeTrackKey = key
        activeTrackMedia = media
        deletedActiveTrackKey = null
        activeTrackStartedAtElapsedMs = elapsedNow()
        return runCatching { store.openTrackSession(media, key, epochNow(), REUSABLE_SESSION_MAX_AGE_MS) }
            .fold(onSuccess = { opened ->
                activeSessionId = opened.sessionId
                TrackLifecycleResult(
                    opened = opened,
                    tempoCacheKeyToRemove = if (!opened.resumedUnfinishedSession && opened.playbackCount > 1) "$captureSessionId|$key" else null,
                    storageMessage = when {
                        opened.resumedUnfinishedSession -> "Unfinished track session resumed"
                        opened.playbackCount > 1 -> "Same track replayed · play #${opened.playbackCount}"
                        else -> "New track session started"
                    }
                )
            }, onFailure = { TrackLifecycleResult(error = it, storageMessage = "Track session save failed: ${it.message}") })
    }

    private suspend fun finish(reason: String): TrackLifecycleResult {
        val id = activeSessionId
        val result = if (id == null) TrackLifecycleResult() else runCatching {
            store.finishTrack(id, epochNow(), reason)
        }.fold(
            onSuccess = { TrackLifecycleResult(storageMessage = if (it) "Track playback finished and saved to the music master" else "Track playback was already unavailable") },
            onFailure = { TrackLifecycleResult(error = it, storageMessage = "Track session finalization failed: ${it.message}") }
        )
        clearActive()
        return result
    }

    private fun confirmCandidate(media: CurrentMediaInfo, key: String, now: Long): Boolean {
        val previous = pendingTrackMedia
        if (previous == null || !MediaTrackIdentity.isSameTrack(previous, media)) {
            pendingTrackKey = key
            pendingTrackMedia = media
            pendingTrackSinceElapsedMs = now
            return false
        }
        pendingTrackMedia = MediaTrackIdentity.merge(previous, media)
        return now - (pendingTrackSinceElapsedMs ?: now) >= TRACK_CHANGE_CONFIRM_MS
    }

    private fun clearCandidate() {
        pendingTrackKey = null; pendingTrackMedia = null; pendingTrackSinceElapsedMs = null
    }
    private fun clearActive() {
        activeSessionId = null; activeTrackKey = null; activeTrackMedia = null; activeTrackStartedAtElapsedMs = null
    }

    companion object {
        private const val STOPPED_STATE = "STOPPED"
        private const val MEDIA_SESSION_END_GRACE_MS = 3_000L
        private const val TRACK_CHANGE_CONFIRM_MS = 2_000L
        private const val REUSABLE_SESSION_MAX_AGE_MS = 6 * 60 * 60 * 1_000L
        private const val TRACK_REPLAYED_REASON = "track_replayed"
        private const val TRACK_CHANGED_REASON = "track_changed"
        private const val PLAYBACK_STOPPED_REASON = "playback_stopped"
        private const val MEDIA_SESSION_ENDED_REASON = "media_session_ended"
        private const val VIEW_MODEL_CLEARED_REASON = "view_model_cleared"
    }
}
