package com.example.chatagent.platform.database
import com.example.chatagent.feature.chat.data.ConversationRepository

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.extraction.ExtractedAtomicClaim
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ConversationStatementPersistenceTest {
    @Test fun clearingExtractedMemoryAlsoClearsPendingAndFailedWork() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = AiMemoryRepository(db)
            val conversations = ConversationRepository(repository.database)
            conversations.ensureConversation("c")
            conversations.saveMessage("m", "c", "user", "테스트 발화")
            repository.enqueuePendingExtraction("c", "m", null, "user_message")
            val task = repository.getPendingExtractions().single()
            repository.markExtractionFailed(task.id, "test")
            assertEquals(1, repository.getQueueStats().failed)

            repository.deleteAllExtractedMemory()

            assertEquals(0, repository.getQueueStats().failed)
            assertTrue(repository.getRecentExtractions().isEmpty())
            assertEquals("테스트 발화", repository.getMessage("m")?.text)
        } finally { db.close() }
    }

    @Test fun retryDiscardsFailedWorkWhenItsSourceMessageWasDeleted() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = AiMemoryRepository(db)
            val conversations = ConversationRepository(repository.database)
            conversations.ensureConversation("c")
            conversations.saveMessage("m", "c", "user", "테스트 발화")
            repository.enqueuePendingExtraction("c", "m", null, "user_message")
            repository.markExtractionFailed(repository.getPendingExtractions().single().id, "test")
            db.aiMemoryDao().deleteAllMessages()

            assertEquals(0, repository.retryFailedExtractions())
            assertTrue(repository.getRecentExtractions().isEmpty())
        } finally { db.close() }
    }

    @Test fun oneFactHasMultipleTagsAndRetryReplacesTheCompleteStatementSet() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repository = AiMemoryRepository(db)
            val conversations = ConversationRepository(repository.database)
            HistoryTransactions.upsert(db, HistoryItem(id = "walk", isWalkRecord = true,
                routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.1, 127.1))), null)
            conversations.ensureConversation("c")
            conversations.saveMessage("m", "c", "user", "그늘이 많고 시원해서 음악 들으며 걷기 좋았다")
            val fields = listOf("LOCATION", "WALK", "ROUTE", "WEATHER", "MEDIA")
            val claim = ExtractedAtomicClaim("그늘이 많고 시원해서 음악 들으며 걷기 좋았다", "걷기 좋았다", "산책",
                fields, "positive", "walk", fieldValues = fields.associateWith { "$it-value" })
            repository.saveExtractedFacts("m", "walk", null, listOf(claim))
            val stored = db.aiMemoryDao().getStatementsForMessage("m").single()
            assertEquals("m:0", stored.statement.id)
            assertEquals(fields.toSet(), stored.fields.map { it.field }.toSet())
            assertEquals(claim.fieldValues, stored.fields.associate { it.field to it.fieldValue })
            assertEquals(5, stored.historyLinks.size)
            assertEquals(5, repository.getRecentFieldRecords(1).size)
            assertEquals(1, repository.getRecentWeatherFieldRecords().size)
            assertEquals(1, db.aiMemoryDao().countMediaRecordsForMessage("m"))
            assertEquals(3, repository.getRouteFieldRecordsForHistories(listOf("walk"), 1).size)
            assertEquals(1, repository.getRouteUtterancesForHistory("walk").single().statements.size)

            repository.saveExtractedFacts("m", "walk", null, listOf(claim, claim.copy(expression = "또 걷고 싶었다")))
            assertEquals(2, db.aiMemoryDao().getStatementsForMessage("m").size)
            repository.saveExtractedFacts("m", "walk", null, listOf(claim.copy(historyFields = listOf("WALK"))))
            val retried = db.aiMemoryDao().getStatementsForMessage("m").single()
            assertEquals(listOf("WALK"), retried.fields.map { it.field })
            assertEquals(1, retried.historyLinks.size)
            assertEquals(0, db.aiMemoryDao().countMediaRecordsForMessage("m"))
            conversations.deleteAllConversationsAndQueue()
            assertEquals(claim.expression, db.aiMemoryDao().getStatementsForMessage("m").single().statement.expression)
            HistoryTransactions.delete(db, "walk")
            assertTrue(db.aiMemoryDao().getStatementsForMessage("m").single().historyLinks.isEmpty())
            assertEquals(1, db.aiMemoryDao().getStatementsForMessage("m").single().fields.size)
        } finally { db.close() }
    }

    @Test fun lateRouteSelectionConnectsUnresolvedStatementWithoutCopyingIt() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            HistoryTransactions.upsert(db, HistoryItem(id = "walk", isWalkRecord = true,
                routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.1, 127.1))), null)
            val repository = AiMemoryRepository(db)
            val conversations = ConversationRepository(repository.database)
            conversations.saveMessage("m", "c", "user", "그늘이 많았어")
            repository.saveExtractedFacts("m", null, null, listOf(ExtractedAtomicClaim("그늘이 많았다", "그늘이 많았어",
                "그늘", listOf("LOCATION", "WALK"), "positive", null)))
            assertTrue(repository.getRouteFieldRecordsForHistories(listOf("walk")).isEmpty())
            repository.attachPendingExtractionHistory("m", "walk")
            repository.attachPendingExtractionHistory("m", "walk")
            assertEquals(2, repository.getRouteFieldRecordsForHistories(listOf("walk")).size)
            assertEquals(1, db.aiMemoryDao().getStatementsForMessage("m").size)
        } finally { db.close() }
    }

    @Test fun migrationMergesFieldCopiesAndRetainsValuesTargetsOrphansAndConflictingFacts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "statement-migration-${UUID.randomUUID()}.db"
        val schema = JSONObject(instrumentation.context.assets.open(
            "com.example.chatagent.platform.database.AppDatabase/19.json"
        ).bufferedReader().use { it.readText() }).getJSONObject("database")
        try {
            SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { old ->
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    old.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                    val indices = entity.getJSONArray("indices")
                    for (j in 0 until indices.length()) old.execSQL(indices.getJSONObject(j)
                        .getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                }
                fun insert(field: String, id: String, source: String, expression: String, history: String?) {
                    old.execSQL("""INSERT INTO conversation_${field.lowercase(java.util.Locale.ROOT)}_records
                        (id,sourceMessageId,sourceMessageCreatedAt,historyId,entityKey,entityLabel,
                         expression,fieldValue,sourceEvidence,topic,sentiment,createdAt)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""", arrayOf<Any?>(id, source, 100L, history, "$field-key", "$field-label",
                        expression, "$field-value", "원문 근거", "주제", "positive", 200L))
                }
                listOf("LOCATION", "WALK", "ROUTE", "WEATHER", "MEDIA").forEach { field ->
                    insert(field, "m:0:$field", "m", "그늘이 많고 시원해서 좋았다",
                        when (field) { "MEDIA" -> null; "WEATHER" -> "weather-history"; else -> "walk-history" })
                }
                insert("WALK", "m:1:WALK", "m", "독립적인 두 번째 사실", null)
                insert("LOCATION", "orphan", "deleted-message", "원본 메시지는 삭제됐지만 남아 있는 사실", "missing-history")
                insert("LOCATION", "collision", "c", "서로 다른 사실 A", "a")
                insert("WALK", "collision", "c", "서로 다른 사실 B", "b")
                old.version = 19
            }
            fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabaseProvider.migration19To20, AppDatabaseProvider.migration20To21, AppDatabaseProvider.migration21To22, AppDatabaseProvider.migration22To23, AppDatabaseProvider.migration23To24, AppDatabaseProvider.migration24To25, AppDatabaseProvider.migration25To26).allowMainThreadQueries().build()
            val db = open()
            try {
                val dao = db.aiMemoryDao()
                assertEquals(2, dao.getStatementsForMessage("m").size)
                val combined = dao.getStatementsForMessage("m").single { it.statement.id == "m:0" }
                assertEquals(5, combined.fields.size)
                assertEquals(4, combined.historyLinks.size)
                assertEquals("WEATHER-value", combined.fields.single { it.field == "WEATHER" }.fieldValue)
                assertEquals("weather-history", combined.historyLinks.single { it.field == "WEATHER" }.historyId)
                assertEquals("LOCATION-key", combined.fields.single { it.field == "LOCATION" }.entityKey)
                assertEquals("missing-history", dao.getStatementsForMessage("deleted-message").single().historyLinks.single().historyId)
                assertEquals(setOf("서로 다른 사실 A", "서로 다른 사실 B"), dao.getStatementsForMessage("c").map { it.statement.expression }.toSet())
                assertEquals(9, dao.getRecentFieldRecords(20).size)
                assertEquals(5, dao.getRecentFieldRecords(20).map { it.id }.distinct().size)
                db.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'conversation_%_records'")
                    .use { assertEquals(0, it.count) }
            } finally { db.close() }
            val reopened = open()
            try { assertEquals(9, reopened.aiMemoryDao().getRecentFieldRecords(20).size) } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
    }
}
