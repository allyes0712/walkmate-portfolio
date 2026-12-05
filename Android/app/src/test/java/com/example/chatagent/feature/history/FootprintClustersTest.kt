package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.presentation.map.engine.footprintClusters
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.junit.Assert.*
import org.junit.Test

class FootprintClustersTest {
    private fun point(id: String, latitude: Double, saved: Boolean = false) =
        Feature.fromGeometry(Point.fromLngLat(127.0, latitude)).apply {
            if (saved) {
                addStringProperty("recordId", id)
                addStringProperty("memoId", "$id-memo")
                addNumberProperty("memoCount", 3)
            } else addStringProperty("suggestionId", id)
        }

    @Test fun savedFootprintsCountPlacesAndRetainMemoTapIdentity() {
        val first = point("a", 37.0, true)
        val second = point("b", 37.001, true)
        val features = footprintClusters(FeatureCollection.fromFeatures(listOf(first, second)), 200.0).features().orEmpty()
        assertEquals(1, features.size)
        assertEquals(2, features.single().getNumberProperty("footprintCount").toInt())
        assertEquals("a", features.single().getStringProperty("recordId"))
        assertEquals("a-memo", features.single().getStringProperty("memoId"))
        assertFalse(first.hasProperty("footprintCount"))
    }

    @Test fun zoomBandRadiusGroupsSuggestionsWithoutDroppingSinglePlaceIds() {
        val input = FeatureCollection.fromFeatures(listOf(point("a", 37.0), point("b", 37.01)))
        val near = footprintClusters(input, 200.0).features().orEmpty()
        val far = footprintClusters(input, 2000.0).features().orEmpty()
        assertEquals(2, near.size)
        assertEquals(setOf("a", "b"), near.map { it.getStringProperty("suggestionId") }.toSet())
        assertTrue(near.all { it.getNumberProperty("footprintCount").toInt() == 1 })
        assertEquals(1, far.size)
        assertEquals(2, far.single().getNumberProperty("footprintCount").toInt())
    }
}
