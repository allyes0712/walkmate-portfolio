package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.data.storage.*
import com.example.chatagent.feature.history.domain.*
import org.junit.Assert.*
import org.junit.Test

class HistoryBatchMutationTest {
    private class MemoryStorage : HistoryJsonStorage {
        var json: String? = null
        var fail = false
        override fun read() = json
        override fun write(json: String) {
            check(!fail) { "storage unavailable" }
            this.json = json
        }
    }
    private fun store(storage: MemoryStorage = MemoryStorage()) = JsonHistoryRecordStore(storage).apply {
        addRecord(HistoryItem(id = "a", note = "first"))
        addRecord(HistoryItem(id = "b", note = "second"))
        addRecord(HistoryItem(id = "other", note = "unchanged"))
    }

    @Test fun sameMemoIsPersistedOnceInEachTargetAndOtherFieldsArePreserved() {
        val storage = MemoryStorage()
        val store = store(storage)
        store.updateRecords(setOf("a", "b")) { item ->
            item.copy(routeMemos = item.routeMemos + RouteMemo(latitude = 37.0, longitude = 127.0, text = "벤치에서 쉬었어요"))
        }
        val saved = JsonHistoryRecordStore(storage).records.value.associateBy { it.id }
        assertEquals("first", saved.getValue("a").note)
        assertEquals("second", saved.getValue("b").note)
        assertEquals("벤치에서 쉬었어요", saved.getValue("a").routeMemos.single().text)
        assertEquals("벤치에서 쉬었어요", saved.getValue("b").routeMemos.single().text)
        assertTrue(saved.getValue("other").routeMemos.isEmpty())
    }

    @Test fun transformFailureDoesNotCommitAnyTarget() {
        val storage = MemoryStorage()
        val store = store(storage)
        val before = storage.json
        assertTrue(runCatching {
            store.updateRecords(setOf("a", "b")) {
                check(it.id != "a")
                it.copy(note = "changed")
            }
        }.isFailure)
        assertEquals(before, storage.json)
        assertEquals("second", store.records.value.first { it.id == "b" }.note)
    }

    @Test fun storageFailureDoesNotPublishPartialChanges() {
        val storage = MemoryStorage()
        val store = store(storage)
        val before = store.records.value
        storage.fail = true
        assertTrue(runCatching { store.updateRecords(setOf("a", "b")) { it.copy(note = "changed") } }.isFailure)
        assertEquals(before, store.records.value)
    }

    @Test fun deletedTargetFailsWholeBatchWithoutRecreatingIt() {
        val store = store()
        store.deleteRecord("b")
        assertTrue(runCatching { store.updateRecords(setOf("a", "b")) { it.copy(note = "changed") } }.isFailure)
        assertEquals("first", store.records.value.first { it.id == "a" }.note)
        assertFalse(store.records.value.any { it.id == "b" })
    }
}
