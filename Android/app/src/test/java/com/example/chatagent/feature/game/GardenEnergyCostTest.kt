package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class GardenEnergyCostTest {
    private fun pair(level: Int, kind: Int, energy: Long) = MergeGarden(
        plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) level else 0 },
        kinds = List(MergeGarden.PLOT_COUNT) { if (it < 2) kind else 0 },
        energy = energy, coins = 100)

    @Test fun eachStageChargesDoubleAndInsufficientEnergyLeavesBothItemsAndWalletIntact() {
        for ((level, cost) in listOf(1 to 1L, 2 to 2L, 3 to 4L, 4 to 8L, 5 to 16L)) {
            for (kind in 0..2) {
                if (level >= MergeGarden.maxLevel(kind)) continue
                val short = pair(level, kind, cost - 1)
                assertFalse(short.canCombineOrMove(0, 1))
                assertEquals(short, short.combineOrMove(0, 1))
                val exact = pair(level, kind, cost)
                assertTrue(exact.canCombineOrMove(0, 1))
                val merged = exact.combineOrMove(0, 1)
                assertEquals(0L, merged.energy)
                assertEquals(exact.coins, merged.coins)
                assertEquals(0, merged.plots[0])
                assertEquals(level + 1, merged.plots[1])
                assertEquals(1, merged.merges)
            }
        }
    }

    @Test fun seedsCostNoEnergyAndFiveGoldAndFailedPlantingSpendsNeither() {
        val before = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, energy = 0, coins = 5)
        val planted = before.plantRandom(0, List(5) { 0xFFFFCC00.toInt() }, 1000, Random(0))
        assertEquals(MergeGarden.SEED, planted.plots[0])
        assertEquals(0L, planted.energy)
        assertEquals(0L, planted.coins)
        for (poor in listOf(before.copy(coins = 4)))
            assertEquals(poor, poor.plantRandom(0, List(5) { 0xFFFFCC00.toInt() }, 1000))
        assertEquals(0L, planted.growSeeds(11_000).energy)
        val funded = before.copy(energy = 10).plantRandom(0, List(5) { 0xFFFFCC00.toInt() }, 1000)
        assertEquals(10L, funded.energy)
    }

    @Test fun warehouseMergesUseTheSameCostButMovesRemainFreeWithNoEnergy() {
        val plant = GardenPlant(4, 0, 0)
        val before = pair(4, 0, 8).copy(
            plots = List(MergeGarden.PLOT_COUNT) { if (it == 1) 4 else 0 },
            warehouse = List(12) { if (it == 0) plant else null })
        val merged = before.transfer(GardenLocation.Warehouse(0), GardenLocation.Board(1))
        assertNull(merged.warehouse[0])
        assertEquals(5, merged.plots[1])
        assertEquals(0L, merged.energy)
        val poor = before.copy(energy = 7)
        assertEquals(poor, poor.transfer(GardenLocation.Warehouse(0), GardenLocation.Board(1)))
        val free = before.copy(energy = 0).transfer(GardenLocation.Warehouse(0), GardenLocation.Board(0))
        assertEquals(4, free.plots[0])
        assertEquals(0L, free.energy)
    }
}
