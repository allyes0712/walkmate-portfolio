package com.example.chatagent.platform.database

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AppDatabaseRouteTimingMigrationTest {
    @Test
    fun legacyPointsRemainUntimedAndNewTimingsRoundTrip() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "route-timing-migration-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        val schema = JSONObject(
            instrumentation.context.assets.open("com.example.chatagent.platform.database.AppDatabase/6.json")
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
                source.version = 6
            }

            val database = AppDatabaseProvider.openStandalone(context, name)
            try {
                val legacy = HistoryRecordMapping.read(database).single()
                assertEquals(1, legacy.routePointTimings.size)
                assertNull(legacy.routePointTimings.single())

                val timed = HistoryItem(
                    id = "timed",
                    timestamp = 2000,
                    routePoints = listOf(com.google.android.gms.maps.model.LatLng(37.1, 127.1)),
                    routePointTimings = listOf(RoutePointTiming(1_700_000_000_000L, 123_456L, 1.4f, 4.5f)),
                    isWalkRecord = true
                )
                HistoryRecordMapping.write(database, listOf(timed))
                assertEquals(
                    timed.routePointTimings,
                    HistoryRecordMapping.readOne(database, "timed")!!.routePointTimings
                )
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
