package com.example.chatagent.feature.history.presentation.map.engine

import android.graphics.Color
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconAnchor
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.PropertyFactory.iconOffset
import org.maplibre.android.style.layers.PropertyFactory.iconSize
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer

private val NON_CLUSTER_FEATURE_FILTER = Expression.neq(
    Expression.has("point_count"),
    Expression.literal(true)
)

internal fun installTerritoryPointLayers(style: Style, hasRasterGradient: Boolean, displayDensity: Float, clusterColor: Int) {
    if (hasRasterGradient) {
        style.getLayer(HISTORY_POINT_SHADOW_LAYER_ID)?.let(style::removeLayer)
    }
    if (style.getLayer(HISTORY_POINT_LAYER_ID) == null) {
        if (!hasRasterGradient) {
            style.addLayer(
                SymbolLayer(HISTORY_POINT_SHADOW_LAYER_ID, HISTORY_POINT_SOURCE_ID).withProperties(
                    iconImage(HISTORY_POINT_SHADOW_IMAGE_ID),
                    iconSize(0.036f * displayDensity),
                    iconOffset(arrayOf(0f, 15f)),
                    iconAllowOverlap(true)
                ).withFilter(NON_CLUSTER_FEATURE_FILTER).apply { setMinZoom(15f) }
            )
        }
        style.addLayer(
            SymbolLayer(HISTORY_POINT_LAYER_ID, HISTORY_POINT_SOURCE_ID).withProperties(
                iconImage(Expression.get("markerImageId")),
                iconSize(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(8, 0.5f),
                        Expression.stop(12, 0.65f),
                        Expression.stop(15, 0.8f),
                        Expression.stop(18, 1f)
                    )
                ),
                iconAnchor("bottom"),
                iconAllowOverlap(true)
            ).withFilter(NON_CLUSTER_FEATURE_FILTER).apply { setMinZoom(15f) }
        )
        style.addLayer(
            CircleLayer(HISTORY_AGGREGATE_LAYER_ID, NEAR_SOURCE_ID).withProperties(
                circleColor(clusterColor),
                circleRadius(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(8, 14f),
                        Expression.stop(15, 20f)
                    )
                ),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(2f)
            ).apply { setMinZoom(14f); setMaxZoom(15f) }
        )
        style.addLayer(
            SymbolLayer(
                HISTORY_AGGREGATE_LABEL_LAYER_ID,
                NEAR_SOURCE_ID
            ).withProperties(
                textField(Expression.toString(Expression.get("history_count"))),
                textFont(arrayOf("Noto Sans Regular")),
                textAllowOverlap(true),
                textColor(Color.WHITE),
                textSize(11f),
                iconAllowOverlap(true)
            ).apply { setMinZoom(14f); setMaxZoom(15f) }
        )
        style.addLayer(
            CircleLayer(HISTORY_CLUSTER_LAYER_ID, FAR_SOURCE_ID).withProperties(
                circleColor(clusterColor),
                circleRadius(
                    Expression.interpolate(
                        Expression.linear(),
                        Expression.zoom(),
                        Expression.stop(8, 14f),
                        Expression.stop(18, 22f)
                    )
                ),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(2f)
            ).apply { setMinZoom(13f); setMaxZoom(14f) }
        )
        style.addLayer(
            SymbolLayer(
                HISTORY_CLUSTER_LABEL_LAYER_ID,
                FAR_SOURCE_ID
            ).withProperties(
                textField(Expression.toString(Expression.get("history_count"))),
                textFont(arrayOf("Noto Sans Regular")),
                textAllowOverlap(true),
                textColor(Color.WHITE),
                textSize(11f),
                iconAllowOverlap(true)
            ).apply { setMinZoom(13f); setMaxZoom(14f) }
        )
        style.addLayer(
            CircleLayer(WIDE_LAYER_ID, WIDE_SOURCE_ID).withProperties(
                circleColor(clusterColor),
                circleRadius(20f),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(2f)
            ).apply { setMaxZoom(13f) }
        )
        style.addLayer(
            SymbolLayer(WIDE_LABEL_ID, WIDE_SOURCE_ID).withProperties(
                textField(Expression.toString(Expression.get("history_count"))),
                textFont(arrayOf("Noto Sans Regular")),
                textAllowOverlap(true),
                textColor(Color.WHITE),
                textSize(11f)
            ).apply { setMaxZoom(13f) }
        )
        style.addLayer(
            CircleLayer(CURRENT_LOCATION_LAYER_ID, CURRENT_LOCATION_SOURCE_ID).withProperties(
                circleColor(Color.rgb(66, 133, 244)),
                circleRadius(7f),
                circleStrokeColor(Color.WHITE),
                circleStrokeWidth(3f)
        )
        )
    }
    listOf(HISTORY_AGGREGATE_LAYER_ID, HISTORY_CLUSTER_LAYER_ID, WIDE_LAYER_ID).forEach { layerId ->
        style.getLayer(layerId)?.setProperties(circleColor(clusterColor))
    }

}
