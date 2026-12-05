package com.example.chatagent.feature.memory.profile

import com.example.chatagent.capability.music.MediaCanonicalizer
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Projects only the observed target of a linked field fact, never the whole episode. */
object HistoryFieldTargetEvidence {
    fun label(record: ConversationFieldRecordSnapshot, history: HistoryItem?): String? {
        val target = forRecord(record, history) ?: return null
        val parts = when (record.field) {
            "WEATHER" -> listOfNotNull(
                target.optString("condition").takeIf(String::isNotBlank),
                target.optDouble("temperature_c").takeIf { target.has("temperature_c") }
                    ?.let { String.format(Locale.US, "%.1f°C", it) },
                target.optDouble("humidity_percent").takeIf { target.has("humidity_percent") }
                    ?.let { String.format(Locale.US, "습도 %.0f%%", it) }
            )
            "MEDIA" -> listOfNotNull(
                target.optString("title").takeIf(String::isNotBlank),
                target.optString("artist").takeIf(String::isNotBlank)
            )
            "LOCATION" -> listOfNotNull(target.optString("address").takeIf(String::isNotBlank))
            "WALK", "ROUTE" -> listOfNotNull(
                target.optDouble("distance_m").takeIf { target.has("distance_m") }
                    ?.let { String.format(Locale.US, "거리 %.0fm", it) },
                target.optLong("duration_seconds").takeIf { target.has("duration_seconds") }
                    ?.let { "시간 ${it}초" },
                target.optJSONArray("speed_regimes")?.let { speeds ->
                    (0 until speeds.length()).joinToString("·") { speeds.optString(it) }.takeIf(String::isNotBlank)
                }
            )
            else -> emptyList()
        }
        return parts.joinToString(" · ").takeIf(String::isNotBlank)
    }

    fun forRecord(record: ConversationFieldRecordSnapshot, history: HistoryItem?): JSONObject? {
        if (history == null || record.historyId != history.id) return null
        return when (record.field) {
            "WEATHER" -> JSONObject().apply {
                history.weather?.takeIf(String::isNotBlank)?.let { put("condition", it) }
                history.temperature?.takeIf(Float::isFinite)?.let { put("temperature_c", it.toDouble()) }
                history.humidity?.takeIf(Float::isFinite)?.let { put("humidity_percent", it.toDouble()) }
            }
            "LOCATION" -> JSONObject().apply {
                history.locationAddress.takeIf(String::isNotBlank)?.let { put("address", it.take(160)) }
            }
            "MEDIA" -> media(record, history)
            "WALK" -> JSONObject().apply {
                if (history.isWalkRecord) {
                    history.walkDistanceMeters.takeIf { it > 0f && it.isFinite() }
                        ?.let { put("distance_m", it.toDouble()) }
                    history.walkDurationSeconds.takeIf { it > 0L }?.let { put("duration_seconds", it) }
                    history.walkStepCount?.takeIf { it > 0L }?.let { put("steps", it) }
                }
            }
            "ROUTE" -> JSONObject().apply {
                if (history.routePoints.isNotEmpty()) {
                    history.walkDistanceMeters.takeIf { it > 0f && it.isFinite() }
                        ?.let { put("distance_m", it.toDouble()) }
                    val speeds = history.subRoutes.map { it.speedRegime }.distinct()
                        .filter { it in setOf("slow", "medium", "fast") }
                    if (speeds.isNotEmpty()) put("speed_regimes", JSONArray(speeds))
                }
            }
            else -> null
        }?.takeIf { it.length() > 0 }
    }

    private fun media(record: ConversationFieldRecordSnapshot, history: HistoryItem): JSONObject {
        val words = "${record.expression} ${record.sourceEvidence} ${record.fieldValue} ${record.entityLabel.orEmpty()}"
        val candidates = history.playlist.filter { track ->
            val titleMatches = track.title.length >= 2 && track.title in words
            val artistMatches = track.artist.length >= 2 && track.artist in words
            val idMatches = record.entityKey != null &&
                record.entityKey == MediaCanonicalizer.id(track.title, track.artist)
            titleMatches || artistMatches || idMatches
        }
        val chosen = candidates.singleOrNull() ?: history.playlist.singleOrNull()?.takeIf { track ->
            (track.title.length >= 2 && track.title in words) || (record.entityKey != null &&
                record.entityKey == MediaCanonicalizer.id(track.title, track.artist))
        }
        val title = chosen?.title ?: history.mediaTitle.takeIf { it.length >= 2 && it in words }
        val artist = chosen?.artist ?: history.mediaArtist.takeIf { it.length >= 2 && it in words }
        return JSONObject().apply {
            title?.takeIf { it.isNotBlank() && it != "재생 중인 미디어 없음" }?.let { put("title", it.take(120)) }
            artist?.takeIf(String::isNotBlank)?.let { put("artist", it.take(120)) }
        }
    }
}
