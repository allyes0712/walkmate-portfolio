package com.example.chatagent.platform.database.migration

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.chatagent.feature.history.data.maintenance.BundledHistoryLoader
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.database.HistoryRecordMapping
import com.example.chatagent.platform.database.HistoryTransactions
import org.json.JSONArray

/** Read-only legacy sources; one atomic destination transaction including READY. AI is never opened. */
class LegacyDatabaseImporter(private val context: Context, private val target: AppDatabase, private val beforeReady: () -> Unit = {}) {
    fun migrate() {
        val sql = target.openHelper.writableDatabase
        sql.query("SELECT value FROM storage_state WHERE name='bootstrap'").use {
            if (it.moveToFirst()) { check(it.getString(0) == "READY"); return }
        }
        val prefs = context.getSharedPreferences("history_records_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("history_items_v1", null)
        val mediaFile = context.getDatabasePath("media_analysis.db")
        val legacyAnalysis = java.io.File(context.filesDir, "yamnet_analysis_history.json")
        check(mediaFile.exists() || !legacyAnalysis.exists() || legacyAnalysis.length() == 0L) {
            "음악 DB 없이 구 분석 JSON만 있습니다. 별도 변환이 필요해 통합을 중단했습니다."
        }
        val genuinelyNew = raw == null && !mediaFile.exists() &&
            !context.getDatabasePath("ai_memory.db").exists() && !context.getDatabasePath("history_search.db").exists()
        val records = if (raw != null) {
            val array = JSONArray(raw)
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                require(item.has("id") && item.getString("id").isNotBlank() && item.has("timestamp")) {
                    "기록 $index 의 ID/시간이 없습니다. 원본 보정이 필요합니다."
                }
            }
            HistoryJsonCodec().decode(raw)
        } else if (genuinelyNew) BundledHistoryLoader(context).load().orEmpty() else emptyList()
        require(records.map { it.id }.distinct().size == records.size) { "중복 History ID입니다." }
        target.runInTransaction {
            // An unmarked nonempty target must not be silently overwritten.
            val tables = mutableListOf<String>()
            sql.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT IN ('room_master_table','android_metadata') AND name NOT LIKE 'sqlite_%'").use {
                while (it.moveToNext()) tables.add(it.getString(0))
            }
            for (table in tables) {
                sql.query("SELECT COUNT(*) FROM $table").use { check(it.moveToFirst() && it.getLong(0) == 0L) { "완료 표식 없는 대상 데이터가 있습니다: $table" } }
            }
            // Media playback historyId now has a real FK, so parent rows must exist first.
            HistoryTransactions.replace(target, records)
            check(HistoryRecordMapping.read(target) == records) { "History 필드/순서 검증에 실패했습니다." }
            if (mediaFile.exists()) {
                SQLiteDatabase.openDatabase(mediaFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { source ->
                    require(source.version in 1..3) { "지원하지 않는 음악 DB 버전: ${source.version}" }
                    source.rawQuery("PRAGMA quick_check", null).use { check(it.moveToFirst() && it.getString(0) == "ok") { "음악 DB가 손상되었습니다." } }
                    for (table in listOf("music_tracks", "media_playbacks", "media_analysis_runs", "media_analysis_scores", "media_tempo_measurements", "media_aggregate_scores")) {
                        val oldName = if (table == "music_tracks" && source.version == 1) "media_analysis_tracks" else table
                        copyTable(source, oldName, sql, table)
                    }
                }
            }
            // Pending P3 work represents writes already committed to History, not legacy analysis reset.
            val pending = org.json.JSONObject(prefs.getString("history_link_pending_v1", "{}")!!)
            val music = com.example.chatagent.capability.music.data.MusicLibraryRepository(target)
            for (id in pending.keys()) {
                val record = records.firstOrNull { it.id == id }
                if (record == null) music.removeHistoryPlaybacksNow(listOf(id))
                else music.syncHistoryPlaybacksNow(id, record.timestamp - record.walkDurationSeconds * 1000L, record.timestamp, record.playlist)
            }
            sql.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) { "통합 DB 외래키 검증에 실패했습니다." } }
            sql.query("SELECT id FROM media_playbacks WHERE historyId IS NOT NULL AND historyId NOT IN (SELECT id FROM history_records) LIMIT 1").use {
                check(!it.moveToFirst()) { "기록 원본이 없는 음악 연결이 있습니다. 원본 확인 후 다시 시도해 주세요." }
            }
            sql.query("PRAGMA quick_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
            beforeReady()
            sql.execSQL("INSERT INTO storage_state(name,value) VALUES('bootstrap','READY')")
            sql.execSQL("INSERT INTO storage_state(name,value) VALUES('memory_policy','EMPTY_ON_FIRST_IMPORT')")
        }
    }

    private fun copyTable(source: SQLiteDatabase, oldName: String, target: SupportSQLiteDatabase, name: String) {
        val columns = linkedMapOf<String, Boolean>()
        val primary = mutableListOf<String>()
        target.query("PRAGMA table_info(`$name`)").use { info ->
            while (info.moveToNext()) {
                columns[info.getString(1)] = info.getInt(3) != 0
                if (info.getInt(5) > 0) primary.add(info.getString(1))
            }
        }
        source.rawQuery("SELECT * FROM `$oldName`", null).use { rows ->
            require(rows.columnNames.all { it in columns }) { "지원하지 않는 음악 열: $oldName" }
            val absent = columns.keys - rows.columnNames.toSet()
            require(absent.isEmpty() || (source.version == 1 && name == "media_playbacks" && absent.all { it in setOf("historyId", "contextType", "observedPlayCount", "playCount") })) { "음악 필드가 누락되었습니다: $name $absent" }
            var count = 0
            while (rows.moveToNext()) {
                val values = ContentValues()
                for (column in columns.keys) {
                    val index = rows.getColumnIndex(column)
                    if (index < 0) {
                        when (column) {
                            "historyId" -> values.putNull(column)
                            "contextType" -> values.put(column, "ANALYSIS")
                            "observedPlayCount", "playCount" -> values.put(column, 1)
                        }
                    } else when (rows.getType(index)) {
                        Cursor.FIELD_TYPE_NULL -> values.putNull(column)
                        Cursor.FIELD_TYPE_INTEGER -> values.put(column, rows.getLong(index))
                        Cursor.FIELD_TYPE_FLOAT -> values.put(column, rows.getDouble(index))
                        Cursor.FIELD_TYPE_BLOB -> values.put(column, rows.getBlob(index))
                        else -> values.put(column, rows.getString(index))
                    }
                }
                target.insert(name, SQLiteDatabase.CONFLICT_ABORT, values)
                val where = primary.joinToString(" AND ") { "`$it`=?" }
                target.query("SELECT * FROM `$name` WHERE $where", primary.map { values.get(it) }.toTypedArray()).use { copied ->
                    check(copied.moveToFirst())
                    for ((column, expected) in values.valueSet()) {
                        val index = copied.getColumnIndexOrThrow(column)
                        check(when (expected) {
                            null -> copied.isNull(index)
                            is ByteArray -> expected.contentEquals(copied.getBlob(index))
                            is Float, is Double -> (expected as Number).toDouble() == copied.getDouble(index)
                            is Number -> expected.toLong() == copied.getLong(index)
                            else -> expected.toString() == copied.getString(index)
                        }) { "음악 필드 검증 실패: $name.$column" }
                    }
                }
                count++
            }
            target.query("SELECT COUNT(*) FROM `$name`").use { check(it.moveToFirst() && it.getInt(0) == count) }
        }
    }
}
