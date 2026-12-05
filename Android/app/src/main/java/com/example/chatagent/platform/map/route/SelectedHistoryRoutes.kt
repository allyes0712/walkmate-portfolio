package com.example.chatagent.platform.map.route

import com.example.chatagent.platform.map.route.MapLibreRoadSegment
import com.example.chatagent.platform.map.route.MapLibreRoadSegments
import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.platform.map.route.SelectedHistoryRoutes

import com.google.android.gms.maps.model.LatLng
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// TEST: Selected saved History routes for the MapLibre prototype.
data class SelectedHistoryRoute(
    val id: String,
    val points: List<LatLng>,
    val color: Int,
    val memos: List<com.example.chatagent.feature.history.domain.RouteMemo> = emptyList(),
    // 비교 색상선의 경계는 산책 출발·도착 지점이 아니다.
    val showEndpoints: Boolean = true
)

// TEST: MapLibre road-only view uses the same density segments as the Google view.
data class MapLibreRoadSegment(
    val id: String,
    val points: List<LatLng>,
    val color: Int,
    val lineWidth: Float,
    val selected: Boolean
)

object SelectedHistoryRoutes {
    fun toGeoJson(routes: List<SelectedHistoryRoute>): FeatureCollection =
        FeatureCollection.fromFeatures(routes.flatMap { route ->
            val validPoints = route.points.filter {
                it.latitude.isFinite() && it.longitude.isFinite() &&
                    it.latitude in -85.0..85.0 && it.longitude in -180.0..180.0
            }
            when {
                validPoints.size >= 2 -> {
                    val displayPoints = RoutePathSmoother.smoothForDisplay(validPoints)
                    val coordinates = displayPoints.map { Point.fromLngLat(it.longitude, it.latitude) }
                    buildList {
                        add(Feature.fromGeometry(LineString.fromLngLats(coordinates)).apply { addStringProperty("kind", "route") })
                        if (route.showEndpoints) {
                            add(Feature.fromGeometry(coordinates.first()).apply { addStringProperty("kind", "start") })
                            add(Feature.fromGeometry(coordinates.last()).apply { addStringProperty("kind", "end") })
                        }
                    }.onEach {
                        it.addStringProperty("recordId", route.id)
                        it.addStringProperty("routeColor", String.format("#%06X", route.color and 0xFFFFFF))
                    }
                }
                validPoints.size == 1 && route.showEndpoints -> {
                    val pt = Point.fromLngLat(validPoints[0].longitude, validPoints[0].latitude)
                    listOf(
                        Feature.fromGeometry(pt).apply {
                            addStringProperty("kind", "start")
                            addStringProperty("recordId", route.id)
                            addStringProperty("routeColor", String.format("#%06X", route.color and 0xFFFFFF))
                        }
                    )
                }
                else -> emptyList()
            }
        })
}

object MapLibreRoadSegments {
    fun toGeoJson(segments: List<MapLibreRoadSegment>): FeatureCollection =
        FeatureCollection.fromFeatures(segments.mapNotNull { segment ->
            if (segment.points.size < 2 || segment.points.any { !it.latitude.isFinite() || !it.longitude.isFinite() }) null
            else Feature.fromGeometry(LineString.fromLngLats(RoutePathSmoother.smoothForDisplay(segment.points).map { Point.fromLngLat(it.longitude, it.latitude) })).apply {
                addStringProperty("segmentId", segment.id)
                addStringProperty("segmentColor", String.format("#%06X", segment.color and 0xFFFFFF))
                addNumberProperty("lineWidth", segment.lineWidth.toDouble())
                addBooleanProperty("selected", segment.selected)
            }
        })
}
