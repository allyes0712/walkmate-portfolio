package com.example.chatagent.platform.database

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppDatabaseGraphMigrationTest {
    @Test fun version21UpgradesWithoutChangingExistingClaims() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "graph-migration-${UUID.randomUUID()}.db"
        val schema = JSONObject(instrumentation.context.assets.open(
            "com.example.chatagent.platform.database.AppDatabase/21.json"
        ).bufferedReader().use { it.readText() }).getJSONObject("database")
        try {
            SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { old ->
                val entities = schema.getJSONArray("entities")
                for (index in 0 until entities.length()) {
                    val entity = entities.getJSONObject(index)
                    val table = entity.getString("tableName")
                    old.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                    val indices = entity.getJSONArray("indices")
                    for (position in 0 until indices.length()) old.execSQL(
                        indices.getJSONObject(position).getString("createSql")
                            .replace("${'$'}{TABLE_NAME}", table))
                }
                val views = schema.getJSONArray("views")
                for (index in 0 until views.length()) {
                    val view = views.getJSONObject(index)
                    old.execSQL(view.getString("createSql").replace("${'$'}{VIEW_NAME}", view.getString("viewName")))
                }
                old.execSQL("""INSERT INTO atomic_claims
                    (id,sourceMessageId,historyId,mediaId,expression,reason,topic,historyFields,sentiment,profile_type,createdAt)
                    VALUES ('claim','message',NULL,NULL,'감기가 오래가고 있다','감기','감기','[]',NULL,'current',100)
                """.trimIndent())
                old.version = 21
            }
            val upgraded = AppDatabaseProvider.openStandalone(context, name)
            try {
                assertEquals("감기가 오래가고 있다", upgraded.aiMemoryDao().getAllAtomicClaims().single().expression)
                assertEquals(0, upgraded.aiMemoryDao().getTopicAliases().size)
                assertEquals(0, upgraded.aiMemoryDao().getClaimRelations().size)
                assertEquals(0, upgraded.aiMemoryDao().getGraphStates().size)
            } finally { upgraded.close() }
        } finally { context.deleteDatabase(name) }
    }
}
