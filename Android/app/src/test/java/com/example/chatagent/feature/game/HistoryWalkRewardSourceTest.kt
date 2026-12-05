package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.HistoryWalkRewardSource
import com.example.chatagent.feature.game.domain.RewardableWalk
import com.example.chatagent.feature.game.domain.WalkTimeInterval
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.RouteSubRoute
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistoryWalkRewardSourceTest {
    @Test fun mapsOnlySavedWalksAndFastIntervalsWithoutCalculatingRewards() = runBlocking {
        val walk = HistoryItem(id = "walk-1", isWalkRecord = true, walkDurationSeconds = 600, walkDistanceMeters = 1250f,
            subRoutes = listOf(
                RouteSubRoute("slow", 0.0, 0.5, 0, 120_000, 1, 0),
                RouteSubRoute("FAST", 0.5, 1.0, 120_000, 300_000, 1, 0)
            ))
        val source = HistoryWalkRewardSource(flowOf(
            listOf(HistoryItem(id = "note"), walk.copy(id = ""), walk),
            listOf(walk.copy(walkDurationSeconds = 900))
        ))
        assertEquals(listOf(
            listOf(RewardableWalk("walk-1", 600, listOf(WalkTimeInterval(120_000, 300_000)), distanceMeters = 1250.0)),
            listOf(RewardableWalk("walk-1", 900, listOf(WalkTimeInterval(120_000, 300_000)), distanceMeters = 1250.0))
        ), source.walks.toList())
    }
}
