package com.example.chatagent.platform.map

import androidx.compose.ui.graphics.Color
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.map.util.mapHistoryPointsByRouteOverlap
import com.example.chatagent.feature.history.presentation.map.util.mapHistoryPlantPointsPerRecord
import com.example.chatagent.platform.map.territory.MapLibreHistoryPoint
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePointMarkerOverlapTest {

    @Test
    fun overlappingRouteMarkerExpandsToOnePlantPerHistoryRecord() {
        val first = HistoryItem(
            id = "first",
            latitude = 37.0,
            longitude = 127.0,
            routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.001, 127.001))
        )
        val second = HistoryItem(
            id = "second",
            latitude = 37.00001,
            longitude = 127.00001,
            routePoints = listOf(LatLng(37.00001, 127.00001), LatLng(37.00101, 127.00101))
        )
        val marker = MapLibreHistoryPoint(
            id = first.id,
            position = LatLng(first.latitude!!, first.longitude!!),
            color = 0xFF55AA55.toInt(),
            count = 2,
            selectionId = first.id,
            selectionIds = setOf(first.id, second.id)
        )

        val plants = mapHistoryPlantPointsPerRecord(
            records = listOf(first, second),
            routeMarkers = listOf(marker),
            defaultThemeColor = Color(0xFF55AA55)
        )

        assertEquals(2, plants.size)
        assertEquals(setOf(first.id, second.id), plants.map { it.id }.toSet())
        assertEquals(setOf(first.id, second.id), plants.map { it.selectionId }.toSet())
        assertTrue(plants.all { it.count == 2 })
    }
    @Test
    fun overlappingRoutesBecomeOneMarkerWithAllRecordIds() {
        val first = HistoryItem(
            id = "first",
            timestamp = 1L,
            routePoints = listOf(LatLng(37.5, 127.0), LatLng(37.502, 127.0))
        )
        val second = HistoryItem(
            id = "second",
            timestamp = 2L,
            routePoints = listOf(LatLng(37.50002, 127.00005), LatLng(37.50202, 127.00005))
        )

        val marker = mapHistoryPointsByRouteOverlap(
            records = listOf(first, second),
            defaultThemeColor = Color.Green
        ).single()

        assertEquals("first", marker.id)
        assertEquals(2, marker.count)
        assertEquals(setOf("first", "second"), marker.selectionIds)
    }

    @Test
    fun routesWithOnlyHalfOverlapKeepSeparateMarkers() {
        val first = HistoryItem(
            id = "first",
            routePoints = listOf(LatLng(37.5, 127.0), LatLng(37.504, 127.0))
        )
        val second = HistoryItem(
            id = "second",
            routePoints = listOf(LatLng(37.502, 127.0), LatLng(37.506, 127.0))
        )

        val markers = mapHistoryPointsByRouteOverlap(
            records = listOf(first, second),
            defaultThemeColor = Color.Green
        )

        assertEquals(2, markers.size)
        assertEquals(setOf(setOf("first"), setOf("second")), markers.map { it.selectionIds }.toSet())
    }
}
