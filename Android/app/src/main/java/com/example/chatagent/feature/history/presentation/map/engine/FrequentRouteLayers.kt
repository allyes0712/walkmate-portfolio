package com.example.chatagent.feature.history.presentation.map.engine

import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.geojson.FeatureCollection

/** Frequency colors are a display overlay, independent of route selection and photo colors. */
internal fun updateFrequentRouteLayer(style: Style, features: FeatureCollection) {
    val sourceId = "frequent-route-segments"
    val layerId = "frequent-route-colors"
    upsertMapGeoJson(style, sourceId, features)
    if (style.getLayer(layerId) == null) {
        style.addLayerBelow(LineLayer(layerId, sourceId).withProperties(
            lineColor(Expression.toColor(Expression.get("color"))),
            lineWidth(Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(10, 1.5f), Expression.stop(13, 2.5f),
                Expression.stop(17, 5f), Expression.stop(20, 7f))),
            lineOpacity(1f), lineCap("round"), lineJoin("round")
        ), style.getLayer("selected-route-shadow")?.id ?: HISTORY_POINT_LAYER_ID)
    }
}
