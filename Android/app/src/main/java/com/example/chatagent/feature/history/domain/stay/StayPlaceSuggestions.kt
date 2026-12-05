package com.example.chatagent.feature.history.domain.stay

import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

data class StayPlaceSuggestion(
    val id: String,
    val recordId: String,
    val position: LatLng,
    val observedSeconds: Double,
    val radiusMeters: Double,
    val visits: List<StayPlaceVisit> = emptyList()
)

data class StayPlaceVisit(
    val recordId: String,
    val startEpochMs: Long,
    val endEpochMs: Long
) {
    val observedSeconds: Double get() = (endEpochMs - startEpochMs) / 1000.0
}

/** Per-record fixed anchors, distance × 2.7%, P80 with a 120-second floor. */
object StayPlaceSuggestions {
    private data class Place(
        val anchor: LatLng,
        var seconds: Double = 0.0,
        val visits: MutableList<StayPlaceVisit> = mutableListOf(),
        val weights: LinkedHashMap<LatLng, Double> = linkedMapOf()
    )

    fun analyze(record: HistoryItem): List<StayPlaceSuggestion> {
        val points = record.routePoints
        val timings = record.routePointTimings
        if (points.size < 2 || timings.size != points.size || timings.any { it == null }) return emptyList()
        val times = timings.map { requireNotNull(it) }
        if (points.any { !it.latitude.isFinite() || !it.longitude.isFinite() } ||
            times.zipWithNext().any { (a, b) -> b.recordedAtEpochMs <= a.recordedAtEpochMs }) return emptyList()
        val distance = record.walkDistanceMeters.toDouble().takeIf { it.isFinite() && it > 0 }
            ?: points.zipWithNext().sumOf { (a, b) -> distanceMeters(a, b) }
        val radius = distance * 0.027
        if (radius <= 0 || !radius.isFinite()) return emptyList()
        val places = mutableListOf<Place>()
        val labels = points.mapIndexed { i, point ->
            val accuracy = times[i].accuracyMeters
            if (accuracy != null && (!accuracy.isFinite() || accuracy < 0 || accuracy > 50)) {
                -1
            } else {
                val nearest = places.indices.map { it to distanceMeters(point, places[it].anchor) }
                    .filter { it.second <= radius }.minByOrNull { it.second }?.first
                nearest ?: places.size.also { places.add(Place(point)) }
            }
        }
        for (i in 1 until points.size) {
            val seconds = (times[i].recordedAtEpochMs - times[i - 1].recordedAtEpochMs) / 1000.0
            val index = labels[i]
            if (index < 0 || index != labels[i - 1] || seconds > 45) continue
            val place = places[index]
            place.seconds += seconds
            val start = times[i - 1].recordedAtEpochMs
            val end = times[i].recordedAtEpochMs
            val previous = place.visits.lastOrNull()
            if (previous?.endEpochMs == start) {
                place.visits[place.visits.lastIndex] = previous.copy(endEpochMs = end)
            } else {
                place.visits.add(StayPlaceVisit(record.id, start, end))
            }
            for (point in listOf(points[i - 1], points[i])) {
                place.weights[point] = (place.weights[point] ?: 0.0) + seconds / 2
            }
        }
        val durations = places.map { it.seconds }.filter { it > 0 }.sorted()
        if (durations.isEmpty()) return emptyList()
        val rank = (durations.size - 1) * 0.8
        val low = floor(rank).toInt()
        val high = ceil(rank).toInt()
        val threshold = max(120.0, durations[low] + (durations[high] - durations[low]) * (rank - low))
        // Existing notes are assigned using the original anchor, just like the analysis preview.
        val annotated = record.routeMemos.mapNotNull { memo ->
            val position = LatLng(memo.latitude, memo.longitude)
            places.indices.filter { places[it].seconds >= threshold }
                .map { it to distanceMeters(position, places[it].anchor) }
                .filter { it.second <= radius }.minByOrNull { it.second }?.first
        }.toSet()
        return places.mapIndexedNotNull { index, place ->
            if (place.seconds < threshold || index in annotated) null
            else StayPlaceSuggestion(
                id = "${record.id}:stay:$index",
                recordId = record.id,
                position = place.weights.maxByOrNull { it.value }?.key ?: place.anchor,
                observedSeconds = place.seconds,
                radiusMeters = radius,
                visits = place.visits.toList()
            )
        }.sortedByDescending { it.observedSeconds }.take(3)
    }

    private fun distanceMeters(a: LatLng, b: LatLng): Double {
        val lat = Math.toRadians(b.latitude - a.latitude)
        val lon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
            cos(Math.toRadians(b.latitude)) * sin(lon / 2).pow(2)
        return 2 * 6371008.8 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}
