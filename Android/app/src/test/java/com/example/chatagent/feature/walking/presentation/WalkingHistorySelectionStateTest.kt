package com.example.chatagent.feature.walking.presentation

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.presentation.map.model.HistoryCluster
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import com.example.chatagent.feature.history.domain.RoutePointTiming
import com.example.chatagent.feature.history.domain.stay.StayPlaceSuggestions
import org.junit.Test

class WalkingHistorySelectionStateTest {
    @Test
    fun landmarkTreeSelectsEveryRecordInItsDenseGroup() {
        val first = HistoryItem(id = "walk-1")
        val second = HistoryItem(id = "walk-2")
        val clusters = listOf(
            HistoryCluster("place-1", LatLng(37.0, 127.0), "첫 장소", listOf(first)),
            HistoryCluster("place-2", LatLng(37.001, 127.001), "둘째 장소", listOf(second))
        )
        val treePosition = LatLng(37.0005, 127.0005)
        val state = WalkingHistorySelectionState()

        state.selectMapPoint(
            pointId = "landmark-tree-1",
            clusters = clusters,
            focusCluster = {},
            groupedRecordIds = setOf(first.id, second.id),
            groupPosition = treePosition
        )

        assertEquals("landmark-tree-1", state.selectedCluster?.id)
        assertEquals(treePosition, state.selectedCluster?.position)
        assertEquals(setOf(first.id, second.id), state.selectedCluster?.records?.map { it.id }?.toSet())
    }
    @Test
    fun treeSelectionOffersStaysWithoutAnIndividualRecordId() {
        val point = LatLng(37.0, 127.0)
        val walk = HistoryItem(
            id = "walk", walkDistanceMeters = 1000f,
            routePoints = List(5) { point },
            routePointTimings = List(5) { RoutePointTiming(1_000_000L + it * 30_000L, it * 30_000L) }
        )
        val clusters = listOf(HistoryCluster("place", point, "", listOf(walk)))
        val state = WalkingHistorySelectionState()
        state.selectMapPoint(walk.id, clusters, {})
        assertNull(state.selectedRecordId)
        val selected = resolveSelectedRouteRecords(listOf(walk), state.selectedCluster, state.selectedRecordId)
        assertEquals(listOf(walk.id), selected.map { it.id })
        assertEquals(1, selected.flatMap(StayPlaceSuggestions::analyze).size)
        state.clearSelection()
        assertEquals(emptyList<HistoryItem>(), resolveSelectedRouteRecords(listOf(walk), state.selectedCluster, state.selectedRecordId))
    }

}
