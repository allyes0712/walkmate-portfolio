package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.feature.history.domain.displaySpeedSegments
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class RouteSpeedDisplayTest {
    private fun route(distances: List<Double>, gapAfter: Int? = null): HistoryItem {
        var north = 0.0
        var time = 0L
        val points = mutableListOf(LatLng(37.0, 127.0))
        val times = mutableListOf<RoutePointTiming?>(RoutePointTiming(0, 0))
        distances.forEachIndexed { index, distance ->
            north += distance
            time += if (index == gapAfter) 60_000 else 10_000
            points += LatLng(37.0 + north / 111195.0, 127.0)
            times += RoutePointTiming(time, time)
        }
        return HistoryItem(routePoints = points, routePointTimings = times)
    }

    @Test fun timedRouteWithoutGlobalClassificationStillGetsVisibleSpeedSections() {
        val record = route(List(8) { 10.0 } + List(8) { 50.0 })
        val parts = record.displaySpeedSegments()
        assertEquals("slow", parts.first().speedRegime)
        assertEquals("fast", parts.last().speedRegime)
        assertEquals(0.0, parts.first().startPosition, 0.0)
        assertEquals(16.0, parts.last().endPosition, 0.0)
        assertTrue(parts.zipWithNext().all { (a, b) -> a.endPosition == b.startPosition })
    }

    @Test fun savedKdeClassificationTakesPrecedence() {
        val saved = RouteSubRoute("medium", 0.0, 2.0, 0, 20_000, 1, 0)
        assertEquals(listOf(saved), route(listOf(50.0, 50.0)).copy(subRoutes = listOf(saved)).displaySpeedSegments())
    }

    @Test fun gpsGapAndMissingTimesNeverProduceInventedSpeedAcrossGap() {
        val withGap = route(listOf(10.0, 10.0, 10.0), gapAfter = 1).displaySpeedSegments()
        assertEquals(2, withGap.size)
        assertEquals(1.0, withGap.first().endPosition, 0.0)
        assertEquals(2.0, withGap.last().startPosition, 0.0)
        assertTrue(route(listOf(10.0)).copy(routePointTimings = emptyList()).displaySpeedSegments().isEmpty())
    }

    @Test fun untimedRouteWithDistanceAndDurationShowsClearlyLabeledOverallAverage() {
        val record = route(listOf(50.0, 50.0)).copy(
            routePointTimings = emptyList(), walkDistanceMeters = 1_000f,
            walkDurationSeconds = 500
        )
        val segment = record.displaySpeedSegments().single()
        assertEquals("slow", segment.speedRegime)
        assertEquals("route_average_display", segment.classificationSource)
        assertEquals(0.0, segment.startPosition, 0.0)
        assertEquals(2.0, segment.endPosition, 0.0)
    }
}
