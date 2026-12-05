package com.example.chatagent.feature.history.data.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import java.util.List;

@Dao
public interface LocationAliasDao {
    // Keep this cross-table query in the unified AppDatabase DAO. HistorySearchDao is also
    // used by a legacy database that does not own the alias tables.
    // A History matches once if its address OR a walk/representative cell alias contains the clue.
    // FAST anchors describe transit boundaries, not an area where the user walked.
    // EXISTS avoids multiplying records by aliases/cells. instr treats % and _ literally.
    @Query("SELECT r.id FROM history_search_records r WHERE r.id IN (:candidateIds) " +
            "AND :evidence != '' AND (instr(lower(r.location), lower(:evidence)) > 0 OR EXISTS (" +
            "SELECT 1 FROM history_location_cells h " +
            "JOIN location_cell_aliases ca ON ca.cellId = h.cellId " +
            "JOIN location_aliases a ON a.aliasId = ca.aliasId " +
            "WHERE h.historyId = r.id AND h.role IN ('SLOW', 'REPRESENTATIVE') AND (" +
            "instr(lower(a.displayText), lower(:evidence)) > 0 OR " +
            "(:normalizedEvidence != '' AND instr(a.normalizedText, :normalizedEvidence) > 0))))")
    List<String> findLocationOrAliasMatchIds(List<String> candidateIds, String evidence, String normalizedEvidence);

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertCells(List<LocationCellEntity> cells);

    // REPLACE deletes the existing alias row first and would cascade-delete links owned by other
    // cells. Alias identity is stable, so an existing shared row must be preserved.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertAliases(List<LocationAliasEntity> aliases);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertCellAliases(List<LocationCellAliasEntity> aliases);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertHistoryCells(List<HistoryLocationCellEntity> cells);

    @Query("DELETE FROM history_location_cells WHERE historyId=:historyId")
    void deleteHistoryCells(String historyId);

    @Query("DELETE FROM location_cells WHERE cellId NOT IN (SELECT DISTINCT cellId FROM history_location_cells)")
    int deleteOrphanCells();

    @Query("DELETE FROM location_aliases WHERE aliasId NOT IN (SELECT DISTINCT aliasId FROM location_cell_aliases)")
    int deleteOrphanAliases();

    @Query("SELECT * FROM location_cells WHERE geocodeStatus != 'DONE' AND failureCount < 3 ORDER BY failureCount, cellId LIMIT :limit")
    List<LocationCellEntity> pendingCells(int limit);

    @Query("UPDATE location_cells SET geocodeStatus='DONE', geocodedAt=:now, lastError=NULL WHERE cellId=:cellId")
    void markDone(String cellId, long now);

    @Query("UPDATE location_cells SET geocodeStatus='PENDING', lastError=:error, failureCount=failureCount+1 WHERE cellId=:cellId")
    void markFailed(String cellId, String error);

    @Query("SELECT DISTINCT a.displayText FROM history_location_cells h " +
            "JOIN location_cell_aliases ca ON ca.cellId=h.cellId " +
            "JOIN location_aliases a ON a.aliasId=ca.aliasId " +
            "WHERE h.historyId=:historyId ORDER BY ca.rank,a.displayText")
    List<String> aliasesForHistory(String historyId);

    @Query("SELECT a.* FROM location_cell_aliases ca " +
            "JOIN location_aliases a ON a.aliasId=ca.aliasId " +
            "WHERE ca.cellId=:cellId ORDER BY ca.rank,a.displayText")
    List<LocationAliasEntity> aliasesForCell(String cellId);

    @Query("SELECT ca.cellId AS cellId,a.displayText AS displayText,a.aliasType AS aliasType " +
            "FROM location_cell_aliases ca JOIN location_aliases a ON a.aliasId=ca.aliasId " +
            "WHERE ca.cellId IN (:cellIds) AND a.aliasType IN ('NEIGHBORHOOD','FULL_ADDRESS') " +
            "ORDER BY ca.cellId,ca.rank")
    List<LocationCellAliasName> dongAliasesForCells(List<String> cellIds);

    @Query("SELECT a.displayText FROM location_cell_aliases ca " +
            "JOIN location_aliases a ON a.aliasId=ca.aliasId " +
            "WHERE ca.cellId=:cellId AND a.aliasType IN ('NEIGHBORHOOD','DISTRICT','LOCALITY','REGION') " +
            "ORDER BY CASE a.aliasType WHEN 'NEIGHBORHOOD' THEN 0 WHEN 'DISTRICT' THEN 1 " +
            "WHEN 'LOCALITY' THEN 2 ELSE 3 END, ca.rank LIMIT 1")
    String bestAreaNameForCell(String cellId);

    @Query("SELECT DISTINCT h.historyId FROM history_location_cells h " +
            "JOIN location_cell_aliases ca ON ca.cellId=h.cellId " +
            "JOIN location_aliases a ON a.aliasId=ca.aliasId " +
            "WHERE h.historyId IN (:candidateIds) AND h.role IN ('SLOW', 'REPRESENTATIVE') AND (" +
            "a.displayText LIKE '%' || :evidence || '%' COLLATE NOCASE OR " +
            "(:normalizedEvidence != '' AND a.normalizedText LIKE '%' || :normalizedEvidence || '%' COLLATE NOCASE))")
    List<String> findHistoryIdsMatchingAlias(List<String> candidateIds, String evidence, String normalizedEvidence);
}
