package com.example.chatagent.platform.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppDatabaseHistoryMediaFkMigrationTest {
    private fun withVersion2Database(historyId: String, block: (File) -> Unit) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        check(target.packageName.endsWith(".refactor")) { "Use -PisolatedRefactorTests=true" }
        val file = File(target.cacheDir, "media-fk-${UUID.randomUUID()}.db")
        val schema = InstrumentationRegistry.getInstrumentation().context.assets
            .open("com.example.chatagent.platform.database.AppDatabase/2.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { sql ->
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                sql.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                val indices = entity.getJSONArray("indices")
                for (i in 0 until indices.length()) {
                    sql.execSQL(indices.getJSONObject(i).getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) sql.execSQL(setup.getString(index))
            fun seed(table: String, overrides: Map<String, Any>) {
                val entity = (0 until entities.length()).map(entities::getJSONObject)
                    .first { it.getString("tableName") == table }
                val values = ContentValues()
                val fields = entity.getJSONArray("fields")
                for (index in 0 until fields.length()) {
                    val field = fields.getJSONObject(index)
                    val name = field.getString("columnName")
                    if (!field.getBoolean("notNull") && name !in overrides) continue
                    val value = overrides[name]
                    when (field.getString("affinity")) {
                        "TEXT" -> values.put(name, value?.toString() ?: "")
                        "REAL" -> values.put(name, (value as? Number)?.toDouble() ?: 0.0)
                        else -> values.put(name, (value as? Number)?.toLong() ?: 0L)
                    }
                }
                sql.insertOrThrow(table, null, values)
            }
            seed("history_records", mapOf("id" to "h"))
            seed("music_tracks", mapOf("id" to "track", "playbackCount" to 1))
            seed("media_playbacks", mapOf("id" to "play", "trackId" to "track", "historyId" to historyId,
                "contextType" to "WALK", "playCount" to 1, "observedPlayCount" to 1))
            seed("media_analysis_runs", mapOf("id" to "analysis", "trackId" to "track"))
            sql.version = 2
        }
        try { block(file) }
        finally {
            file.delete()
            File("${file.absolutePath}-wal").delete()
            File("${file.absolutePath}-shm").delete()
        }
    }

    @Test fun validHistoryLinkMigratesAndCascadeKeepsMusicMaster() = withVersion2Database("h") { file ->
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val db = AppDatabaseProvider.openStandalone(target, file.absolutePath)
        try {
                assertEquals(1, db.mediaAnalysisDao().findPlaybacksForHistory("h").size)
                val sql = db.openHelper.readableDatabase
                sql.query("PRAGMA foreign_key_list(media_playbacks)").use { cursor ->
                    var hasHistoryFk = false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(cursor.getColumnIndexOrThrow("table")) == "history_records") hasHistoryFk = true
                    }
                    assertTrue(hasHistoryFk)
                }
                db.historyRecordDao().deleteRecord("h")
                assertTrue(db.mediaAnalysisDao().findPlaybacksForHistory("h").isEmpty())
                assertNotNull(db.mediaAnalysisDao().findTrack("track"))
                assertEquals(1, db.mediaAnalysisDao().findAnalyses("track").size)
        } finally { db.close() }
    }

    @Test fun orphanHistoryLinkAbortsWithoutDestroyingVersion2Data() = withVersion2Database("missing") { file ->
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val room = AppDatabaseProvider.openStandalone(target, file.absolutePath)
        try {
            val failure = runCatching { room.openHelper.writableDatabase }.exceptionOrNull()
            val messages = generateSequence(failure) { it.cause }.mapNotNull { it.message }.joinToString("\n")
            assertTrue("Expected orphan History rejection, got: $messages", messages.contains("원본 History가 없는 음악 연결"))
        } finally { room.close() }
        SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { old ->
            assertEquals(2, old.version)
            old.rawQuery("SELECT id FROM media_playbacks WHERE historyId='missing'", null).use {
                assertTrue(it.moveToFirst())
            }
        }
    }
}
