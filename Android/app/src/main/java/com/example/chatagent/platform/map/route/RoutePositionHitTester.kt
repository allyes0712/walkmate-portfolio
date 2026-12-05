package com.example.chatagent.platform.map.route

import com.google.android.gms.maps.model.LatLng
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString

data class RoutePositionHit(val recordId: String, val position: LatLng)

/** Uses the rendered line geometry, so the selected coordinate follows the visible curve. */
object RoutePositionHitTester {
    fun find(
        features: List<Feature>,
        tap: RouteScreenPoint,
        radius: Double,
        preferredRecordId: String?,
        project: (LatLng) -> RouteScreenPoint
    ): RoutePositionHit? {
        val hits = features.mapNotNull { feature ->
            if (!feature.hasProperty("recordId")) return@mapNotNull null
            val id = feature.getStringProperty("recordId")
            if (id == "realtime_walk") return@mapNotNull null
            val line = feature.geometry() as? LineString ?: return@mapNotNull null
            val coordinates = line.coordinates()
            val snap = RouteTapSnapper.snap(
                coordinates.map { project(LatLng(it.latitude(), it.longitude())) }, tap, radius
            ) ?: return@mapNotNull null
            val a = coordinates[snap.segmentIndex]
            val b = coordinates[snap.segmentIndex + 1]
            val position = LatLng(a.latitude() + (b.latitude() - a.latitude()) * snap.fraction,
                a.longitude() + (b.longitude() - a.longitude()) * snap.fraction)
            RoutePositionHit(id, position) to snap.distancePixels
        }
        return hits.minWithOrNull(compareBy<Pair<RoutePositionHit, Double>> {
            if (it.first.recordId == preferredRecordId) 0 else 1
        }.thenBy { it.second })?.first
    }
}
