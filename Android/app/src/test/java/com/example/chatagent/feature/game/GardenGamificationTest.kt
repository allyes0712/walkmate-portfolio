package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.application.GardenProgressStore
import com.example.chatagent.feature.game.application.GardenSession
import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenGamificationTest {
    private fun board(level: Int = 3, kind: Int = 0) = MergeGarden(
        plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) level else 0 },
        kinds = List(MergeGarden.PLOT_COUNT) { if (it < 2) kind else 0 },
        colors = List(MergeGarden.PLOT_COUNT) { if (it < 2 && kind != 0) 0xFFFFCC00.toInt() else 0 },
        coins = 70, energy = 64)

    @Test fun eachMergeUsesItsStageCostWhileMovingCostsNothing() {
        val emptyEnergy = board().copy(energy = 0)
        assertEquals(emptyEnergy, emptyEnergy.combineOrMove(0, 1))
        assertEquals(3, emptyEnergy.combineOrMove(0, 35).plots[35])
        val merged = board().combineOrMove(0, 1)
        assertEquals(60L, merged.energy)
        assertEquals(70L, merged.coins)
        assertEquals(4, merged.plots[1])
        assertEquals(merged, merged.combineOrMove(0, 1))
    }

    @Test fun everyGrowthStageAndTerminalLevelMatchesItsBranch() {
        for (kind in 0..2) {
            val max = if (kind == 0) 6 else 5
            for (level in 1 until max) assertEquals(level + 1, board(level, kind).combineOrMove(0, 1).plots[1])
            val terminal = board(max, kind)
            assertEquals(terminal, terminal.combineOrMove(0, 1))
        }
    }

    @Test fun decoratingAndReturningTransferRatherThanDuplicatePlants() {
        val original = board(4, 2)
        val placed = original.decorate(0, 20)
        assertEquals(0, placed.plots[0])
        assertEquals(original.plantAt(0), placed.field.items[20])
        assertEquals(original.coins, placed.coins)
        assertEquals(original.energy, placed.energy)
        assertEquals(placed, placed.decorate(1, 20))
        val moved = placed.copy(field = placed.field.move(20, 38))
        assertNull(moved.field.items[20])
        assertEquals(original, moved.returnToBoard(38))
        assertEquals(board(2), board(2).decorate(0, 0))
    }

    @Test fun fieldMovesNeverMergeAndFullBoardCannotLoseDecorations() {
        val placed = board(5).placeInField(GardenLocation.Board(0), FieldPosition(-120f, -240f))
            .placeInField(GardenLocation.Board(1), FieldPosition(120f, -240f))
        assertNotNull(placed.field.items[0])
        assertNotNull(placed.field.items[1])
        assertEquals(placed.field, placed.field.move(0, 1))
        val full = placed.copy(plots = List(MergeGarden.PLOT_COUNT) { 1 })
        assertEquals(full, full.returnToBoard(0))
    }

    @Test fun harvestingYieldsSeparateResourcesOnlyOnce() {
        val tree = board(6).decorate(0, 20).harvestField(20)
        assertEquals(100L, tree.wood)
        assertEquals(0L, tree.flowers)
        assertEquals(70L, tree.coins)
        assertEquals(tree, tree.harvestField(20))
        for (level in 3..5) {
            val flower = board(level, 1).harvest(0)
            assertEquals(listOf(5L, 10L, 30L)[level - 3], flower.flowers)
            assertEquals(0L, flower.wood)
            assertEquals(flower, flower.harvest(0))
        }
    }

    @Test fun walletBoardAndFieldRoundTripTogether() {
        val garden = board(6).placeInField(GardenLocation.Board(0), FieldPosition(-120f, -240f))
            .copy(energy = 172, wood = 3, flowers = 8)
        assertNotNull(garden.field.items[0])
        assertEquals(garden, GardenSaveCodec.decode(GardenSaveCodec.encode(garden)))
    }

    @Test fun versionFiveKeepsHomePlantsAndSeedDeadlineWithoutDuplicatingThem() {
        val levels = List(40) { when (it) { 0 -> -1; 1 -> 4; 2 -> 5; 3 -> 4; else -> 0 } }
        val kinds = List(40) { if (it == 3) 1 else 0 }
        val colors = List(40) { if (it == 3) 0xFFFFCC00.toInt() else 0 }
        val deadlines = List(40) { if (it == 0) 12_000L else 0L }
        val saved = "5|${levels.joinToString(",")}|2302|12|3|${kinds.joinToString(",")}|${colors.joinToString(",")}|${deadlines.joinToString(",")}"
        val migrated = GardenSaveCodec.decode(saved)
        assertEquals(listOf(0, 5, 6, 5), migrated.field.plots.take(4))
        assertEquals(listOf(-1, 0, 0, 0), migrated.plots.take(4))
        assertEquals(12_000L, migrated.sproutsAtMillis[0])
        assertEquals(2302L, migrated.coins)
    }

    @Test fun distancePaysEnergyAndTimePaysGoldWithInvalidDistanceRejected() {
        val reward = WalkRewardCalculator.calculate(RewardableWalk("walk", 900,
            listOf(WalkTimeInterval(0, 300_000)), 1250.0))!!
        assertEquals(125L, reward.energy)
        assertEquals(100L, reward.coins)
        for (distance in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY))
            assertEquals(0L, WalkRewardCalculator.calculate(RewardableWalk("walk", 60, distanceMeters = distance))!!.energy)
    }

    @Test fun legacyPaidWalksGetEnergyOnceWithoutRepeatingGoldAndResetKeepsReceipts() {
        var saved = GardenProgress(MergeGarden(coins = 2302), setOf("old"))
        val store = object : GardenProgressStore {
            override fun load() = saved
            override fun save(progress: GardenProgress) { saved = progress }
        }
        val walk = RewardableWalk("old", 600, distanceMeters = 2000.0)
        val session = GardenSession(store)
        assertEquals(0L, session.creditWalks(listOf(walk, walk)))
        assertEquals(100L, session.garden.coins)
        assertEquals(200L, session.garden.energy)
        val restart = GardenSession(store)
        restart.creditWalks(listOf(walk))
        assertEquals(200L, restart.garden.energy)
        restart.resetGarden()
        restart.creditWalks(listOf(walk))
        assertEquals(100L, restart.garden.coins)
        assertEquals(200L, restart.garden.energy)
    }
}
