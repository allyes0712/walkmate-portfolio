package com.example.chatagent.platform.database

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.history.data.storage.RoomHistoryRecordStore
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ConversationSummaryCommitTest {
    @Test fun summaryAndReceiptCommitTogetherAndRetryDoesNotAppendAgain() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
        try {
            val records = RoomHistoryRecordStore(db)
            records.addRecord(HistoryItem(id = "h", note = "original"))
            val memory = AiMemoryRepository(db)
            memory.enqueuePendingExtraction("c", "summary:c:h:user", "h", "conversation_summary")
            val task = memory.getPendingConversationSummaries(20).single()
            assertTrue(memory.markExtractionProcessing(task.id))
            // Inject failure after the memo write, before the completion receipt.
            DatabaseIo.run {
                db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_summary_receipt BEFORE UPDATE OF status ON pending_extractions WHEN NEW.status='done' BEGIN SELECT RAISE(ABORT, 'test failure'); END")
            }
            assertTrue(runCatching { memory.completeConversationSummary(task.id, "h", "summary", "date") }.isFailure)
            records.refresh()
            assertEquals("original", records.records.value.single().note)
            DatabaseIo.run { db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_summary_receipt") }
            memory.completeConversationSummary(task.id, "h", "summary", "date")
            memory.completeConversationSummary(task.id, "h", "summary", "date")
            records.refresh()
            val note = records.records.value.single().note
            assertEquals(1, Regex("AI 대화 정리").findAll(note).count())
            assertEquals("done", DatabaseIo.run { db.aiMemoryDao().getExtraction(task.id)!!.status })
        } finally { db.close() }
    }
}
