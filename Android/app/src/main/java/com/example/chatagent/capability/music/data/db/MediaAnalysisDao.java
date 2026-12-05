package com.example.chatagent.capability.music.data.db;

import androidx.room.Dao;
import androidx.room.Query;
import androidx.room.Upsert;

import java.util.List;

@Dao
public interface MediaAnalysisDao {
    @Upsert
    void upsertTrack(MediaTrackEntity track);

    @Upsert
    void upsertPlayback(MediaPlaybackEntity playback);

    @Upsert
    void upsertPlaybackRows(List<MediaPlaybackEntity> playbacks);

    @Upsert
    void upsertAnalysis(MediaAnalysisRunEntity analysis);

    @Upsert
    void upsertScores(List<MediaAnalysisScoreEntity> scores);

    @Upsert
    void upsertTempoMeasurement(MediaTempoMeasurementEntity measurement);

    @Upsert
    void upsertTempoMeasurements(List<MediaTempoMeasurementEntity> measurements);

    @Upsert
    void upsertAggregateScores(List<MediaAggregateScoreEntity> scores);

    @Query("SELECT * FROM music_tracks ORDER BY lastStartedAtEpochMs DESC")
    List<MediaTrackEntity> findAllTracks();

    @Query("SELECT * FROM music_tracks WHERE id = :trackId LIMIT 1")
    MediaTrackEntity findTrack(String trackId);

    @Query("SELECT * FROM music_tracks WHERE externalTrackId = :externalTrackId ORDER BY lastStartedAtEpochMs DESC LIMIT 1")
    MediaTrackEntity findTrackByExternalId(long externalTrackId);

    @Query("SELECT * FROM media_playbacks WHERE id = :playbackId LIMIT 1")
    MediaPlaybackEntity findPlayback(String playbackId);

    @Query("SELECT * FROM media_playbacks WHERE trackId = :trackId ORDER BY startedAtEpochMs DESC")
    List<MediaPlaybackEntity> findPlaybacks(String trackId);

    @Query("SELECT * FROM media_playbacks WHERE historyId = :historyId")
    List<MediaPlaybackEntity> findPlaybacksForHistory(String historyId);

    @Query("SELECT DISTINCT playback.historyId FROM media_playbacks AS playback " +
            "INNER JOIN music_tracks AS track ON track.id = playback.trackId " +
            "WHERE playback.historyId IN (:candidateIds) AND (" +
            "track.title LIKE '%' || :evidence || '%' COLLATE NOCASE OR " +
            "track.artist LIKE '%' || :evidence || '%' COLLATE NOCASE OR " +
            "track.album LIKE '%' || :evidence || '%' COLLATE NOCASE)")
    List<String> findHistoryIdsMatchingMedia(List<String> candidateIds, String evidence);

    @Query("SELECT * FROM media_analysis_runs WHERE trackId = :trackId ORDER BY analyzedAtEpochMs DESC")
    List<MediaAnalysisRunEntity> findAnalyses(String trackId);

    @Query("SELECT * FROM media_analysis_runs WHERE trackId = :trackId AND analyzedAtEpochMs = :analyzedAtEpochMs LIMIT 1")
    MediaAnalysisRunEntity findAnalysisAt(String trackId, long analyzedAtEpochMs);

    @Query("SELECT * FROM media_analysis_scores WHERE analysisId = :analysisId ORDER BY score DESC")
    List<MediaAnalysisScoreEntity> findScores(String analysisId);

    @Query("SELECT scores.* FROM media_analysis_scores AS scores INNER JOIN media_analysis_runs AS runs ON runs.id = scores.analysisId WHERE runs.trackId = :trackId ORDER BY runs.analyzedAtEpochMs ASC, scores.score DESC")
    List<MediaAnalysisScoreEntity> findScoresForTrack(String trackId);

    @Query("SELECT * FROM media_tempo_measurements WHERE trackId = :trackId ORDER BY measuredAtEpochMs ASC")
    List<MediaTempoMeasurementEntity> findTempoMeasurements(String trackId);

    @Query("SELECT * FROM media_aggregate_scores WHERE trackId = :trackId ORDER BY scoreType ASC, averageScore DESC")
    List<MediaAggregateScoreEntity> findAggregateScores(String trackId);

    @Query("SELECT COUNT(*) FROM music_tracks WHERE analysisCount > 0 OR tempoStatus IS NOT NULL")
    int countStoredTracks();

    @Query("SELECT COUNT(*) FROM media_analysis_runs")
    int countAnalyses();

    @Query("DELETE FROM media_analysis_runs WHERE id = :analysisId AND trackId = :trackId")
    int deleteAnalysis(String trackId, String analysisId);

    @Query("DELETE FROM media_analysis_runs WHERE trackId = :trackId")
    void deleteAnalyses(String trackId);

    @Query("DELETE FROM music_tracks WHERE id = :trackId")
    int deleteTrack(String trackId);

    @Query("DELETE FROM media_playbacks WHERE id = :playbackId")
    void deletePlayback(String playbackId);

    @Query("UPDATE music_tracks SET playbackCount = MAX(0, playbackCount - :removedCount) WHERE id = :trackId")
    void decrementPlaybackCount(String trackId, int removedCount);

    @Query("DELETE FROM media_tempo_measurements WHERE trackId = :trackId")
    void deleteTempoMeasurements(String trackId);

    @Query("DELETE FROM media_aggregate_scores WHERE trackId = :trackId")
    void deleteAggregateScores(String trackId);

    @Query("DELETE FROM media_aggregate_scores WHERE trackId = :trackId AND scoreType = :scoreType")
    void deleteAggregateScores(String trackId, String scoreType);

    @Query("UPDATE media_playbacks SET endedAtEpochMs = :endedAtEpochMs, endReason = :reason WHERE id = (SELECT id FROM media_playbacks WHERE trackId = :trackId AND endedAtEpochMs IS NULL ORDER BY startedAtEpochMs DESC LIMIT 1)")
    void finishLatestPlayback(String trackId, long endedAtEpochMs, String reason);

    @Query("UPDATE media_playbacks SET trackId = :targetTrackId WHERE trackId = :sourceTrackId")
    void movePlaybacks(String sourceTrackId, String targetTrackId);

    @Query("UPDATE media_analysis_runs SET trackId = :targetTrackId WHERE trackId = :sourceTrackId")
    void moveAnalyses(String sourceTrackId, String targetTrackId);

    @Query("UPDATE media_tempo_measurements SET trackId = :targetTrackId WHERE trackId = :sourceTrackId")
    void moveTempoMeasurements(String sourceTrackId, String targetTrackId);
}
