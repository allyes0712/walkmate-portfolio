package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenItemSwapTest {
    private val red = 0xFFFF0000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val now = 10_000L
    private fun flower(level: Int, color: Int) = GardenPlant(level, MergeGarden.DAISY, color)
    private fun board(first: GardenPlant, second: GardenPlant): MergeGarden =
        MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 20, energy = 100)
            .copy(warehouse = List(12) { when(it) { 0 -> first; 1 -> second; else -> null } })
            .transfer(GardenLocation.Warehouse(0), GardenLocation.Board(0))
            .transfer(GardenLocation.Warehouse(1), GardenLocation.Board(1))

    @Test fun incompatibleBoardItemsSwapEveryPieceOfMetadataForFree() {
        val cases = listOf(
            flower(3, red) to flower(3, white),
            flower(3, red) to flower(4, red),
            flower(5, red) to flower(5, red).copy(appearance = GardenAppearance(130, 2)),
            GardenPlant(-1, MergeGarden.TULIP, red, 20_000, GardenAppearance(80, 1)) to flower(4, white),
            GardenPlant(3, MergeGarden.GRASS, 0) to flower(3, red))
        for ((first, second) in cases) {
            val before = board(first, second)
            val swapped = before.combineOrMove(0, 1)
            assertEquals(first, swapped.plantAt(1))
            assertEquals(second, swapped.plantAt(0))
            assertEquals(before, swapped.combineOrMove(0, 1))
            assertEquals(before.energy, swapped.energy)
            assertEquals(before.coins, swapped.coins)
            assertEquals(before.merges, swapped.merges)
            assertEquals(swapped, GardenSaveCodec.decode(GardenSaveCodec.encode(swapped)))
        }
    }

    @Test fun warehouseAndBoardExchangeFlowersButNeverPutDecorationsOnTheBoard() {
        val first = flower(3, red); val second = flower(4, white)
        val before = board(first, second).transfer(GardenLocation.Board(1), GardenLocation.Warehouse(0))
        val swapped = before.transfer(GardenLocation.Warehouse(0), GardenLocation.Board(0))
        assertEquals(first, swapped.warehouse[0])
        assertEquals(second, swapped.plantAt(0))
        val decoration = before.copy(warehouse = List(12) { if (it == 0) GardenDecoration("AcornHouse") else null })
        assertEquals(decoration, decoration.transfer(GardenLocation.Warehouse(0), GardenLocation.Board(0)))
        assertEquals(decoration, decoration.transfer(GardenLocation.Board(0), GardenLocation.Warehouse(0)))
    }

    @Test fun warehouseItemsSwapWithoutMerging() {
        val first = GardenDecoration("AcornHouse")
        val second = flower(3, white)
        val before = MergeGarden(warehouse = List(12) { when(it) { 0 -> first; 1 -> second; else -> null } })
        val swapped = before.transfer(GardenLocation.Warehouse(0), GardenLocation.Warehouse(1))
        assertEquals(first, swapped.warehouse[1])
        assertEquals(second, swapped.warehouse[0])
        assertEquals(before, swapped.transfer(GardenLocation.Warehouse(0), GardenLocation.Warehouse(1)))
    }

    @Test fun matchingPairsStillMergeAndInsufficientEnergyDoesNotConsumeThem() {
        val before = board(flower(3, red), flower(3, red)).copy(energy = 4)
        val merged = before.combineOrMove(0, 1)
        assertNull(merged.plantAt(0))
        assertEquals(4, merged.plots[1])
        assertEquals(0L, merged.energy)
        val poor = before.copy(energy = 3)
        assertEquals(poor, poor.combineOrMove(0, 1))
    }

    @Test fun flowerBedSwapPreservesBothGrowthClocksAndResetsAffectedPairs() {
        val first = FlowerBedPlant(flower(3, red), 1_000)
        val second = FlowerBedPlant(flower(4, white), 2_000)
        val before = MergeGarden(flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { when(it) { 0 -> first; 1 -> second; else -> null } }))
        val swapped = before.moveFlowerBedPlant(0, 1, now)
        assertEquals(second, swapped.flowerBed.slots[0])
        assertEquals(first, swapped.flowerBed.slots[1])
        assertEquals(before, swapped.moveFlowerBedPlant(0, 1, now))
        assertEquals(swapped, GardenSaveCodec.decode(GardenSaveCodec.encode(swapped)))
        val mature = before.copy(flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { when(it) {
            0, 1 -> FlowerBedPlant(flower(5, red), 1_000)
            15 -> FlowerBedPlant(GardenPlant(5, MergeGarden.TULIP, white), 1_000)
            else -> null
        } }).refresh(now))
        assertTrue(mature.flowerBed.breedingDeadlines.isNotEmpty())
        assertTrue(mature.moveFlowerBedPlant(1, 15, now).flowerBed.breedingDeadlines.isEmpty())
    }

    @Test fun occupiedBedAndWarehouseExchangeFlowersEvenWhenWarehouseIsFull() {
        val first = flower(2, red).copy(appearance = GardenAppearance(130, 2))
        val second = flower(4, white)
        val before = MergeGarden(warehouse = List(12) { first },
            flowerBed = FlowerBed(List(FlowerBed.CAPACITY) { if (it == 0) FlowerBedPlant(second, 1_000) else null }))
        val planted = before.plantInFlowerBed(5, 0, now)
        assertEquals(second, planted.warehouse[5])
        assertEquals(FlowerBedPlant(first, now), planted.flowerBed.slots[0])
        val stored = before.storeFlowerBedPlant(0, now, warehouseIndex = 5)
        assertEquals(planted, stored)
        assertEquals(before, before.storeFlowerBedPlant(0, now))
        assertEquals(planted, GardenSaveCodec.decode(GardenSaveCodec.encode(planted)))
        for (invalid in listOf<GardenItem>(GardenPlant(3, 0, 0), GardenDecoration("Sunflower"))) {
            val blocked = before.copy(warehouse = before.warehouse.toMutableList().apply { this[5] = invalid })
            assertEquals(blocked, blocked.storeFlowerBedPlant(0, now, warehouseIndex = 5))
        }
    }
}
