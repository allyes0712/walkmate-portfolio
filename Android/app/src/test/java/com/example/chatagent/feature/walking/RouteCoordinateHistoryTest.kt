package com.example.chatagent.feature.walking

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.walking.presentation.historiesAtRouteCoordinate
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteCoordinateHistoryTest {
    @Test fun includesRoutesPassingBetweenSamplesAndExcludesNearbyUnrelatedRoutes() {
        val passing = HistoryItem(id = "passing", timestamp = 2,
            routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.0, 127.002)))
        val crossing = HistoryItem(id = "crossing", timestamp = 3,
            routePoints = listOf(LatLng(36.999, 127.001), LatLng(37.001, 127.001)))
        val away = HistoryItem(id = "away", timestamp = 4,
            routePoints = listOf(LatLng(37.001, 127.0), LatLng(37.001, 127.002)))

        assertEquals(listOf("crossing", "passing"),
            historiesAtRouteCoordinate(listOf(passing, away, crossing), LatLng(37.0, 127.001))
                .map { it.id })
    }
}
