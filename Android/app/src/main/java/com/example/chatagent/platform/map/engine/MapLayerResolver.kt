package com.example.chatagent.platform.map.engine

import com.example.chatagent.platform.map.engine.MapLayerResolver
import com.example.chatagent.platform.map.engine.MapStyleLayerInfo

import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer

// TEST: MapLibre territory prototype
data class MapStyleLayerInfo(val id: String, val isLineLayer: Boolean)

// TEST: MapLibre territory prototype
object MapLayerResolver {
    private val roadLayerTokens = listOf(
        "road", "street", "highway", "transportation", "motorway", "bridge", "tunnel"
    )

    fun findTerritoryInsertionLayer(style: Style): String? = findTerritoryInsertionLayer(
        style.layers.map { MapStyleLayerInfo(it.id, it is LineLayer) }
    )

    fun isRoadLayerId(layerId: String): Boolean =
        roadLayerTokens.any { token -> layerId.contains(token, ignoreCase = true) }

    internal fun findTerritoryInsertionLayer(layers: List<MapStyleLayerInfo>): String? =
        layers.firstOrNull { layer ->
            layer.isLineLayer && isRoadLayerId(layer.id)
        }?.id
}
