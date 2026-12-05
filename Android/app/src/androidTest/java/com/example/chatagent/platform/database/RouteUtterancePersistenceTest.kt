package com.example.chatagent.platform.database
import com.example.chatagent.feature.chat.data.ConversationRepository

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.extraction.RouteUtteranceResolver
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
class RouteUtterancePersistenceTest {
    @Test fun selectingRouteAfterExtractionConnectsExistingMemoryAndRejectsMissingGeometry() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            HistoryTransactions.upsert(db, HistoryItem(id = "walk", isWalkRecord = true,
                routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.1, 127.1))), null)
            HistoryTransactions.upsert(db, HistoryItem(id = "point", isWalkRecord = true), null)
            val repository = AiMemoryRepository(db)
            val conversations = ConversationRepository(repository.database)
            conversations.ensureConversation("c")
            conversations.saveMessage("m", "c", "user", "그 길이 마음에 들어")
            conversations.saveMessage("assistant", "c", "assistant", "그 길을 추천해요")
            val ids = repository.saveAtomicClaims("m", null, null, listOf(
                ExtractedAtomicClaim("그 길을 좋아한다", "마음에 들어", "산책", listOf("ROUTE"),
                    "positive", null, profileType = "preference")))
            repository.attachPendingExtractionHistory("m", "point")
            assertTrue(repository.getRouteUtterancesForHistory("point").isEmpty())
            assertEquals("m", repository.getUnresolvedRouteUtterances().single().utterance.sourceMessageId)
            repository.attachPendingExtractionHistory("m", "walk")
            repository.attachPendingExtractionHistory("m", "walk")
            val linked = repository.getRouteUtterancesForHistory("walk").single()
            assertEquals(ids, linked.derivedClaims.map { it.id })
            assertEquals(1, linked.targets.size)
            conversations.saveMessage("general", "c", "user", "조용한 길이 좋아")
            repository.saveExtractedFacts("general", null, null, listOf(
                ExtractedAtomicClaim("조용한 길을 선호한다", "조용한 길이 좋아", "산책", listOf("ROUTE"),
                    "positive", null, profileType = "preference")))
            assertEquals(listOf("m"), repository.getRouteUtterancesForHistory("walk").map { it.utterance.sourceMessageId })
            assertEquals("general", repository.getUnresolvedRouteUtterances().single().utterance.sourceMessageId)
        } finally { db.close() }
    }

    @Test fun rawEvidenceSurvivesEmptyExtractionProfileRoutingAndChatClearing() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            HistoryTransactions.upsert(db, HistoryItem(id = "walk", isWalkRecord = true,
                routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.1, 127.1))), null)
            val repository = AiMemoryRepository(db)
            val conversations = ConversationRepository(repository.database)
            conversations.ensureConversation("c")
            val text = "그 길은 그냥 그랬어.\n그래도 다시 가고 싶어 " + "원문".repeat(400)
            conversations.saveMessage("m", "c", "user", text)
            assertEquals(text, repository.getMessage("m")!!.text)
            repository.saveMessageEntityLinks("m", listOf(RouteUtteranceResolver.forHistory("walk", "user_selected_history")))
            repository.saveExtractedFacts("m", null, null, emptyList())
            // Re-saving or re-linking the same turn must preserve one row and the original time.
            val spokenAt = repository.getRouteUtterancesForHistory("walk").single().utterance.spokenAt
            conversations.saveMessage("m", "c", "user", text)
            repository.saveMessageEntityLinks("m", listOf(RouteUtteranceResolver.forHistory("walk", "그 길")))
            repository.saveExtractedFacts("m", "walk", null, listOf(
                ExtractedAtomicClaim("이 길을 다시 걷고 싶다", "다시 가고 싶어", "산책", listOf("ROUTE"), "positive", "walk", profileType = "preference"),
                ExtractedAtomicClaim("이 길은 그냥 그랬다", "그냥 그랬어", "산책", listOf("ROUTE"), "neutral", "walk")
            ))
            val saved = repository.getRouteUtterancesForHistory("walk").single()
            assertEquals(text, saved.utterance.text)
            assertEquals(spokenAt, saved.utterance.spokenAt)
            assertEquals(1, saved.targets.size)
            assertEquals(1, saved.derivedClaims.size)
            assertEquals(1, saved.statements.size)
            assertEquals(1, repository.getAtomicClaimsForEntity(
                com.example.chatagent.feature.memory.domain.ContextEntityType.ROUTE, "history:walk").size)
            assertEquals(1, repository.getRouteFieldRecordsForHistories(listOf("walk")).size)
            assertTrue(repository.getUnresolvedRouteUtterances().isEmpty())
            conversations.saveMessage("implicit", "c", "user", "그늘이 많아서 좋아")
            repository.saveExtractedFacts("implicit", "walk", null, listOf(
                ExtractedAtomicClaim("그늘이 많아 좋다", "그늘이 많아서 좋아", "경로", listOf("LOCATION"),
                    "positive", "walk", profileType = "preference")))
            val implicit = repository.getRouteUtterancesForHistory("walk").single { it.utterance.sourceMessageId == "implicit" }
            assertEquals("그늘이 많아서 좋아", implicit.utterance.text)
            assertEquals(1, implicit.derivedClaims.size)
            conversations.deleteAllConversationsAndQueue()
            assertEquals(text, repository.getRouteUtterancesForHistory("walk").single { it.utterance.sourceMessageId == "m" }.utterance.text)
            repository.deleteAllExtractedMemory()
            assertTrue(repository.getRouteUtterancesForHistory("walk").all { it.derivedClaims.isEmpty() })
            db.historyRecordDao().deleteRecord("walk")
            assertTrue(repository.getRouteUtterancesForHistory("walk").isEmpty())
            assertEquals(text, repository.getUnresolvedRouteUtterances().single { it.utterance.sourceMessageId == "m" }.utterance.text)
        } finally { db.close() }
    }

    @Test fun version18MigrationPreservesExactUserTextWithoutInventingRouteTargets() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "route-utterance-${UUID.randomUUID()}.db"
        val schema = JSONObject(instrumentation.context.assets.open(
            "com.example.chatagent.platform.database.AppDatabase/18.json"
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
                old.execSQL("INSERT INTO chat_messages VALUES ('m','c','user','그 길은 그냥 그랬어',42)")
                old.execSQL("INSERT INTO message_entity_links VALUES ('m','ROUTE','길','그 길',NULL,'그 길',0.8)")
                old.execSQL("INSERT INTO chat_messages VALUES ('a','c','assistant','그 길 추천해',43)")
                old.execSQL("INSERT INTO message_entity_links VALUES ('a','ROUTE','길','그 길',NULL,'그 길',0.8)")
                old.execSQL("""INSERT INTO history_records
                    (id,sortOrder,timestamp,locationAddress,mediaTitle,mediaArtist,mediaAppName,
                     isMediaPlaying,note,walkDistanceMeters,walkDurationSeconds,isWalkRecord)
                    VALUES ('oldwalk',0,40,'','','','',0,'',100,120,1)""")
                old.execSQL("INSERT INTO history_route_points(historyId,position,latitude,longitude) VALUES ('oldwalk',0,37,127),('oldwalk',1,37.1,127.1)")
                old.execSQL("INSERT INTO chat_messages VALUES ('location','c','user','그늘이 많아서 좋아',44)")
                old.execSQL("""INSERT INTO atomic_claims
                    (id,sourceMessageId,historyId,expression,reason,topic,historyFields,profile_type,createdAt)
                    VALUES ('claim','location','oldwalk','그늘이 많아 좋다','그늘이 많아서 좋아','그늘','["LOCATION"]','preference',45)""")
                old.execSQL("INSERT INTO chat_messages VALUES ('walk','c','user','고양이를 보러 갔다',46)")
                old.execSQL("""INSERT INTO conversation_walk_records
                    (id,sourceMessageId,sourceMessageCreatedAt,historyId,expression,fieldValue,sourceEvidence,topic,createdAt)
                    VALUES ('record','walk',46,'oldwalk','고양이를 보러 갔다','고양이 보기','고양이를 보러 갔다','고양이',47)""")
                old.version = 18
            }
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabaseProvider.migration18To19, AppDatabaseProvider.migration19To20, AppDatabaseProvider.migration20To21, AppDatabaseProvider.migration21To22, AppDatabaseProvider.migration22To23, AppDatabaseProvider.migration23To24, AppDatabaseProvider.migration24To25, AppDatabaseProvider.migration25To26).allowMainThreadQueries().build()
            try {
                    val raw = db.aiMemoryDao().getUnresolvedRouteUtterances().single()
                    assertEquals("그 길은 그냥 그랬어", raw.utterance.text)
                    assertEquals(42L, raw.utterance.spokenAt)
                    assertTrue(raw.targets.isEmpty())
                    assertTrue(raw.derivedClaims.isEmpty())
                    val existing = db.aiMemoryDao().getRouteUtterancesForHistory("oldwalk")
                    assertEquals(setOf("location", "walk"), existing.map { it.utterance.sourceMessageId }.toSet())
                    assertEquals("claim", existing.single { it.utterance.sourceMessageId == "location" }.derivedClaims.single().id)
                    assertEquals("record", existing.single { it.utterance.sourceMessageId == "walk" }.statements.single().statement.id)
                    assertEquals(21, db.openHelper.readableDatabase.version)
            } finally { db.close() }
        } finally { context.deleteDatabase(name) }
    }
}
