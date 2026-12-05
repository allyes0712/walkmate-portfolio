package com.example.chatagent.platform.map.engine

import com.example.chatagent.designsystem.theme.MapVisualColors

import android.graphics.Color
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.fillOpacity
import org.maplibre.android.style.layers.PropertyFactory.visibility

// TEST: MapLibre territory prototype
object MapLibreMinimalStyle {
    private val background = com.example.chatagent.designsystem.theme.MapVisualColors.BackgroundPaperArgb
    internal val roadFill = Color.WHITE
    internal val roadCasing = Color.rgb(200, 190, 180)
    // TEST: Make the prototype road layer easier to inspect above territory.
    // TEST: Calibrated to the existing Google Maps road appearance.
    private const val ROAD_LINE_WIDTH = 6f
    private const val ROAD_CASING_WIDTH = 8f
    private val water = MapVisualColors.WaterArgb
    private val green = Color.rgb(213, 232, 205)
    private val park = Color.rgb(202, 226, 190)

    private val waterTokens = listOf("water", "river", "lake", "canal", "stream")
    private val greenTokens = listOf(
        "park", "garden", "forest", "wood", "grass", "green", "orchard", "meadow", "natural"
    )

    fun apply(style: Style) {
        style.layers.forEach { layer ->
            when {
                layer is BackgroundLayer -> {
                    layer.setProperties(visibility(Property.VISIBLE), backgroundColor(background))
                }
                layer is LineLayer && MapLayerResolver.isRoadLayerId(layer.id) -> {
                    val isCasing = layer.id.contains("casing", ignoreCase = true) ||
                        layer.id.contains("case", ignoreCase = true)
                    layer.setProperties(
                        visibility(Property.VISIBLE),
                        lineColor(if (isCasing) roadCasing else roadFill),
                        lineWidth(roadWidthExpression(isCasing))
                    )
                }
                layer is FillLayer && containsToken(layer.id, waterTokens) -> {
                    layer.setProperties(
                        visibility(Property.VISIBLE),
                        fillColor(water),
                        fillOpacity(0.9f)
                    )
                }
                layer is FillLayer && containsToken(layer.id, greenTokens) -> {
                    val fill = if (layer.id.contains("park", ignoreCase = true) ||
                        layer.id.contains("garden", ignoreCase = true)
                    ) park else green
                    layer.setProperties(
                        visibility(Property.VISIBLE),
                        fillColor(fill),
                        fillOpacity(0.82f)
                    )
                }
                layer is LineLayer && containsToken(layer.id, waterTokens) -> {
                    if (layer.id.contains("tunnel", ignoreCase = true) || layer.id.contains("culvert", ignoreCase = true)) {
                        layer.setProperties(visibility(Property.NONE))
                    } else {
                        layer.setProperties(
                            visibility(Property.VISIBLE),
                            lineColor(water)
                        )
                    }
                }
                else -> layer.setProperties(visibility(Property.NONE))
            }
        }
    }

    private fun containsToken(id: String, tokens: List<String>): Boolean =
        tokens.any { id.contains(it, ignoreCase = true) }

    // TEST: Compensate for MapLibre's screen-pixel line rendering across zoom levels.
    private fun roadWidthExpression(isCasing: Boolean): Expression {
        val base = if (isCasing) ROAD_CASING_WIDTH else ROAD_LINE_WIDTH
        return Expression.interpolate(
            Expression.linear(),
            Expression.zoom(),
            // TEST: Google Maps-like gradual width growth while zooming in.
            Expression.stop(13, base * 0.50f),
            Expression.stop(15, base * 0.75f),
            Expression.stop(17, base),
            Expression.stop(18, base * 1.5f),
            Expression.stop(19, base * 1.75f),
            Expression.stop(20, base * 2f)
        )
    }
}
