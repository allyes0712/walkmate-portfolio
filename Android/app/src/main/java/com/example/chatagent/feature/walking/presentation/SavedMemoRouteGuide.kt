package com.example.chatagent.feature.walking.presentation

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.stay.SavedRouteMemo
import com.google.android.gms.maps.model.LatLng
import kotlin.math.cos
import kotlin.math.hypot

/** A section of one recorded walk, from the point nearest the walker to the memo. */
internal data class SavedRouteGuide(
    val recordId: String,
    val points: List<LatLng>,
    val distanceToRouteMeters: Double
)

internal fun chooseSavedMemoRouteGuide(
    records: List<HistoryItem>,
    entries: List<SavedRouteMemo>,
    currentPosition: LatLng,
    maxDistanceToRouteMeters: Double = 100.0
): SavedRouteGuide? {
    val recordsById = records.associateBy { it.id }
    return entries.mapNotNull { entry ->
        recordsById[entry.recordId]?.let { record ->
            savedMemoRouteGuide(record, entry, currentPosition)
        }
    }.filter { it.distanceToRouteMeters <= maxDistanceToRouteMeters }
        .minWithOrNull(compareBy<SavedRouteGuide> { it.distanceToRouteMeters }
            .thenBy { routeLengthMeters(it.points) })
}

/** Select one saved walk that passes near the tapped coordinate and the current position. */
internal fun chooseSavedCoordinateRouteGuide(
    records: List<HistoryItem>,
    currentPosition: LatLng,
    destination: LatLng,
    maxDistanceToRouteMeters: Double = 100.0
): SavedRouteGuide? = records.asSequence()
    .mapNotNull { savedCoordinateRouteGuide(it, destination, currentPosition) }
    .filter { it.distanceToRouteMeters <= maxDistanceToRouteMeters }
    .minWithOrNull(compareBy<SavedRouteGuide> { it.distanceToRouteMeters }
        .thenBy { routeLengthMeters(it.points) })

internal fun savedCoordinateRouteGuide(
    record: HistoryItem,
    destinationPosition: LatLng,
    currentPosition: LatLng
): SavedRouteGuide? = buildSavedRouteGuide(record, destinationPosition, currentPosition)

internal fun savedMemoRouteGuide(
    record: HistoryItem,
    entry: SavedRouteMemo,
    currentPosition: LatLng
): SavedRouteGuide? {
    if (record.id != entry.recordId || record.routeMemos.none { it.id == entry.memo.id }) return null
    return buildSavedRouteGuide(record, entry.position, currentPosition)
}

private fun buildSavedRouteGuide(
    record: HistoryItem,
    destinationPosition: LatLng,
    currentPosition: LatLng
): SavedRouteGuide? {
    val points = record.routePoints
    if (points.size < 2 || points.any { !it.latitude.isFinite() || !it.longitude.isFinite() }) return null
    val start = nearestPointOnRoute(points, currentPosition) ?: return null
    val destination = nearestPointOnRoute(points, destinationPosition) ?: return null
    if (destination.distanceMeters > 30.0) return null

    val forward = start.segmentIndex < destination.segmentIndex ||
        (start.segmentIndex == destination.segmentIndex && start.fraction <= destination.fraction)
    val routeSection = if (forward) {
        sectionBetween(points, start, destination)
    } else {
        sectionBetween(points, destination, start).asReversed()
    }
    val result = (routeSection + destinationPosition).distinctConsecutivePoints()
    if (result.size < 2) return null
    return SavedRouteGuide(record.id, result, start.distanceMeters)
}

private data class RouteProjection(
    val segmentIndex: Int,
    val fraction: Double,
    val position: LatLng,
    val distanceMeters: Double
)

private fun nearestPointOnRoute(points: List<LatLng>, target: LatLng): RouteProjection? {
    if (!target.latitude.isFinite() || !target.longitude.isFinite()) return null
    val longitudeMeters = 111_320.0 * cos(Math.toRadians(target.latitude))
    return points.zipWithNext().mapIndexed { index, (a, b) ->
        val ax = (a.longitude - target.longitude) * longitudeMeters
        val ay = (a.latitude - target.latitude) * 111_320.0
        val dx = (b.longitude - a.longitude) * longitudeMeters
        val dy = (b.latitude - a.latitude) * 111_320.0
        val squared = dx * dx + dy * dy
        val fraction = if (squared > 0.0) (-(ax * dx + ay * dy) / squared).coerceIn(0.0, 1.0) else 0.0
        RouteProjection(
            segmentIndex = index,
            fraction = fraction,
            position = LatLng(
                a.latitude + (b.latitude - a.latitude) * fraction,
                a.longitude + (b.longitude - a.longitude) * fraction
            ),
            distanceMeters = hypot(ax + fraction * dx, ay + fraction * dy)
        )
    }.minByOrNull { it.distanceMeters }
}

private fun sectionBetween(
    points: List<LatLng>,
    start: RouteProjection,
    end: RouteProjection
): List<LatLng> = buildList {
    add(start.position)
    for (index in start.segmentIndex + 1..end.segmentIndex) add(points[index])
    add(end.position)
}.distinctConsecutivePoints()

private fun List<LatLng>.distinctConsecutivePoints(): List<LatLng> =
    filterIndexed { index, point -> index == 0 || point != this[index - 1] }

private fun routeLengthMeters(points: List<LatLng>): Double = points.zipWithNext().sumOf { (a, b) ->
    val longitudeMeters = 111_320.0 * cos(Math.toRadians((a.latitude + b.latitude) / 2.0))
    hypot((a.longitude - b.longitude) * longitudeMeters, (a.latitude - b.latitude) * 111_320.0)
}
