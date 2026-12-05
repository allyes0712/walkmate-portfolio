package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.data.RouteSpeedRegimes
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.coordinates
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteSpeedRegimesTest {
    private fun route(speeds: List<Double>): HistoryItem {
        val points = mutableListOf(LatLng(0.0, 0.0))
        var longitude = 0.0
        speeds.forEach { speed ->
            longitude += speed * 60.0 / 111_195.0
            points += LatLng(0.0, longitude)
        }
        return HistoryItem(
            routePoints = points,
            routePointTimings = points.indices.map { index ->
                RoutePointTiming(index * 60_000L, index * 60_000L)
            }
        )
    }

    @Test fun separatesSpeedRunsAndCoversWholeSourceRoute() {
        val item = route(listOf(1.0, 1.0, 1.0, 1.0, 9.0, 9.0, 9.0, 9.0))
        val parts = RouteSpeedRegimes.classify(listOf(item)).getValue(item.id)
        assertEquals(listOf("slow", "fast"), parts.map { it.speedRegime })
        assertEquals(0.0, parts.first().startPosition, 1e-9)
        assertEquals(4.0, parts.first().endPosition, 1e-9)
        assertEquals(parts.first().endPosition, parts.last().startPosition, 1e-9)
        assertEquals(8.0, parts.last().endPosition, 1e-9)
        assertEquals(listOf(4, 4), parts.map { it.windowCount })
    }

    @Test fun singleModeRoutesAreClassifiedWithoutKdePeaks() {
        val walking = route(List(8) { 1.0 })
        val riding = route(List(8) { 5.0 })
        val parts = RouteSpeedRegimes.classify(listOf(walking, riding))
        assertEquals(listOf("slow"), parts.getValue(walking.id).map { it.speedRegime })
        assertEquals(listOf("fast"), parts.getValue(riding.id).map { it.speedRegime })
        assertTrue(parts.values.flatten().all { it.classificationSource == "fixed_walk_fast_10_kmh" })
    }

    @Test fun tenKilometersPerHourSeparatesWalkingFromNonwalking() {
        val item = route(List(4) { 2.7 } + List(4) { 2.9 })
        val parts = RouteSpeedRegimes.classify(listOf(item)).getValue(item.id)
        assertEquals(listOf("slow", "fast"), parts.map { it.speedRegime })
        assertEquals(4.0, parts.first().endPosition, 1e-9)
        assertEquals(8.0, parts.last().endPosition, 1e-9)
    }

    @Test fun twoMinuteSlowGapIsBridgedButLongerGapIsWalking() {
        val shortGap = route(listOf(5.0, 0.0, 0.0, 5.0))
        val longGap = route(listOf(5.0, 0.0, 0.0, 0.0, 5.0))
        val parts = RouteSpeedRegimes.classify(listOf(shortGap, longGap))
        assertEquals(listOf("fast"), parts.getValue(shortGap.id).map { it.speedRegime })
        assertEquals(listOf("fast", "slow", "fast"), parts.getValue(longGap.id).map { it.speedRegime })
        assertEquals(3, parts.getValue(longGap.id)[1].windowCount)
    }

    @Test fun fastGapIsPreservedAndSlowTailDoesNotBridge() {
        val item = route(listOf(1.0, 5.0, 1.0, 1.0, 1.0))
        val parts = RouteSpeedRegimes.classify(listOf(item)).getValue(item.id)
        assertEquals(listOf("slow", "fast", "slow"), parts.map { it.speedRegime })
        assertEquals(3, parts.last().windowCount)
    }

    @Test fun sparseGpsWindowsUseTheSameSpeedRule() {
        val item = route(listOf(5.0, 0.0, 5.0))
        val parts = RouteSpeedRegimes.classify(listOf(item)).getValue(item.id)
        assertEquals(listOf("fast"), parts.map { it.speedRegime })
        assertEquals(3, parts.single().sparseWindowCount)
    }

    @Test fun longGpsGapDoesNotInventWalkingOrDrivingSpeed() {
        val item = route(listOf(5.0)).copy(routePointTimings = listOf(
            RoutePointTiming(0L, 0L), RoutePointTiming(300_000L, 300_000L)
        ))
        assertTrue(RouteSpeedRegimes.classify(listOf(item)).getValue(item.id).isEmpty())
    }

    @Test fun longGpsGapSeparatesKnownSections() {
        val item = route(listOf(5.0, 0.0, 1.0)).copy(routePointTimings = listOf(
            RoutePointTiming(0L, 0L), RoutePointTiming(60_000L, 60_000L),
            RoutePointTiming(360_000L, 360_000L), RoutePointTiming(420_000L, 420_000L)
        ))
        val parts = RouteSpeedRegimes.classify(listOf(item)).getValue(item.id)
        assertEquals(listOf("fast", "slow"), parts.map { it.speedRegime })
        assertEquals(1.0, parts.first().endPosition, 1e-9)
        assertEquals(2.0, parts.last().startPosition, 1e-9)
    }

    @Test fun finalPartialWindowAtLargestTimestampKeepsTheCrossingSegment() {
        val end = Long.MAX_VALUE
        val item = route(listOf(5.0, 0.0)).copy(routePointTimings = listOf(
            RoutePointTiming(end - 90_000L, 0), RoutePointTiming(end - 20_000L, 70_000L),
            RoutePointTiming(end, 90_000L)
        ))
        val parts = RouteSpeedRegimes.classify(listOf(item)).getValue(item.id)
        assertEquals(listOf("fast", "slow"), parts.map { it.speedRegime })
        assertEquals(60.0 / 70.0, parts.first().endPosition, 1e-9)
        assertEquals(end, parts.last().endEpochMs)
    }

    @Test fun oldRouteWithoutTimingRetainsOnlyItsManualClassification() {
        val timed = route(listOf(5.0))
        val auto = RouteSpeedRegimes.classify(listOf(timed)).getValue(timed.id).single()
        val manual = auto.copy(classificationSource = "manual")
        val legacy = timed.copy(subRoutes = listOf(auto, manual), routePointTimings = emptyList())
        assertEquals(listOf(manual), RouteSpeedRegimes.subRoutesForStorage(legacy))
    }

    @Test fun adjacentSubRoutesShareInterpolatedMapBoundary() {
        val item = route(List(8) { 1.0 })
        val first = com.example.chatagent.feature.history.domain.RouteSubRoute("slow", 0.0, 2.5, 0, 0, 1, 0)
        val second = first.copy(speedRegime = "fast", startPosition = 2.5, endPosition = 8.0)
        assertEquals(first.coordinates(item.routePoints).last(), second.coordinates(item.routePoints).first())
        assertEquals(item.routePoints.first(), first.coordinates(item.routePoints).first())
        assertEquals(item.routePoints.last(), second.coordinates(item.routePoints).last())
    }
}
