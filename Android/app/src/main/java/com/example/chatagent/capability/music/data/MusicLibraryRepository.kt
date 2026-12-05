package com.example.chatagent.capability.music.data

import android.content.Context
import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.MusicTrackCanonicalizer
import com.example.chatagent.capability.music.analysis.BpmAggregateStatus
import com.example.chatagent.capability.music.data.db.MediaAnalysisDatabase
import com.example.chatagent.capability.music.data.db.MediaPlaybackEntity
import com.example.chatagent.capability.music.data.db.MediaTrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Writes metadata-only walk captures into the same master used by audio analysis. */
class MusicLibraryRepository(private val database: com.example.chatagent.platform.database.AppDatabase) {
    constructor(context: Context) : this(MediaAnalysisDatabase.getInstance(context.applicationContext))
    private val dao = database.mediaAnalysisDao()

    suspend fun recordWalkPlaybacks(
        historyId: String,
        walkStartedAtEpochMs: Long,
        walkEndedAtEpochMs: Long,
        playlist: List<CapturedMedia>
    ) = withContext(Dispatchers.IO) {
        database.runInTransaction {
            playlist.filter { it.hasStorableIdentity() }.forEach { media ->
                recordWalkTrack(historyId, walkStartedAtEpochMs, walkEndedAtEpochMs, media)
            }
        }
    }

    suspend fun removeHistoryPlaybacks(historyIds: Collection<String>) = withContext(Dispatchers.IO) { removeHistoryPlaybacksNow(historyIds) }

    /** Remove History links, not the reusable music master or its analysis. */
    fun removeHistoryPlaybacksNow(historyIds: Collection<String>) {
        if (historyIds.isEmpty()) return
        database.runInTransaction {
            historyIds.distinct().forEach { historyId ->
                dao.findPlaybacksForHistory(historyId).forEach { playback ->
                    dao.deletePlayback(playback.id)
                    dao.decrementPlaybackCount(playback.trackId, playback.playCount.coerceAtLeast(0))
                }
            }
        }
    }


    /** Clear selected History music while retaining music masters and their analysis. */
    suspend fun deleteHistoryMusicForRecapture(historyId: String, media: CapturedMedia? = null): Set<String> = withContext(Dispatchers.IO) { deleteHistoryMusicForRecaptureNow(historyId, media) }

    fun deleteHistoryMusicForRecaptureNow(historyId: String, media: CapturedMedia? = null): Set<String> {
        database.runInTransaction {
            val links = dao.findPlaybacksForHistory(historyId).filter { playback ->
                media == null || dao.findTrack(playback.trackId)?.let { track ->
                    MusicTrackCanonicalizer.metadataMatches(track.title, track.artist, track.durationMs,
                        media.title, media.artist, media.durationMs)
                } == true
            }
            links.forEach {
                dao.deletePlayback(it.id)
                dao.decrementPlaybackCount(it.trackId, it.playCount.coerceAtLeast(0))
            }
        }
        // Compatibility return value: no music master is deleted by History recapture.
        return emptySet()
    }


    /** Replace only this History's playback links atomically, retaining shared analysis masters. */
    suspend fun syncHistoryPlaybacks(
        historyId: String,
        startedAt: Long,
        endedAt: Long,
        playlist: List<CapturedMedia>
    ) = withContext(Dispatchers.IO) { syncHistoryPlaybacksNow(historyId, startedAt, endedAt, playlist) }

    fun syncHistoryPlaybacksNow(
        historyId: String,
        startedAt: Long,
        endedAt: Long,
        playlist: List<CapturedMedia>
    ) {
        database.runInTransaction {
            dao.findPlaybacksForHistory(historyId).forEach {
                dao.deletePlayback(it.id)
                dao.decrementPlaybackCount(it.trackId, it.playCount.coerceAtLeast(0))
            }
            playlist.filter { it.hasStorableIdentity() }.forEach {
                recordWalkTrack(historyId, startedAt, endedAt, it)
            }
        }
    }


    /** 임시 History 재수집 도구가 갱신한 메타데이터를 기존 WALK 마스터에도 반영한다. */
    suspend fun refreshWalkTrackMetadata(
        historyId: String,
        original: CapturedMedia,
        refreshed: CapturedMedia
    ): Boolean = withContext(Dispatchers.IO) {
        val track = dao.findPlaybacksForHistory(historyId)
            .asSequence()
            .mapNotNull { dao.findTrack(it.trackId) }
            .firstOrNull {
                it.title.trim().equals(original.title.trim(), ignoreCase = true) &&
                    it.artist.trim().equals(original.artist.trim(), ignoreCase = true)
            } ?: return@withContext false

        val canonicalKey = MusicTrackCanonicalizer.key(
            refreshed.title,
            refreshed.artist,
            refreshed.durationMs,
            refreshed.externalTrackId
        ) ?: track.canonicalKey
        dao.upsertTrack(track.withRefreshedMetadata(refreshed, canonicalKey))
        true
    }

    private fun recordWalkTrack(
        historyId: String,
        walkStartedAtEpochMs: Long,
        walkEndedAtEpochMs: Long,
        media: CapturedMedia
    ) {
        val canonicalKey = MusicTrackCanonicalizer.key(
            media.title,
            media.artist,
            media.durationMs,
            media.externalTrackId
        )
        val track = media.externalTrackId?.let(dao::findTrackByExternalId)
            ?: canonicalKey?.let { key -> dao.findAllTracks().firstOrNull { it.canonicalKey == key } }
            ?: dao.findAllTracks().firstOrNull { stored ->
                MusicTrackCanonicalizer.metadataMatches(
                    stored.title,
                    stored.artist,
                    stored.durationMs,
                    media.title,
                    media.artist,
                    media.durationMs
                )
            }

        val trackId = track?.id ?: UUID.randomUUID().toString()
        val playbackId = "walk:$historyId:$trackId"
        if (dao.findPlayback(playbackId) != null) return

        val analysisPlaybacks = track?.let { stored ->
            dao.findPlaybacks(stored.id)
                .filter { it.contextType == PLAYBACK_CONTEXT_ANALYSIS }
                .map { playback ->
                    PlaybackInterval(
                        playback.startedAtEpochMs,
                        playback.endedAtEpochMs,
                        playback.playCount
                    )
                }
        }.orEmpty()
        val capturedPlayCount = media.playCount.coerceAtLeast(1)
        val additionalPlayCount = PlaybackCreditCalculator.creditedWalkPlayCount(
            capturedPlayCount,
            walkStartedAtEpochMs,
            walkEndedAtEpochMs,
            analysisPlaybacks
        )

        val updated = if (track == null) {
            media.toNewTrack(
                id = trackId,
                canonicalKey = canonicalKey ?: "walk:$historyId:$trackId",
                startedAtEpochMs = walkStartedAtEpochMs,
                endedAtEpochMs = walkEndedAtEpochMs,
                playbackCount = capturedPlayCount
            )
        } else {
            track.withWalkMetadata(
                media = media,
                canonicalKey = canonicalKey ?: track.canonicalKey,
                walkStartedAtEpochMs = walkStartedAtEpochMs,
                walkEndedAtEpochMs = walkEndedAtEpochMs,
                additionalPlayCount = additionalPlayCount
            )
        }
        dao.upsertTrack(updated)
        dao.upsertPlayback(
            MediaPlaybackEntity(
                playbackId,
                trackId,
                historyId,
                PLAYBACK_CONTEXT_WALK,
                capturedPlayCount,
                if (track == null) capturedPlayCount else additionalPlayCount,
                walkStartedAtEpochMs,
                walkEndedAtEpochMs,
                PLAYBACK_END_REASON,
                media.sourcePackage,
                media.appName
            )
        )
    }

    private fun CapturedMedia.hasStorableIdentity(): Boolean =
        hasMedia && title.isNotBlank() && artist.isNotBlank() && title != "재생 중인 미디어 없음"

    private fun CapturedMedia.toNewTrack(
        id: String,
        canonicalKey: String,
        startedAtEpochMs: Long,
        endedAtEpochMs: Long,
        playbackCount: Int
    ) = MediaTrackEntity(
        id,
        canonicalKey,
        sourcePackage,
        appName,
        title,
        artist,
        album,
        artworkUrl,
        externalTrackId,
        collectionId,
        durationMs,
        trackViewUrl,
        previewUrl,
        genre,
        releaseDate,
        startedAtEpochMs,
        startedAtEpochMs,
        playbackCount,
        endedAtEpochMs,
        PLAYBACK_END_REASON,
        null,
        null,
        null,
        null,
        null,
        0,
        null,
        null,
        null,
        BpmAggregateStatus.EMPTY.name,
        0
    )

    private fun MediaTrackEntity.withWalkMetadata(
        media: CapturedMedia,
        canonicalKey: String,
        walkStartedAtEpochMs: Long,
        walkEndedAtEpochMs: Long,
        additionalPlayCount: Int
    ) = MediaTrackEntity(
        id,
        canonicalKey,
        media.sourcePackage.ifBlank { sourcePackage },
        media.appName.ifBlank { sourceApp },
        media.title.ifBlank { title },
        media.artist.ifBlank { artist },
        media.album.ifBlank { album },
        media.artworkUrl.ifBlank { artworkUrl },
        media.externalTrackId ?: externalTrackId,
        media.collectionId ?: collectionId,
        media.durationMs ?: durationMs,
        media.trackViewUrl.ifBlank { trackViewUrl },
        media.previewUrl.ifBlank { previewUrl },
        media.genre.ifBlank { genre },
        media.releaseDate.ifBlank { releaseDate },
        minOf(startedAtEpochMs, walkStartedAtEpochMs),
        maxOf(lastStartedAtEpochMs, walkStartedAtEpochMs),
        playbackCount.coerceAtLeast(0) + additionalPlayCount,
        if (endedAtEpochMs == null) null else maxOf(endedAtEpochMs, walkEndedAtEpochMs),
        if (endedAtEpochMs == null) endReason else PLAYBACK_END_REASON,
        tempoStatus,
        tempoBpm,
        tempoConfidence,
        tempoAnalyzedSeconds,
        tempoMessage,
        bpmAcceptedCount,
        bpmPendingOutlier,
        bpmPendingMeasurementId,
        bpmPreviousAverage,
        bpmAggregateStatus,
        analysisCount
    )

    private fun MediaTrackEntity.withRefreshedMetadata(
        media: CapturedMedia,
        canonicalKey: String
    ) = MediaTrackEntity(
        id,
        canonicalKey,
        media.sourcePackage.ifBlank { sourcePackage },
        media.appName.ifBlank { sourceApp },
        media.title.ifBlank { title },
        media.artist.ifBlank { artist },
        media.album.ifBlank { album },
        media.artworkUrl.ifBlank { artworkUrl },
        media.externalTrackId ?: externalTrackId,
        media.collectionId ?: collectionId,
        media.durationMs ?: durationMs,
        media.trackViewUrl.ifBlank { trackViewUrl },
        media.previewUrl.ifBlank { previewUrl },
        media.genre.ifBlank { genre },
        media.releaseDate.ifBlank { releaseDate },
        startedAtEpochMs,
        lastStartedAtEpochMs,
        playbackCount,
        endedAtEpochMs,
        endReason,
        tempoStatus,
        tempoBpm,
        tempoConfidence,
        tempoAnalyzedSeconds,
        tempoMessage,
        bpmAcceptedCount,
        bpmPendingOutlier,
        bpmPendingMeasurementId,
        bpmPreviousAverage,
        bpmAggregateStatus,
        analysisCount
    )

    private companion object {
        const val PLAYBACK_CONTEXT_ANALYSIS = "ANALYSIS"
        const val PLAYBACK_CONTEXT_WALK = "WALK"
        const val PLAYBACK_END_REASON = "WALK_FINISHED"
    }
}
