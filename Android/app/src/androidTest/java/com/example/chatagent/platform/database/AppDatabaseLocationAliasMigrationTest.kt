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
class AppDatabaseLocationAliasMigrationTest {
    @Test
    fun versionNineMigratesAndAliasJoinFindsHistory() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val name = "location-alias-migration-${UUID.randomUUID()}.db"
        val path = context.getDatabasePath(name)
        val schema = JSONObject(
            instrumentation.context.assets.open("com.example.chatagent.platform.database.AppDatabase/9.json")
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
                        source.execSQL(indices.getJSONObject(position).getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                    }
                }
                source.execSQL(
                    """INSERT INTO history_records
                        (id,sortOrder,timestamp,locationAddress,mediaTitle,mediaArtist,mediaAppName,
                        isMediaPlaying,note,walkDistanceMeters,walkDurationSeconds,isWalkRecord)
                        VALUES ('walk',0,1000,'기존 주소','','','',0,'',10,10,1)
                    """.trimIndent()
                )
                source.version = 9
            }

            val database = AppDatabaseProvider.openStandalone(context, name)
            try {
                database.historySearchDao().insertAll(listOf(
                    com.example.chatagent.feature.history.data.db.HistorySearchEntity(
                        "walk", 1000L, true, false, false, "기존 주소", "", ""
                    )
                ))
                val aliasDao = database.locationAliasDao()
                aliasDao.insertCells(listOf(
                    com.example.chatagent.feature.history.data.db.LocationCellEntity(
                        "1:1", 37.0, 127.0, "DONE", 1L, null, 0
                    ),
                    com.example.chatagent.feature.history.data.db.LocationCellEntity(
                        "1:2", 37.001, 127.0, "DONE", 1L, null, 0
                    )
                ))
                aliasDao.insertAliases(listOf(com.example.chatagent.feature.history.data.db.LocationAliasEntity(
                    "alias", "낙성대 입구", "낙성대입구", "FEATURE", "TEST"
                )))
                aliasDao.insertCellAliases(listOf(com.example.chatagent.feature.history.data.db.LocationCellAliasEntity(
                    "1:1", "alias", 0, "TEST"
                )))
                // Re-observing the same place from another cell must not cascade-delete cell 1's
                // relation when the stable alias row already exists.
                aliasDao.insertAliases(listOf(com.example.chatagent.feature.history.data.db.LocationAliasEntity(
                    "alias", "낙성대 입구", "낙성대입구", "FEATURE", "TEST"
                )))
                aliasDao.insertCellAliases(listOf(com.example.chatagent.feature.history.data.db.LocationCellAliasEntity(
                    "1:2", "alias", 0, "TEST"
                )))
                aliasDao.insertHistoryCells(listOf(com.example.chatagent.feature.history.data.db.HistoryLocationCellEntity(
                    "walk", "1:1", "SLOW", 0, 100f
                )))
                assertEquals(
                    listOf("walk"),
                    database.locationAliasDao().findHistoryIdsMatchingAlias(listOf("walk"), "낙성대 입구", "낙성대입구")
                )
                database.openHelper.readableDatabase.query(
                    "SELECT count(*) FROM location_cell_aliases WHERE aliasId='alias'"
                ).use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(2, cursor.getInt(0))
                }
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
