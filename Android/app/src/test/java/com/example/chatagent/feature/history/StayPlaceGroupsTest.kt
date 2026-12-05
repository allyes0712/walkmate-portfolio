package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.stay.*
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class StayPlaceGroupsTest {
    private fun point(id: String, metersNorth: Double, start: Long, end: Long) = StayPlaceSuggestion(
        id, id, LatLng(37.0 + metersNorth / 111195.0, 127.0),
        (end - start) / 1000.0, 27.0, listOf(StayPlaceVisit(id, start, end))
    )

    @Test fun nearbyPointsShareMarkerButPreserveTheirVisitsAndCoordinates() {
        val first = point("a", 0.0, 0, 120_000)
        val second = point("b", 40.0, 300_000, 480_000)
        val group = StayPlaceGroups.group(listOf(second, first)).single()
        assertEquals(first.position, group.position)
        assertEquals(listOf(first, second), group.members)
        assertEquals(2, group.visits.size)
        assertEquals(300.0, group.observedSeconds, 0.001)
        assertEquals(27.0, second.radiusMeters, 0.0)
    }

    @Test fun fixedAnchorPreventsChainedMergingBeyondFiftyMeters() {
        val groups = StayPlaceGroups.group(listOf(
            point("a", 0.0, 0, 120_000),
            point("b", 40.0, 300_000, 420_000),
            point("c", 80.0, 600_000, 720_000)
        ))
        assertEquals(2, groups.size)
        assertEquals(listOf("a", "b"), groups.first().members.map { it.id })
        assertEquals(listOf("c"), groups.last().members.map { it.id })
    }

    @Test fun overlappingRecordTimesAreCountedOnlyOnce() {
        val group = StayPlaceGroups.group(listOf(
            point("a", 0.0, 0, 180_000), point("b", 5.0, 120_000, 300_000)
        )).single()
        assertEquals(300.0, group.observedSeconds, 0.001)
        assertEquals(2, group.visits.size)
    }

    @Test fun gpsGapsAndTimeBetweenVisitsAreNotAdded() {
        val original = point("a", 0.0, 0, 120_000)
        val candidate = original.copy(visits = listOf(
            StayPlaceVisit("a", 0, 60_000), StayPlaceVisit("a", 600_000, 660_000)
        ))
        val group = StayPlaceGroups.group(listOf(candidate, candidate)).single()
        assertEquals(120.0, group.observedSeconds, 0.001)
        assertEquals(1, group.members.size)
        assertEquals(2, group.visits.size)
    }

    @Test fun distantPlacesRemainSeparateAndInputOrderDoesNotMoveAnchor() {
        val first = point("a", 0.0, 0, 120_000)
        val far = point("b", 51.0, 300_000, 420_000)
        assertEquals(2, StayPlaceGroups.group(listOf(first, far)).size)
        assertEquals(StayPlaceGroups.group(listOf(first, far)), StayPlaceGroups.group(listOf(far, first)))
    }
}
