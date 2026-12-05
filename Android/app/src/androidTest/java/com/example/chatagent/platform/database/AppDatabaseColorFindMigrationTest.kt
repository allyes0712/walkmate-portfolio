package com.example.chatagent.platform.database

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.domain.HistoryItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppDatabaseColorFindMigrationTest {
    @Test fun existingWalkSurvivesUpgradeAndColorFindResultPersists() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "color-find-migration-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        val schema = JSONObject(
            instrumentation.context.assets.open("com.example.chatagent.platform.database.AppDatabase/1.json")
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
                        source.execSQL(indices.getJSONObject(position).getString("createSql")
                            .replace("${'$'}{TABLE_NAME}", table))
                    }
                }
                source.execSQL("""INSERT INTO history_records
                    (id,sortOrder,timestamp,locationAddress,mediaTitle,mediaArtist,mediaAppName,
                    isMediaPlaying,note,photoPath,walkDistanceMeters,walkDurationSeconds,isWalkRecord)
                    VALUES ('old-walk',0,1000,'서울','','','',0,'keep','/old/photo.jpg',42,60,1)
                """.trimIndent())
                source.version = 1
            }

            val upgraded = AppDatabaseProvider.openStandalone(context, name)
            try {
                val old = HistoryRecordMapping.read(upgraded).single()
                assertEquals("keep", old.note)
                assertNull(old.colorFindTargetHex)
                assertNull(old.colorFindMatched)
                val updated = old.copy(colorFindTargetHex = "#F05A69", colorFindMatched = false)
                upgraded.runInTransaction { HistoryRecordMapping.write(upgraded, listOf(updated)) }
            } finally { upgraded.close() }

            val reopened = AppDatabaseProvider.openStandalone(context, name)
            try {
                val saved: HistoryItem = HistoryRecordMapping.read(reopened).single()
                assertEquals("#F05A69", saved.colorFindTargetHex)
                assertFalse(saved.colorFindMatched!!)
                assertEquals("/old/photo.jpg", saved.photoPath)
            } finally { reopened.close() }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
