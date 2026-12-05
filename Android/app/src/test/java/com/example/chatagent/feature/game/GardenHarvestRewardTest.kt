package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenHarvestRewardTest {
    private fun board(level: Int, kind: Int) = MergeGarden(
        plots = List(MergeGarden.PLOT_COUNT) { if (it == 0) level else 0 },
        kinds = List(MergeGarden.PLOT_COUNT) { if (it == 0) kind else 0 },
        colors = List(MergeGarden.PLOT_COUNT) { if (it == 0 && kind != 0) 0xFFFFCC00.toInt() else 0 },
        coins = 7, wood = 3, flowers = 4, energy = 9)

    @Test fun eachStagePaysTheSameResourceOnBoardAndFieldExactlyOnce() {
        for (kind in 0..2) for (level in 1..MergeGarden.maxLevel(kind)) {
            val original = board(level, kind)
            val boardResult = original.harvest(0)
            val fieldBefore = original.placeInField(GardenLocation.Board(0), FieldPosition(0f, -130f))
            assertNotNull(fieldBefore.field.items[0])
            val fieldResult = fieldBefore.harvestField(0)
            val amount = if (level <= 2) listOf(10L, 20L)[level - 1]
                else if (kind == 0) listOf(10L, 20L, 50L, 100L)[level - 3]
                else listOf(5L, 10L, 30L)[level - 3]
            for (result in listOf(boardResult, fieldResult)) {
                assertEquals(7L + if (level <= 2) amount else 0, result.coins)
                assertEquals(3L + if (level >= 3 && kind == 0) amount else 0, result.wood)
                assertEquals(4L + if (level >= 3 && kind != 0) amount else 0, result.flowers)
                assertEquals(9L, result.energy)
                assertNull(result.plantAt(0))
                assertNull(result.field.items[0])
                assertEquals(1, result.harvestedTrees)
                assertEquals(result, result.harvest(0))
                assertEquals(result, result.harvestField(0))
                assertEquals(result, GardenSaveCodec.decode(GardenSaveCodec.encode(result)))
            }
        }
    }

    @Test fun seedsCannotBeHarvestedAndAllWalletsSaturateWithoutOverflow() {
        for (kind in 0..2) {
            val seed = GardenPlant(MergeGarden.SEED, kind, 0, 10000)
            assertFalse(seed.canHarvest)
            val growing = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 },
                field = GardenField(items = List(40) { if (it == 0) seed else null }))
            assertEquals(growing, growing.harvestField(0))
        }
        for ((level, kind) in listOf(1 to 0, 2 to 2, 6 to 0, 5 to 1)) {
            val original = board(level, kind).copy(coins = Long.MAX_VALUE - 5,
                wood = Long.MAX_VALUE - 5, flowers = Long.MAX_VALUE - 5)
            val result = original.harvest(0)
            assertEquals(if (level <= 2) Long.MAX_VALUE else original.coins, result.coins)
            assertEquals(if (level >= 3 && kind == 0) Long.MAX_VALUE else original.wood, result.wood)
            assertEquals(if (level >= 3 && kind != 0) Long.MAX_VALUE else original.flowers, result.flowers)
        }
    }
}
