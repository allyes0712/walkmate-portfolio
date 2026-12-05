package com.example.chatagent.feature.history.presentation.map.util

import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryRecordPositionTest {
    private val route = listOf(
        LatLng(37.0, 127.0),
        LatLng(37.002, 127.002)
    )

    @Test
    fun missingPositionFallsBackToRouteMidpoint() {
        val result = resolveHistoryRecordPosition(
            HistoryItem(id = "missing", routePoints = route, isWalkRecord = true)
        )

        assertEquals(37.001, result!!.latitude, 0.000001)
        assertEquals(127.001, result.longitude, 0.000001)
    }

    @Test
    fun staleWalkPositionMovesToRouteMidpoint() {
        val result = resolveHistoryRecordPosition(
            HistoryItem(
                id = "stale",
                latitude = 35.0,
                longitude = 129.0,
                routePoints = route,
                isWalkRecord = true
            )
        )

        assertEquals(37.001, result!!.latitude, 0.000001)
        assertEquals(127.001, result.longitude, 0.000001)
    }

    @Test
    fun photoCaptureKeepsItsRecordedPosition() {
        val result = resolveHistoryRecordPosition(
            HistoryItem(
                id = "photo",
                latitude = 37.0002,
                longitude = 127.0002,
                photoPath = "/tmp/photo.jpg",
                routePoints = route,
                isWalkRecord = true
            )
        )

        assertEquals(37.0002, result!!.latitude, 0.000001)
        assertEquals(127.0002, result.longitude, 0.000001)
    }
}
