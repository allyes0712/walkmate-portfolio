package com.example.chatagent.feature.history.data.storage

import com.example.chatagent.feature.history.data.HistoryMediaSynchronizer
import com.example.chatagent.feature.history.data.RouteSpeedRegimes
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.database.DatabaseIo
import com.example.chatagent.platform.database.HistoryRecordMapping
import com.example.chatagent.platform.database.HistorySubRouteEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Compatibility facade; all RMW operations run on one DB executor against the latest DB state. */
class RoomHistoryRecordStore(private val db: AppDatabase) : HistoryRecordStore {
    private val media = HistoryMediaSynchronizer(db)
    private val codec = HistoryJsonCodec()
    private val state = MutableStateFlow(DatabaseIo.run {
        db.runInTransaction { rebuildSubRoutes() }
        HistoryRecordMapping.read(db)
    })
    override val records = state.asStateFlow()
    suspend fun observeChanges() {
        db.historyRecordDao().observeRecords().collect { refresh() }
    }
    fun refresh() = DatabaseIo.run { state.value = HistoryRecordMapping.read(db) }
    fun mutate(transform: (List<HistoryItem>) -> List<HistoryItem>) = DatabaseIo.run {
        db.runInTransaction {
            val current = HistoryRecordMapping.read(db)
            val previous = current.associateBy { it.id }
            val next = codec.sanitize(transform(current)).map { classifyIfChanged(it, previous[it.id]) }
            media.replace(next)
        }
        state.value = HistoryRecordMapping.read(db)
    }
    private fun write(block: () -> Unit) = DatabaseIo.run {
        db.runInTransaction { block() }
        state.value = HistoryRecordMapping.read(db)
    }
    override fun addRecord(item: HistoryItem) = write {
        require(HistoryRecordMapping.readOne(db, item.id) == null)
        media.upsert(classifyIfChanged(codec.sanitize(listOf(item)).single(), null), null)
    }
    override fun updateRecord(item: HistoryItem) = updateRecord(item.id) { item }
    override fun updateRecord(id: String, transform: (HistoryItem) -> HistoryItem) = write {
        val old = HistoryRecordMapping.readOne(db, id) ?: return@write
        val next = classifyIfChanged(codec.sanitize(listOf(transform(old))).single(), old)
        require(next.id == id)
        if (next != old) media.upsert(next, old)
    }
    override fun updateRecords(ids: Set<String>, transform: (HistoryItem) -> HistoryItem) = write {
        val updates = ids.map { id ->
            val old = checkNotNull(HistoryRecordMapping.readOne(db, id)) { "함께 수정할 기록이 삭제되었습니다." }
            val next = classifyIfChanged(codec.sanitize(listOf(transform(old))).single(), old)
            require(next.id == id)
            old to next
        }
        updates.forEach { (old, next) -> if (next != old) media.upsert(next, old) }
    }
    override fun deleteRecord(id: String) = write { media.delete(id) }
    override fun clearAll() = mutate { emptyList() }
    override fun importRecords(records: List<HistoryItem>, overwrite: Boolean) = mutate { current ->
        require(records.map { it.id }.distinct().size == records.size)
        if (overwrite) records else records.filterNot { incoming -> current.any { it.id == incoming.id } } + current
    }

    // 속도 분류는 해당 기록의 경로와 시각에만 의존한다. 메모나 날씨만 바뀌면 기존 결과를 쓴다.
    private fun classifyIfChanged(item: HistoryItem, old: HistoryItem?): HistoryItem {
        if (old != null && item.routePoints == old.routePoints &&
            item.routePointTimings == old.routePointTimings && item.subRoutes == old.subRoutes) return item
        val desired = RouteSpeedRegimes.subRoutesForStorage(item)
        return if (desired == item.subRoutes) item else item.copy(subRoutes = desired)
    }

    private fun rebuildSubRoutes() {
        val records = HistoryRecordMapping.read(db)
        val dao = db.historyRecordDao()
        records.forEach { item ->
            val desired = RouteSpeedRegimes.subRoutesForStorage(item)
            if (item.subRoutes == desired) return@forEach
            dao.deleteSubRoutes(item.id)
            dao.putSubRoutes(desired.mapIndexed { index, route ->
                HistorySubRouteEntity(item.id, index, route.speedRegime,
                    route.startPosition, route.endPosition, route.startEpochMs,
                    route.endEpochMs, route.windowCount, route.sparseWindowCount,
                    route.classificationSource)
            })
        }
    }
}
