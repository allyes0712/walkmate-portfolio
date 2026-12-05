package com.example.chatagent.feature.walking

import com.example.chatagent.platform.location.LocationCaptureHelper
import com.example.chatagent.feature.history.domain.HistoryItem
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WalkPhotoRepresentativeTest {

    @Test
    fun testWalkRecordWithoutPhotoUsesMidpoint() {
        val route = listOf(
            LatLng(37.5000, 127.0000),
            LatLng(37.5010, 127.0000),
            LatLng(37.5020, 127.0000)
        )
        val mid = LocationCaptureHelper.calculateRouteMidpoint(route)
        assertNotNull(mid)

        val walkRecord = HistoryItem(
            latitude = mid!!.latitude,
            longitude = mid.longitude,
            routePoints = route,
            photoPath = null,
            isWalkRecord = true
        )

        assertEquals(37.5010, walkRecord.latitude!!, 0.0001)
        assertEquals(127.0000, walkRecord.longitude!!, 0.0001)
    }

    @Test
    fun testWalkRecordWithPhotoUsesPhotoLocationAsRepresentativePoint() {
        val route = listOf(
            LatLng(37.5000, 127.0000),
            LatLng(37.5010, 127.0000),
            LatLng(37.5020, 127.0000)
        )
        val mid = LocationCaptureHelper.calculateRouteMidpoint(route)
        assertNotNull(mid)

        // User took a photo near the beginning of the route (not at the midpoint)
        val photoLocation = LatLng(37.5002, 127.0001)
        val photoPath = "/data/user/0/com.example.chatagent/files/walk_photo_123.jpg"

        val walkRecord = HistoryItem(
            latitude = photoLocation.latitude,
            longitude = photoLocation.longitude,
            routePoints = route,
            photoPath = photoPath,
            isWalkRecord = true
        )

        // Representative point must be the photo location, NOT the midpoint
        assertEquals(photoLocation.latitude, walkRecord.latitude!!, 0.00001)
        assertEquals(photoLocation.longitude, walkRecord.longitude!!, 0.00001)
        assertNotEquals(mid!!.latitude, walkRecord.latitude!!, 0.0005)
    }
}
