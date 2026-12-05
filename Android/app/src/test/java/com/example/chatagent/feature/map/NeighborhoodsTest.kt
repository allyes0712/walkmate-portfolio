package com.example.chatagent.feature.map

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteSubRoute
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.map.domain.Neighborhoods
import com.example.chatagent.feature.map.domain.OpticsXi
import com.example.chatagent.feature.map.domain.MobilityClusters
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class NeighborhoodsTest {
    private fun route(id: String, regime: String, meters: Int = 1200): HistoryItem {
        val points = (0..meters step 20).map { north -> LatLng(37.0 + north / 111_195.0, 127.0) }
        return HistoryItem(id = id, routePoints = points,
            subRoutes = listOf(RouteSubRoute(regime, 0.0, points.lastIndex.toDouble(),
                0, 0, 1, 0)))
    }

    @Test fun insufficientRepresentativesDoNotBecomeNeighborhoods() {
        assertTrue(Neighborhoods.reconcile(listOf(route("short", "slow", 200)), emptyList()).isEmpty())
    }

    @Test fun slowAndFastRemainInSeparateCombinedGroups() {
        val groups = Neighborhoods.reconcile(listOf(route("walk", "slow"), route("ride", "fast")), emptyList())
        assertTrue(groups.any { it.speedRegime == "slow_medium" && "walk" in it.recordIds })
        assertTrue(groups.any { it.speedRegime == "medium_fast" && "ride" in it.recordIds })
        assertTrue(groups.none { it.recordIds.containsAll(setOf("walk", "ride")) })
        val oldSlowName = groups.first { it.speedRegime == "slow_medium" }.copy(alias = "도보 구역")
        val onlyFast = Neighborhoods.reconcile(listOf(route("ride", "fast")), listOf(oldSlowName))
        assertTrue(onlyFast.any { it.speedRegime == "medium_fast" && it.recordIds.isNotEmpty() && it.alias.isEmpty() })
    }

    @Test fun legacyMediumRouteOnlyParticipatesInNonwalkingGroup() {
        val groups = Neighborhoods.reconcile(listOf(route("walk", "slow"), route("middle", "medium"),
            route("ride", "fast")), emptyList())
        assertTrue(groups.any { it.speedRegime == "medium_fast" && "middle" in it.recordIds })
        assertTrue(groups.none { it.speedRegime == "slow_medium" && "middle" in it.recordIds })
    }

    @Test fun nonwalkingDiameterCapAllowsWiderActivityAreaThanRouteLength() {
        val outward = (0..1200 step 20).map { LatLng(37.0 + it / 111_195.0, 127.0) }
        val points = outward + outward.asReversed().drop(1)
        val record = HistoryItem(id = "round-trip", routePoints = points,
            subRoutes = listOf(RouteSubRoute("fast", 0.0, points.lastIndex.toDouble(), 0, 0, 1, 0)))
        val clusters = MobilityClusters.analyze(listOf(record))
        assertTrue(clusters.isNotEmpty())
        assertTrue(clusters.all { it.capMeters > 3500.0 })
    }

    @Test fun nearbyNonwalkingCorridorsJoinOneActivityArea() {
        val first = route("ride-a", "fast")
        val longitudeOffset = 260.0 / (111_195.0 * kotlin.math.cos(Math.toRadians(37.0)))
        val second = route("ride-b", "fast").let { record ->
            record.copy(routePoints = record.routePoints.map { point ->
                LatLng(point.latitude, point.longitude + longitudeOffset)
            })
        }
        val nonwalking = MobilityClusters.analyze(listOf(first, second))
        assertTrue(nonwalking.any { it.records.containsAll(setOf("ride-a", "ride-b")) })

        val walking = MobilityClusters.analyze(listOf(
            first.copy(id = "walk-a", subRoutes = first.subRoutes.map { it.copy(speedRegime = "slow") }),
            second.copy(id = "walk-b", subRoutes = second.subRoutes.map { it.copy(speedRegime = "slow") })
        ))
        assertTrue(walking.none { it.records.containsAll(setOf("walk-a", "walk-b")) })
    }

    @Test fun opticsXiFindsSeparateDenseAreasAndLeavesRemoteNoise() {
        val first = (0..59).map { OpticsXi.Point((it % 10) * 10.0, (it / 10) * 10.0) }
        val second = first.map { OpticsXi.Point(it.x + 1000, it.y) }
        val labels = OpticsXi.labels(first + second + OpticsXi.Point(5000.0, 5000.0),
            minClusterSize = 20, maxEps = 150.0)
        assertTrue(labels.take(60).any { it >= 0 })
        assertTrue(labels.drop(60).take(60).any { it >= 0 })
        assertEquals(-1, labels.last())
        assertNotEquals(labels.take(60).first { it >= 0 }, labels.drop(60).take(60).first { it >= 0 })
    }

    @Test fun qualifyingSlowRouteCreatesCluster() {
        val groups = Neighborhoods.reconcile(listOf(route("walk", "slow")), emptyList())
        assertTrue(groups.any { "walk" in it.recordIds })
        assertTrue(MobilityClusters.analyze(listOf(route("walk", "slow")))
            .any { it.cellIds.isNotEmpty() })
    }

    @Test fun timedWalkingRouteUsesBinarySpeed() {
        val base = route("timed", "slow")
        val unclassified = base.copy(subRoutes = emptyList(),
            routePointTimings = base.routePoints.indices.map { index ->
                RoutePointTiming(1_000_000L + index * 10_000L, index * 10_000L)
            })
        val groups = Neighborhoods.reconcile(listOf(unclassified), emptyList())
        assertTrue(groups.any { it.speedRegime == "slow_medium" && "timed" in it.recordIds })
        assertTrue(groups.none { it.speedRegime == "medium_fast" && "timed" in it.recordIds })
    }

    @Test fun timedFastRouteIsNotWalking() {
        val base = route("fast-timed", "fast")
        val unclassified = base.copy(subRoutes = emptyList(),
            routePointTimings = base.routePoints.indices.map { index ->
                RoutePointTiming(1_000_000L + index * 5_000L, index * 5_000L)
            })
        val groups = Neighborhoods.reconcile(listOf(unclassified), emptyList())
        assertTrue(groups.any { it.speedRegime == "medium_fast" && "fast-timed" in it.recordIds })
        assertTrue(groups.none { it.speedRegime == "slow_medium" && "fast-timed" in it.recordIds })
    }
}
