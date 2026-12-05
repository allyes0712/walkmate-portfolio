package com.example.chatagent.platform.map.route

import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Compares complete walk shapes instead of counting isolated nearby GPS points. */
object RouteOverlapAnalyzer {
    internal const val SAMPLE_SPACING_METERS = 10.0
    internal const val CORRIDOR_RADIUS_METERS = 20.0
    internal const val MIN_BIDIRECTIONAL_OVERLAP = 0.80
    private const val EARTH_RADIUS_METERS = 6_371_008.8

    fun groupRecordIds(records: List<HistoryItem>): List<Set<String>> {
        val prepared = records.mapNotNull { record ->
            val route = record.routePoints.filter(::isValidPosition)
            if (route.size < 2) null else PreparedRoute(record, sampleRoute(route))
        }.sortedWith(compareBy<PreparedRoute> { it.record.timestamp }.thenBy { it.record.id })

        val groups = mutableListOf<MutableList<PreparedRoute>>()
        prepared.forEach { route ->
            // Complete-link matching prevents A≈B≈C chains from grouping A with
            // C when those two routes do not actually overlap enough.
            val group = groups.firstOrNull { members ->
                members.all { member -> areSameRoute(route.samples, member.samples) }
            }
            if (group == null) groups += mutableListOf(route) else group += route
        }
        return groups.map { group -> group.mapTo(linkedSetOf()) { it.record.id } }
    }

    internal fun areSameRoute(first: List<LatLng>, second: List<LatLng>): Boolean {
        if (first.isEmpty() || second.isEmpty()) return false
        return overlapRatio(first, second) >= MIN_BIDIRECTIONAL_OVERLAP &&
            overlapRatio(second, first) >= MIN_BIDIRECTIONAL_OVERLAP
    }

    private fun overlapRatio(source: List<LatLng>, target: List<LatLng>): Double {
        val targetIndex = SegmentIndex(target)
        val matched = source.count { point -> targetIndex.isWithinRoute(point) }
        return matched.toDouble() / source.size.toDouble()
    }

    /** 비교 화면은 20m 표본·40m 반경을 쓰고 기존 지도 군집은 기존 간격을 유지한다. */
    internal class SegmentIndex(
        private val points: List<LatLng>,
        private val radiusMeters: Double = CORRIDOR_RADIUS_METERS,
        sampleSpacingMeters: Double = SAMPLE_SPACING_METERS
    ) {
        private val gridMeters = radiusMeters + sampleSpacingMeters
        private val buckets = mutableMapOf<GridKey, MutableList<Int>>()

        init {
            points.forEachIndexed { index, point ->
                buckets.getOrPut(gridKey(point, gridMeters)) { mutableListOf() } += index
            }
        }

        private inline fun anyNearby(point: LatLng, matches: (Int) -> Boolean): Boolean {
            val key = gridKey(point, gridMeters)
            for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
                for (index in buckets[GridKey(key.x + dx, key.y + dy, key.z + dz)].orEmpty()) {
                    if (matches(index)) return true
                }
            }
            return false
        }

        fun isNearSample(point: LatLng): Boolean =
            anyNearby(point) { distanceMeters(point, points[it]) <= radiusMeters }

        fun isWithinRoute(point: LatLng): Boolean {
            if (points.size == 1) return distanceMeters(point, points.first()) <= radiusMeters
            return anyNearby(point) { i ->
                (i > 0 && pointToSegmentDistanceMeters(point, points[i - 1], points[i]) <= radiusMeters) ||
                    (i < points.lastIndex && pointToSegmentDistanceMeters(point, points[i], points[i + 1]) <= radiusMeters)
            }
        }
    }

    internal fun sampleRoute(points: List<LatLng>, spacingMeters: Double = SAMPLE_SPACING_METERS): List<LatLng> {
        val sampled = mutableListOf(points.first())
        var distanceSinceSample = 0.0
        for (index in 0 until points.lastIndex) {
            var segmentStart = points[index]
            val segmentEnd = points[index + 1]
            var remaining = distanceMeters(segmentStart, segmentEnd)
            if (remaining <= 0.01) continue

            while (distanceSinceSample + remaining >= spacingMeters) {
                val needed = spacingMeters - distanceSinceSample
                val ratio = (needed / remaining).coerceIn(0.0, 1.0)
                val next = interpolate(segmentStart, segmentEnd, ratio)
                sampled += next
                segmentStart = next
                remaining -= needed
                distanceSinceSample = 0.0
            }
            distanceSinceSample += remaining
        }
        if (distanceMeters(sampled.last(), points.last()) > 0.1) sampled += points.last()
        return sampled
    }

    private fun pointToSegmentDistanceMeters(point: LatLng, start: LatLng, end: LatLng): Double {
        val latitudeScale = 111_320.0
        val longitudeScale = latitudeScale * cos(Math.toRadians(point.latitude)).coerceAtLeast(0.01)
        val startX = longitudeDelta(point, start) * longitudeScale
        val startY = (start.latitude - point.latitude) * latitudeScale
        val endX = longitudeDelta(point, end) * longitudeScale
        val endY = (end.latitude - point.latitude) * latitudeScale
        val dx = endX - startX
        val dy = endY - startY
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared <= 0.0001) return sqrt(startX * startX + startY * startY)
        val projection = (-(startX * dx + startY * dy) / lengthSquared).coerceIn(0.0, 1.0)
        val nearestX = startX + projection * dx
        val nearestY = startY + projection * dy
        return sqrt(nearestX * nearestX + nearestY * nearestY)
    }

    private fun gridKey(position: LatLng, gridMeters: Double): GridKey {
        val latitude = Math.toRadians(position.latitude)
        val longitude = Math.toRadians(position.longitude)
        val radiusAtLatitude = EARTH_RADIUS_METERS * cos(latitude)
        return GridKey(
            floor(radiusAtLatitude * cos(longitude) / gridMeters).toInt(),
            floor(radiusAtLatitude * sin(longitude) / gridMeters).toInt(),
            floor(EARTH_RADIUS_METERS * sin(latitude) / gridMeters).toInt()
        )
    }

    private fun longitudeDelta(start: LatLng, end: LatLng): Double =
        Math.IEEEremainder(end.longitude - start.longitude, 360.0)

    internal fun interpolate(start: LatLng, end: LatLng, ratio: Double): LatLng = LatLng(
        start.latitude + (end.latitude - start.latitude) * ratio,
        start.longitude + longitudeDelta(start, end) * ratio
    )

    internal fun distanceMeters(first: LatLng, second: LatLng): Double {
        val lat1 = Math.toRadians(first.latitude)
        val lat2 = Math.toRadians(second.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(second.longitude - first.longitude)
        val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
        return EARTH_RADIUS_METERS * 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    private fun isValidPosition(point: LatLng): Boolean =
        point.latitude.isFinite() && point.longitude.isFinite() &&
            point.latitude in -90.0..90.0 && point.longitude in -180.0..180.0

    private data class PreparedRoute(val record: HistoryItem, val samples: List<LatLng>)
    private data class GridKey(val x: Int, val y: Int, val z: Int)
}
