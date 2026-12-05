package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.SelectedHistoryRoute
import com.example.chatagent.platform.map.route.SelectedHistoryRoutes
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.maplibre.geojson.LineString

class SelectedHistoryRoutesTest {
    private val route = SelectedHistoryRoute(
        "walk", listOf(LatLng(37.5, 127.0), LatLng(37.501, 127.002)), 0xFF12AB34.toInt()
    )

    @Test
    fun selectionExportsRouteAndEndpointsInLongitudeLatitudeOrder() {
        val features = SelectedHistoryRoutes.toGeoJson(listOf(route)).features().orEmpty()
        assertEquals(listOf("route", "start", "end"), features.map { it.getStringProperty("kind") })
        val line = features.first().geometry() as LineString
        assertEquals(127.0, line.coordinates().first().longitude(), 0.0)
        assertEquals(37.5, line.coordinates().first().latitude(), 0.0)
        assertEquals("#12AB34", features.first().getStringProperty("routeColor"))
    }

    @Test
    fun selectionReplacementChangesContentAndDeselectionClearsIt() {
        val selected = SelectedHistoryRoutes.toGeoJson(listOf(route)).toJson()
        val replaced = SelectedHistoryRoutes.toGeoJson(listOf(route.copy(id = "other"))).toJson()
        assertNotEquals(selected, replaced)
        assertTrue(SelectedHistoryRoutes.toGeoJson(emptyList()).features().orEmpty().isEmpty())
    }

    @Test
    fun recordsWithoutSavedRoutesProduceNoInventedLine() {
        assertTrue(SelectedHistoryRoutes.toGeoJson(listOf(route.copy(points = emptyList())))
            .features().orEmpty().isEmpty())
    }

    @Test
    fun comparisonHighlightsAddOnlyALineAlongsideTheActualEndpoints() {
        val features = SelectedHistoryRoutes.toGeoJson(listOf(route, route.copy(showEndpoints = false))).features().orEmpty()
        assertEquals(listOf("route", "start", "end", "route"), features.map { it.getStringProperty("kind") })
    }
}
