package com.example.chatagent.platform.database

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.chat.data.db.RecommendationEventEntity
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class RecommendationMigrationTest {
    @Test fun migrationPreservesMessagesAndFeedbackCascadesOnDeletion() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        check(target.packageName.endsWith(".refactor")) { "Use -PisolatedRefactorTests=true" }
        val file = File(target.cacheDir, "recommendation-${UUID.randomUUID()}.db")
        val schema = instrumentation.context.assets.open("com.example.chatagent.platform.database.AppDatabase/16.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { sql ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i); val table = entity.getString("tableName")
                sql.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                val indices = entity.getJSONArray("indices")
                for (j in 0 until indices.length()) sql.execSQL(indices.getJSONObject(j).getString("createSql").replace("${'$'}{TABLE_NAME}", table))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))
            sql.execSQL("INSERT INTO chat_messages(id,conversationId,role,text,createdAt) VALUES('m','c','assistant','기존 추천',1)")
            sql.version = 16
        }
        val room = AppDatabaseProvider.openStandalone(target, file.absolutePath)
        try {
            val sql = room.openHelper.writableDatabase // Room validates the migrated schema.
            assertEquals(17, sql.version)
            sql.query("SELECT text FROM chat_messages WHERE id='m'").use { assertTrue(it.moveToFirst()); assertEquals("기존 추천", it.getString(0)) }
            room.aiMemoryDao().saveRecommendationEvent(RecommendationEventEntity("m", "{\"action\":\"ACCEPT\"}"))
            assertEquals(1, room.aiMemoryDao().getRecommendationEvents(listOf("m")).size)
            sql.execSQL("DELETE FROM chat_messages WHERE id='m'")
            assertTrue(room.aiMemoryDao().getRecommendationEvents(listOf("m")).isEmpty())
        } finally { room.close(); file.delete() }
    }
}
