package com.example.chatagent.feature.map.data

import android.content.Context
import com.example.chatagent.feature.map.domain.Neighborhood
import com.example.chatagent.feature.map.domain.DongCoverage
import com.google.android.gms.maps.model.LatLng
import org.json.JSONArray
import org.json.JSONObject

/** Store identity/aliases only; visit statistics are derived from current records. */
internal class NeighborhoodStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("map_neighborhoods", Context.MODE_PRIVATE)

    fun load(): List<Neighborhood> {
        val json = runCatching { JSONArray(preferences.getString("anchors", "[]")) }.getOrElse { return emptyList() }
        val schema = preferences.getInt("schema", 1)
        val groups = (0 until json.length()).mapNotNull { index ->
            runCatching {
                val item = json.getJSONObject(index)
                if (item.optInt("level", 1) != 1) return@runCatching null
                val sourceKey = item.optString("sourceKey")
                val dongs = item.optJSONArray("dongs")?.let { entries ->
                    (0 until entries.length()).mapNotNull { position ->
                        runCatching { entries.getJSONObject(position) }.getOrNull()?.let { dong ->
                            dong.optString("name").takeIf(String::isNotBlank)?.let {
                                DongCoverage(it, dong.optInt("cells", 0))
                            }
                        }
                    }
                }.orEmpty()
                Neighborhood(item.getString("id"), LatLng(item.getDouble("lat"), item.getDouble("lon")),
                    item.getString("name"), item.optString("alias"),
                    sourceKey = sourceKey,
                    speedRegime = item.optString("speedRegime",
                        sourceKey.substringBefore('_').takeIf { it in setOf("slow", "medium", "fast") } ?: "slow"),
                    dongs = dongs)
            }.getOrNull()
        }
        // Earlier versions clustered each speed separately. Treat old medium
        // aliases as nonwalking under the binary classification.
        val migrated = if (schema < 7) groups.flatMap { group ->
            when (group.speedRegime) {
                "slow" -> listOf(group.copy(speedRegime = "slow_medium"))
                "medium" -> listOf(group.copy(speedRegime = "medium_fast"))
                "fast" -> listOf(group.copy(speedRegime = "medium_fast"))
                else -> listOf(group)
            }
        } else groups
        // The previous version stored every sampled path anchor. Keep only user
        // aliases during migration; qualifying stay candidates rebuild the rest.
        return if (schema < 3) migrated.filter { it.alias.isNotBlank() } else migrated
    }

    fun save(groups: List<Neighborhood>) {
        val json = JSONArray()
        groups.forEach { group ->
            json.put(JSONObject().put("id", group.id).put("lat", group.anchor.latitude)
                .put("lon", group.anchor.longitude).put("name", group.defaultName).put("alias", group.alias)
                .put("sourceKey", group.sourceKey)
                .put("speedRegime", group.speedRegime)
                .put("dongs", JSONArray().also { entries ->
                    group.dongs.forEach { dong ->
                        entries.put(JSONObject().put("name", dong.name).put("cells", dong.cellCount))
                    }
                }))
        }
        check(preferences.edit().putString("anchors", json.toString()).putInt("schema", 7).commit()) { "동네 이름을 저장하지 못했습니다" }
    }
}
