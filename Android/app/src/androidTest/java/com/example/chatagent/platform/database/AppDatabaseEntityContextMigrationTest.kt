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
class AppDatabaseEntityContextMigrationTest {
    @Test fun migration14To15AddsMessageAndClaimEntityLinks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "entity-context-migration-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        val schema = JSONObject(instrumentation.context.assets.open(
            "com.example.chatagent.platform.database.AppDatabase/14.json"
        ).bufferedReader().use { it.readText() }).getJSONObject("database")
        try {
            SQLiteDatabase.openOrCreateDatabase(path, null).use { source ->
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
                source.version = 14
            }
            val upgraded = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabaseProvider.migration14To15, AppDatabaseProvider.migration15To16,
                    AppDatabaseProvider.migration16To17, AppDatabaseProvider.migration17To18, AppDatabaseProvider.migration18To19, AppDatabaseProvider.migration19To20, AppDatabaseProvider.migration20To21, AppDatabaseProvider.migration21To22, AppDatabaseProvider.migration22To23, AppDatabaseProvider.migration23To24, AppDatabaseProvider.migration24To25, AppDatabaseProvider.migration25To26)
                .allowMainThreadQueries().build()
            try {
                val db = upgraded.openHelper.writableDatabase
                db.query("SELECT name FROM sqlite_master WHERE type='table' AND name IN ('message_entity_links','claim_entity_links')")
                    .use { assertEquals(2, it.count) }
            } finally { upgraded.close() }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
