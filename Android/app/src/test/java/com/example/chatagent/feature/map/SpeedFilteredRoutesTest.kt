package com.example.chatagent.feature.map

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.feature.map.domain.speedFilteredRoutes
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedFilteredRoutesTest {
    @Test fun mixedRouteOnlyShowsTheSelectedSection() {
        val points = listOf(LatLng(37.0, 127.0), LatLng(37.001, 127.0),
            LatLng(37.002, 127.0), LatLng(37.003, 127.0))
        val record = HistoryItem(id = "mixed", routePoints = points, subRoutes = listOf(
            RouteSubRoute("slow", 0.0, 1.5, 0, 0, 1, 0),
            RouteSubRoute("fast", 1.5, 3.0, 0, 0, 1, 0)
        ))

        val walking = speedFilteredRoutes(listOf(record), "slow_medium").single().routePoints
        val nonwalking = speedFilteredRoutes(listOf(record), "medium_fast").single().routePoints
        assertEquals(points.first(), walking.first())
        assertEquals(points.last(), nonwalking.last())
        assertEquals(walking.last(), nonwalking.first())
        assertEquals(2, speedFilteredRoutes(listOf(record), "all").single().subRoutes.size)
    }
}
