package com.example.chatagent.platform.location

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Test

class LegacyRouteSeedRepairTest {
    private val legacyDefault = LatLng(37.4979, 127.0276)

    @Test
    fun `removes only detached legacy default prefix`() {
        val actualRoute = listOf(
            LatLng(36.0001, 128.0001),
            LatLng(36.0002, 128.0002),
            LatLng(36.0003, 128.0003)
        )

        val cleaned = LocationCaptureHelper.removeDetachedLegacyDefaultSeed(
            listOf(legacyDefault, legacyDefault) + actualRoute
        )

        assertEquals(actualRoute, cleaned)
    }

    @Test
    fun `keeps a real route that starts near legacy default`() {
        val route = listOf(
            legacyDefault,
            LatLng(37.4981, 127.0278),
            LatLng(37.4983, 127.0280)
        )

        assertEquals(route, LocationCaptureHelper.removeDetachedLegacyDefaultSeed(route))
    }

    @Test
    fun `does not alter routes without legacy default prefix`() {
        val route = listOf(
            LatLng(36.0001, 128.0001),
            LatLng(36.0002, 128.0002)
        )

        assertEquals(route, LocationCaptureHelper.removeDetachedLegacyDefaultSeed(route))
    }
}
