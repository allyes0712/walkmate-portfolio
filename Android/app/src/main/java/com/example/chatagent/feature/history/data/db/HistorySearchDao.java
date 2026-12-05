package com.example.chatagent.feature.history.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface HistorySearchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<HistorySearchEntity> records);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertWeatherSnapshots(List<WeatherSnapshotEntity> records);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertHistoryEmbedding(HistoryEmbeddingEntity embedding);

    @Query("DELETE FROM history_embeddings WHERE historyId = :historyId")
    void deleteHistoryEmbedding(String historyId);

    @Query("SELECT * FROM history_embeddings WHERE historyId = :historyId LIMIT 1")
    HistoryEmbeddingEntity findHistoryEmbedding(String historyId);

    @Query("SELECT * FROM history_embeddings")
    List<HistoryEmbeddingEntity> findAllHistoryEmbeddings();

    @Query("DELETE FROM history_search_records WHERE id=:id") void deleteRecord(String id);
    @Query("DELETE FROM weather_snapshots WHERE id=:id") void deleteWeatherSnapshot(String id);

    @Query("DELETE FROM history_search_records")
    void deleteAll();

    @Query("DELETE FROM weather_snapshots")
    void deleteAllWeatherSnapshots();

    @Query("DELETE FROM history_embeddings")
    void deleteAllHistoryEmbeddings();

    @Query("SELECT id FROM history_search_records " +
            "WHERE timestamp >= :startTimestamp AND timestamp < :endTimestamp " +
            "AND (:hourStart < 0 OR CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) >= :hourStart) " +
            "AND (:hourEnd < 0 OR CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) <= :hourEnd) " +
            "AND (:minuteStart < 0 OR (CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) * 60 + CAST(strftime('%M', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER)) >= :minuteStart) " +
            "AND (:minuteEnd < 0 OR (CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) * 60 + CAST(strftime('%M', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER)) <= :minuteEnd) " +
            "AND (:weekdayMask = '' OR instr(:weekdayMask, ',' || strftime('%w', timestamp / 1000, 'unixepoch', 'localtime') || ',') > 0) " +
            "AND (:monthDayMask = '' OR instr(:monthDayMask, ',' || CAST(strftime('%d', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) || ',') > 0) " +
            "ORDER BY timestamp DESC LIMIT :limit")
    List<String> findTimestampCandidateIds(
            long startTimestamp,
            long endTimestamp,
            int hourStart,
            int hourEnd,
            int minuteStart,
            int minuteEnd,
            String weekdayMask,
            String monthDayMask,
            int limit
    );

    @Query("SELECT id FROM history_search_records WHERE id IN (:candidateIds) " +
            "AND location LIKE '%' || :evidence || '%' COLLATE NOCASE")
    List<String> findLocationMatchIds(List<String> candidateIds, String evidence);

    @Query("SELECT id FROM history_search_records WHERE id IN (:candidateIds) " +
            "AND note LIKE '%' || :evidence || '%' COLLATE NOCASE")
    List<String> findNoteMatchIds(List<String> candidateIds, String evidence);

    @Query("SELECT id FROM history_search_records WHERE id IN (:candidateIds) " +
            "AND weatherText LIKE '%' || :evidence || '%' COLLATE NOCASE")
    List<String> findWeatherMatchIds(List<String> candidateIds, String evidence);

    @Query("SELECT id FROM weather_snapshots WHERE id IN (:candidateIds) " +
            "AND `condition` = :condition COLLATE NOCASE")
    List<String> findWeatherConditionMatchIds(List<String> candidateIds, String condition);

    @Query("SELECT id FROM history_search_records WHERE id IN (:candidateIds) AND isWalkRecord = 1")
    List<String> findWalkMatchIds(List<String> candidateIds);

}
