package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteMemo
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.stay.StayPlaceSuggestions
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class StayPlaceSuggestionsTest {
    private fun record(vararg durations: Int): HistoryItem {
        val points = mutableListOf<LatLng>()
        val times = mutableListOf<RoutePointTiming?>()
        var timestamp = 1_000_000L
        durations.forEachIndexed { index, duration ->
            val point = LatLng(37.0 + index * 0.01, 127.0)
            for (edge in 0..duration / 30) {
                points.add(point)
                times.add(RoutePointTiming(timestamp, timestamp, accuracyMeters = 5f))
                timestamp += 30_000
            }
        }
        return HistoryItem(id = "walk", routePoints = points, routePointTimings = times, walkDistanceMeters = 1000f)
    }

    @Test fun p80UsesPositiveTimesAndLinearInterpolation() {
        val suggestions = StayPlaceSuggestions.analyze(record(60, 120, 180, 240, 300))
        assertEquals(1, suggestions.size)
        assertEquals(300.0, suggestions.single().observedSeconds, 0.001)
        assertEquals(27.0, suggestions.single().radiusMeters, 0.001)
        assertEquals(LatLng(37.04, 127.0), suggestions.single().position)
    }

    @Test fun twoMinuteFloorAppliesEvenWhenOnlyOnePlaceExists() {
        assertTrue(StayPlaceSuggestions.analyze(record(90)).isEmpty())
        assertEquals(1, StayPlaceSuggestions.analyze(record(120)).size)
    }

    @Test fun longGapsAndBadAccuracyDoNotContributeTime() {
        val original = record(120)
        val gap = original.copy(routePointTimings = original.routePointTimings.mapIndexed { i, t ->
            t!!.copy(recordedAtEpochMs = t.recordedAtEpochMs + if (i >= 2) 60_000 else 0)
        })
        assertTrue(StayPlaceSuggestions.analyze(gap).isEmpty())
        val inaccurate = original.copy(routePointTimings = original.routePointTimings.mapIndexed { i, t ->
            t!!.copy(accuracyMeters = if (i == 2) 51f else 5f)
        })
        assertTrue(StayPlaceSuggestions.analyze(inaccurate).isEmpty())
    }

    @Test fun missingOrUnorderedTimingCannotProduceSuggestions() {
        val original = record(120)
        assertTrue(StayPlaceSuggestions.analyze(original.copy(routePointTimings = emptyList())).isEmpty())
        assertTrue(StayPlaceSuggestions.analyze(original.copy(routePointTimings = original.routePointTimings.map { null })).isEmpty())
        val unordered = original.routePointTimings.toMutableList().apply { this[2] = this[1] }
        assertTrue(StayPlaceSuggestions.analyze(original.copy(routePointTimings = unordered)).isEmpty())
    }

    @Test fun existingMemoSuppressesCandidateWithoutRecalibratingPercentile() {
        val original = record(60, 120, 180, 240, 300)
        val annotated = original.copy(routeMemos = listOf(RouteMemo(
            latitude = 37.04, longitude = 127.0, text = "벤치에서 쉬었어요"
        )))
        assertTrue(StayPlaceSuggestions.analyze(annotated).isEmpty())
    }

    @Test fun tiesAreIncludedThenLimitedToThreeSuggestions() {
        assertEquals(3, StayPlaceSuggestions.analyze(record(120, 120, 120, 120)).size)
    }

    @Test fun representativeIsObservedCoordinateWithMostAllocatedTime() {
        val original = record(120)
        val anchor = LatLng(37.0, 127.0)
        val occupied = LatLng(37.00005, 127.0)
        val moved = original.copy(routePoints = listOf(anchor, occupied, occupied, occupied, anchor))
        assertEquals(occupied, StayPlaceSuggestions.analyze(moved).single().position)
    }

    @Test fun revisitsInTheSameRecordAccumulateWithoutCountingTravel() {
        val original = record(60, 30, 60)
        val returned = original.copy(routePoints = original.routePoints.map {
            if (it.latitude > 37.015) LatLng(37.0, 127.0) else it
        })
        assertEquals(120.0, StayPlaceSuggestions.analyze(returned).single().observedSeconds, 0.001)
    }
    @Test fun distanceFallsBackToCoordinatesAndMissingAccuracyIsAllowed() {
        val original = record(120, 120)
        val fallback = original.copy(
            walkDistanceMeters = Float.NaN,
            routePointTimings = original.routePointTimings.map { it!!.copy(accuracyMeters = null) }
        )
        val suggestions = StayPlaceSuggestions.analyze(fallback)
        assertEquals(2, suggestions.size)
        assertEquals(30.022, suggestions.first().radiusMeters, 0.01)
    }

    @Test fun fixedAnchorsDoNotFollowSlowDrift() {
        val original = record(240)
        val drift = original.copy(routePoints = original.routePoints.indices.map {
            LatLng(37.0 + it * 0.0001, 127.0)
        })
        assertTrue(StayPlaceSuggestions.analyze(drift).isEmpty())
    }

}
