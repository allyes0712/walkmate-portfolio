package com.example.chatagent.feature.history.data.alias

import android.util.Log
import com.example.chatagent.feature.history.data.db.HistoryLocationCellEntity
import com.example.chatagent.feature.history.data.db.LocationCellEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.database.AppDatabase

/** Writes only deterministic route geometry. Network-backed address Aliases are filled by Worker. */
class HistoryLocationAliasIndexer(private val database: AppDatabase) {
    fun rebuildHistory(item: HistoryItem) {
        rebuildHistory(item, pruneOrphans = true)
    }

    private fun rebuildHistory(item: HistoryItem, pruneOrphans: Boolean) {
        val plan = RouteAliasCellPlanner.plan(item)
        database.runInTransaction {
            val dao = database.locationAliasDao()
            dao.deleteHistoryCells(item.id)
            dao.insertCells(plan.cells.map { cell ->
                LocationCellEntity(cell.cellId, cell.latitude, cell.longitude, "PENDING", null, null, 0)
            })
            dao.insertHistoryCells(plan.historyCells.map { link ->
                HistoryLocationCellEntity(
                    item.id, link.cellId, link.role, link.sequence, link.distanceMeters
                )
            })
            if (pruneOrphans) pruneOrphans(dao)
        }
    }

    fun rebuildAll(items: List<HistoryItem>) {
        items.forEach { rebuildHistory(it, pruneOrphans = false) }
        database.runInTransaction {
            val dao = database.locationAliasDao()
            val removedCells = dao.deleteOrphanCells()
            val removedAliases = dao.deleteOrphanAliases()
            Log.i(TAG, "Rebuilt ${items.size} histories; removedCells=$removedCells removedAliases=$removedAliases")
        }
    }

    fun pruneOrphans() {
        database.runInTransaction { pruneOrphans(database.locationAliasDao()) }
    }

    private fun pruneOrphans(dao: com.example.chatagent.feature.history.data.db.LocationAliasDao) {
        // Cell aliases cascade with their cell. Alias rows are then removed only when no cell uses
        // them, preserving the shared geocoder cache for every still-linked route cell.
        dao.deleteOrphanCells()
        dao.deleteOrphanAliases()
    }

    companion object {
        private const val TAG = "LocationAliasIndexer"
    }
}
