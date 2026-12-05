package com.example.chatagent.platform.map.route

import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.google.android.gms.maps.model.LatLng
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Places every plant near its History coordinate without allowing model overlap. */
object RoutePlantLayout {
    // Large grass/bush assets can still hide a flower at a 90 m root spacing.
    // Keep more clearance and expand the search for dense History groups.
    const val DEFAULT_PLACEMENT_RADIUS_METERS = 160.0
    const val DEFAULT_MIN_SPACING_METERS = 150.0
    const val MAX_PLACEMENT_RADIUS_METERS = 480.0

    private const val EARTH_RADIUS_METERS = 6_371_000.0
    private const val CANDIDATE_COUNT = 48
    private const val GOLDEN_ANGLE_RADIANS = 2.399963229728653

    /**
     * Keeps a point at its real coordinate when possible. If that coordinate
     * collides with an earlier object, deterministic pseudo-random candidates
     * are searched starting inside [placementRadiusMeters], then up to
     * [MAX_PLACEMENT_RADIUS_METERS] if necessary. The stable ID seed prevents
     * objects from jumping between recompositions or app launches.
     */
    fun build(
        pointMarkers: List<MapLibreHistoryPoint>,
        placementRadiusMeters: Double = DEFAULT_PLACEMENT_RADIUS_METERS,
        minSpacingMeters: Double = DEFAULT_MIN_SPACING_METERS
    ): List<MapLibreHistoryPoint> {
        if (pointMarkers.size < 2) return pointMarkers

        val placedPositions = mutableListOf<LatLng>()
        val positionsById = mutableMapOf<String, LatLng>()
        // Preserve the small flower's real coordinate first. A large grass or
        // bush can otherwise hide it even when their roots are 90 m apart.
        val placementOrder = pointMarkers.sortedWith(
            compareByDescending<MapLibreHistoryPoint> { it.hasPhotoColor }
                .thenBy { it.id }
        )
        placementOrder.forEach { point ->
            val original = point.position
            val position = if (isAvailable(original, placedPositions, minSpacingMeters)) {
                original
            } else {
                findAvailablePosition(
                    point = point,
                    occupied = placedPositions,
                    placementRadiusMeters = placementRadiusMeters,
                    minSpacingMeters = minSpacingMeters
                )
            }
            placedPositions += position
            positionsById[point.id] = position
        }
        return pointMarkers.map { point ->
            point.copy(position = positionsById[point.id] ?: point.position)
        }
    }

    /** Moves only the selected walk's plant onto its route, leaving every other plant stable. */
    fun placeSelectedOnRoute(
        plants: List<MapLibreHistoryPoint>,
        selectedRecordId: String?,
        routePoints: List<LatLng>,
        candidateAllowed: (LatLng) -> Boolean = { true },
        candidateClearance: ((LatLng) -> Double)? = null,
        minCandidateClearance: Double = 0.0
    ): List<MapLibreHistoryPoint> {
        val selectedIndex = plants.indexOfFirst { it.id == selectedRecordId }
        if (selectedIndex < 0) return plants
        val validRoute = routePoints.filter { point ->
            point.latitude.isFinite() && point.longitude.isFinite() &&
                point.latitude in -90.0..90.0 && point.longitude in -180.0..180.0
        }
        if (validRoute.size < 2) return plants

        val midpoint = LocationCaptureHelper.calculateRouteMidpoint(validRoute) ?: return plants
        val occupied = plants.indices.filter { it != selectedIndex }.map { plants[it].position }
        val candidates = (listOf(midpoint) + validRoute)
            .distinct()
            .sortedBy { distanceMeters(it, midpoint) }
        val visibleCandidates = candidates.filter(candidateAllowed).ifEmpty { candidates }
        val chosen = if (candidateClearance == null) {
            visibleCandidates.firstOrNull { isAvailable(it, occupied, DEFAULT_MIN_SPACING_METERS) }
                ?: visibleCandidates.maxWithOrNull(
                    compareBy<LatLng> { candidate ->
                        occupied.minOfOrNull { distanceMeters(candidate, it) } ?: Double.MAX_VALUE
                    }.thenBy { candidate -> -distanceMeters(candidate, midpoint) }
                )
                ?: midpoint
        } else {
            visibleCandidates.firstOrNull { candidate ->
                isAvailable(candidate, occupied, DEFAULT_MIN_SPACING_METERS) &&
                    candidateClearance(candidate) >= minCandidateClearance
            } ?: visibleCandidates.maxWithOrNull(
                compareBy<LatLng> { candidate -> candidateClearance(candidate) }
                    .thenBy { candidate ->
                        occupied.minOfOrNull { distanceMeters(candidate, it) } ?: Double.MAX_VALUE
                    }
                    .thenBy { candidate -> -distanceMeters(candidate, midpoint) }
            ) ?: midpoint
        }
        return plants.toMutableList().apply {
            this[selectedIndex] = plants[selectedIndex].copy(position = chosen)
        }
    }

    private fun findAvailablePosition(
        point: MapLibreHistoryPoint,
        occupied: List<LatLng>,
        placementRadiusMeters: Double,
        minSpacingMeters: Double
    ): LatLng {
        val radius = placementRadiusMeters.coerceAtLeast(0.0)
        if (radius == 0.0) return point.position

        val seedAngle = stableUnit(point.id, 0) * 2.0 * PI
        var searchRadius = radius
        val maxRadius = maxOf(radius, MAX_PLACEMENT_RADIUS_METERS)
        var bestCandidate: LatLng? = null
        var bestClearance = Double.NEGATIVE_INFINITY
        while (searchRadius <= maxRadius + 0.01) {
            val candidates = (1..CANDIDATE_COUNT).map { index ->
                // sqrt distributes candidates evenly by area instead of
                // crowding them around the center of the placement circle.
                val distance = searchRadius * sqrt(index.toDouble() / CANDIDATE_COUNT)
                val jitter = (stableUnit(point.id, index) - 0.5) * 0.35
                val angle = seedAngle + index * GOLDEN_ANGLE_RADIANS + jitter
                offsetMeters(point.position, distance, angle)
            }
            candidates.firstOrNull { candidate ->
                isAvailable(candidate, occupied, minSpacingMeters)
            }?.let { return it }
            candidates.forEach { candidate ->
                val clearance = occupied.minOfOrNull { distanceMeters(candidate, it) }
                    ?: Double.MAX_VALUE
                if (clearance > bestClearance) {
                    bestClearance = clearance
                    bestCandidate = candidate
                }
            }
            if (searchRadius >= maxRadius) break
            searchRadius = minOf(searchRadius * 1.5, maxRadius)
        }
        return bestCandidate ?: point.position
    }

    private fun isAvailable(
        candidate: LatLng,
        occupied: List<LatLng>,
        minSpacingMeters: Double
    ): Boolean = occupied.none { distanceMeters(candidate, it) < minSpacingMeters }

    private fun stableUnit(id: String, salt: Int): Double {
        var value = id.hashCode().toLong() xor (salt.toLong() * -7046029254386353131L)
        value = value xor (value ushr 33)
        value *= -49064778989728563L
        value = value xor (value ushr 33)
        return (value and Long.MAX_VALUE).toDouble() / Long.MAX_VALUE.toDouble()
    }

    private fun offsetMeters(origin: LatLng, distance: Double, bearing: Double): LatLng {
        val angularDistance = distance / EARTH_RADIUS_METERS
        val latitude = Math.toRadians(origin.latitude)
        val longitude = Math.toRadians(origin.longitude)
        val targetLatitude = kotlin.math.asin(
            sin(latitude) * cos(angularDistance) +
                cos(latitude) * sin(angularDistance) * cos(bearing)
        )
        val targetLongitude = longitude + atan2(
            sin(bearing) * sin(angularDistance) * cos(latitude),
            cos(angularDistance) - sin(latitude) * sin(targetLatitude)
        )
        return LatLng(Math.toDegrees(targetLatitude), Math.toDegrees(targetLongitude))
    }

    internal fun distanceMeters(first: LatLng, second: LatLng): Double {
        val firstLatitude = Math.toRadians(first.latitude)
        val secondLatitude = Math.toRadians(second.latitude)
        val latitudeDelta = secondLatitude - firstLatitude
        val longitudeDelta = Math.toRadians(second.longitude - first.longitude)
        val a = sin(latitudeDelta / 2.0) * sin(latitudeDelta / 2.0) +
            cos(firstLatitude) * cos(secondLatitude) *
            sin(longitudeDelta / 2.0) * sin(longitudeDelta / 2.0)
        return 2.0 * EARTH_RADIUS_METERS * atan2(sqrt(a), sqrt(1.0 - a))
    }
}
