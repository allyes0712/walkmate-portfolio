package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.engine.MapLayerResolver
import com.example.chatagent.platform.map.engine.MapStyleLayerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// TEST: MapLibre territory prototype
class MapLayerResolverTest {
    @Test
    fun selectsFirstRoadLineLayerInActualStyleOrder() {
        val layers = listOf(
            MapStyleLayerInfo("background", false),
            MapStyleLayerInfo("landcover", false),
            MapStyleLayerInfo("transportation_minor", true),
            MapStyleLayerInfo("road_major", true),
            MapStyleLayerInfo("road_label", false)
        )

        assertEquals(
            "transportation_minor",
            MapLayerResolver.findTerritoryInsertionLayer(layers)
        )
    }

    @Test
    fun ignoresRoadNamedNonLineLabelLayer() {
        val layers = listOf(
            MapStyleLayerInfo("background", false),
            MapStyleLayerInfo("road_label", false)
        )

        assertNull(MapLayerResolver.findTerritoryInsertionLayer(layers))
    }

    @Test
    fun minimalStyleRoadClassificationDoesNotKeepBuildingsOrPois() {
        assertTrue(MapLayerResolver.isRoadLayerId("road_major"))
        assertTrue(MapLayerResolver.isRoadLayerId("transportation_minor"))
        assertFalse(MapLayerResolver.isRoadLayerId("building"))
        assertFalse(MapLayerResolver.isRoadLayerId("poi_label"))
    }
}
