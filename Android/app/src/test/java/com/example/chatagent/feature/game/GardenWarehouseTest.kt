package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenWarehouseTest {
    @Test fun harvestWarehousePaysTheSameRewardAsBoardAndOnlyClearsSelectedSlot() {
        for (kind in MergeGarden.GRASS..MergeGarden.TULIP) for (level in 1..MergeGarden.maxLevel(kind)) {
            val plant = GardenPlant(level, kind, 0)
            val before = garden().copy(warehouse = List(12) { if (it in 0..1) plant else null })
            val after = before.harvestWarehouse(0)
            val reward = plant.harvestReward
            assertEquals(before.coins + reward.coins, after.coins)
            assertEquals(before.wood + reward.wood, after.wood)
            assertEquals(before.flowers + reward.flowers, after.flowers)
            assertEquals(before.energy, after.energy)
            assertNull(after.warehouse[0])
            assertEquals(plant, after.warehouse[1])
            assertEquals(after, after.harvestWarehouse(0))
        }
    }

    @Test fun invalidOrNonHarvestableWarehouseItemsAreUnchanged() {
        val before = garden().copy(warehouse = List(12) {
            when (it) { 0 -> GardenPlant(MergeGarden.SEED, MergeGarden.GRASS, 0, sproutsAtMillis = 10_000L); 1 -> GardenDecoration("Sunflower"); else -> null }
        })
        for (index in listOf(-1, 0, 1, 2, 12)) assertEquals(before, before.harvestWarehouse(index))
    }

    private fun garden() = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 100, energy = 10)
    private fun items(g: MergeGarden) = g.plots.indices.mapNotNull(g::plantAt) + g.warehouse.filterNotNull() + g.field.items.filterNotNull()
    private val board = GardenLocation.Board(0)
    private val storage = GardenLocation.Warehouse(0)
    private val position = FieldPosition(-97.35f, -121.75f)

    @Test fun allContainersTransferTheSameItemWithoutChargingOrDuplicating() {
        val original = garden().plant(0, MergeGarden.TULIP, 0xFFFFCC00.toInt())
        val item = original.plantAt(0)
        val stored = original.transfer(board, storage)
        assertNull(stored.plantAt(0))
        assertEquals(item, stored.itemAt(storage))
        val placed = stored.placeInField(storage, position)
        assertNull(placed.itemAt(storage))
        assertEquals(position, placed.field.positions[0])
        assertEquals(item, placed.field.items[0])
        val moved = placed.placeInField(GardenLocation.Field(0), FieldPosition(107.7f, -181.3f))
        val returned = moved.transfer(GardenLocation.Field(0), storage).transfer(storage, board)
        assertEquals(original.plots, returned.plots)
        assertEquals(original.colors, returned.colors)
        assertEquals(listOf(item), items(returned))
        assertEquals(original.coins, returned.coins)
        assertEquals(original.energy, returned.energy)
    }

    @Test fun occupiedWarehouseAndInvalidTargetsNeverConsumeSource() {
        val full = garden().plant(0).copy(warehouse = List(12) { GardenPlant(1, 0, 0) })
        assertEquals(full, full.transfer(board, storage))
        assertEquals(full, full.transfer(board, GardenLocation.Warehouse(12)))
        assertEquals(full, full.transfer(board, GardenLocation.Board(-1)))
        assertEquals(full, full.transfer(board, board))
        assertEquals(full, full.transfer(storage, GardenLocation.Warehouse(1)))
    }

    @Test fun warehouseDropsOnBoardUseSproutMergeRulesAndEnergy() {
        val before = garden().plant(0, MergeGarden.DAISY, 0xFF44AA66.toInt())
            .copy(warehouse = List(12) { if (it == 0) GardenPlant(1, MergeGarden.TULIP, 0xFFFFCC00.toInt()) else null })
        val after = before.transfer(storage, board)
        assertNull(after.itemAt(storage))
        assertEquals(GardenPlant(2, MergeGarden.DAISY, 0xFF44AA66.toInt()), after.itemAt(board))
        assertEquals(9L, after.energy)
        val exhausted = before.copy(energy = 0)
        assertEquals(exhausted, exhausted.transfer(storage, board))
    }

    @Test fun seedsKeepTheirDeadlineInWarehouseAndFieldAndGrowWithoutOverlap() {
        val before = garden().copy(plots = List(MergeGarden.PLOT_COUNT) { if (it == 0) -1 else 0 },
            sproutsAtMillis = List(MergeGarden.PLOT_COUNT) { if (it == 0) 11_000 else 0 })
        val stored = before.transfer(board, storage)
        assertEquals(11_000L, (stored.itemAt(storage) as GardenPlant).sproutsAtMillis)
        assertEquals(stored, stored.growSeeds(10_999))
        val placed = stored.placeInField(storage, position)
        val restored = GardenSaveCodec.decode(GardenSaveCodec.encode(placed))
        assertEquals(placed, restored)
        val grown = restored.growSeeds(11_000)
        assertEquals(GardenPlant(1, 0, 0), grown.field.items[0])
        assertTrue(grown.field.canPlace(grown.field.items[0]!!, position, 0))
        assertEquals(1, (stored.growSeeds(11_000).itemAt(storage) as GardenPlant).level)
    }

    @Test fun radiusPreventsOverlapsAndSelfMovementDoesNotCollideWithItself() {
        val small = GardenPlant(1, 0, 0)
        val large = GardenPlant(6, 0, 0)
        val field = GardenField().place(0, large, FieldPosition(-120f, -240f))
        assertNotNull(field.items[0])
        val separation = GardenPlacement.radius(large) + GardenPlacement.radius(small) + GardenPlacement.GAP
        assertFalse(field.canPlace(small, FieldPosition(-120f + separation - .1f, -240f)))
        assertTrue(field.canPlace(small, FieldPosition(-120f + separation, -240f)))
        assertTrue(field.canPlace(large, FieldPosition(-119.5f, -239.5f), 0))
        assertFalse(field.canPlace(large, FieldPosition(-119.5f, -239.5f)))
        assertEquals(GardenPlacement.radius(large), GardenPlacement.radius(GardenPlant(5, 0, 0)), 0f)
        assertEquals(GardenPlacement.radius(GardenPlant(5, 1, 0)), GardenPlacement.radius(GardenPlant(3, 1, 0)), 0f)
    }

    @Test fun rejectedFieldDropsPreserveBothContainersAndAvoidRabbitAndEdges() {
        val before = garden().plant(0)
        listOf(GardenPlacement.rabbit, FieldPosition(GardenPlacement.HALF_WIDTH, -100f),
            FieldPosition(0f, GardenPlacement.BACK), FieldPosition(0f, GardenPlacement.FRONT))
            .forEach { assertEquals(before, before.placeInField(board, it)) }
        val occupied = before.placeInField(board, position).plant(1)
        assertEquals(occupied, occupied.placeInField(GardenLocation.Board(1), position))
        assertEquals(occupied, occupied.placeInField(GardenLocation.Board(1), FieldPosition(position.x + 20f, position.z)))
    }

    @Test fun fullFieldRejectsNewItemsAndFullBoardRejectsReturns() {
        val full = garden().plant(0).copy(field = GardenField(items = List(40) { GardenPlant(1, 0, 0) }))
        assertEquals(full, full.placeInField(board, position))
        val boardFull = garden().copy(plots = List(MergeGarden.PLOT_COUNT) { 6 }, warehouse = List(12) { if (it == 0) GardenPlant(6, 0, 0) else null })
        assertEquals(boardFull, boardFull.transfer(storage, board))
    }

    @Test fun freeCoordinatesAndWarehouseSurviveSaveAndReloadExactly() {
        val before = garden().plant(0, 2, 0xFF239DCA.toInt()).plant(1)
            .placeInField(board, position).transfer(GardenLocation.Board(1), storage)
        val restored = GardenSaveCodec.decode(GardenSaveCodec.encode(before))
        assertEquals(before, restored)
        assertEquals(position, restored.field.positions[0])
    }

    @Test fun crowdedLegacyFieldKeepsAllItemsByRelocatingOrExpandingWarehouse() {
        val metadata = List(40) { 0 }.joinToString(",")
        val levels = List(40) { 6 }.joinToString(",")
        val old = "6|$metadata|2302|7|3|$metadata|$metadata|$metadata|99|8|9|$levels|$metadata|$metadata"
        val migrated = GardenSaveCodec.decode(old)
        assertEquals(40, items(migrated).size)
        assertTrue(migrated.warehouse.size >= 12)
        migrated.field.items.forEachIndexed { i, plant ->
            if (plant != null) assertTrue(migrated.field.canPlace(plant, migrated.field.positions[i], i))
        }
        assertEquals(2302L, migrated.coins)
        assertEquals(99L, migrated.energy)
        assertEquals(8L, migrated.wood)
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }

    @Test fun invalidFreeCoordinatesCannotEnterSavedState() {
        val before = garden().plant(0).placeInField(board, position)
        val encoded = GardenSaveCodec.encode(before).split('|').toMutableList()
        encoded[14] = List(40) { if (it == 0) "NaN" else "0" }.joinToString(",")
        assertEquals(MergeGarden(), GardenSaveCodec.decode(encoded.joinToString("|")))
    }
    @Test fun expandedBackFieldAcceptsAndPersistsObjectsBeyondTheOldBoundary() {
        val source = garden().copy(wood = 850, flowers = 200).craft("AcornHouse")
        val far = source.placeInField(storage, FieldPosition(0f, -1_150f))
        assertEquals(GardenDecoration("AcornHouse"), far.field.items[0])
        assertNull(far.warehouse[0])
        assertEquals(far, GardenSaveCodec.decode(GardenSaveCodec.encode(far)))
        val moved = far.placeInField(GardenLocation.Field(0), FieldPosition(0f, -600f))
        assertEquals(-600f, moved.field.positions[0].z, .001f)
        assertEquals(far, far.placeInField(GardenLocation.Field(0), FieldPosition(0f, GardenPlacement.BACK)))
    }

    @Test fun objectsOutsideTheOriginalViewportCanBePlacedMovedAndReloaded() {
        val source = garden().copy(wood = 850, flowers = 200).craft("AcornHouse")
        for (position in listOf(FieldPosition(1_200f, -300f), FieldPosition(-1_200f, -500f),
            FieldPosition(0f, -2_500f), FieldPosition(800f, 1_200f))) {
            val placed = source.placeInField(storage, position)
            assertEquals(GardenDecoration("AcornHouse"), placed.field.items[0])
            assertEquals(position, placed.field.positions[0])
            assertNull(placed.warehouse[0])
            assertEquals(placed, GardenSaveCodec.decode(GardenSaveCodec.encode(placed)))
            assertEquals(position.copy(x = position.x + 10f), placed.placeInField(
                GardenLocation.Field(0), position.copy(x = position.x + 10f)).field.positions[0])
        }
    }

}
