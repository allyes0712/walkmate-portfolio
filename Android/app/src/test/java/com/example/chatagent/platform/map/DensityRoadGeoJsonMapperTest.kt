package com.example.chatagent.platform.map

import androidx.compose.ui.graphics.Color
import com.example.chatagent.platform.map.route.DensityRoadGeoJsonMapper
import com.example.chatagent.platform.map.route.DensityRoadSegment
import com.example.chatagent.platform.map.route.RoadDensityTier
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DensityRoadGeoJsonMapperTest {

    @Test
    fun convertsRoadSegmentsToGeoJsonFeatures() {
        val segment = DensityRoadSegment(
            recordId = "rec-1",
            points = listOf(LatLng(37.5, 127.0), LatLng(37.501, 127.001)),
            tier = RoadDensityTier.WALKWAY,
            color = Color(0xFF336699),
            isSelected = false
        )

        val featureCollection = DensityRoadGeoJsonMapper.toGeoJson(listOf(segment))
        val features = featureCollection.features().orEmpty()

        assertEquals(1, features.size)
        val feat = features.first()
        assertEquals("rec-1", feat.getStringProperty("recordId"))
        assertEquals(3, feat.getNumberProperty("level").toInt())
        assertEquals(19f, feat.getNumberProperty("lineWidth").toFloat(), 0.01f)
        assertFalse(feat.getBooleanProperty("isSelected"))
        assertFalse(feat.getBooleanProperty("isRealtime"))
        assertEquals("#336699", feat.getStringProperty("color"))
    }

    @Test
    fun includesRealtimeRouteFeatureWhenProvided() {
        val realtimePoints = listOf(LatLng(37.5, 127.0), LatLng(37.502, 127.002))
        val featureCollection = DensityRoadGeoJsonMapper.toGeoJson(
            segments = emptyList(),
            realtimePoints = realtimePoints,
            realtimeColor = 0xFFEE5522.toInt()
        )
        val features = featureCollection.features().orEmpty()

        assertEquals(1, features.size)
        val feat = features.first()
        assertEquals("realtime_walk", feat.getStringProperty("recordId"))
        assertTrue(feat.getBooleanProperty("isRealtime"))
        assertTrue(feat.getBooleanProperty("isSelected"))
        assertEquals("#EE5522", feat.getStringProperty("color"))
    }
}
