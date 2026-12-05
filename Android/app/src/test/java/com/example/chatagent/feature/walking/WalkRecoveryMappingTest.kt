package com.example.chatagent.feature.walking

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.walking.data.toRecoveredWalkState
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkRecoveryMappingTest {
    @Test fun restoresRouteTimingAlignmentAndPhotoSeparately() {
        val route = listOf(LatLng(37.5, 127.0), LatLng(37.5001, 127.0001))
        val timing = RoutePointTiming(2_000L, 1_000L, 1.2f, 4f)
        val saved = HistoryItem(
            id = "walk-1",
            timestamp = 10_000L,
            latitude = 37.6,
            longitude = 127.1,
            photoPath = "photo.jpg",
            routePoints = route,
            routePointTimings = listOf(null, timing),
            walkDistanceMeters = 42f,
            walkDurationSeconds = 12L,
            walkStepCount = 9L,
            isWalkRecord = true
        )

        val recovered = saved.toRecoveredWalkState(1_000L)

        assertEquals("walk-1", recovered.recordId)
        assertEquals(route.last(), recovered.currentPosition)
        assertEquals(listOf(null, timing), recovered.routePointTimings)
        assertEquals(LatLng(37.6, 127.1), recovered.activePhoto?.position)
        assertEquals(12L, recovered.durationSeconds)
        assertEquals(9L, recovered.liveStepCount)
        assertTrue(recovered.isPaused)
        assertTrue(recovered.needsResumeConfirmation)
    }
}
