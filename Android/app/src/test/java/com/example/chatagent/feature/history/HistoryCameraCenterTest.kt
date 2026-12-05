package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.presentation.map.util.computeCameraCenterAboveHistoryCard
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryCameraCenterTest {

    private val markerPos = LatLng(37.5665, 126.9780)

    @Test
    fun testCameraCenterShiftsSouthWhenBearingIsZero() {
        val center = computeCameraCenterAboveHistoryCard(
            markerPosition = markerPos,
            zoom = 16f,
            bearingDegrees = 0f,
            isMapLibre = false,
            cardHeightDp = 300f
        )
        // Bearing 0 means North is up, so camera center should be South (smaller latitude)
        assertTrue(center.latitude < markerPos.latitude)
        assertEquals(markerPos.longitude, center.longitude, 0.000001)

        // Offset should be roughly ~280m (~0.0025 degrees latitude) at zoom 16
        val diffLat = markerPos.latitude - center.latitude
        assertTrue(diffLat in 0.0020..0.0032)
    }

    @Test
    fun testZoomHalvesOffsetDistance() {
        val centerZoom16 = computeCameraCenterAboveHistoryCard(
            markerPosition = markerPos,
            zoom = 16f,
            bearingDegrees = 0f,
            isMapLibre = false
        )
        val centerZoom17 = computeCameraCenterAboveHistoryCard(
            markerPosition = markerPos,
            zoom = 17f,
            bearingDegrees = 0f,
            isMapLibre = false
        )

        val diff16 = markerPos.latitude - centerZoom16.latitude
        val diff17 = markerPos.latitude - centerZoom17.latitude

        // Doubling the zoom (zoom 16 -> 17) should halve the geographic offset in degrees
        assertEquals(diff16 / 2.0, diff17, 0.00001)
    }

    @Test
    fun testMapLibreTileScaleAccountsFor512px() {
        val googleCenter = computeCameraCenterAboveHistoryCard(
            markerPosition = markerPos,
            zoom = 16f,
            bearingDegrees = 0f,
            isMapLibre = false
        )
        val mapLibreCenter = computeCameraCenterAboveHistoryCard(
            markerPosition = markerPos,
            zoom = 16f,
            bearingDegrees = 0f,
            isMapLibre = true
        )

        val diffGoogle = markerPos.latitude - googleCenter.latitude
        val diffMapLibre = markerPos.latitude - mapLibreCenter.latitude

        // MapLibre uses 512px tiles (effective zoom + 1)
        assertEquals(diffGoogle / 2.0, diffMapLibre, 0.00001)
    }

    @Test
    fun testBearing90ShiftsWest() {
        val center = computeCameraCenterAboveHistoryCard(
            markerPosition = markerPos,
            zoom = 16f,
            bearingDegrees = 90f,
            isMapLibre = false
        )
        // With bearing 90 (East is up), "down" on screen is West, so camera center should have smaller longitude
        assertEquals(markerPos.latitude, center.latitude, 0.000001)
        assertTrue(center.longitude < markerPos.longitude)
    }
}
