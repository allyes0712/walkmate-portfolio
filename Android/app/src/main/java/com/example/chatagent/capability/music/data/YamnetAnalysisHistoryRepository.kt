package com.example.chatagent.capability.music.data

import android.content.Context
import com.example.chatagent.capability.music.MusicTrackCanonicalizer
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement
import com.example.chatagent.capability.music.data.PlaybackCreditCalculator
import com.example.chatagent.capability.music.data.PlaybackInterval
import com.example.chatagent.capability.music.analysis.AggregatedClassScore
import com.example.chatagent.capability.music.analysis.AnalysisTrigger
import com.example.chatagent.capability.music.analysis.AudioClassScore
import com.example.chatagent.capability.music.analysis.BpmAggregate
import com.example.chatagent.capability.music.analysis.BpmAggregateStatus
import com.example.chatagent.capability.music.analysis.BpmMeasurement
import com.example.chatagent.capability.music.analysis.BpmMeasurementDecision
import com.example.chatagent.capability.music.analysis.MoodAnalysisWindow
import com.example.chatagent.capability.music.analysis.TempoAnalysisStatus
import com.example.chatagent.capability.music.analysis.TrackAnalysisAggregate
import com.example.chatagent.capability.music.analysis.TrackAnalysisAggregator
import com.example.chatagent.capability.music.analysis.YamnetAnalysisResult
import com.example.chatagent.capability.music.data.db.MediaAggregateScoreEntity
import com.example.chatagent.capability.music.data.db.MediaAnalysisDatabase
import com.example.chatagent.capability.music.data.db.MediaAnalysisRunEntity
import com.example.chatagent.capability.music.data.db.MediaAnalysisScoreEntity
import com.example.chatagent.capability.music.data.db.MediaPlaybackEntity
import com.example.chatagent.capability.music.data.db.MediaTempoMeasurementEntity
import com.example.chatagent.capability.music.data.db.MediaTrackEntity
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.MediaTrackIdentity
import java.io.File
import java.util.UUID
import java.util.concurrent.Callable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Room-backed music analysis store. Only metadata and numeric inference results are persisted;
 * raw or encoded PCM is never written. Legacy JSON is imported once on first use.
 */
class YamnetAnalysisHistoryRepository(context: Context) : MediaAnalysisHistoryStore {
    private val appContext = context.applicationContext
    private val database = MediaAnalysisDatabase.getInstance(appContext)
    private val dao = database.mediaAnalysisDao()
    private val legacyFile = File(appContext.filesDir, LEGACY_FILE_NAME)
    private val migrationPreferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val roomMutex = Mutex()

    // Legacy files are retained during app.db consolidation; no automatic discard on open.

    suspend fun startTrack(media: CurrentMediaInfo, trackKey: String, startedAtEpochMs: Long): String =
        roomTransaction { insertNewTrack(media, trackKey, startedAtEpochMs) }

    override suspend fun openTrackSession(
        media: CurrentMediaInfo,
        trackKey: String,
        nowEpochMs: Long,
        maxAgeMs: Long
    ): TrackSessionOpenResult = roomTransaction {
        val contentKey = MusicTrackCanonicalizer.key(media.title, media.artist, media.durationMs)
        val matching = dao.findAllTracks().firstOrNull { it.matchesTrack(media, trackKey, contentKey) }
        if (matching != null) {
            val ageMs = nowEpochMs - matching.lastStartedAtEpochMs
            if (matching.endedAtEpochMs == null && matching.playbackCount > 0 && ageMs in 0..maxAgeMs) {
                return@roomTransaction TrackSessionOpenResult(
                    matching.id,
                    matching.playbackCount.coerceAtLeast(1),
                    resumedUnfinishedSession = true
                )
            }
            // A retained master can have zero playbacks after its History link was removed.
            val playbackCount = matching.playbackCount.coerceAtLeast(0) + 1
            dao.upsertTrack(
                matching.copyEntity(
                    canonicalKey = contentKey ?: matching.canonicalKey,
                    sourceApp = media.sourceAppName.ifBlank { matching.sourceApp },
                    sourcePackage = media.sourcePackage.ifBlank { matching.sourcePackage },
                    title = media.title.ifBlank { matching.title },
                    artist = media.artist.ifBlank { matching.artist },
                    album = media.album.ifBlank { matching.album },
                    durationMs = media.durationMs ?: matching.durationMs,
                    lastStartedAtEpochMs = nowEpochMs,
                    playbackCount = playbackCount,
                    endedAtEpochMs = null,
                    endReason = null
                )
            )
            dao.upsertPlayback(media.toPlayback(matching.id, nowEpochMs))
            return@roomTransaction TrackSessionOpenResult(matching.id, playbackCount, false)
        }
        val id = insertNewTrack(media, trackKey, nowEpochMs)
        TrackSessionOpenResult(id, playbackCount = 1, resumedUnfinishedSession = false)
    }

    override suspend fun appendAnalysis(
        sessionId: String,
        result: YamnetAnalysisResult,
        trigger: AnalysisTrigger,
        moodWindow: MoodAnalysisWindow?,
        analyzedAtEpochMs: Long,
        songElapsedMs: Long
    ) = roomTransaction {
        requireTrack(sessionId)
        val analysisId = UUID.randomUUID().toString()
        dao.upsertAnalysis(
            MediaAnalysisRunEntity(
                analysisId,
                sessionId,
                analyzedAtEpochMs,
                songElapsedMs,
                trigger.name,
                moodWindow?.name,
                result.analyzedSeconds,
                result.analysisTimeMs,
                result.segmentCount
            )
        )
        val soundScores = result.topClasses.sortedByDescending { it.score }
            .take(TrackAnalysisAggregator.SOUND_CLASS_LIMIT)
            .map { it.toEntity(analysisId, SCORE_TYPE_SOUND) }
        val moodScores = result.musicMoodScores.map { it.toEntity(analysisId, SCORE_TYPE_MOOD) }
        (soundScores + moodScores).takeIf(List<*>::isNotEmpty)?.let(dao::upsertScores)
        rebuildAnalysisAggregate(sessionId)
    }

    override suspend fun deleteAnalysis(sessionId: String, analysisId: String, analyzedAtEpochMs: Long): Boolean =
        roomTransaction {
            val storedId = dao.findAnalyses(sessionId).firstOrNull { it.id == analysisId }?.id
                ?: dao.findAnalysisAt(sessionId, analyzedAtEpochMs)?.id
                ?: return@roomTransaction false
            if (dao.deleteAnalysis(sessionId, storedId) == 0) return@roomTransaction false
            rebuildAnalysisAggregate(sessionId)
            true
        }

    override suspend fun deleteTrackSession(sessionId: String): Boolean = roomTransaction {
        val track = dao.findTrack(sessionId) ?: return@roomTransaction false
        dao.deleteAnalyses(sessionId)
        dao.deleteTempoMeasurements(sessionId)
        dao.deleteAggregateScores(sessionId)
        dao.upsertTrack(
            track.copyEntity(
                tempoStatus = null,
                tempoBpm = null,
                tempoConfidence = null,
                tempoAnalyzedSeconds = null,
                tempoMessage = null,
                bpmAcceptedCount = 0,
                bpmPendingOutlier = null,
                bpmPendingMeasurementId = null,
                bpmPreviousAverage = null,
                bpmAggregateStatus = BpmAggregateStatus.EMPTY.name,
                analysisCount = 0
            )
        )
        true
    }

    override suspend fun finishTrack(sessionId: String, endedAtEpochMs: Long, reason: String): Boolean =
        roomTransaction {
            val track = dao.findTrack(sessionId) ?: return@roomTransaction false
            if (track.endedAtEpochMs == null) {
                dao.upsertTrack(track.copyEntity(endedAtEpochMs = endedAtEpochMs, endReason = reason))
                dao.finishLatestPlayback(sessionId, endedAtEpochMs, reason)
            }
            true
        }

    override suspend fun saveTempo(
        sessionId: String,
        status: TempoAnalysisStatus,
        bpm: Float?,
        confidence: Float,
        analyzedSeconds: Float,
        message: String?,
        measurementId: String,
        measuredAtEpochMs: Long
    ) = roomTransaction {
        val track = requireTrack(sessionId)
        dao.upsertTrack(
            track.copyEntity(
                tempoStatus = status.name,
                tempoConfidence = confidence,
                tempoAnalyzedSeconds = analyzedSeconds,
                tempoMessage = message
            )
        )
        if (status == TempoAnalysisStatus.COMPLETED && bpm != null) {
            dao.upsertTempoMeasurement(
                MediaTempoMeasurementEntity(
                    measurementId,
                    sessionId,
                    measuredAtEpochMs,
                    bpm,
                    confidence,
                    analyzedSeconds,
                    message,
                    BpmMeasurementDecision.ACCEPTED.name
                )
            )
            rebuildBpmAggregate(sessionId)
        } else if (status == TempoAnalysisStatus.UNAVAILABLE && track.tempoBpm != null) {
            dao.upsertTrack(requireTrack(sessionId).copyEntity(tempoStatus = TempoAnalysisStatus.COMPLETED.name))
        }
    }

    override suspend fun saveItunesSupplement(sessionId: String, supplement: ItunesTrackSupplement) = roomTransaction {
        // 수정: 보충 정보로 원본 메타데이터나 곡 식별자를 변경/병합하지 않는다.
        val target = dao.findTrack(sessionId) ?: return@roomTransaction
        if (target.genre.isBlank() && supplement.genre.isNotBlank() ||
            target.releaseDate.isBlank() && supplement.releaseDate.isNotBlank() ||
            target.previewUrl.isBlank() && supplement.previewUrl.isNotBlank()
        ) {
            dao.upsertTrack(target.copyEntity(
                genre = target.genre.ifBlank { supplement.genre },
                releaseDate = target.releaseDate.ifBlank { supplement.releaseDate },
                previewUrl = target.previewUrl.ifBlank { supplement.previewUrl }
            ))
        }
    }

    override suspend fun saveMediaSessionMetadata(sessionId: String, media: CurrentMediaInfo) = roomTransaction {
        val target = dao.findTrack(sessionId) ?: return@roomTransaction
        // 수정: 늦게 도착한 원본 정보를 채우되 같은 곡의 첫 앨범아트는 유지한다.
        if (media.title.isNotBlank() && media.title != target.title ||
            media.artist.isNotBlank() && media.artist != target.artist ||
            media.album.isNotBlank() && media.album != target.album ||
            media.genre.isNotBlank() && media.genre != target.genre ||
            target.artworkUrl.isBlank() && media.artworkUrl.isNotBlank() ||
            media.durationMs != null && media.durationMs != target.durationMs
        ) {
            dao.upsertTrack(target.copyEntity(
                title = media.title.ifBlank { target.title },
                artist = media.artist.ifBlank { target.artist },
                album = media.album.ifBlank { target.album },
                artworkUrl = target.artworkUrl.ifBlank { media.artworkUrl },
                genre = media.genre.ifBlank { target.genre },
                durationMs = media.durationMs ?: target.durationMs
            ))
        }
    }

    suspend fun clearTempo(sessionId: String) = roomTransaction {
        val track = dao.findTrack(sessionId) ?: return@roomTransaction
        dao.deleteTempoMeasurements(sessionId)
        dao.upsertTrack(
            track.copyEntity(
                tempoStatus = null,
                tempoBpm = null,
                tempoConfidence = null,
                tempoAnalyzedSeconds = null,
                tempoMessage = null,
                bpmAcceptedCount = 0,
                bpmPendingOutlier = null,
                bpmPendingMeasurementId = null,
                bpmPreviousAverage = null,
                bpmAggregateStatus = BpmAggregateStatus.EMPTY.name
            )
        )
    }

    override suspend fun summary(): YamnetStorageSummary = roomCall {
        YamnetStorageSummary(dao.countStoredTracks(), dao.countAnalyses())
    }

    override suspend fun history(includeMetadataOnly: Boolean): List<YamnetTrackSession> = roomCall {
        dao.findAllTracks().filter { includeMetadataOnly || it.hasAnalysisData() }.map(::toTrackSession)
    }

    private fun insertNewTrack(
        media: CurrentMediaInfo,
        trackKey: String,
        startedAtEpochMs: Long,
        forcedId: String = UUID.randomUUID().toString(),
        playbackCount: Int = 1
    ): String {
        dao.upsertTrack(
            MediaTrackEntity(
                forcedId,
                MusicTrackCanonicalizer.key(media.title, media.artist, media.durationMs) ?: trackKey,
                media.sourcePackage,
                media.sourceAppName,
                media.title,
                media.artist,
                media.album,
                media.artworkUrl,
                null,
                null,
                media.durationMs,
                "",
                "",
                media.genre,
                "",
                startedAtEpochMs,
                startedAtEpochMs,
                playbackCount.coerceAtLeast(1),
                null,
                null,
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
        )
        dao.upsertPlayback(media.toPlayback(forcedId, startedAtEpochMs))
        return forcedId
    }

    private fun requireTrack(trackId: String): MediaTrackEntity =
        dao.findTrack(trackId) ?: error("Media analysis track not found: $trackId")

    private fun rebuildBpmAggregate(trackId: String) {
        val result = TrackAnalysisAggregator.aggregateBpm(
            dao.findTempoMeasurements(trackId).map { it.toMeasurement() }
        )
        if (result.measurements.isNotEmpty()) {
            dao.upsertTempoMeasurements(result.measurements.map { it.toEntity(trackId) })
        }
        val track = requireTrack(trackId)
        val aggregate = result.aggregate
        dao.upsertTrack(
            track.copyEntity(
                tempoStatus = if (aggregate.averageBpm != null) TempoAnalysisStatus.COMPLETED.name else track.tempoStatus,
                tempoBpm = aggregate.averageBpm,
                bpmAcceptedCount = aggregate.acceptedCount,
                bpmPendingOutlier = aggregate.pendingOutlierBpm,
                bpmPendingMeasurementId = aggregate.pendingMeasurementId,
                bpmPreviousAverage = aggregate.previousAverageBpm,
                bpmAggregateStatus = aggregate.status.name
            )
        )
    }

    private fun rebuildAnalysisAggregate(trackId: String) {
        val analyses = dao.findAnalyses(trackId)
        val scoresByAnalysis = dao.findScoresForTrack(trackId).groupBy { it.analysisId }
        val soundInputs = analyses.map { analysis ->
            scoresByAnalysis[analysis.id].orEmpty()
                .filter { it.scoreType == SCORE_TYPE_SOUND }
                .map { it.toScore() }
                .sortedByDescending { it.score }
                .take(TrackAnalysisAggregator.SOUND_CLASS_LIMIT)
        }
        val moodInputs = analyses.map { analysis ->
            scoresByAnalysis[analysis.id].orEmpty()
                .filter { it.scoreType == SCORE_TYPE_MOOD }
                .map { it.toScore() }
        }
        val soundAggregate = TrackAnalysisAggregator.aggregateScores(soundInputs)
        val moodAggregate = TrackAnalysisAggregator.aggregateScores(moodInputs, limit = Int.MAX_VALUE)
        dao.deleteAggregateScores(trackId)
        val aggregateEntities = soundAggregate.map { it.toEntity(trackId, SCORE_TYPE_SOUND) } +
            moodAggregate.map { it.toEntity(trackId, SCORE_TYPE_MOOD) }
        aggregateEntities.takeIf(List<*>::isNotEmpty)?.let(dao::upsertAggregateScores)
        dao.upsertTrack(requireTrack(trackId).copyEntity(analysisCount = analyses.size))
    }

    private fun reconcilePlaybackCount(trackId: String) {
        val playbacks = dao.findPlaybacks(trackId)
        val analysisPlaybacks = playbacks.filter { it.contextType == PLAYBACK_CONTEXT_ANALYSIS }
            .map { PlaybackInterval(it.startedAtEpochMs, it.endedAtEpochMs, it.playCount) }
        val reconciled = playbacks.map { playback ->
            if (playback.contextType != PLAYBACK_CONTEXT_WALK) return@map playback
            val creditedCount = PlaybackCreditCalculator.creditedWalkPlayCount(
                playback.observedPlayCount,
                playback.startedAtEpochMs,
                playback.endedAtEpochMs,
                analysisPlaybacks
            )
            if (creditedCount == playback.playCount) playback else MediaPlaybackEntity(
                playback.id,
                playback.trackId,
                playback.historyId,
                playback.contextType,
                playback.observedPlayCount,
                creditedCount,
                playback.startedAtEpochMs,
                playback.endedAtEpochMs,
                playback.endReason,
                playback.sourcePackage,
                playback.sourceApp
            )
        }
        reconciled.filterIndexed { index, value -> value !== playbacks[index] }
            .takeIf(List<*>::isNotEmpty)
            ?.let(dao::upsertPlaybackRows)
        dao.upsertTrack(
            requireTrack(trackId).copyEntity(
                playbackCount = reconciled.sumOf { it.playCount.coerceAtLeast(0) }
            )
        )
    }

    private fun toTrackSession(track: MediaTrackEntity): YamnetTrackSession {
        val tempoMeasurements = dao.findTempoMeasurements(track.id).map { it.toMeasurement() }
        val aggregateScores = dao.findAggregateScores(track.id)
        val analyses = dao.findAnalyses(track.id).map { analysis ->
            val scores = dao.findScores(analysis.id)
            YamnetSavedAnalysis(
                id = analysis.id,
                analyzedAtEpochMs = analysis.analyzedAtEpochMs,
                songElapsedMs = analysis.songElapsedMs,
                trigger = enumValueOrDefault(analysis.trigger, AnalysisTrigger.MANUAL),
                moodWindow = analysis.moodWindow?.let { enumValueOrNull<MoodAnalysisWindow>(it) },
                analyzedSeconds = analysis.analyzedSeconds,
                analysisTimeMs = analysis.analysisTimeMs,
                segmentCount = analysis.segmentCount,
                topClasses = scores.filter { it.scoreType == SCORE_TYPE_SOUND }.map { it.toScore() },
                musicMoodScores = scores.filter { it.scoreType == SCORE_TYPE_MOOD }.map { it.toScore() }
            )
        }
        return YamnetTrackSession(
            id = track.id,
            sourcePackage = track.sourcePackage,
            sourceApp = track.sourceApp,
            title = track.title,
            artist = track.artist,
            album = track.album,
            artworkUrl = track.artworkUrl,
            externalTrackId = track.externalTrackId,
            collectionId = track.collectionId,
            durationMs = track.durationMs,
            trackViewUrl = track.trackViewUrl,
            previewUrl = track.previewUrl,
            genre = track.genre,
            releaseDate = track.releaseDate,
            startedAtEpochMs = track.startedAtEpochMs,
            lastStartedAtEpochMs = track.lastStartedAtEpochMs,
            playbackCount = track.playbackCount,
            endedAtEpochMs = track.endedAtEpochMs,
            endReason = track.endReason,
            tempoStatus = track.tempoStatus?.let { enumValueOrNull<TempoAnalysisStatus>(it) },
            tempoBpm = track.tempoBpm,
            tempoConfidence = track.tempoConfidence,
            tempoAnalyzedSeconds = track.tempoAnalyzedSeconds,
            tempoMessage = track.tempoMessage,
            tempoMeasurements = tempoMeasurements,
            aggregate = TrackAnalysisAggregate(
                bpm = BpmAggregate(
                    averageBpm = track.tempoBpm,
                    acceptedCount = track.bpmAcceptedCount,
                    pendingOutlierBpm = track.bpmPendingOutlier,
                    pendingMeasurementId = track.bpmPendingMeasurementId,
                    previousAverageBpm = track.bpmPreviousAverage,
                    status = enumValueOrDefault(track.bpmAggregateStatus, BpmAggregateStatus.EMPTY)
                ),
                soundClasses = aggregateScores.filter { it.scoreType == SCORE_TYPE_SOUND }
                    .map { it.toAggregateScore() },
                moods = aggregateScores.filter { it.scoreType == SCORE_TYPE_MOOD }
                    .map { it.toAggregateScore() },
                analysisCount = track.analysisCount
            ),
            analyses = analyses
        )
    }

    private fun discardLegacyAnalysisJsonOnce() {
        if (migrationPreferences.getBoolean(LEGACY_DISCARD_KEY, false)) return
        if (legacyFile.exists() && !legacyFile.delete()) return
        migrationPreferences.edit().putBoolean(LEGACY_DISCARD_KEY, true).commit()
    }

    private fun MediaTrackEntity.matchesTrack(
        media: CurrentMediaInfo,
        trackKey: String,
        contentKey: String?
    ): Boolean {
        if (canonicalKey == trackKey || (contentKey != null && canonicalKey == contentKey)) return true
        val storedMedia = CurrentMediaInfo(
            sourcePackage = sourcePackage,
            sourceAppName = sourceApp,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            hasMedia = true
        )
        if (MediaTrackIdentity.isSameTrack(storedMedia, media)) return true
        return MusicTrackCanonicalizer.metadataMatches(
            title,
            artist,
            durationMs,
            media.title,
            media.artist,
            media.durationMs
        )
    }

    private fun MediaTrackEntity.hasAnalysisData(): Boolean = analysisCount > 0 || tempoStatus != null

    private fun CurrentMediaInfo.toPlayback(trackId: String, startedAtEpochMs: Long) = MediaPlaybackEntity(
        UUID.randomUUID().toString(),
        trackId,
        null,
        PLAYBACK_CONTEXT_ANALYSIS,
        1,
        1,
        startedAtEpochMs,
        null,
        null,
        sourcePackage,
        sourceAppName
    )

    private fun AudioClassScore.toEntity(analysisId: String, scoreType: String) =
        MediaAnalysisScoreEntity(analysisId, scoreType, index, label, score)

    private fun MediaAnalysisScoreEntity.toScore() = AudioClassScore(classIndex, label, score)

    private fun AggregatedClassScore.toEntity(trackId: String, scoreType: String) = MediaAggregateScoreEntity(
        trackId, scoreType, index, label, averageScore, averageWhenPresent, presentCount, analysisCount
    )

    private fun MediaAggregateScoreEntity.toAggregateScore() = AggregatedClassScore(
        classIndex, label, averageScore, averageWhenPresent, presentCount, analysisCount
    )

    private fun MediaTempoMeasurementEntity.toMeasurement() = BpmMeasurement(
        id,
        measuredAtEpochMs,
        bpm,
        confidence,
        analyzedSeconds,
        message,
        enumValueOrDefault(decision, BpmMeasurementDecision.ACCEPTED)
    )

    private fun BpmMeasurement.toEntity(trackId: String) = MediaTempoMeasurementEntity(
        id, trackId, measuredAtEpochMs, bpm, confidence, analyzedSeconds, message, decision.name
    )

    private fun MediaTrackEntity.copyEntity(
        canonicalKey: String = this.canonicalKey,
        sourcePackage: String = this.sourcePackage,
        sourceApp: String = this.sourceApp,
        title: String = this.title,
        artist: String = this.artist,
        album: String = this.album,
        artworkUrl: String = this.artworkUrl,
        externalTrackId: Long? = this.externalTrackId,
        collectionId: Long? = this.collectionId,
        durationMs: Long? = this.durationMs,
        trackViewUrl: String = this.trackViewUrl,
        previewUrl: String = this.previewUrl,
        genre: String = this.genre,
        releaseDate: String = this.releaseDate,
        startedAtEpochMs: Long = this.startedAtEpochMs,
        lastStartedAtEpochMs: Long = this.lastStartedAtEpochMs,
        playbackCount: Int = this.playbackCount,
        endedAtEpochMs: Long? = this.endedAtEpochMs,
        endReason: String? = this.endReason,
        tempoStatus: String? = this.tempoStatus,
        tempoBpm: Float? = this.tempoBpm,
        tempoConfidence: Float? = this.tempoConfidence,
        tempoAnalyzedSeconds: Float? = this.tempoAnalyzedSeconds,
        tempoMessage: String? = this.tempoMessage,
        bpmAcceptedCount: Int = this.bpmAcceptedCount,
        bpmPendingOutlier: Float? = this.bpmPendingOutlier,
        bpmPendingMeasurementId: String? = this.bpmPendingMeasurementId,
        bpmPreviousAverage: Float? = this.bpmPreviousAverage,
        bpmAggregateStatus: String = this.bpmAggregateStatus,
        analysisCount: Int = this.analysisCount
    ) = MediaTrackEntity(
        id,
        canonicalKey,
        sourcePackage,
        sourceApp,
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

    private inline fun <reified T : Enum<T>> enumValueOrNull(value: String): T? =
        runCatching { enumValueOf<T>(value) }.getOrNull()

    private inline fun <reified T : Enum<T>> enumValueOrDefault(value: String, fallback: T): T =
        enumValueOrNull<T>(value) ?: fallback

    private suspend fun <T> roomCall(block: () -> T): T = withContext(Dispatchers.IO) {
        roomMutex.withLock { block() }
    }

    private suspend fun <T> roomTransaction(block: () -> T): T = roomCall {
        database.runInTransaction(Callable(block))
    }

    companion object {
        const val FILE_NAME = "media_analysis.db"
        private const val LEGACY_FILE_NAME = "yamnet_analysis_history.json"
        private const val PREFERENCES_NAME = "media_analysis_room_migration"
        private const val LEGACY_DISCARD_KEY = "legacy_analysis_discarded_v1"
        private const val SCORE_TYPE_SOUND = "SOUND"
        private const val SCORE_TYPE_MOOD = "MOOD"
        private const val PLAYBACK_CONTEXT_ANALYSIS = "ANALYSIS"
        private const val PLAYBACK_CONTEXT_WALK = "WALK"
    }
}
