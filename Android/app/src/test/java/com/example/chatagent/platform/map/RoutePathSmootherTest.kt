package com.example.chatagent.platform.map

import com.example.chatagent.platform.map.route.RoutePathSmoother
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePathSmootherTest {
    @Test
    fun smoothsShortGpsZigzagsWhileKeepingEndpoints() {
        val points = listOf(
            LatLng(37.5, 127.0),
            LatLng(37.5001, 127.00015),
            LatLng(37.5002, 126.99985),
            LatLng(37.5003, 127.00015),
            LatLng(37.5004, 127.0)
        )

        val smoothed = RoutePathSmoother.smoothForDisplay(points)

        assertEquals(points.first(), smoothed.first())
        assertEquals(points.last(), smoothed.last())
        assertEquals(points.size, smoothed.size)
        assertTrue(smoothed[2].longitude > points[2].longitude)
    }

    @Test
    fun doesNotSmoothAcrossLargeLocationGap() {
        val points = listOf(
            LatLng(37.5, 127.0),
            LatLng(37.5001, 127.0001),
            LatLng(37.51, 127.01)
        )

        val smoothed = RoutePathSmoother.smoothForDisplay(points)

        assertEquals(points, smoothed)
    }
}
