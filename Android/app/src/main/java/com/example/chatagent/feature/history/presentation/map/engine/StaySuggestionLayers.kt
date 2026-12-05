package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.ui.graphics.toArgb
import com.example.chatagent.designsystem.theme.mapFootprintColor
import com.example.chatagent.feature.history.domain.stay.StayPlaceGroup
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val SOURCE = "stay-suggestions"
private const val LAYER = "stay-suggestion-footprints"
internal fun updateStaySuggestionLayer(
    style: Style,
    suggestions: List<StayPlaceGroup>,
    paw: Bitmap,
    density: Float,
    color: Int
) {
    val features = FeatureCollection.fromFeatures(suggestions.map { suggestion ->
        Feature.fromGeometry(Point.fromLngLat(suggestion.position.longitude, suggestion.position.latitude)).apply {
            addStringProperty("suggestionId", suggestion.id)
        }
    })
    upsertMapGeoJson(style, SOURCE, features)
    val footprintColor = mapFootprintColor(androidx.compose.ui.graphics.Color(color)).toArgb()
    val imageId = "stay-suggestion-paw-$footprintColor"
    if (style.getImage(imageId) == null) {
        style.addImage(imageId, footprintMarker(density, paw, footprintColor, android.graphics.Color.WHITE))
    }
    if (style.getLayer(LAYER) == null) {
        addBelowMemos(style, SymbolLayer(LAYER, SOURCE))
    }
    style.getLayer(LAYER)?.apply {
        // Individual footprints appear above the shared cluster zoom bands.
        setMinZoom(15.01f)
        setProperties(
            iconImage(imageId), iconAnchor("center"),
            iconSize(Expression.interpolate(
                Expression.linear(), Expression.zoom(),
                Expression.stop(15, 0.55f), Expression.stop(16, 0.65f),
                Expression.stop(18, 0.85f), Expression.stop(20, 1f)
            )),
            iconOpacity(0.38f), iconAllowOverlap(true), iconIgnorePlacement(true)
        )
    }
    updateFootprintClusters(style, STAY_FOOTPRINT_PREFIX, features, imageId,
        density, footprintColor, 0.38f, LAYER)
}

private fun addBelowMemos(style: Style, layer: SymbolLayer) {
    if (style.getLayer(ROUTE_MEMO_LAYER_ID) != null) style.addLayerBelow(layer, ROUTE_MEMO_LAYER_ID)
    else style.addLayer(layer)
}

internal fun handleStaySuggestionTap(
    map: MapLibreMap,
    screenPoint: PointF,
    onClick: (String) -> Unit
): Boolean {
    // Written memories take precedence if their markers overlap a suggestion.
    if (renderedFootprint(map, screenPoint, ROUTE_MEMO_LAYER_ID, SAVED_FOOTPRINT_PREFIX) != null) return false
    val feature = renderedFootprint(map, screenPoint, LAYER, STAY_FOOTPRINT_PREFIX) ?: return false
    if (expandFootprintCluster(map, feature)) return true
    onClick(feature.getStringProperty("suggestionId"))
    return true
}
