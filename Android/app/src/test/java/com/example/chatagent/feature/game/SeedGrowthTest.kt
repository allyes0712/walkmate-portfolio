package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.application.GardenProgressStore
import com.example.chatagent.feature.game.application.GardenSession
import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.GardenProgress
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.platform.rendering3d.scene.GardenPlantLayout
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class SeedGrowthTest {
    private val palette = List(5) { 0xFFFFCC00.toInt() }
    private fun empty() = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 100, energy = 10)

    @Test fun seedsWaitExactlyTenSecondsAndSproutingPreservesKindColorAndWallet() {
        val seed = empty().plantRandom(0, palette, 1_000, Random(2))
        assertEquals(MergeGarden.SEED, seed.plots[0])
        assertEquals(95L, seed.coins)
        assertEquals(11_000L, seed.sproutsAtMillis[0])
        assertEquals(seed, seed.growSeeds(10_999))
        val sprout = seed.growSeeds(11_000)
        assertEquals(1, sprout.plots[0])
        assertEquals(0L, sprout.sproutsAtMillis[0])
        assertEquals(seed.kinds, sprout.kinds)
        assertEquals(seed.colors, sprout.colors)
        assertEquals(seed.coins, sprout.coins)
        assertEquals(sprout, sprout.growSeeds(Long.MAX_VALUE))
    }

    @Test fun movingASeedKeepsItsDeadlineAndSeedsCannotMergeOrBeHarvested() {
        val seeds = empty().plantRandom(0, palette, 1_000, Random(0))
            .plantRandom(1, palette, 2_000, Random(0))
        assertTrue(seeds.canCombineOrMove(0, 1))
        val swapped = seeds.combineOrMove(0, 1)
        assertEquals(12_000L, swapped.sproutsAtMillis[0])
        assertEquals(11_000L, swapped.sproutsAtMillis[1])
        assertEquals(seeds.coins, swapped.coins)
        assertEquals(seeds, seeds.harvest(0))
        val moved = seeds.combineOrMove(0, 35)
        assertEquals(0L, moved.sproutsAtMillis[0])
        assertEquals(11_000L, moved.sproutsAtMillis[35])
        val growing = moved.growSeeds(11_000)
        assertEquals(1, growing.plots[35])
        assertEquals(MergeGarden.SEED, growing.plots[1])
        assertEquals(seeds.coins, growing.coins)
    }

    @Test fun flowersGrowThroughFiveStagesAndYieldResourcesFromSmallFlowers() {
        for (kind in listOf(MergeGarden.DAISY, MergeGarden.TULIP)) {
            for (level in 1..4) {
                val before = empty().plant(0, kind, palette[0]).plant(1, kind, palette[0])
                    .copy(plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) level else 0 }, energy = 32)
                assertTrue(before.canHarvest(0))
                val after = before.combineOrMove(0, 1)
                assertEquals(level + 1, after.plots[1])
                assertEquals(kind, after.kinds[1])
                assertEquals(palette[0], after.colors[1])
                assertTrue(after.canHarvest(1))
            }
            val large = empty().plant(0, kind, palette[0]).plant(1, kind, palette[0])
                .copy(plots = List(MergeGarden.PLOT_COUNT) { if (it < 2) 5 else 0 })
            assertTrue(large.canCombineOrMove(0, 1))
            assertEquals(large, large.combineOrMove(0, 1))
            assertEquals(100L, large.harvest(0).coins)
            assertEquals(30L, large.harvest(0).flowers)
            assertEquals("models/nature/sprout_001.glb", GardenPlantLayout.modelPath(1, kind))
            assertEquals("models/nature/sprout_001.glb", GardenPlantLayout.modelPath(2, kind))
            assertTrue(GardenPlantLayout.modelPath(3, kind).contains(if (kind == 1) "daisy" else "tulip"))
        }
        assertTrue(empty().copy(plots = List(MergeGarden.PLOT_COUNT) { if (it == 0) 4 else 0 }).canHarvest(0))
    }

    @Test fun seedDeadlinesSurviveSavingAndAppRestarts() {
        var now = 1_000L
        var saved = GardenProgress(empty(), setOf("paid-walk"))
        val store = object : GardenProgressStore {
            override fun load() = saved
            override fun save(progress: GardenProgress) {
                saved = progress.copy(garden = GardenSaveCodec.decode(GardenSaveCodec.encode(progress.garden)))
            }
        }
        GardenSession(store) { now }.plantSeed(0, palette)
        val seed = saved.garden
        now = 10_999
        assertEquals(seed, GardenSession(store) { now }.garden)
        now = 11_000
        val restored = GardenSession(store) { now }.garden
        assertEquals(1, restored.plots[0])
        assertEquals(seed.kinds, restored.kinds)
        assertEquals(seed.colors, restored.colors)
        assertEquals(95L, restored.coins)
        assertEquals(setOf("paid-walk"), saved.rewardedWalkIds)
    }

    @Test fun oldFlowersStayFlowersAndKeepTheirColorsCoinsAndCounts() {
        val plots = List(40) { if (it < 5) it + 1 else 0 }.joinToString(",")
        val kinds = List(40) { if (it < 5) MergeGarden.DAISY else 0 }.joinToString(",")
        val colors = List(40) { if (it < 5) palette[0] else 0 }.joinToString(",")
        val migrated = GardenSaveCodec.decode("4|$plots|500|12|3|$kinds|$colors")
        assertEquals(listOf(3, 3, 5, 5, 5), migrated.field.plots.take(5))
        assertEquals(List(5) { palette[0] }, migrated.field.colors.take(5))
        assertEquals(500L, migrated.coins)
        assertEquals(12, migrated.merges)
        assertEquals(3, migrated.harvestedTrees)
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }
}
