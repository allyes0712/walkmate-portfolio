package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.territory.TerritoryRasterGradient
import com.example.chatagent.platform.map.territory.historyPointMarkerImageId
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.PropertyFactory.fillAntialias
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.android.style.layers.PropertyFactory.rasterOpacity
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.ImageSource
import org.maplibre.geojson.FeatureCollection

/** Immutable snapshot of the sources, marker assets and visibility used for one style update. */
internal data class RoadMapLayerContent(
    val rasterGradient: TerritoryRasterGradient?,
    val territoryFeatures: FeatureCollection,
    val roadSegmentFeatures: FeatureCollection,
    val selectedRouteFeatures: FeatureCollection,
    val historyPointFeatures: FeatureCollection,
    val routeMemoFeatures: FeatureCollection,
    val routeCoordinateFeatures: FeatureCollection,
    val nearFeatures: FeatureCollection,
    val farFeatures: FeatureCollection,
    val wideFeatures: FeatureCollection,
    val currentLocationFeatures: FeatureCollection,
    val historyPoints: List<MapLibreHistoryPoint>,
    val selectedPointIds: Set<String>,
    val pawBitmap: Bitmap,
    val routeMarkerColor: Int,
    val routeMarkerContentColor: Int,
    val markerBitmap: Bitmap?,
    val shadowBitmap: Bitmap?,
    val displayDensity: Float,
    val showRoads: Boolean,
    val showTerritory: Boolean,
    val showMarkers: Boolean,
    val showClusters: Boolean
)

/** Reconciles sources first, then terrain, routes, clusters, pins and the current-location dot. */
internal fun installOrUpdateRoadLayers(
    style: Style,
    content: RoadMapLayerContent,
    markerTypeface: Typeface
) {
    registerRoadMarkerImages(style, content, markerTypeface)
    updateRoadSources(style, content)
    updateRoadTerritoryLayers(style, content)
    updateRoadRouteLayers(style, content.showRoads)
    updateRoadMarkerLayers(style, content, markerTypeface)
    updateRouteCoordinateLayer(style, content.routeCoordinateFeatures, content.routeMarkerColor, content.routeMarkerContentColor)
    updateRouteMemoLayer(style, content.routeMemoFeatures, content.displayDensity, content.pawBitmap, content.routeMarkerColor, Color.WHITE, ROAD_HISTORY_POINT_LAYER_ID)
}

private fun registerRoadMarkerImages(style: Style, content: RoadMapLayerContent, markerTypeface: Typeface) = with(content) {
    // Use the same point marker bitmap as the territory view.
    markerBitmap?.let { baseMarker ->
        historyPoints.distinctBy {
            val isSelected = it.id in selectedPointIds
            historyPointMarkerImageId(it.colors, it.count, isSelected)
        }.forEach { point ->
            val isSelected = point.id in selectedPointIds
            val imageId = historyPointMarkerImageId(point.colors, point.count, isSelected)
            if (style.getImage(imageId) == null) {
                style.addImage(
                    imageId,
                    createHistoryPointMarkerBitmap(
                        base = baseMarker,
                        pointColors = point.colors,
                        count = point.count,
                        displayDensity = displayDensity,
                        isSelected = isSelected,
                        markerTypeface = markerTypeface
                    )
                )
            }
        }
    }
}

private fun updateRoadSources(style: Style, content: RoadMapLayerContent) = with(content) {
    // 2. 소스 업데이트 (영역, 도로 세그먼트, 선택된 경로, 포인트 마커 소스)
    if (showTerritory) {
        if (rasterGradient != null) {
            val rasterSource = style.getSourceAs<ImageSource>(ROAD_TERRITORY_RASTER_SOURCE_ID)
            if (rasterSource == null) {
                style.addSource(ImageSource(ROAD_TERRITORY_RASTER_SOURCE_ID, rasterGradient.coordinates, rasterGradient.bitmap))
            } else {
                rasterSource.setCoordinates(rasterGradient.coordinates)
                rasterSource.setImage(rasterGradient.bitmap)
            }
        }
        upsertMapGeoJson(style, ROAD_TERRITORY_SOURCE_ID, territoryFeatures)
    }
    upsertMapGeoJson(style, ROAD_SEGMENTS_SOURCE_ID, roadSegmentFeatures)
    upsertMapGeoJson(style, ROAD_SELECTED_ROUTES_SOURCE_ID, selectedRouteFeatures)
    upsertMapGeoJson(style, ROAD_HISTORY_POINT_SOURCE_ID, historyPointFeatures)
    upsertMapGeoJson(style, ROAD_NEAR_SOURCE_ID, nearFeatures)
    upsertMapGeoJson(style, ROAD_FAR_SOURCE_ID, farFeatures)
    upsertMapGeoJson(style, ROAD_WIDE_SOURCE_ID, wideFeatures)
    upsertMapGeoJson(style, ROAD_CURRENT_LOCATION_SOURCE_ID, currentLocationFeatures)
}

private fun updateRoadTerritoryLayers(style: Style, content: RoadMapLayerContent) = with(content) {
    if (showTerritory) {
        if (rasterGradient != null) {
            // 래스터 비트맵이 있을 때: 부드러운 수채화 블러 그래디언트 렌더링 (영역 뷰와 100% 동일)
            style.getLayer(ROAD_TERRITORY_LAYER_ID)?.let(style::removeLayer)
            if (style.getLayer(ROAD_TERRITORY_RASTER_LAYER_ID) == null) {
                style.addRoadTerritoryLayer(
                    RasterLayer(ROAD_TERRITORY_RASTER_LAYER_ID, ROAD_TERRITORY_RASTER_SOURCE_ID)
                        .withProperties(rasterOpacity(0.82f))
                )
            }
        } else {
            // 래스터 비트맵이 없을 때: 벡터 FillLayer fallback
            style.getLayer(ROAD_TERRITORY_RASTER_LAYER_ID)?.let(style::removeLayer)
            if (style.getLayer(ROAD_TERRITORY_LAYER_ID) == null) {
                style.addRoadTerritoryLayer(
                    FillLayer(ROAD_TERRITORY_LAYER_ID, ROAD_TERRITORY_SOURCE_ID)
                        .withFilter(Expression.eq(Expression.get("painted"), Expression.literal(true)))
                        .withProperties(
                            fillColor(Expression.toColor(Expression.get("fillColor"))),
                            fillOpacity(0.42f),
                            fillAntialias(true),
                            fillOutlineColor(Color.TRANSPARENT)
                        )
                )
            }
        }
    } else {
        style.getLayer(ROAD_TERRITORY_RASTER_LAYER_ID)?.let(style::removeLayer)
        style.getLayer(ROAD_TERRITORY_LAYER_ID)?.let(style::removeLayer)
    }
}

// 마커 아래에 안전하게 레이어를 삽입하기 위한 기준 레이어 탐색
internal fun Style.addBelowRoadMarkers(layer: Layer) {
    val belowLayer = this.getLayer(ROAD_WIDE_LAYER_ID)
        ?: this.getLayer(ROAD_HISTORY_POINT_LAYER_ID)
        ?: this.getLayer(ROAD_CURRENT_LOCATION_LAYER_ID)
    if (belowLayer != null) {
        this.addLayerBelow(layer, belowLayer.id)
    } else {
        this.addLayer(layer)
    }
}

// 3. 영역(Territory) 레이어는 항상 도로망/경로/마커들의 맨 아래에 안전하게 삽입
private fun Style.addRoadTerritoryLayer(layer: Layer) {
    val bottomAboveLayer = this.getLayer(ROAD_CASING_LAYER_ID)
        ?: this.getLayer(ROAD_HIGHLIGHT_SHADOW_LAYER_ID)
        ?: this.getLayer(ROAD_SELECTED_ROUTE_SHADOW_LAYER_ID)
        ?: this.getLayer(ROAD_WIDE_LAYER_ID)
        ?: this.getLayer(ROAD_HISTORY_POINT_LAYER_ID)
        ?: this.getLayer(ROAD_CURRENT_LOCATION_LAYER_ID)
    if (bottomAboveLayer != null) {
        this.addLayerBelow(layer, bottomAboveLayer.id)
    } else {
        this.addLayer(layer)
    }
}
