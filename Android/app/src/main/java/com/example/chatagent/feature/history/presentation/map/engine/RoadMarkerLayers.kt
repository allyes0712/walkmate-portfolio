package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Color
import android.graphics.Typeface
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.geojson.FeatureCollection

internal fun updateRoadMarkerLayers(style: Style, content: RoadMapLayerContent, markerTypeface: Typeface) = with(content) {
    // 4. 거리별 클러스터 원형 마커 (200m / 2km / 5km)
    if (showClusters) {
        installClusterLayers(
            style = style,
            markerTypeface = markerTypeface,
            displayDensity = displayDensity,
            clusterColor = routeMarkerColor,
            featureCollections = listOf(nearFeatures, farFeatures, wideFeatures)
        )
    } else {
        listOf(
            ROAD_WIDE_TEXT_LAYER_ID,
            ROAD_WIDE_LAYER_ID,
            ROAD_FAR_TEXT_LAYER_ID,
            ROAD_FAR_LAYER_ID,
            ROAD_NEAR_TEXT_LAYER_ID,
            ROAD_NEAR_LAYER_ID
        ).forEach { layerId -> style.getLayer(layerId)?.let(style::removeLayer) }
    }

    if (showMarkers) {
        installPointLayers(style)

        // 6. 현재 위치 블루닷
        if (style.getLayer(ROAD_CURRENT_LOCATION_LAYER_ID) == null) {
            style.addLayer(
                CircleLayer(ROAD_CURRENT_LOCATION_LAYER_ID, ROAD_CURRENT_LOCATION_SOURCE_ID).withProperties(
                    circleColor(Color.rgb(66, 133, 244)),
                    circleRadius(7f),
                    circleStrokeColor(Color.WHITE),
                    circleStrokeWidth(3f)
                )
            )
        }
    } else {
        listOf(
            ROAD_HISTORY_POINT_LAYER_ID,
            ROAD_CURRENT_LOCATION_LAYER_ID
        ).forEach { layerId -> style.getLayer(layerId)?.let(style::removeLayer) }
    }
}

private fun installClusterLayers(
    style: Style,
    markerTypeface: Typeface,
    displayDensity: Float,
    clusterColor: Int,
    featureCollections: List<FeatureCollection>
) {
    featureCollections
        .flatMap { it.features().orEmpty() }
        .mapNotNull { it.getNumberProperty("history_count")?.toInt() }
        .distinct()
        .forEach { count ->
            val imageId = "road-cluster-$count"
            style.addImage(
                imageId,
                createRoadClusterBitmap(count, displayDensity, markerTypeface, clusterColor)
            )
        }

    // The count is baked into one bitmap, avoiding a separate text layer whose
    // font/glyph readiness could make the route-view cluster disappear.
    listOf(
        ROAD_WIDE_TEXT_LAYER_ID,
        ROAD_FAR_TEXT_LAYER_ID,
        ROAD_NEAR_TEXT_LAYER_ID
    ).forEach { layerId -> style.getLayer(layerId)?.let(style::removeLayer) }

    if (style.getLayer(ROAD_WIDE_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(ROAD_WIDE_LAYER_ID, ROAD_WIDE_SOURCE_ID).withProperties(
                iconImage(Expression.get("clusterImageId")),
                iconAllowOverlap(true),
                iconIgnorePlacement(true),
                iconAnchor("center")
            ).apply { setMaxZoom(13f) }
        )
    }

    if (style.getLayer(ROAD_FAR_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(ROAD_FAR_LAYER_ID, ROAD_FAR_SOURCE_ID).withProperties(
                iconImage(Expression.get("clusterImageId")),
                iconAllowOverlap(true),
                iconIgnorePlacement(true),
                iconAnchor("center")
            ).apply { setMinZoom(13f); setMaxZoom(14f) }
        )
    }

    if (style.getLayer(ROAD_NEAR_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(ROAD_NEAR_LAYER_ID, ROAD_NEAR_SOURCE_ID).withProperties(
                iconImage(Expression.get("clusterImageId")),
                iconAllowOverlap(true),
                iconIgnorePlacement(true),
                iconAnchor("center")
            ).apply { setMinZoom(14f); setMaxZoom(15.01f) }
        )
    }
}

private fun installPointLayers(style: Style) {
    if (style.getLayer(ROAD_HISTORY_POINT_LAYER_ID) == null) {
        style.addLayer(
            SymbolLayer(ROAD_HISTORY_POINT_LAYER_ID, ROAD_HISTORY_POINT_SOURCE_ID).withProperties(
                iconImage(Expression.get("markerImageId")),
                iconAllowOverlap(true),
                iconIgnorePlacement(true),
                iconAnchor("bottom"),
                iconSize(
                    Expression.interpolate(
                        Expression.linear(), Expression.zoom(),
                        Expression.stop(14.0, Expression.literal(0.75)),
                        Expression.stop(16.0, Expression.literal(0.90)),
                        Expression.stop(18.0, Expression.literal(1.00))
                    )
                )
            ).apply { setMinZoom(14.5f) }
        )
    }
}
