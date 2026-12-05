package com.example.chatagent.feature.history.data.storage

import android.content.SharedPreferences
import com.example.chatagent.feature.history.data.maintenance.HistoryLinkQueue
import java.util.UUID
import org.json.JSONObject

class SharedPreferencesHistoryStorage(private val prefs: SharedPreferences) : HistoryJsonStorage, HistoryLinkQueue {
    private val codec = HistoryJsonCodec()
    private val lock = Any()
    override fun read(): String? = prefs.getString("history_items_v1", null)
    override fun write(json: String) = synchronized(lock) {
        val before = read()?.let(codec::decode).orEmpty().associateBy { it.id }
        val after = codec.decode(json).associateBy { it.id }
        val pending = pendingJson()
        for (id in before.keys + after.keys) {
            val old = before[id]
            val new = after[id]
            if (old == null || new == null || old.playlist != new.playlist ||
                old.timestamp != new.timestamp || old.walkDurationSeconds != new.walkDurationSeconds) {
                pending.put(id, UUID.randomUUID().toString())
            }
        }
        check(prefs.edit().putString("history_items_v1", json)
            .putString("history_link_pending_v1", pending.toString()).commit()) { "기록을 저장하지 못했습니다." }
    }
    private fun pendingJson() = JSONObject(prefs.getString("history_link_pending_v1", "{}")!!)
    override fun pending(): Map<String, String> = synchronized(lock) {
        val pending = pendingJson()
        pending.keys().asSequence().associateWith { pending.getString(it) }
    }
    override fun acknowledge(id: String, version: String) = synchronized(lock) {
        val pending = pendingJson()
        if (pending.optString(id) == version) {
            pending.remove(id)
            check(prefs.edit().putString("history_link_pending_v1", pending.toString()).commit())
        }
    }
}
