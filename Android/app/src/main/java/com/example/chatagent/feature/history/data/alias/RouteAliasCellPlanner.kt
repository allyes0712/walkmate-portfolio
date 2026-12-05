package com.example.chatagent.feature.history.data.alias

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.WalkSpeedClassification
import com.google.android.gms.maps.model.LatLng
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class PlannedLocationCell(
    val cellId: String,
    val latitude: Double,
    val longitude: Double
)

data class PlannedHistoryCell(
    val cellId: String,
    val role: String,
    val sequence: Int,
    val distanceMeters: Float
)

data class RouteAliasCellPlan(
    val cells: List<PlannedLocationCell>,
    val historyCells: List<PlannedHistoryCell>
)

/**
 * Deterministic 50m route coverage matching the offline prototype grid.
 *
 * Slow segments contribute every crossed cell. A segment that is clearly vehicle-like or a
 * sparse GPS jump contributes only its departure/arrival anchors, so a pass-through area is not
 * learned as a walking Alias.
 */
object RouteAliasCellPlanner {
    private const val EARTH_RADIUS_M = 6_371_008.8
    private const val GRID_REFERENCE_LATITUDE = 37.0
    private const val GRID_METERS = 50.0
    private const val SAMPLE_STEP_METERS = 20.0
    private const val MAX_UNTIMED_SLOW_SEGMENT_METERS = 200.0

    fun plan(item: HistoryItem): RouteAliasCellPlan {
        val pointByCell = linkedMapOf<String, PlannedLocationCell>()
        val links = linkedMapOf<Pair<String, String>, MutablePlannedLink>()
        fun add(point: LatLng, role: String, sequence: Int, distance: Double = 0.0) {
            if (!point.latitude.isFinite() || !point.longitude.isFinite()) return
            val cell = cellFor(point)
            pointByCell.putIfAbsent(cell.cellId, cell)
            val key = cell.cellId to role
            val current = links[key]
            if (current == null) links[key] = MutablePlannedLink(cell.cellId, role, sequence, distance)
            else current.distanceMeters += distance
        }

        val points = item.routePoints
        if (points.size >= 2) {
            var fastRunStart: Pair<LatLng, Int>? = null
            for (index in 0 until points.lastIndex) {
                val start = points[index]
                val end = points[index + 1]
                val distance = distanceMeters(start, end)
                if (isSlowSegment(distance, item.routePointTimings.getOrNull(index), item.routePointTimings.getOrNull(index + 1))) {
                    // A contiguous vehicle-like/sparse run contributes only two anchors. Storing
                    // every fast segment endpoint would accidentally learn the entire driven route.
                    fastRunStart?.let { (departure, sequence) ->
                        add(departure, "FAST_DEPARTURE", sequence)
                        add(start, "FAST_ARRIVAL", index)
                    }
                    fastRunStart = null
                    val sampleCount = max(1, kotlin.math.ceil(distance / SAMPLE_STEP_METERS).toInt())
                    for (sample in 0..sampleCount) {
                        val fraction = sample.toDouble() / sampleCount
                        add(interpolate(start, end, fraction), "SLOW", index, distance / (sampleCount + 1))
                    }
                } else {
                    if (fastRunStart == null) fastRunStart = start to index
                }
            }
            fastRunStart?.let { (departure, sequence) ->
                add(departure, "FAST_DEPARTURE", sequence)
                add(points.last(), "FAST_ARRIVAL", points.lastIndex)
            }
        } else {
            val representative = points.firstOrNull() ?: item.latitude?.let { latitude ->
                item.longitude?.let { longitude -> LatLng(latitude, longitude) }
            }
            representative?.let { add(it, "REPRESENTATIVE", 0) }
        }

        return RouteAliasCellPlan(
            cells = pointByCell.values.toList(),
            historyCells = links.values.map {
                PlannedHistoryCell(it.cellId, it.role, it.sequence, it.distanceMeters.toFloat())
            }
        )
    }

    internal fun cellFor(point: LatLng): PlannedLocationCell {
        val cosine = cos(GRID_REFERENCE_LATITUDE * PI / 180.0)
        val x = EARTH_RADIUS_M * point.longitude * PI / 180.0 * cosine
        val y = EARTH_RADIUS_M * point.latitude * PI / 180.0
        val cellX = floor(x / GRID_METERS).toInt()
        val cellY = floor(y / GRID_METERS).toInt()
        val centerX = (cellX + 0.5) * GRID_METERS
        val centerY = (cellY + 0.5) * GRID_METERS
        val latitude = centerY / EARTH_RADIUS_M * 180.0 / PI
        val longitude = centerX / (EARTH_RADIUS_M * cosine) * 180.0 / PI
        return PlannedLocationCell("$cellX:$cellY", latitude, longitude)
    }

    private fun isSlowSegment(
        distanceMeters: Double,
        start: RoutePointTiming?,
        end: RoutePointTiming?
    ): Boolean {
        if (!distanceMeters.isFinite()) return false
        val elapsedDelta = if (start != null && end != null) {
            (end.elapsedRealtimeMs - start.elapsedRealtimeMs).takeIf { it > 0 }
                ?: (end.recordedAtEpochMs - start.recordedAtEpochMs)
        } else 0L
        if (elapsedDelta > WalkSpeedClassification.MAX_OBSERVED_GAP_MS) return false
        val measuredSpeed = if (elapsedDelta > 0) distanceMeters / (elapsedDelta / 1_000.0) else null
        val capturedSpeed = listOfNotNull(start?.speedMps, end?.speedMps)
            .filter { it.isFinite() && it >= 0f }
            .average().takeIf { !it.isNaN() }
        val speed = measuredSpeed ?: capturedSpeed
        return if (speed != null) !WalkSpeedClassification.isFast(speed)
        else distanceMeters <= MAX_UNTIMED_SLOW_SEGMENT_METERS
    }

    private fun interpolate(start: LatLng, end: LatLng, fraction: Double): LatLng = LatLng(
        start.latitude + (end.latitude - start.latitude) * fraction,
        start.longitude + (end.longitude - start.longitude) * fraction
    )

    private fun distanceMeters(first: LatLng, second: LatLng): Double {
        val lat1 = first.latitude * PI / 180.0
        val lat2 = second.latitude * PI / 180.0
        val dLat = lat2 - lat1
        val dLon = (second.longitude - first.longitude) * PI / 180.0
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * kotlin.math.asin(min(1.0, sqrt(a)))
    }

    private data class MutablePlannedLink(
        val cellId: String,
        val role: String,
        val sequence: Int,
        var distanceMeters: Double
    )
}
