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
class AppDatabaseRouteMemoMigrationTest {
    @Test
    fun legacyRecordsRemainIntactAndRouteMemosSurviveReopen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "route-memo-migration-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        val schema = JSONObject(
            instrumentation.context.assets.open("com.example.chatagent.platform.database.AppDatabase/20.json")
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
                    """INSERT INTO history_records
                        (id,sortOrder,timestamp,locationAddress,mediaTitle,mediaArtist,mediaAppName,
                        isMediaPlaying,note,walkDistanceMeters,walkDurationSeconds,isWalkRecord)
                        VALUES ('walk',0,1000,'서울','','','',0,'',10,10,1)
                    """.trimIndent()
                )
                source.execSQL(
                    "INSERT INTO history_route_points(historyId,position,latitude,longitude) " +
                        "VALUES ('walk',0,37.0,127.0)"
                )
                val views = schema.getJSONArray("views")
                for (index in 0 until views.length()) {
                    val view = views.getJSONObject(index)
                    source.execSQL(view.getString("createSql").replace("${'$'}{VIEW_NAME}", view.getString("viewName")))
                }
                source.version = 20
            }

            val database = AppDatabaseProvider.openStandalone(context, name)
            try {
                val legacy = HistoryRecordMapping.read(database).single()
                assertEquals("서울", legacy.locationAddress)
                assertEquals(1, legacy.routePoints.size)
                assertEquals(emptyList<com.example.chatagent.feature.history.domain.RouteMemo>(), legacy.routeMemos)

                val memo = com.example.chatagent.feature.history.domain.RouteMemo(
                    id = "footprint", latitude = 37.0, longitude = 127.0, text = "벤치가 있는 쉼터", createdAt = 1234L)
                val updated = legacy.copy(routeMemos = listOf(memo))
                HistoryTransactions.upsert(database, updated, legacy)
                assertEquals(listOf(memo), HistoryRecordMapping.readOne(database, "walk")!!.routeMemos)
                database.openHelper.readableDatabase.query("SELECT note FROM history_search_records WHERE id='walk'").use { row ->
                    check(row.moveToFirst())
                    assertEquals("벤치가 있는 쉼터", row.getString(0))
                }
            } finally {
                database.close()
            }
            val reopened = AppDatabaseProvider.openStandalone(context, name)
            try {
                val restored = HistoryRecordMapping.readOne(reopened, "walk")!!
                assertEquals("벤치가 있는 쉼터", restored.routeMemos.single().text)
                assertEquals(37.0, restored.routeMemos.single().latitude, 0.0)
                assertEquals("서울", restored.locationAddress)
            } finally { reopened.close() }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
