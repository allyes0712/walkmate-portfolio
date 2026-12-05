package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.PointF
import com.example.chatagent.platform.map.route.RoutePositionHitTester
import com.example.chatagent.platform.map.route.RouteScreenPoint
import com.google.android.gms.maps.model.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.geojson.Feature

/** Point markers take priority over selecting a coordinate on an overlapping route. */
internal fun handleHistoryPointTap(
    map: MapLibreMap,
    screenPoint: PointF,
    layerId: String,
    onPointClick: (String) -> Unit
): Boolean {
    val pointId = map.queryRenderedFeatures(screenPoint, layerId)
        .firstOrNull()?.getStringProperty("pointId") ?: return false
    onPointClick(pointId)
    return true
}

/** Shared by both map modes and taps intercepted by a 3D object. */
internal fun handleRouteAnnotationTap(
    map: MapLibreMap,
    screenPoint: PointF,
    features: List<Feature>,
    preferredRecordId: String?,
    displayDensity: Float,
    onPositionClick: ((String, LatLng) -> Unit)?,
    onMemoClick: ((String, String) -> Unit)?
): Boolean {
    if (onMemoClick != null) {
        val memo = renderedFootprint(map, screenPoint, ROUTE_MEMO_LAYER_ID, SAVED_FOOTPRINT_PREFIX)
        if (memo != null) {
            if (expandFootprintCluster(map, memo)) return true
            onMemoClick(memo.getStringProperty("recordId"), memo.getStringProperty("memoId"))
            return true
        }
    }
    if (onPositionClick == null) return false
    val hit = RoutePositionHitTester.find(features,
        RouteScreenPoint(screenPoint.x.toDouble(), screenPoint.y.toDouble()),
        28.0 * displayDensity, preferredRecordId
    ) { position ->
        map.projection.toScreenLocation(org.maplibre.android.geometry.LatLng(position.latitude, position.longitude))
            .let { RouteScreenPoint(it.x.toDouble(), it.y.toDouble()) }
    } ?: return false
    onPositionClick(hit.recordId, hit.position)
    return true
}
