package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.domain.MergeGarden
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MergeGardenTest {
    private val palette = listOf(0xFFFF6666.toInt(), 0xFFFFCC00.toInt(), 0xFF4488FF.toInt(),
        0xFF44AA66.toInt(), 0xFF8E8E8E.toInt())
    private fun board(vararg plants: Pair<Int, Int>) = MergeGarden(
        plots = MutableList(MergeGarden.PLOT_COUNT) { 0 }.apply {
            plants.forEach { (index, level) -> this[index] = level }
        }, energy = 10
    )

    private fun assertSwapped(before: MergeGarden, from: Int, to: Int) {
        val after = before.combineOrMove(from, to)
        assertEquals(before.plantAt(from), after.plantAt(to))
        assertEquals(before.plantAt(to), after.plantAt(from))
        assertEquals(before.coins, after.coins)
        assertEquals(before.energy, after.energy)
        assertEquals(before.merges, after.merges)
    }

    @Test fun matchingPlantsGrowAtDestinationAndSpendStageEnergy() {
        val before = board(0 to 2, 15 to 2)
        val after = before.combineOrMove(0, 15)
        assertEquals(0, after.plots[0])
        assertEquals(3, after.plots[15])
        assertEquals(0L, after.coins)
        assertEquals(8L, after.energy)
        assertEquals(1, after.merges)
        assertEquals(after, after.combineOrMove(0, 15))
        assertEquals(2, before.plots[0])
    }

    @Test fun emptyDestinationMovesWithoutReward() {
        val after = board(3 to 4).combineOrMove(3, 8)
        assertEquals(0, after.plots[3])
        assertEquals(4, after.plots[8])
        assertEquals(0L, after.coins)
        assertEquals(0, after.merges)
    }

    @Test fun invalidMovesDoNotDeletePlantsOrGrantRewards() {
        val original = board(0 to 1, 1 to 2, 2 to 6, 3 to 6)
        assertSwapped(original, 0, 1)
        listOf(0 to 0, 2 to 3, 4 to 0, -1 to 0, 0 to MergeGarden.PLOT_COUNT).forEach { (from, to) ->
            assertEquals(original, original.combineOrMove(from, to))
        }
    }

    @Test fun plantingNeverOverwritesOccupiedOrFullPlots() {
        val full = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 1 })
        assertTrue(full.emptyPlots.isEmpty())
        assertEquals(full, full.plant(3))
        assertEquals(full, full.plant(MergeGarden.PLOT_COUNT))
        assertEquals(1, board().plant(7).plots[7])
    }

    @Test fun grassAndTreesCanBeHarvestedAndRewardIsNotRepeatable() {
        val before = board(0 to 5, 1 to 4)
        assertEquals(20L, before.harvest(1).wood)
        val after = before.harvest(0)
        assertEquals(0, after.plots[0])
        assertEquals(0L, after.coins)
        assertEquals(1, after.harvestedTrees)
        assertEquals(50L, after.wood)
        assertEquals(after, after.harvest(0))
    }

    @Test fun fullGrassBoardCanMergeWithoutAnEmptyPlot() {
        // Matching grass can merge directly even when all plots are occupied.
        val full = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { it % 4 + 1 }, energy = 2)
        val after = full.combineOrMove(0, 4)
        assertEquals(1, after.emptyPlots.size)
        assertEquals(2, after.plots[4])
    }

    @Test fun newBorderPlotsSupportPlantingAndMerging() {
        val after = board().plant(0).plant(35).combineOrMove(0, 35)
        assertEquals(2, after.plots[35])
        assertEquals(0, after.plots[0])
    }

    @Test fun spawnRollsGiveEightyTenTenAndUseOnlyTheProvidedPalette() {
        assertEquals(mapOf(0 to 80, 1 to 10, 2 to 10),
            (0..99).map(MergeGarden::kindForRoll).groupingBy { it }.eachCount())
        val random = Random(42)
        val spawned = List(100) { board().copy(coins = 5).plantRandom(35, palette, 1_000, random) }
        val flowers = spawned.filter { it.kinds[35] != MergeGarden.GRASS }
        assertEquals(palette.toSet(), flowers.map { it.colors[35] }.toSet())
        assertTrue(spawned.filter { it.kinds[35] == MergeGarden.GRASS }.all { it.colors[35] == 0 })
        assertEquals(setOf(0, 1, 2), spawned.map { it.kinds[35] }.toSet())
        assertTrue(spawned.all { it.plots[35] == MergeGarden.SEED && it.emptyPlots.size == MergeGarden.PLOT_COUNT - 1 && it.coins == 0L })
    }

    @Test fun plantingCostsFiveAndCannotSpendWhenPoorOccupiedOrFull() {
        val before = board().copy(coins = 9)
        val planted = before.plantRandom(0, palette, 1_000, Random(42))
        assertEquals(4L, planted.coins)
        assertEquals(MergeGarden.SEED, planted.plots[0])
        assertEquals(planted, planted.plantRandom(1, palette, 1_000))
        val occupied = board(0 to 1).copy(coins = 100)
        assertEquals(occupied, occupied.plantRandom(0, palette, 1_000))
        val full = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 1 }, coins = 100)
        assertEquals(full, full.plantRandom(0, palette, 1_000))
        assertEquals(before, before.plantRandom(-1, palette, 1_000))
    }

    @Test fun flowerMovesAndMergesRetainKindAndDestinationColor() {
        val before = board().plant(0, MergeGarden.DAISY, palette[0])
            .plant(1, MergeGarden.DAISY, palette[0])
        val moved = before.combineOrMove(0, 35)
        assertEquals(MergeGarden.DAISY, moved.kinds[35])
        assertEquals(palette[0], moved.colors[35])
        val merged = moved.combineOrMove(35, 1)
        assertEquals(2, merged.plots[1])
        assertEquals(MergeGarden.DAISY, merged.kinds[1])
        assertEquals(palette[0], merged.colors[1])
        assertEquals(0, merged.kinds[35])
        assertEquals(0, merged.colors[35])
        assertEquals(0L, merged.coins)
        assertEquals(9L, merged.energy)
    }

    @Test fun flowersOfDifferentColorsSwapWithoutMergingOrAwardingCoins() {
        listOf(MergeGarden.DAISY, MergeGarden.TULIP).forEach { kind ->
            val before = board().plant(0, kind, palette[0]).plant(1, kind, palette[2])
                .copy(plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) 3 else 0 })
            assertTrue(before.canCombineOrMove(0, 1))
            assertSwapped(before, 0, 1)
            assertEquals(0L, before.coins)
        }
    }

    @Test fun differentKindsDoNotMergeEvenWithMatchingLevelAndColor() {
        val before = board().plant(0, MergeGarden.DAISY, palette[0])
            .plant(1, MergeGarden.TULIP, palette[0]).plant(2, MergeGarden.GRASS, palette[0])
            .copy(plots = List(MergeGarden.PLOT_COUNT) { if (it < 3) 3 else 0 })
        assertSwapped(before, 0, 1)
        assertSwapped(before, 0, 2)
    }

    @Test fun bothSproutStagesMergeAcrossAllKindsAndColorsKeepingDestinationIdentity() {
        for (level in 1..2) for (sourceKind in 0..2) for (targetKind in 0..2) {
            val before = board().plant(0, sourceKind, palette[0]).plant(1, targetKind, palette[2])
                .copy(plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) level else 0 })
            assertTrue(before.canCombineOrMove(0, 1))
            val after = before.combineOrMove(0, 1)
            assertEquals(level + 1, after.plots[1])
            assertEquals(targetKind, after.kinds[1])
            assertEquals(before.colors[1], after.colors[1])
            assertEquals(0, after.plots[0])
            assertEquals(0, after.kinds[0])
            assertEquals(0, after.colors[0])
            assertEquals(before.energy - (1L shl (level - 1)), after.energy)
            assertEquals(before.coins, after.coins)
        }
    }

    @Test fun mixedSproutsStillRequireMatchingStagesAndEnergy() {
        val before = board().plant(0, MergeGarden.GRASS).plant(1, MergeGarden.TULIP, palette[0])
        val differentStages = before.copy(plots = before.plots.toMutableList().apply { this[1] = 2 })
        assertSwapped(differentStages, 0, 1)
        val exhausted = before.copy(energy = 0)
        assertEquals(exhausted, exhausted.combineOrMove(0, 1))
        assertEquals(1, exhausted.combineOrMove(0, 35).plots[35])
    }

    @Test fun fullyGrownFlowersCanBeHarvestedAndClearTheirMetadata() {
        val before = board(0 to 4).copy(
            kinds = List(MergeGarden.PLOT_COUNT) { if (it == 0) MergeGarden.TULIP else 0 },
            colors = List(MergeGarden.PLOT_COUNT) { if (it == 0) palette[1] else 0 })
        val after = before.harvest(0)
        assertEquals(0, after.plots[0])
        assertEquals(0, after.kinds[0])
        assertEquals(0, after.colors[0])
        assertEquals(0L, after.coins)
        assertEquals(10L, after.flowers)
        assertEquals(after, after.harvest(0))
    }

}
