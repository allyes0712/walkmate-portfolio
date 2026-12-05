package com.example.chatagent.feature.memory.classification

import com.example.chatagent.capability.music.MediaCanonicalizer
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import org.json.JSONArray
import org.json.JSONObject

/** Projects the selected fields of the same History record as the claim. */
internal object ProfileHistoryEvidence {
    fun forClaim(claim: AtomicClaimEntity, history: HistoryItem?, topicField: String? = null): JSONObject? {
        if (history == null || claim.historyId != history.id) return null
        val fields = runCatching { JSONArray(claim.historyFields) }.getOrNull() ?: return null
        // 태그가 비어 있는 구버전 기억을 주제별로 정리할 때만 해당 L1의 관측값을 보충한다.
        val selected = (0 until fields.length()).map { fields.optString(it) }.toSet()
            .ifEmpty { setOfNotNull(topicField) }
        val evidence = JSONObject()

        if ("WEATHER" in selected) {
            val weather = JSONObject()
            history.weather?.takeIf(String::isNotBlank)?.let { weather.put("condition", it) }
            history.temperature?.takeIf(Float::isFinite)?.let { weather.put("temperature_c", it.toDouble()) }
            history.humidity?.takeIf(Float::isFinite)?.let { weather.put("humidity_percent", it.toDouble()) }
            if (weather.length() > 0) evidence.put("weather", weather)
        }
        if ("LOCATION" in selected) {
            history.locationAddress.takeIf(String::isNotBlank)?.let {
                evidence.put("location", JSONObject().put("address", it.take(160)))
            }
        }
        if ("MEDIA" in selected) {
            val tracks = history.playlist.filter {
                (it.title.isNotBlank() && it.title != "재생 중인 미디어 없음") || it.artist.isNotBlank()
            }
            val words = "${claim.expression} ${claim.reason}"
            val mentioned = tracks.filter { track ->
                (track.title.length >= 2 && track.title in words) ||
                    (track.artist.length >= 2 && track.artist in words)
            }
            val selectedTrack = when {
                mentioned.size == 1 -> mentioned.single()
                tracks.size == 1 -> tracks.single()
                else -> null
            }
            if (selectedTrack != null) {
                val media = JSONObject()
                selectedTrack.title.takeIf { it.isNotBlank() && it != "재생 중인 미디어 없음" }
                    ?.let { media.put("title", it.take(120)) }
                selectedTrack.artist.takeIf(String::isNotBlank)?.let { media.put("artist", it.take(120)) }
                if (media.length() > 0) evidence.put("media", media)
            } else if (tracks.isEmpty() && history.mediaTitle.isNotBlank() &&
                history.mediaTitle != "재생 중인 미디어 없음" &&
                (claim.mediaId == MediaCanonicalizer.id(history.mediaTitle, history.mediaArtist) ||
                    history.mediaTitle in words)
            ) {
                evidence.put("media", JSONObject().put("title", history.mediaTitle.take(120))
                    .put("artist", history.mediaArtist.take(120)))
            }
        }
        if ("WALK" in selected && history.isWalkRecord) {
            val walk = JSONObject()
            history.walkDistanceMeters.takeIf { it > 0f && it.isFinite() }
                ?.let { walk.put("distance_m", it.toDouble()) }
            history.walkDurationSeconds.takeIf { it > 0L }?.let { walk.put("duration_seconds", it) }
            history.walkStepCount?.takeIf { it > 0L }?.let { walk.put("steps", it) }
            if (walk.length() > 0) evidence.put("walk", walk)
        }
        if ("ROUTE" in selected && history.routePoints.isNotEmpty()) {
            val route = JSONObject()
            history.walkDistanceMeters.takeIf { it > 0f && it.isFinite() }
                ?.let { route.put("distance_m", it.toDouble()) }
            val speedRegimes = history.subRoutes.map { it.speedRegime }.distinct()
                .filter { it in setOf("slow", "medium", "fast") }
            if (speedRegimes.isNotEmpty()) route.put("speed_regimes", JSONArray(speedRegimes))
            if (history.routeMemos.isNotEmpty()) route.put("location_memos", JSONArray().apply {
                history.routeMemos.forEach { memo -> put(JSONObject()
                    .put("latitude", memo.latitude).put("longitude", memo.longitude).put("text", memo.text)) }
            })
            if (route.length() > 0) evidence.put("route", route)
        }
        if ("PHOTO" in selected && history.photoPath != null) evidence.put("photo_attached", true)
        if ("VISUAL_THEME" in selected) {
            history.accentColorHex?.takeIf(String::isNotBlank)?.let { evidence.put("accent_color", it) }
        }
        if ("COLOR_FIND" in selected) {
            val color = JSONObject()
            history.colorFindTargetHex?.takeIf(String::isNotBlank)?.let { color.put("target", it) }
            history.colorFindMatched?.let { color.put("matched", it) }
            if (color.length() > 0) evidence.put("color_find", color)
        }
        return evidence.takeIf { it.length() > 0 }
    }
}
