package com.example.chatagent.feature.walking.presentation.components

import com.example.chatagent.feature.walking.presentation.map.MapAnimalRoamingController
import com.google.android.gms.maps.model.LatLng
import kotlin.random.Random
import org.junit.Assert.assertTrue
import org.junit.Test

class MapAnimalRoamingControllerTest {
    @Test
    fun animalAlwaysStaysInsideOneHundredMeterRadius() {
        val controller = MapAnimalRoamingController(random = Random(7))
        val center = LatLng(37.5665, 126.9780)
        var now = 1_000_000_000L
        var moved = false

        repeat(6_000) {
            val snapshot = controller.update(center, now)
            now += 100_000_000L
            moved = moved || snapshot.isWalking
            assertTrue(
                controller.distanceFromCenterMeters() <=
                    MapAnimalRoamingController.ROAM_RADIUS_METERS + 0.1
            )
        }

        assertTrue(moved)
    }

    @Test
    fun roamingAreaFollowsCurrentLocation() {
        val controller = MapAnimalRoamingController(random = Random(11))
        var now = 1_000_000_000L
        val firstCenter = LatLng(37.5665, 126.9780)
        repeat(100) {
            controller.update(firstCenter, now)
            now += 100_000_000L
        }

        val movedCenter = LatLng(37.5765, 126.9880)
        controller.update(movedCenter, now)

        assertTrue(
            controller.distanceFromCenterMeters() <=
                MapAnimalRoamingController.ROAM_RADIUS_METERS + 0.1
        )
    }
}
