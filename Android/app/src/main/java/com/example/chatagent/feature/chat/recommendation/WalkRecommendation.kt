package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.profile.HistoryFieldProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.*

data class RecommendationContext(
    val checkedAt: Long,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val weather: String? = null,
    val temperature: Float? = null
)

data class MusicObservation(
    val historyId: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val count: Int,
    val moods: Map<String, Double> = emptyMap()
)

data class RecommendedSong(val title: String, val artist: String, val reason: String)
data class WalkRecommendation(
    val history: HistoryItem,
    val relatedHistoryIds: List<String>,
    val context: RecommendationContext,
    val distanceKm: Double?,
    val songs: List<RecommendedSong>
)

/** Record-backed ranking. Missing current conditions never inherit historical weather. */
object WalkRecommendationPlanner {
    fun recommend(records: List<HistoryItem>, music: List<MusicObservation>, context: RecommendationContext,
        excludedRouteIds: Set<String> = emptySet(), maxRouteMeters: Double? = null,
        closerThanRouteId: String? = null, messages: CharacterMessages = CharacterMessages.DEFAULT,
        fieldRecords: List<ConversationFieldRecordSnapshot> = emptyList()): WalkRecommendation? {
        val walks = records.filter { it.isWalkRecord && it.timestamp <= context.checkedAt && it.routePoints.size >= 2 }
            .sortedWith(compareByDescending<HistoryItem> { it.timestamp }.thenBy { it.id })
        if (walks.isEmpty()) return null
        val groups = mutableListOf<MutableList<HistoryItem>>()
        walks.forEach { walk ->
            val group = groups.firstOrNull { sameRoute(it.first(), walk) }
            if (group == null) groups.add(mutableListOf(walk)) else group.add(walk)
        }
        fun distance(walk: HistoryItem): Double? {
            val lat = context.latitude ?: return null
            val lon = context.longitude ?: return null
            return walk.routePoints.minOf { meters(lat, lon, it.latitude, it.longitude) } / 1000
        }
        val excluded = records.filter { it.id in excludedRouteIds }
        val distanceLimit = closerThanRouteId?.let { id -> records.find { it.id == id }?.let(::distance) }
        if (closerThanRouteId != null && distanceLimit == null) return null
        val eligible = groups.mapNotNull { group ->
            if (group.any { candidate -> excluded.any { it.id == candidate.id || sameRoute(it, candidate) } }) return@mapNotNull null
            group.filter { walk ->
                (maxRouteMeters == null || (walk.walkDistanceMeters > 0 && walk.walkDistanceMeters < maxRouteMeters)) &&
                    (distanceLimit == null || (distance(walk)?.let { it < distanceLimit } == true))
            }.takeIf { it.isNotEmpty() }
        }
        if (eligible.isEmpty()) return null
        // If there are known routes within 5 km, do not promote a distant frequent route.
        val nearby = eligible.filter { (distance(it.first()) ?: Double.POSITIVE_INFINITY) <= 5.0 }
        val candidates = nearby.ifEmpty { eligible }
        val chosen = candidates.maxBy { group ->
            ln(1.0 + group.size) * 2 + group.maxOf { climate(it, context) } +
                (distance(group.first())?.let { 2 / (1 + it) } ?: 0.0) +
                1 / (1 + (context.checkedAt - group.first().timestamp).coerceAtLeast(0) / 86_400_000.0 / 30) +
                HistoryFieldProfile.routeScore(fieldRecords, group.mapTo(mutableSetOf()) { it.id }, context.checkedAt)
        }
        val representative = chosen.maxBy { climate(it, context) }
        val ids = chosen.map { it.id }.toSet()
        return WalkRecommendation(representative, chosen.map { it.id }, context, distance(representative),
            recommendSongs(records, music, context, ids, messages, fieldRecords))
    }

    fun recommendSongs(records: List<HistoryItem>, music: List<MusicObservation>, context: RecommendationContext,
        routeIds: Set<String> = emptySet(), messages: CharacterMessages = CharacterMessages.DEFAULT,
        fieldRecords: List<ConversationFieldRecordSnapshot> = emptyList()): List<RecommendedSong> {
        val ids = routeIds
        val byId = records.filter { it.isWalkRecord && it.timestamp <= context.checkedAt }.associateBy { it.id }
        val observations = music.filter { it.historyId in byId && it.count > 0 && it.title.isNotBlank() }
        val similar = observations.filter { row ->
            val h = byId.getValue(row.historyId)
            context.temperature != null && h.temperature != null &&
                abs(context.temperature - h.temperature) <= 3 &&
                (context.weather == null || h.weather == context.weather)
        }
        val moodTarget = similar.flatMap { row -> row.moods.map { (key, value) -> key to value * row.count } }
            .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
        fun similarity(moods: Map<String, Double>): Double {
            val norm = sqrt(moods.values.sumOf { it * it } * moodTarget.values.sumOf { it * it })
            return if (norm > 0) moods.entries.sumOf { (k, v) -> v * (moodTarget[k] ?: 0.0) } / norm else 0.0
        }
        val songs = observations.groupBy { it.trackId }.values.sortedByDescending { rows ->
            val count = rows.sumOf { it.count }
            val routeCount = rows.filter { it.historyId in ids }.sumOf { it.count }
            val weatherCount = rows.filter { it in similar }.sumOf { it.count }
            ln(1.0 + count) + ln(1.0 + routeCount) * 2 + ln(1.0 + weatherCount) + similarity(rows.first().moods) +
                HistoryFieldProfile.songScore(fieldRecords, rows.first().title,
                    rows.mapTo(mutableSetOf()) { it.historyId }, context.checkedAt)
        }.distinctBy { it.first().title.trim().lowercase(Locale.ROOT) to it.first().artist.trim().lowercase(Locale.ROOT) }
            .take(3).map { rows ->
                val song = rows.first()
                val routeCount = rows.filter { it.historyId in ids }.sumOf { it.count }
                val weatherCount = rows.filter { it in similar }.sumOf { it.count }
                RecommendedSong(song.title, song.artist, when {
                    routeCount > 0 -> messages.recommendation.routeSongReason(routeCount)
                    weatherCount > 0 -> messages.recommendation.weatherSongReason(weatherCount)
                    else -> messages.recommendation.overallSongReason(rows.sumOf { it.count })
                })
            }
        return songs
    }

    internal fun sameRoute(a: HistoryItem, b: HistoryItem): Boolean {
        fun sample(h: HistoryItem): List<com.google.android.gms.maps.model.LatLng> {
            val size = min(49, h.routePoints.size)
            if (size < 2) return h.routePoints
            return List(size) { i -> h.routePoints[i * (h.routePoints.size - 1) / (size - 1)] }
        }
        val x = sample(a); val y = sample(b)
        if (x.size < 2 || y.size < 2) return false
        if (a.walkDistanceMeters > 0 && b.walkDistanceMeters > 0 &&
            min(a.walkDistanceMeters, b.walkDistanceMeters) / max(a.walkDistanceMeters, b.walkDistanceMeters) < 0.6) return false
        fun coverage(from: List<com.google.android.gms.maps.model.LatLng>, to: List<com.google.android.gms.maps.model.LatLng>) =
            from.count { p -> to.any { q -> meters(p.latitude, p.longitude, q.latitude, q.longitude) <= 100 } }.toDouble() / from.size
        return coverage(x, y) >= 0.7 && coverage(y, x) >= 0.7
    }

    private fun climate(h: HistoryItem, c: RecommendationContext): Double =
        (if (c.weather != null && h.weather == c.weather) 1.0 else 0.0) +
            (if (c.temperature != null && h.temperature != null) 2.0 / (1 + abs(c.temperature - h.temperature)) else 0.0)

    private fun meters(a: Double, b: Double, c: Double, d: Double): Double {
        val x = Math.toRadians(d - b) * cos(Math.toRadians((a + c) / 2))
        val y = Math.toRadians(c - a)
        return sqrt(x * x + y * y) * 6_371_000
    }
}

object WalkRecommendationFormatter {
    fun format(r: WalkRecommendation?, context: RecommendationContext, memories: List<String> = emptyList(), includeMusic: Boolean = true, includeOutfit: Boolean = true,
        messages: CharacterMessages = CharacterMessages.DEFAULT,
        noRouteMessage: String = messages.recommendation.noRoute): String = buildString {
        if (r == null) {
            append(noRouteMessage)
            return@buildString
        }
        val h = r.history
        val date = SimpleDateFormat("M월 d일", Locale.KOREA).format(Date(h.timestamp))
        val time = SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(context.checkedAt))
        val location = h.locationAddress.ifBlank { messages.recommendation.walkLabel(date) }
        append(messages.recommendation.routeSuggestion(location))
        append(messages.recommendation.routeSelected(date, r.relatedHistoryIds.size))
        if (h.walkDistanceMeters > 0) append(messages.recommendation.routeDistance(String.format(Locale.KOREA, "%.1f", h.walkDistanceMeters / 1000)))
        if (h.walkDurationSeconds > 0) append(messages.recommendation.routeDuration((h.walkDurationSeconds / 60).toLong()))
        append("\n")
        r.distanceKm?.let { append(messages.recommendation.routeProximity(String.format(Locale.KOREA, "%.1f", it))) }
            ?: append(messages.recommendation.routeProximityUnknown)
        if (context.temperature != null) {
            append(messages.recommendation.weatherChecked(time, context.weather.orEmpty(), context.temperature))
            h.temperature?.let { append(messages.recommendation.historicalWeather(h.weather.orEmpty(), it)) }
            if (includeOutfit) append(when {
                context.weather?.let { it.contains("비") || it.contains("눈") } == true -> messages.outfit.walkRain
                context.temperature >= 28 -> messages.outfit.walkHot
                context.temperature < 15 -> messages.outfit.cool
                else -> messages.outfit.walkMild
            })
        } else append(messages.recommendation.weatherUnavailableForRoute)
        if (includeMusic && r.songs.isNotEmpty()) {
            append(messages.recommendation.linkedSongsHeading)
            r.songs.forEach { append("• ${it.title}${if (it.artist.isBlank()) "" else " — ${it.artist}"}\n  ${it.reason}\n") }
        } else if (includeMusic) append(messages.recommendation.noLinkedSongs)
        val notes = (listOf(h.note).filter { it.isNotBlank() } + memories).distinct().take(2)
        if (notes.isNotEmpty()) {
            append(messages.recommendation.memoriesHeading)
            notes.forEach { append("• ${it.take(240)}\n") }
        }
        append(messages.recommendation.routeEvidence(date, h.id.take(8)))
    }.trim()
}
