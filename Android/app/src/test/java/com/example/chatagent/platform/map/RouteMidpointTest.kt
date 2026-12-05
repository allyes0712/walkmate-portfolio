package com.example.chatagent.platform.map

import com.example.chatagent.platform.location.LocationCaptureHelper
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RouteMidpointTest {

    @Test
    fun testEmptyRoute() {
        assertNull(LocationCaptureHelper.calculateRouteMidpoint(emptyList()))
    }

    @Test
    fun testSinglePointRoute() {
        val pt = LatLng(37.5, 127.0)
        val mid = LocationCaptureHelper.calculateRouteMidpoint(listOf(pt))
        assertNotNull(mid)
        assertEquals(37.5, mid!!.latitude, 0.0001)
        assertEquals(127.0, mid.longitude, 0.0001)
    }

    @Test
    fun testTwoPointRoute() {
        val p1 = LatLng(37.0, 127.0)
        val p2 = LatLng(37.2, 127.2)
        val mid = LocationCaptureHelper.calculateRouteMidpoint(listOf(p1, p2))
        assertNotNull(mid)
        assertEquals(37.1, mid!!.latitude, 0.0001)
        assertEquals(127.1, mid.longitude, 0.0001)
    }

    @Test
    fun testMultiSegmentLinearRoute() {
        // A -> B (100m north), B -> C (100m north). Total 200m north.
        // Midpoint should be B.
        val p1 = LatLng(37.0, 127.0)
        val p2 = LatLng(37.001, 127.0)
        val p3 = LatLng(37.002, 127.0)
        val mid = LocationCaptureHelper.calculateRouteMidpoint(listOf(p1, p2, p3))
        assertNotNull(mid)
        assertEquals(37.001, mid!!.latitude, 0.0001)
        assertEquals(127.0, mid.longitude, 0.0001)
    }

    @Test
    fun testAsymmetricRoute() {
        // A -> B (300m), B -> C (100m). Total 400m.
        // Halfway is 200m, which lies along segment A -> B at 2/3 of the way.
        val p1 = LatLng(37.0, 127.0)
        val p2 = LatLng(37.003, 127.0)
        val p3 = LatLng(37.004, 127.0)
        val mid = LocationCaptureHelper.calculateRouteMidpoint(listOf(p1, p2, p3))
        assertNotNull(mid)
        assertEquals(37.002, mid!!.latitude, 0.0002)
        assertEquals(127.0, mid.longitude, 0.0001)
    }

    @Test
    fun testComputeDistanceMeters() {
        val lat1 = 37.0
        val lng1 = 127.0
        val lat2 = 37.001 // ~111 meters north
        val lng2 = 127.0
        val dist = LocationCaptureHelper.computeDistanceMeters(lat1, lng1, lat2, lng2)
        assertEquals(111.0, dist, 5.0)
    }
}
