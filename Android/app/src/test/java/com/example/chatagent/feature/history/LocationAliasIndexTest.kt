package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.data.alias.LocationAliasNormalizer
import com.example.chatagent.feature.history.data.alias.RouteAliasCellPlanner
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationAliasIndexTest {
    @Test
    fun fixedGridMatchesOfflinePrototype() {
        val cell = RouteAliasCellPlanner.cellFor(LatLng(37.48030030867478, 126.8820313127552))
        assertEquals("225353:83352", cell.cellId)
    }

    @Test
    fun ordinaryWalkStoresSlowCoverageCells() {
        val plan = RouteAliasCellPlanner.plan(
            HistoryItem(
                id = "walk",
                isWalkRecord = true,
                routePoints = listOf(
                    LatLng(37.4760, 126.9595),
                    LatLng(37.4764, 126.9595),
                    LatLng(37.4768, 126.9596)
                )
            )
        )
        assertTrue(plan.cells.isNotEmpty())
        assertTrue(plan.historyCells.all { it.role == "SLOW" })
        assertTrue(plan.historyCells.sumOf { it.distanceMeters.toDouble() } > 50.0)
    }

    @Test
    fun tenKilometersPerHourIsNotIndexedAsWalkingCoverage() {
        val start = LatLng(37.0, 127.0)
        val end = LatLng(37.0 + 30.0 / 111_195.0, 127.0)
        val plan = RouteAliasCellPlanner.plan(HistoryItem(
            routePoints = listOf(start, end),
            routePointTimings = listOf(RoutePointTiming(0L, 0L), RoutePointTiming(10_000L, 10_000L))
        ))
        assertEquals(setOf("FAST_DEPARTURE", "FAST_ARRIVAL"), plan.historyCells.map { it.role }.toSet())
        assertFalse(plan.historyCells.any { it.role == "SLOW" })
    }

    @Test
    fun longGpsGapDoesNotCreateWalkingCoverage() {
        val plan = RouteAliasCellPlanner.plan(HistoryItem(
            routePoints = listOf(LatLng(37.0, 127.0), LatLng(37.001, 127.0)),
            routePointTimings = listOf(RoutePointTiming(0L, 0L), RoutePointTiming(300_000L, 300_000L))
        ))
        assertEquals(setOf("FAST_DEPARTURE", "FAST_ARRIVAL"), plan.historyCells.map { it.role }.toSet())
    }

    @Test
    fun sparseJumpStoresOnlyFastAnchors() {
        val plan = RouteAliasCellPlanner.plan(
            HistoryItem(
                id = "recovered",
                isWalkRecord = true,
                routePoints = listOf(
                    LatLng(37.48, 126.88),
                    LatLng(35.18, 129.08)
                )
            )
        )
        assertEquals(setOf("FAST_DEPARTURE", "FAST_ARRIVAL"), plan.historyCells.map { it.role }.toSet())
        assertFalse(plan.historyCells.any { it.role == "SLOW" })
    }

    @Test
    fun contiguousSparseRouteStoresOnlyOverallFastAnchors() {
        val plan = RouteAliasCellPlanner.plan(
            HistoryItem(
                id = "vehicle-like",
                isWalkRecord = true,
                routePoints = listOf(
                    LatLng(37.48, 126.88),
                    LatLng(37.58, 126.98),
                    LatLng(37.68, 127.08),
                    LatLng(37.78, 127.18)
                )
            )
        )

        assertEquals(2, plan.historyCells.size)
        assertEquals(listOf("FAST_DEPARTURE", "FAST_ARRIVAL"), plan.historyCells.map { it.role })
    }

    @Test
    fun locationEvidenceAndAliasUseSameNormalization() {
        assertEquals("서울특별시관악구낙성대로", LocationAliasNormalizer.normalize("대한민국 서울특별시 관악구 낙성대로"))
        assertEquals("낙성대입구", LocationAliasNormalizer.normalize("낙성대 입구"))
        assertEquals(
            LocationAliasNormalizer.stableId("FEATURE", "낙성대입구"),
            LocationAliasNormalizer.stableId("FEATURE", "낙성대입구")
        )
    }
}
