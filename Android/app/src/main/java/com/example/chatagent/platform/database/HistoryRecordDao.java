package com.example.chatagent.platform.database;
import androidx.room.*;
import java.util.List;
@Dao
public interface HistoryRecordDao {
    @Query("SELECT * FROM history_records ORDER BY sortOrder") List<HistoryRecordEntity> records();
    @Query("SELECT * FROM history_route_points ORDER BY historyId,position") List<HistoryRoutePointEntity> routes();
    @Query("SELECT * FROM history_sub_routes ORDER BY historyId,position") List<HistorySubRouteEntity> subRoutes();
    @Query("SELECT * FROM history_playlist_entries ORDER BY historyId,position") List<HistoryPlaylistEntity> playlists();
    @Query("SELECT * FROM history_records ORDER BY sortOrder") kotlinx.coroutines.flow.Flow<List<HistoryRecordEntity>> observeRecords();
    @Query("SELECT * FROM history_records WHERE id=:id") List<HistoryRecordEntity> record(String id);
    @Query("SELECT * FROM history_route_points WHERE historyId=:id ORDER BY position") List<HistoryRoutePointEntity> routesFor(String id);
    @Query("SELECT * FROM history_sub_routes WHERE historyId=:id ORDER BY position") List<HistorySubRouteEntity> subRoutesFor(String id);
    @Query("SELECT * FROM history_playlist_entries WHERE historyId=:id ORDER BY position") List<HistoryPlaylistEntity> playlistFor(String id);
    @Query("SELECT sortOrder FROM history_records WHERE id=:id") Integer sortOrder(String id);
    @Query("SELECT DISTINCT record.id FROM history_records AS record " +
            "LEFT JOIN history_playlist_entries AS track ON track.historyId = record.id " +
            "WHERE record.id IN (:candidateIds) AND (" +
            "instr(lower(record.mediaTitle), lower(:evidence)) > 0 OR " +
            "instr(lower(record.mediaArtist), lower(:evidence)) > 0 OR " +
            "instr(lower(track.title), lower(:evidence)) > 0 OR " +
            "instr(lower(track.artist), lower(:evidence)) > 0 OR " +
            "instr(lower(track.album), lower(:evidence)) > 0)")
    List<String> findRecordedMediaMatchIds(List<String> candidateIds, String evidence);
    @Query("SELECT COALESCE(MIN(sortOrder),0)-1 FROM history_records") int firstSortOrder();
    @Query("UPDATE history_records SET sortOrder=:position WHERE id=:id AND sortOrder != :position") void setSortOrder(String id, int position);
    @Upsert void putRecords(List<HistoryRecordEntity> items);
    @Insert void putRoutes(List<HistoryRoutePointEntity> items);
    @Insert void putSubRoutes(List<HistorySubRouteEntity> items);
    @Insert void putPlaylists(List<HistoryPlaylistEntity> items);
    @Query("DELETE FROM history_records WHERE id=:id") void deleteRecord(String id);
    @Query("DELETE FROM history_route_points WHERE historyId=:id") void deleteRoutes(String id);
    @Query("DELETE FROM history_sub_routes WHERE historyId=:id") void deleteSubRoutes(String id);
    @Query("DELETE FROM history_playlist_entries WHERE historyId=:id") void deletePlaylist(String id);
}
