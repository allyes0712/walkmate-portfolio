package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.util.Log
import com.example.chatagent.platform.map.engine.MapLayerResolver
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.example.chatagent.platform.map.territory.TerritoryRasterGradient
import com.example.chatagent.platform.map.territory.historyPointMarkerImageId
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.fillAntialias
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.fillOutlineColor
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.rasterOpacity
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.sources.ImageSource
import org.maplibre.geojson.FeatureCollection

/** Layer inputs exclude callbacks and camera state, so rendering depends only on map content. */
internal data class TerritoryMapLayerContent(
    val features: FeatureCollection,
    val historyPointFeatures: FeatureCollection,
    val currentLocationFeatures: FeatureCollection,
    val rasterGradient: TerritoryRasterGradient?,
    val historyPoints: List<MapLibreHistoryPoint>,
    val selectedPointIds: Set<String>,
    val nearFeatures: FeatureCollection,
    val farFeatures: FeatureCollection,
    val routeFeatures: FeatureCollection,
    val routeMemoFeatures: FeatureCollection,
    val routeCoordinateFeatures: FeatureCollection,
    val roadSegmentFeatures: FeatureCollection,
    val realtimeRouteFeatures: FeatureCollection,
    val routeOnly: Boolean,
    val wideFeatures: FeatureCollection,
    val displayDensity: Float,
    val pawBitmap: Bitmap,
    val routeMarkerColor: Int,
    val routeMarkerContentColor: Int,
    val markerBitmap: Bitmap?
)

/** Source updates precede the stable terrain → marker → route layer insertion sequence. */
internal fun installOrUpdateMapLayers(
    style: Style,
    content: TerritoryMapLayerContent,
    debugCells: Boolean,
    markerTypeface: Typeface
) {
    updateTerritorySources(style, content, markerTypeface)
    updateTerritoryFillLayers(style, content, debugCells)
    installTerritoryPointLayers(style, content.rasterGradient != null, content.displayDensity, content.routeMarkerColor)
    installTerritoryRouteLayers(style, content.routeOnly)
    updateRouteCoordinateLayer(style, content.routeCoordinateFeatures, content.routeMarkerColor, content.routeMarkerContentColor)
    updateRouteMemoLayer(style, content.routeMemoFeatures, content.displayDensity, content.pawBitmap, content.routeMarkerColor, Color.WHITE, HISTORY_POINT_LAYER_ID)
}

private fun updateTerritorySources(style: Style, content: TerritoryMapLayerContent, markerTypeface: Typeface) {
    val raster = content.rasterGradient
    if (raster != null) {
        val rasterSource = style.getSourceAs<ImageSource>(TERRITORY_RASTER_SOURCE_ID)
        if (rasterSource == null) {
            style.addSource(ImageSource(TERRITORY_RASTER_SOURCE_ID, raster.coordinates, raster.bitmap))
        } else {
            rasterSource.setCoordinates(raster.coordinates)
            rasterSource.setImage(raster.bitmap)
        }
    }
    // Shared History point asset prototype
    content.markerBitmap?.let { baseMarker ->
        content.historyPoints.distinctBy {
            val isSelected = it.id in content.selectedPointIds
            historyPointMarkerImageId(it.colors, it.count, isSelected)
        }.forEach { point ->
            val isSelected = point.id in content.selectedPointIds
            val imageId = historyPointMarkerImageId(point.colors, point.count, isSelected)
            if (style.getImage(imageId) == null) {
                style.addImage(
                    imageId,
                    createHistoryPointMarkerBitmap(baseMarker, point.colors, point.count, content.displayDensity, isSelected, markerTypeface)
                )
            }
        }
    }
    upsertMapGeoJson(style, TERRITORY_SOURCE_ID, content.features)
    upsertMapGeoJson(style, HISTORY_POINT_SOURCE_ID, content.historyPointFeatures)
    upsertMapGeoJson(style, NEAR_SOURCE_ID, content.nearFeatures)
    upsertMapGeoJson(style, FAR_SOURCE_ID, content.farFeatures)
    upsertMapGeoJson(style, WIDE_SOURCE_ID, content.wideFeatures)
    upsertMapGeoJson(style, "selected-history-routes", content.routeFeatures)
    upsertMapGeoJson(style, "history-road-segments", content.roadSegmentFeatures)
    upsertMapGeoJson(style, "realtime-history-routes", content.realtimeRouteFeatures)
    Log.d("MapLibreTerritory", "Selected route features=${content.routeFeatures.features().orEmpty().size}")
    Log.d("MapLibreTerritory", "Realtime route features=${content.realtimeRouteFeatures.features().orEmpty().size}")
    Log.d("MapLibreTerritory", "Road segment features=${content.roadSegmentFeatures.features().orEmpty().size}")
    upsertMapGeoJson(style, CURRENT_LOCATION_SOURCE_ID, content.currentLocationFeatures)
}

private fun updateTerritoryFillLayers(style: Style, content: TerritoryMapLayerContent, debugCells: Boolean) {
    val raster = content.rasterGradient
    // Switching between road-only and the basic territory view reuses the same
    // MapView/style. Reconcile the mutually exclusive layers so an empty FillLayer
    // from road-only mode can never block restoration of the gradient bitmap.
    when {
        content.routeOnly -> {
            style.getLayer(TERRITORY_RASTER_LAYER_ID)?.let(style::removeLayer)
            style.getLayer(TERRITORY_LAYER_ID)?.let(style::removeLayer)
            style.getLayer(DEBUG_BOUNDARY_LAYER_ID)?.let(style::removeLayer)
        }
        raster != null -> style.getLayer(TERRITORY_LAYER_ID)?.let(style::removeLayer)
        else -> style.getLayer(TERRITORY_RASTER_LAYER_ID)?.let(style::removeLayer)
    }
    val needsTerritoryLayer = !content.routeOnly &&
        style.getLayer(TERRITORY_RASTER_LAYER_ID) == null &&
        style.getLayer(TERRITORY_LAYER_ID) == null

    if (needsTerritoryLayer) {
        val roadInsertionLayer = MapLayerResolver.findTerritoryInsertionLayer(style)
        val territoryLayer = FillLayer(TERRITORY_LAYER_ID, TERRITORY_SOURCE_ID)
            .withFilter(Expression.eq(Expression.get("painted"), Expression.literal(true)))
            .withProperties(
                fillColor(Expression.toColor(Expression.get("fillColor"))),
                // Alpha overlap blends adjacent expanded cells at their seams.
                fillOpacity(0.42f),
                fillAntialias(true),
                fillOutlineColor(Color.TRANSPARENT)
            )

        if (roadInsertionLayer != null) {
            if (raster != null) {
                style.addLayerBelow(
                    RasterLayer(TERRITORY_RASTER_LAYER_ID, TERRITORY_RASTER_SOURCE_ID)
                        .withProperties(rasterOpacity(0.82f)),
                    roadInsertionLayer
                )
            } else style.addLayerBelow(territoryLayer, roadInsertionLayer)
            Log.i(MAPLIBRE_LOG_TAG, "territory inserted below road layer: $roadInsertionLayer")
        } else {
            val fallbackIndex = style.layers.indexOfFirst { it is LineLayer }
                .let { if (it >= 0) it else 1.coerceAtMost(style.layers.size) }
            if (raster != null) {
                style.addLayerAt(
                    RasterLayer(TERRITORY_RASTER_LAYER_ID, TERRITORY_RASTER_SOURCE_ID)
                        .withProperties(rasterOpacity(0.82f)),
                    fallbackIndex
                )
            } else style.addLayerAt(territoryLayer, fallbackIndex)
            Log.w(MAPLIBRE_LOG_TAG, "road layer not found; territory fallback index=$fallbackIndex")
        }

        if (debugCells) {
            val debugLayer = LineLayer(DEBUG_BOUNDARY_LAYER_ID, TERRITORY_SOURCE_ID).withProperties(
                lineColor(Color.rgb(45, 90, 39)),
                lineWidth(1.2f)
            )
            if (roadInsertionLayer != null) style.addLayerBelow(debugLayer, roadInsertionLayer)
            else style.addLayerAbove(debugLayer, TERRITORY_LAYER_ID)

            Log.d(MAPLIBRE_LOG_TAG, "style layers=${style.layers.joinToString { it.id }}")
            Log.d(MAPLIBRE_LOG_TAG, "territory feature count=${content.features.features()?.size ?: 0}")
            content.features.features().orEmpty().forEach { feature ->
                Log.d(
                    MAPLIBRE_LOG_TAG,
                    "cell=${feature.getStringProperty("cellId")}, painted=${feature.getBooleanProperty("painted")}, " +
                        "center=${feature.getNumberProperty("centerLatitude")},${feature.getNumberProperty("centerLongitude")}"
                )
            }
        }
    }
}
