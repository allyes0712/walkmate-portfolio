package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.application.*
import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class FlowerBedTest {
    @Test fun shortcutStoresBoardAndWarehouseFlowersInFirstOpenSlotAndKeepsThemWhenFull() {
        val boardFlower = flower(4)
        val warehouseFlower = flower(3, MergeGarden.TULIP)
        val original = MergeGarden(
            plots = List(MergeGarden.PLOT_COUNT) { if (it == 0) boardFlower.level else 0 },
            kinds = List(MergeGarden.PLOT_COUNT) { if (it == 0) boardFlower.kind else 0 },
            colors = List(MergeGarden.PLOT_COUNT) { if (it == 0) boardFlower.color else 0 },
            warehouse = List(12) { if (it == 2) warehouseFlower else null },
            flowerBed = bed(0 to flower(5)))
        val first = original.plantInFirstEmptyFlowerBed(GardenLocation.Board(0), start)
        assertNull(first.plantAt(0))
        assertEquals(boardFlower, first.flowerBed.slots[1]?.plant)
        val second = first.plantInFirstEmptyFlowerBed(GardenLocation.Warehouse(2), start)
        assertNull(second.warehouse[2])
        assertEquals(warehouseFlower, second.flowerBed.slots[2]?.plant)

        val full = original.copy(flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { FlowerBedPlant(flower(5), start) }))
        assertEquals(full, full.plantInFirstEmptyFlowerBed(GardenLocation.Board(0), start))
        assertEquals(full, full.plantInFirstEmptyFlowerBed(GardenLocation.Warehouse(2), start))
        assertEquals(original, original.plantInFirstEmptyFlowerBed(GardenLocation.Field(0), start))
    }

    @Test fun harvestingFlowersUsesExistingRewardsAndCannotCollectTwice() {
        for (level in 1..5) {
            val before = MergeGarden(coins = 7, flowers = 9, flowerBed = bed(0 to flower(level)))
            val after = before.harvestFlowerBed(0, start)
            val reward = GardenEconomy.harvestReward(level, MergeGarden.DAISY)
            assertEquals(before.coins + reward.coins, after.coins)
            assertEquals(before.flowers + reward.flowers, after.flowers)
            assertEquals(before.energy, after.energy)
            assertNull(after.flowerBed.slots[0])
            assertEquals(after, after.harvestFlowerBed(0, start))
        }
    }

    @Test fun harvestingRemovesOnlyTheSelectedFlowerAndItsBreedingTimers() {
        val before = MergeGarden(flowerBed = bed(0 to flower(5), 1 to flower(5), 2 to flower(5))
            .startNewMaturePairs(start))
        val after = before.harvestFlowerBed(0, start)
        assertNull(after.flowerBed.slots[0])
        assertEquals(before.flowerBed.slots[1], after.flowerBed.slots[1])
        assertEquals(before.flowerBed.slots[2], after.flowerBed.slots[2])
        assertFalse(after.flowerBed.breedingDeadlines.containsKey(1))
        assertEquals(before.flowerBed.breedingDeadlines[FlowerBed.CAPACITY + 2],
            after.flowerBed.breedingDeadlines[FlowerBed.CAPACITY + 2])
        assertEquals(before, before.harvestFlowerBed(-1, start))
    }

    private val red = 0xFFFF0000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val start = 1_000L
    private fun flower(level: Int = 3, kind: Int = MergeGarden.DAISY, color: Int = red) = GardenPlant(level, kind, color)
    private fun bed(vararg plants: Pair<Int, GardenPlant>) = FlowerBed(slots = List(FlowerBed.CAPACITY) { index ->
        plants.firstOrNull { it.first == index }?.let { FlowerBedPlant(it.second, start) }
    })

    @Test fun flowersOfEveryStageTransferWithoutDuplicationOrCharging() {
        for (kind in listOf(MergeGarden.DAISY, MergeGarden.TULIP)) for (level in 1..5) {
            val plant = flower(level, kind).copy(appearance = GardenAppearance(130, 2))
            val before = MergeGarden(coins = 7, energy = 9, warehouse = List(12) { if (it == 2) plant else null })
            val planted = before.plantInFlowerBed(2, 5, start)
            assertNull(planted.warehouse[2])
            assertEquals(plant, planted.flowerBed.slots[5]!!.plant)
            val returned = planted.storeFlowerBedPlant(5, start)
            assertEquals(plant, returned.warehouse[0])
            assertNull(returned.flowerBed.slots[5])
            assertEquals(before.copy(warehouse = returned.warehouse), returned)
        }
    }

    @Test fun flowersGrowOfflineToFinalStageAndPreserveTheirColor() {
        val before = bed(0 to flower(1))
        assertEquals(1, before.refresh(start + FlowerBed.growthDurationMillis(1) - 1).slots[0]!!.plant.level)
        assertEquals(2, before.refresh(start + FlowerBed.growthDurationMillis(1)).slots[0]!!.plant.level)
        val grown = before.refresh(start + 100 * FlowerBed.GROWTH_MILLIS)
        assertEquals(flower(5), grown.slots[0]!!.plant)
        assertEquals(grown, grown.refresh(start + 100 * FlowerBed.GROWTH_MILLIS))
        assertEquals(before, before.refresh(start - 1))
    }

    @Test fun eachStageUsesItsOwnDurationAndPreservesElapsedOfflineTime() {
        for ((level, minutes) in listOf(1 to 10L, 2 to 20L, 3 to 30L, 4 to 30L)) {
            val before = bed(0 to flower(level))
            val deadline = start + minutes * 60_000
            assertEquals(level, before.refresh(deadline - 1).slots[0]!!.plant.level)
            assertEquals(level + 1, before.refresh(deadline).slots[0]!!.plant.level)
            assertEquals(deadline, before.refresh(deadline).slots[0]!!.stageStartedAtMillis)
        }
        val before = bed(0 to flower(1))
        for ((minutes, level) in listOf(9L to 1, 10L to 2, 29L to 2, 30L to 3,
            59L to 3, 60L to 4, 89L to 4, 90L to 5)) {
            assertEquals(level, before.refresh(start + minutes * 60_000).slots[0]!!.plant.level)
        }
        val partiallyGrown = before.refresh(start + 25 * 60_000)
        assertEquals(start + 10 * 60_000, partiallyGrown.slots[0]!!.stageStartedAtMillis)
        assertEquals(before.refresh(start + 90 * 60_000), partiallyGrown.refresh(start + 90 * 60_000))
    }

    @Test fun newlyMatureNeighborsBreedHourlyIntoAdjacentEmptyCells() {
        val before = bed(0 to flower(1), 1 to flower(1, color = white))
        val matureAt = start + 90 * 60_000
        val firstBirthAt = matureAt + FlowerBed.BREEDING_MILLIS
        assertEquals(2, before.refresh(firstBirthAt - 1).slots.count { it != null })
        val firstBirth = before.refresh(firstBirthAt)
        assertEquals(3, firstBirth.slots.count { it != null })
        val childIndex = firstBirth.slots.indices.single { firstBirth.slots[it]?.plant?.level == 3 }
        assertTrue(childIndex in FlowerBed.neighbors(0) + FlowerBed.neighbors(1))
        assertEquals(0xFFFF7F7F.toInt(), firstBirth.slots[childIndex]!!.plant.color)
        assertEquals(3, firstBirth.refresh(firstBirthAt + FlowerBed.BREEDING_MILLIS - 1).slots.count { it != null })
        assertEquals(4, firstBirth.refresh(firstBirthAt + FlowerBed.BREEDING_MILLIS).slots.count { it != null })
    }

    @Test fun adjacentMatureFlowersBreedMixedColorWithoutConsumingParents() {
        val before = bed(0 to flower(5), 1 to flower(5, color = white)).refresh(start)
        assertEquals(2, before.refresh(start + FlowerBed.BREEDING_MILLIS - 1).slots.count { it != null })
        val bred = before.refresh(start + FlowerBed.BREEDING_MILLIS)
        assertEquals(before.slots[0], bred.slots[0])
        assertEquals(before.slots[1], bred.slots[1])
        val child = bred.slots.filterNotNull().single { it.plant.level == 3 }
        assertEquals(0xFFFF7F7F.toInt(), child.plant.color)
        assertEquals(MergeGarden.DAISY, child.plant.kind)
        assertEquals(bred, bred.refresh(start + FlowerBed.BREEDING_MILLIS))
    }

    @Test fun diagonalDifferentSpeciesAndImmaturePairsDoNotBreed() {
        for (before in listOf(bed(0 to flower(5), 5 to flower(5)),
            bed(0 to flower(5), 1 to flower(5, MergeGarden.TULIP)))) {
            assertEquals(2, before.refresh(start + 10 * FlowerBed.BREEDING_MILLIS).slots.count { it != null })
        }
        assertEquals(2, bed(0 to flower(4), 1 to flower(5)).refresh(start + FlowerBed.GROWTH_MILLIS).slots.count { it != null })
        assertFalse(4 in FlowerBed.neighbors(3))
    }

    @Test fun fullBedNeverOverwritesPlantsAndDoesNotBankBirths() {
        val full = FlowerBed(List(FlowerBed.CAPACITY) { FlowerBedPlant(flower(5), start) })
        val later = start + 100 * FlowerBed.BREEDING_MILLIS
        val refreshed = full.refresh(later)
        assertEquals(full.slots, refreshed.slots)
        val garden = MergeGarden(flowerBed = refreshed).storeFlowerBedPlant(5, later)
        assertNull(garden.flowerBed.refresh(later).slots[5])
        assertEquals(FlowerBed.CAPACITY - 1, garden.flowerBed.slots.count { it != null })
    }

    @Test fun movingPreservesGrowthButStartsNewBreedingWait() {
        val garden = MergeGarden(flowerBed = bed(0 to flower(5), 3 to flower(5, color = white)))
        val now = start + 10 * FlowerBed.BREEDING_MILLIS
        val moved = garden.moveFlowerBedPlant(3, 1, now)
        assertNull(moved.flowerBed.slots[3])
        assertEquals(2, moved.flowerBed.slots.count { it != null })
        assertEquals(now + FlowerBed.BREEDING_MILLIS, moved.flowerBed.breedingDeadlines[1])
    }

    @Test fun rejectsGrassDecorationsInvalidIndicesAndFullWarehouse() {
        val garden = MergeGarden(warehouse = List(12) { when(it) { 0 -> GardenPlant(3, 0, 0); 1 -> GardenDecoration("Sunflower"); else -> flower() } },
            flowerBed = bed(0 to flower()))
        assertEquals(garden, garden.plantInFlowerBed(0, 1, start))
        assertEquals(garden, garden.plantInFlowerBed(1, 1, start))
        assertEquals(garden, garden.plantInFlowerBed(2, -1, start))
        assertEquals(garden, garden.storeFlowerBedPlant(0, start))
    }

    @Test fun saveRoundTripAndLegacyVersionKeepInventoryAndTimers() {
        val garden = MergeGarden(coins = 37, energy = 12, flowerBed = bed(0 to flower(5), 1 to flower(5, color = white)).refresh(start))
        assertEquals(garden, GardenSaveCodec.decode(GardenSaveCodec.encode(garden)))
        val old = GardenSaveCodec.encode(garden).split('|').take(25).toMutableList().apply { this[0] = "23" }.joinToString("|")
        assertEquals(garden.copy(flowerBed = FlowerBed()), GardenSaveCodec.decode(old))
        val resumed = GardenSaveCodec.decode(GardenSaveCodec.encode(garden)).flowerBed.refresh(start + FlowerBed.BREEDING_MILLIS)
        assertEquals(3, resumed.slots.count { it != null })
    }

    @Test fun longOfflinePeriodsAreBoundedAndResetClearsTheFlowerBed() {
        val full = bed(0 to flower(5), 1 to flower(5, color = white)).refresh(start + 365 * 24 * FlowerBed.BREEDING_MILLIS)
        assertEquals(FlowerBed.CAPACITY, full.slots.count { it != null })
        var saved = GardenProgress(garden = MergeGarden(flowerBed = full), historyGoldTotal = 20, historyEnergyTotal = 30)
        val session = GardenSession(object : GardenProgressStore {
            override fun load() = saved
            override fun save(progress: GardenProgress) { saved = progress }
        }, nowMillis = { start + 365 * 24 * FlowerBed.BREEDING_MILLIS })
        session.resetGarden()
        assertEquals(MergeGarden(coins = 20, energy = 30), session.garden)
    }
}
