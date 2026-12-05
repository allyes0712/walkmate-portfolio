package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.*
import org.junit.Assert.*
import org.junit.Test
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

class RoutePositionHitTesterTest {
    private fun line(id: String, latitude: Double) = Feature.fromGeometry(LineString.fromLngLats(
        listOf(Point.fromLngLat(0.0, latitude), Point.fromLngLat(1.0, latitude))
    )).apply { addStringProperty("recordId", id) }

    private fun hit(features: List<Feature>, x: Double, y: Double, preferredId: String? = null) =
        RoutePositionHitTester.find(features, RouteScreenPoint(x, y), 28.0, preferredId) {
            RouteScreenPoint(it.longitude * 100.0, it.latitude * 100.0)
        }

    @Test fun firstTapSelectsClosestRouteAndInterpolatesCoordinate() {
        val selected = hit(listOf(line("far", 0.2), line("near", 0.0)), 40.0, 5.0)!!
        assertEquals("near", selected.recordId)
        assertEquals(0.0, selected.position.latitude, 0.00001)
        assertEquals(0.4, selected.position.longitude, 0.00001)
    }

    @Test fun selectedRouteWinsAtOverlapsAndDoesNotToggleOff() {
        val selected = hit(listOf(line("other", 0.0), line("selected", 0.1)), 40.0, 0.0, "selected")!!
        assertEquals("selected", selected.recordId)
    }

    @Test fun widerTouchToleranceAcceptsNearMissButRejectsBackground() {
        assertNotNull(hit(listOf(line("walk", 0.0)), 40.0, 24.0))
        assertNull(hit(listOf(line("walk", 0.0)), 40.0, 29.0))
    }

    @Test fun realtimeWalkCannotReceiveSavedRouteMemos() {
        assertNull(hit(listOf(line("realtime_walk", 0.0)), 40.0, 0.0))
    }

    @Test fun rectangleCornerDoesNotMistakenlySelectDistantRoute() {
        assertNull(hit(listOf(line("walk", 0.0)), -25.0, 25.0))
    }
}
