package com.example.chatagent.feature.history.domain.stay

import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

/** A display group only: member points retain their original per-route analysis. */
data class StayPlaceGroup(
    val id: String,
    val position: LatLng,
    val members: List<StayPlaceSuggestion>
) {
    val visits: List<StayPlaceVisit> = members.flatMap { it.visits }
        .distinct().sortedWith(compareBy({ it.startEpochMs }, { it.recordId }))
    val observedSeconds: Double = unionSeconds(visits)
}

object StayPlaceGroups {
    fun group(points: List<StayPlaceSuggestion>): List<StayPlaceGroup> {
        val groups = mutableListOf<MutableList<StayPlaceSuggestion>>()
        // The first observed member is the fixed anchor; no moving center or chaining.
        points.distinctBy { it.id }.sortedWith(compareBy(
            { it.visits.minOfOrNull { visit -> visit.startEpochMs } ?: Long.MAX_VALUE }, { it.id }
        )).forEach { point ->
            val nearest = groups.map { it to distanceMeters(point.position, it.first().position) }
                .filter { it.second <= 50.0 }.minByOrNull { it.second }?.first
            if (nearest == null) groups.add(mutableListOf(point)) else nearest.add(point)
        }
        return groups.map { members ->
            StayPlaceGroup("stay-group:${members.first().id}", members.first().position, members.toList())
        }.sortedByDescending { it.observedSeconds }
    }

    private fun distanceMeters(a: LatLng, b: LatLng): Double {
        val lat = Math.toRadians(b.latitude - a.latitude)
        val lon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(lat / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
            cos(Math.toRadians(b.latitude)) * sin(lon / 2).pow(2)
        return 2 * 6371008.8 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}

internal fun unionSeconds(visits: List<StayPlaceVisit>): Double {
    var end = Long.MIN_VALUE
    var duration = 0.0
    for (visit in visits.sortedBy { it.startEpochMs }) {
        duration += (visit.endEpochMs - maxOf(visit.startEpochMs, end)).coerceAtLeast(0L) / 1000.0
        end = maxOf(end, visit.endEpochMs)
    }
    return duration
}
