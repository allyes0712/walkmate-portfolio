package com.example.chatagent.feature.history.data.storage

import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface HistoryRecordStore {
    fun requireReadable() {}
    val records: StateFlow<List<HistoryItem>>
    fun getAllRecords(): List<HistoryItem> = records.value
    fun addRecord(item: HistoryItem)
    fun updateRecord(item: HistoryItem)
    /** Transform the latest item under the write lock; never recreate a deleted record. */
    fun updateRecord(id: String, transform: (HistoryItem) -> HistoryItem)
    /** Atomically transform every target against its latest persisted value. */
    fun updateRecords(ids: Set<String>, transform: (HistoryItem) -> HistoryItem)
    fun deleteRecord(id: String)
    fun clearAll()
    fun importRecords(records: List<HistoryItem>, overwrite: Boolean)
}

interface HistoryJsonStorage {
    fun read(): String?
    fun write(json: String)
}

/** All read-modify-write operations are serialized. Publish only after persistence succeeds. */
class JsonHistoryRecordStore(
    private val storage: HistoryJsonStorage,
    private val codec: HistoryJsonCodec = HistoryJsonCodec(),
    seed: () -> List<HistoryItem>? = { null },
    private val onChanged: () -> Unit = {}
) : HistoryRecordStore {
    private val lock = Any()
    private val error = MutableStateFlow<Throwable?>(null)
    val loadError: StateFlow<Throwable?> = error.asStateFlow()
    private val state = MutableStateFlow(load(seed))
    override val records = state.asStateFlow()
    override fun requireReadable() { check(error.value == null) { "기록 원본을 읽지 못했습니다. 원본 복구가 필요합니다." } }

    private fun load(seed: () -> List<HistoryItem>?): List<HistoryItem> = try {
        val json = storage.read()
        if (json != null) codec.decode(json) else seed()?.also { storage.write(codec.encode(it)) }.orEmpty()
    } catch (failure: Exception) {
        error.value = failure
        emptyList()
    }

    fun mutate(transform: (List<HistoryItem>) -> List<HistoryItem>) = synchronized(lock) {
        requireReadable()
        val next = transform(state.value)
        require(next.map { it.id }.distinct().size == next.size) { "중복된 기록 ID입니다." }
        val sanitized = codec.sanitize(next)
        val encoded = codec.encode(sanitized)
        storage.write(encoded)
        state.value = sanitized
        onChanged()
    }

    override fun addRecord(item: HistoryItem) = mutate { require(it.none { old -> old.id == item.id }); listOf(item) + it }
    override fun updateRecord(item: HistoryItem) = updateRecord(item.id) { item }
    override fun updateRecord(id: String, transform: (HistoryItem) -> HistoryItem) = mutate { items ->
        items.map { if (it.id == id) transform(it).also { result -> require(result.id == id) } else it }
    }
    override fun updateRecords(ids: Set<String>, transform: (HistoryItem) -> HistoryItem) = mutate { items ->
        check(items.map { it.id }.toSet().containsAll(ids)) { "함께 수정할 기록이 삭제되었습니다." }
        items.map { item ->
            if (item.id in ids) transform(item).also { require(it.id == item.id) } else item
        }
    }
    override fun deleteRecord(id: String) = mutate { it.filterNot { item -> item.id == id } }
    override fun clearAll() = mutate { emptyList() }
    override fun importRecords(records: List<HistoryItem>, overwrite: Boolean) = mutate { current ->
        require(records.map { it.id }.distinct().size == records.size) { "백업에 중복된 기록 ID가 있습니다." }
        if (overwrite) records else records.filterNot { item -> current.any { it.id == item.id } } + current
    }
}
