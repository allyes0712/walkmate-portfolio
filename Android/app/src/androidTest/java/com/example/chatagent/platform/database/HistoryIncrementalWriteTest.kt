package com.example.chatagent.platform.database

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.data.storage.RoomHistoryRecordStore
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class HistoryIncrementalWriteTest {
    @Test fun editingOneMemoDoesNotRewriteRoutesOrOtherRecords() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val store = RoomHistoryRecordStore(db)
            store.addRecord(HistoryItem(id = "one", routePoints = listOf(LatLng(37.0, 127.0))))
            store.addRecord(HistoryItem(id = "two", routePoints = listOf(LatLng(38.0, 128.0))))
            DatabaseIo.run {
                val sql = db.openHelper.writableDatabase
                sql.execSQL("CREATE TABLE write_audit (kind TEXT, recordId TEXT)")
                sql.execSQL("CREATE TRIGGER audit_route_delete AFTER DELETE ON history_route_points BEGIN INSERT INTO write_audit VALUES ('route', OLD.historyId); END")
                sql.execSQL("CREATE TRIGGER audit_record_update AFTER UPDATE ON history_records BEGIN INSERT INTO write_audit VALUES ('record', NEW.id); END")
                sql.execSQL("CREATE TRIGGER audit_search_delete AFTER DELETE ON history_search_records BEGIN INSERT INTO write_audit VALUES ('search', OLD.id); END")
            }
            store.updateRecord("one") { it.copy(note = "changed") }
            DatabaseIo.run {
                db.openHelper.readableDatabase.query("SELECT kind,recordId FROM write_audit").use { cursor ->
                    var updates = 0
                    while (cursor.moveToNext()) {
                        assertNotEquals("route", cursor.getString(0))
                        assertEquals("one", cursor.getString(1))
                        updates++
                    }
                    assertTrue(updates > 0)
                }
            }
            assertEquals(listOf("two", "one"), store.records.value.map { it.id })
            assertEquals("changed", store.records.value.single { it.id == "one" }.note)
        } finally { db.close() }
    }

    @Test fun observationPicksUpExternalWritesAndDeletedRecordsStayDeleted() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val store = RoomHistoryRecordStore(db)
        val observer = launch(Dispatchers.IO) { store.observeChanges() }
        try {
            store.addRecord(HistoryItem(id = "one"))
            DatabaseIo.run { HistoryTransactions.replace(db, listOf(HistoryItem(id = "one", note = "external"))) }
            withTimeout(5_000) { store.records.first { it.singleOrNull()?.note == "external" } }
            store.deleteRecord("one")
            store.updateRecord("one") { it.copy(note = "late") }
            assertTrue(store.records.value.isEmpty())
        } finally { observer.cancelAndJoin(); db.close() }
    }
}
