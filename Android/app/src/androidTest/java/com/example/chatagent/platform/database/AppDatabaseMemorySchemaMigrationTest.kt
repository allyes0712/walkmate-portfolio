package com.example.chatagent.platform.database

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.domain.HistoryItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppDatabaseMemorySchemaMigrationTest {
    @Test
    fun legacyAtomicClaimBecomesStructuredMemory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "memory-schema-migration-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        val schema = JSONObject(
            instrumentation.context.assets.open("com.example.chatagent.platform.database.AppDatabase/3.json")
                .bufferedReader().use { it.readText() }
        ).getJSONObject("database")

        try {
            SQLiteDatabase.openOrCreateDatabase(path, null).use { source ->
                val entities = schema.getJSONArray("entities")
                for (index in 0 until entities.length()) {
                    val entity = entities.getJSONObject(index)
                    val table = entity.getString("tableName")
                    source.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                    val indices = entity.getJSONArray("indices")
                    for (position in 0 until indices.length()) {
                        source.execSQL(
                            indices.getJSONObject(position).getString("createSql")
                                .replace("${'$'}{TABLE_NAME}", table)
                        )
                    }
                }
                source.execSQL(
                    """
                    INSERT INTO atomic_claims
                        (id, sourceMessageId, historyId, topicId, mediaId, type, value,
                         sentiment, sourceType, createdAt)
                    VALUES
                        ('memory-1', 'message-1', 'history-1', 'walk', NULL,
                         'WEATHER_FEEDBACK', '비 오는 날 산책이 좋았다',
                         'positive', 'USER_EXPLICIT', 1000)
                    """.trimIndent()
                )
                source.version = 3
            }

            val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(
                    AppDatabaseProvider.migration1To2,
                    AppDatabaseProvider.migration2To3,
                    AppDatabaseProvider.migration3To4,
                    AppDatabaseProvider.migration4To5,
                    AppDatabaseProvider.migration5To6,
                    AppDatabaseProvider.migration6To7,
                    AppDatabaseProvider.migration7To8,
                    AppDatabaseProvider.migration8To9,
                    AppDatabaseProvider.migration9To10,
                    AppDatabaseProvider.migration10To11,
                    AppDatabaseProvider.migration11To12,
                    AppDatabaseProvider.migration12To13,
                    AppDatabaseProvider.migration13To14,
                    AppDatabaseProvider.migration14To15,
                    AppDatabaseProvider.migration15To16,
                    AppDatabaseProvider.migration16To17,
                    AppDatabaseProvider.migration17To18, AppDatabaseProvider.migration18To19, AppDatabaseProvider.migration19To20, AppDatabaseProvider.migration20To21, AppDatabaseProvider.migration21To22, AppDatabaseProvider.migration22To23, AppDatabaseProvider.migration23To24, AppDatabaseProvider.migration24To25, AppDatabaseProvider.migration25To26
                )
                .allowMainThreadQueries()
                .build()
            try {
                val memory = upgraded.aiMemoryDao().getRecentAtomicClaims(1).single()
                assertEquals("비 오는 날 산책이 좋았다", memory.expression)
                assertEquals("기존 스키마에서 이전됨", memory.reason)
                assertEquals("WEATHER_FEEDBACK", memory.topic)
                assertEquals("[\"WEATHER\"]", memory.historyFields)
                assertEquals("positive", memory.sentiment)
                upgraded.openHelper.readableDatabase.query("PRAGMA table_info(atomic_claims)").use { cursor ->
                    val nameIndex = cursor.getColumnIndexOrThrow("name")
                    val columns = buildSet {
                        while (cursor.moveToNext()) add(cursor.getString(nameIndex))
                    }
                    assertEquals(false, "topicId" in columns)
                }
                val playlist = listOf(
                    com.example.chatagent.capability.music.CapturedMedia("A", playCount = 2, walkPlayPositions = listOf(1, 3)),
                    com.example.chatagent.capability.music.CapturedMedia("B", walkPlayPositions = listOf(2))
                )
                val record = HistoryItem(walkStepCount = 1234L, isWalkRecord = true, playlist = playlist,
                    linkedPhotoUris = listOf("content://photos/a", "content://photos/b"))
                HistoryRecordMapping.write(upgraded, listOf(record))
                val restored = HistoryRecordMapping.read(upgraded).single()
                assertEquals(record.linkedPhotoUris, restored.linkedPhotoUris)
                assertEquals(1234L, restored.walkStepCount)
                assertEquals(playlist.map { it.walkPlayPositions }, restored.playlist.map { it.walkPlayPositions })
            } finally {
                upgraded.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
