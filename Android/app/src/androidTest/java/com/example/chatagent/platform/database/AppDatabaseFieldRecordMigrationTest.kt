package com.example.chatagent.platform.database

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppDatabaseFieldRecordMigrationTest {
    @Test fun legacyFieldTablesMigrateToUnifiedStatements() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "field-record-migration-${UUID.randomUUID()}.db"
        val schema = JSONObject(instrumentation.context.assets.open(
            "com.example.chatagent.platform.database.AppDatabase/15.json"
        ).bufferedReader().use { it.readText() }).getJSONObject("database")
        try {
            SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { source ->
                val entities = schema.getJSONArray("entities")
                for (i in 0 until entities.length()) {
                    val entity = entities.getJSONObject(i)
                    val table = entity.getString("tableName")
                    source.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                    val indices = entity.getJSONArray("indices")
                    for (j in 0 until indices.length()) {
                        source.execSQL(indices.getJSONObject(j).getString("createSql")
                            .replace("${'$'}{TABLE_NAME}", table))
                    }
                }
                source.version = 15
            }
            val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabaseProvider.migration15To16, AppDatabaseProvider.migration16To17,
                    AppDatabaseProvider.migration17To18, AppDatabaseProvider.migration18To19, AppDatabaseProvider.migration19To20, AppDatabaseProvider.migration20To21, AppDatabaseProvider.migration21To22, AppDatabaseProvider.migration22To23, AppDatabaseProvider.migration23To24, AppDatabaseProvider.migration24To25, AppDatabaseProvider.migration25To26)
                .allowMainThreadQueries().build()
            try {
                val tables = upgraded.openHelper.readableDatabase.query(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'conversation_%_records'"
                )
                tables.use { assertEquals(0, it.count) }
                upgraded.openHelper.readableDatabase.query(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('conversation_statements','conversation_statement_fields','conversation_statement_history_links')"
                ).use { assertEquals(3, it.count) }
            } finally { upgraded.close() }
        } finally { context.deleteDatabase(name) }
    }
}
