package com.example.chatagent.feature.chat.recommendation

import org.json.JSONArray
import org.json.JSONObject

/** Persisted alongside the response. Exclusions last only for this recommendation chain. */
data class RecommendationSnapshot(
    val domains: List<String>,
    val routeIds: List<String> = emptyList(),
    val songKeys: List<String> = emptyList(),
    val excludedRouteIds: List<String> = emptyList(),
    val excludedSongKeys: List<String> = emptyList(),
    val locationValues: List<String> = emptyList(),
    val action: String = "NEW",
    val parentMessageId: String? = null,
    val maxRouteMeters: Double? = null,
    val closerThanRouteId: String? = null,
    val sentiment: String = "NONE"
) {
    /** Only information needed to resolve references; never expose previous action as a new default. */
    fun interpretationContext(): String = JSONObject().apply {
        put("domains", JSONArray(domains))
        put("hasRoute", routeIds.isNotEmpty())
        put("songs", JSONArray(songKeys.take(3)))
        put("locations", JSONArray(locationValues))
    }.toString()

    fun encode(): String = JSONObject().apply {
        put("domains", JSONArray(domains)); put("routeIds", JSONArray(routeIds))
        put("songKeys", JSONArray(songKeys)); put("excludedRouteIds", JSONArray(excludedRouteIds))
        put("excludedSongKeys", JSONArray(excludedSongKeys)); put("locationValues", JSONArray(locationValues))
        put("sentiment", sentiment); put("action", action); put("parentMessageId", parentMessageId)
        put("maxRouteMeters", maxRouteMeters); put("closerThanRouteId", closerThanRouteId)
    }.toString()

    companion object {
        fun songKey(title: String, artist: String) = title.trim().lowercase(java.util.Locale.ROOT) + "\u001f" + artist.trim().lowercase(java.util.Locale.ROOT)
        fun decode(value: String): RecommendationSnapshot? = runCatching {
            val json = JSONObject(value)
            fun list(key: String) = json.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
            RecommendationSnapshot(list("domains"), list("routeIds"), list("songKeys"), list("excludedRouteIds"),
                list("excludedSongKeys"), list("locationValues"), json.optString("action", "NEW"),
                json.optString("parentMessageId").takeIf { it.isNotBlank() },
                if (json.has("maxRouteMeters")) json.getDouble("maxRouteMeters") else null,
                json.optString("closerThanRouteId").takeIf { it.isNotBlank() }, json.optString("sentiment", "NONE"))
        }.getOrNull()
    }
}
