package com.example.chatagent.feature.history.domain

import com.google.android.gms.maps.model.LatLng
import kotlin.math.*

/** Show saved walking/nonwalking sections, or estimate display-only sections for older routes. */
fun HistoryItem.displaySpeedSegments(): List<RouteSubRoute> {
    if (subRoutes.isNotEmpty()) return subRoutes
    if (routePoints.size < 2) return emptyList()
    if (routePointTimings.size != routePoints.size || routePointTimings.any { it == null }) {
        val average = walkDistanceMeters.toDouble() / walkDurationSeconds
        if (!average.isFinite() || average <= 0) return emptyList()
        val regime = if (WalkSpeedClassification.isFast(average)) "fast" else "slow"
        return listOf(RouteSubRoute(regime, 0.0, routePoints.lastIndex.toDouble(),
            timestamp, timestamp + walkDurationSeconds * 1000, 1, 0, "route_average_display"))
    }

    data class Edge(val index: Int, val start: Long, val end: Long, val speed: Double)
    val edges = (0 until routePoints.lastIndex).mapNotNull { index ->
        val a = routePointTimings[index] ?: return@mapNotNull null
        val b = routePointTimings[index + 1] ?: return@mapNotNull null
        val duration = b.recordedAtEpochMs - a.recordedAtEpochMs
        if (duration !in 1..45_000 || !validAccuracy(a) || !validAccuracy(b)) return@mapNotNull null
        val distance = distanceMeters(routePoints[index], routePoints[index + 1])
        if (!distance.isFinite()) return@mapNotNull null
        Edge(index, a.recordedAtEpochMs, b.recordedAtEpochMs, distance * 1000 / duration)
    }
    if (edges.isEmpty()) return emptyList()

    // Average nearby edges over roughly a minute to reduce point-to-point GPS jitter.
    val segments = mutableListOf<RouteSubRoute>()
    var start = 0
    fun flush(endExclusive: Int, regime: String) {
        val first = edges[start]
        val last = edges[endExclusive - 1]
        segments += RouteSubRoute(regime, first.index.toDouble(), last.index + 1.0,
            first.start, last.end, endExclusive - start, 0, "local_speed_display")
    }
    var previousRegime: String? = null
    edges.forEachIndexed { position, edge ->
        val midpoint = (edge.start + edge.end) / 2
        var left = position
        var right = position
        while (left > 0 && edge.index - edges[left - 1].index <= 20 &&
            edges[left - 1].index == edges[left].index - 1 &&
            midpoint - (edges[left - 1].start + edges[left - 1].end) / 2 <= 30_000) left--
        while (right < edges.lastIndex && edges[right + 1].index - edge.index <= 20 &&
            edges[right + 1].index == edges[right].index + 1 &&
            (edges[right + 1].start + edges[right + 1].end) / 2 - midpoint <= 30_000) right++
        val nearby = edges.subList(left, right + 1)
        val speed = nearby.sumOf { it.speed * (it.end - it.start) } /
            nearby.sumOf { (it.end - it.start).toDouble() }
        val regime = if (WalkSpeedClassification.isFast(speed)) "fast" else "slow"
        if (previousRegime != null && (regime != previousRegime ||
                edge.index != edges[position - 1].index + 1)) {
            flush(position, previousRegime!!)
            start = position
        }
        previousRegime = regime
    }
    flush(edges.size, checkNotNull(previousRegime))
    return segments
}

private fun validAccuracy(point: RoutePointTiming): Boolean =
    point.accuracyMeters?.let { it.isFinite() && it in 0f..50f } ?: true

private fun distanceMeters(a: LatLng, b: LatLng): Double {
    if (!a.latitude.isFinite() || !a.longitude.isFinite() ||
        !b.latitude.isFinite() || !b.longitude.isFinite()) return Double.NaN
    val latitude = Math.toRadians(b.latitude - a.latitude)
    val longitude = Math.toRadians(b.longitude - a.longitude)
    val h = sin(latitude / 2).pow(2) + cos(Math.toRadians(a.latitude)) *
        cos(Math.toRadians(b.latitude)) * sin(longitude / 2).pow(2)
    return 2 * 6371008.8 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}
