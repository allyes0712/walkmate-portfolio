package com.example.chatagent.platform.database

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.data.db.HistorySearchEntity
import com.example.chatagent.feature.history.data.db.WeatherSnapshotEntity

/** Writes History source, search projection, and invalidation state atomically. */
object HistoryTransactions {
    fun replace(db: AppDatabase, items: List<HistoryItem>) {
        require(items.all { it.id.isNotBlank() } && items.map { it.id }.distinct().size == items.size)
        db.runInTransaction {
            val previous = HistoryRecordMapping.read(db).associateBy { it.id }
            val ids = items.map { it.id }.toSet()
            val removed = previous.keys - ids
            removed.forEach { delete(db, it) }
            items.forEachIndexed { position, item ->
                upsert(db, item, previous[item.id], position)
            }
        }
    }

    fun delete(db: AppDatabase, id: String) {
        val sql = db.openHelper.writableDatabase
        db.historyRecordDao().deleteRecord(id)
        sql.execSQL("DELETE FROM conversation_statement_history_links WHERE historyId=?", arrayOf(id))
        db.historySearchDao().deleteHistoryEmbedding(id)
        sql.execSQL("DELETE FROM history_embedding_stamps WHERE historyId=?", arrayOf(id))
        for (table in listOf("atomic_claims", "episode_summaries", "message_context_links", "pending_extractions"))
            sql.execSQL("UPDATE $table SET historyId=NULL WHERE historyId=?", arrayOf(id))
        sql.execSQL("UPDATE conversations SET activeHistoryId=NULL WHERE activeHistoryId=?", arrayOf(id))
        // Candidate lists are legacy CSV values; remove only the deleted ID.
        sql.execSQL("UPDATE pending_history_selections SET candidateHistoryIds=trim(replace(',' || candidateHistoryIds || ',', ',' || ? || ',', ','), ',')", arrayOf(id))
        db.historySearchDao().deleteRecord(id)
        db.historySearchDao().deleteWeatherSnapshot(id)
    }

    fun upsert(db: AppDatabase, item: HistoryItem, old: HistoryItem?, position: Int? = null) {
        val dao = db.historyRecordDao()
        if (old == item) {
            if (position != null) dao.setSortOrder(item.id, position)
            return
        }
        val order = position ?: dao.sortOrder(item.id) ?: dao.firstSortOrder()
        HistoryRecordMapping.write(db, listOf(item), mapOf(item.id to order),
            if (old == null) emptyMap() else mapOf(old.id to old))
        val search = db.historySearchDao()
        search.deleteHistoryEmbedding(item.id)
        db.openHelper.writableDatabase.execSQL("DELETE FROM history_embedding_stamps WHERE historyId=?", arrayOf(item.id))
        search.insertAll(listOf(HistorySearchEntity(item.id, item.timestamp, item.isWalkRecord,
            item.playlist.isNotEmpty() || item.mediaTitle.isNotBlank(), item.weatherSummary.isNotBlank(),
            item.locationAddress, item.searchableNote, item.weatherSummary)))
        search.deleteWeatherSnapshot(item.id)
        if (item.weatherSummary.isNotBlank()) search.insertWeatherSnapshots(listOf(
            WeatherSnapshotEntity(item.id, item.weather.orEmpty(), item.temperature, item.humidity, item.timestamp)))
    }
}
