package com.example.chatagent.feature.walking.presentation

import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot

/** Walks whose recorded path passes the selected point, including between GPS samples. */
internal fun historiesAtRouteCoordinate(
    records: List<HistoryItem>,
    position: LatLng,
    radiusMeters: Double = 20.0
): List<HistoryItem> = records.asSequence()
    .filter { record ->
        record.routePoints.asSequence().zipWithNext().any { (start, end) ->
            distanceToRouteSegmentMeters(position, start, end) <= radiusMeters
        }
    }
    .sortedByDescending { it.timestamp }
    .toList()

private fun distanceToRouteSegmentMeters(point: LatLng, start: LatLng, end: LatLng): Double {
    if (!point.latitude.isFinite() || !point.longitude.isFinite() ||
        !start.latitude.isFinite() || !start.longitude.isFinite() ||
        !end.latitude.isFinite() || !end.longitude.isFinite()) return Double.POSITIVE_INFINITY

    val longitudeMeters = 111_320.0 * cos(Math.toRadians(point.latitude))
    val ax = (start.longitude - point.longitude) * longitudeMeters
    val ay = (start.latitude - point.latitude) * 111_320.0
    val bx = (end.longitude - point.longitude) * longitudeMeters
    val by = (end.latitude - point.latitude) * 111_320.0
    val dx = bx - ax
    val dy = by - ay
    val lengthSquared = dx * dx + dy * dy
    val fraction = if (lengthSquared > 0.0) (-(ax * dx + ay * dy) / lengthSquared).coerceIn(0.0, 1.0) else 0.0
    return hypot(ax + fraction * dx, ay + fraction * dy)
}
