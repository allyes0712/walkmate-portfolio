package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenCraftingTest {
    @Test fun version15FurnitureUpgradeMovesOnlyOverlappingEnlargedFurnitureAndPreservesOwnership() {
        val bed = GardenDecoration("LeafNestBed", GardenAppearance(130, 1))
        val birdhouse = GardenDecoration("Birdhouse")
        val plant = GardenPlant(1, 0, 0)
        val shelf = GardenDecoration("TwigShelf", GardenAppearance(80, 3))
        val before = MergeGarden(coins = 345, energy = 67, wood = 89, flowers = 12,
            field = GardenField(items = List(40) { listOf(bed, birdhouse, plant, shelf).getOrNull(it) },
                positions = GardenField().positions.toMutableList().apply {
                    this[0] = FieldPosition(-600f, -600f)
                    this[1] = FieldPosition(-525f, -600f)
                    this[2] = FieldPosition(-720f, -600f)
                    this[3] = FieldPosition(-1200f, -1500f)
                }, signpostPosition = FieldPosition(-300f, 500f), signpostScalePercent = 70),
            warehouse = List(12) { GardenPlant(-1, 1, 0xFFABCDEF.toInt(), 12345) })
        val old = GardenSaveCodec.encode(before).split('|').take(24).toMutableList().apply { this[0] = "15" }
        val restored = GardenSaveCodec.decode(old.joinToString("|"))
        assertNotEquals(before.field.positions[0], restored.field.positions[0])
        for (index in 1..3) assertEquals(before.field.positions[index], restored.field.positions[index])
        assertEquals(before.field.items, restored.field.items)
        assertEquals(before.field.signpostPosition, restored.field.signpostPosition)
        assertEquals(before.field.signpostScalePercent, restored.field.signpostScalePercent)
        assertEquals(before, restored.copy(field = before.field))
        assertEquals(restored, GardenSaveCodec.decode(GardenSaveCodec.encode(restored)))
    }

    private val warehouse = GardenLocation.Warehouse(0)
    private val field = GardenLocation.Field(0)
    private val position = FieldPosition(-600f, -400f)
    private fun garden() = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 123, energy = 45, wood = 2000, flowers = 1000)
    private fun legacySave(garden: MergeGarden, version: Int): String = GardenSaveCodec.encode(garden)
        .split('|').take(if (version == 7) 18 else 19).toMutableList().apply {
            this[0] = version.toString()
            listOf(1, 5, 6, 7).forEach { this[it] += ",0,0,0,0" }
            this[17] = this[17].split(';').joinToString(";") {
                if (it == "_") it else it.split(':').dropLast(2).joinToString(":")
            }
        }.joinToString("|")

    @Test fun everyCatalogItemChargesOnceAndCanBePlacedMovedStoredAndRestored() {
        GardenShopCatalog.items.forEach { spec ->
            val before = garden()
            val crafted = before.craft(spec.id)
            val decoration = GardenDecoration(spec.id)
            assertEquals(decoration, crafted.itemAt(warehouse))
            assertEquals(before.wood - spec.woodCost, crafted.wood)
            assertEquals(before.flowers - spec.flowerCost, crafted.flowers)
            assertEquals(before, crafted.copy(warehouse = before.warehouse, wood = before.wood, flowers = before.flowers))
            assertEquals(crafted, GardenSaveCodec.decode(GardenSaveCodec.encode(crafted)))
            val placed = crafted.placeInField(warehouse, position)
            assertNull(placed.itemAt(warehouse))
            assertEquals(decoration, placed.itemAt(field))
            assertEquals(position, placed.field.positions[0])
            assertEquals(placed, GardenSaveCodec.decode(GardenSaveCodec.encode(placed)))
            val moved = placed.placeInField(field, FieldPosition(30f, -850f))
            assertEquals(30f, moved.field.positions[0].x, .001f)
            assertEquals(crafted, moved.transfer(field, warehouse).copy(field = crafted.field))
        }
    }

    @Test fun exactMaterialsCraftSuccessfullyAndInsufficientMaterialsLeaveProgressUnchanged() {
        GardenShopCatalog.items.forEach { spec ->
            val exact = garden().copy(wood = spec.woodCost, flowers = spec.flowerCost)
            val crafted = exact.craft(spec.id)
            assertEquals(GardenDecoration(spec.id), crafted.itemAt(warehouse))
            assertEquals(0L, crafted.wood)
            assertEquals(0L, crafted.flowers)
            val shortWood = exact.copy(wood = spec.woodCost - 1)
            assertEquals(shortWood, shortWood.craft(spec.id))
            if (spec.flowerCost > 0) {
                val shortFlowers = exact.copy(flowers = spec.flowerCost - 1)
                assertEquals(shortFlowers, shortFlowers.craft(spec.id))
            }
        }
    }

    @Test fun fullStorageAndUnknownCatalogIdsDoNotChangeProgress() {
        val before = garden()
        assertEquals(before, before.craft("missing"))
        val full = before.copy(warehouse = List(12) { GardenDecoration("AcornHouse") })
        assertEquals(full, full.craft("Cottage"))
        val lastSlot = full.copy(warehouse = full.warehouse.toMutableList().apply { this[11] = null }).craft("Cottage")
        assertEquals(GardenDecoration("Cottage"), lastSlot.warehouse[11])
        assertEquals(12, lastSlot.warehouse.filterNotNull().size)
    }

    @Test fun decorationsNeverMergeGrowOrProduceHarvestResources() {
        val crafted = garden().plant(0).craft("Sunflower")
        assertEquals(crafted, crafted.transfer(warehouse, GardenLocation.Board(0)))
        assertEquals(crafted, crafted.transfer(warehouse, GardenLocation.Board(1)))
        assertEquals(crafted, crafted.growSeeds(Long.MAX_VALUE))
        val placed = crafted.placeInField(warehouse, position)
        assertFalse(placed.itemAt(field)!!.canHarvest)
        assertEquals(placed, placed.harvestField(0))
        assertEquals(placed, placed.returnToBoard(0))
    }

    @Test fun failedPlacementKeepsCraftedItemAndChecksPlantsDecorationsRabbitAndEdges() {
        val placed = garden().craft("AcornHouse").placeInField(warehouse, position).craft("Cottage")
        listOf(position, GardenPlacement.rabbit, FieldPosition(GardenPlacement.HALF_WIDTH, -100f)).forEach {
            assertEquals(placed, placed.placeInField(warehouse, it))
        }
        val mixed = placed.plant(0)
        assertEquals(mixed, mixed.placeInField(GardenLocation.Board(0), FieldPosition(position.x + 65f, position.z)))
        assertEquals(GardenDecoration("Cottage"), mixed.itemAt(warehouse))
    }

    @Test fun versionSevenPreservesWalletSeedDeadlinesAndFreePlacementDuringUpgrade() {
        val seed = GardenPlant(-1, 2, 0xFFABCDEF.toInt(), 20_000)
        val before = garden().plant(3).copy(warehouse = List(12) { if (it == 4) seed else null })
            .placeInField(GardenLocation.Board(3), position)
        val legacy = legacySave(before, 7)
        assertEquals(before, GardenSaveCodec.decode(legacy))
        val mixed = GardenSaveCodec.decode(legacy).craft("LogBench")
        assertEquals(mixed, GardenSaveCodec.decode(GardenSaveCodec.encode(mixed)))
        assertEquals(seed, mixed.warehouse[4])
    }

    @Test fun unknownDecorationAndConflictingPlantMetadataRejectCorruptSaves() {
        val placed = garden().craft("AcornHouse").placeInField(warehouse, position)
        val parts = GardenSaveCodec.encode(placed).split('|')
        val unknown = parts.toMutableList().apply { this[18] = this[18].replace("AcornHouse", "../unknown") }
        assertEquals(MergeGarden(), GardenSaveCodec.decode(unknown.joinToString("|")))
        val conflict = parts.toMutableList().apply { this[11] = "1," + this[11].substringAfter(',') }
        assertEquals(MergeGarden(), GardenSaveCodec.decode(conflict.joinToString("|")))
    }
    @Test fun sizeUpgradePreservesPlantsWalletSeedsAndAllDecorations() {
        val plant = GardenPlant(1, 0, 0)
        val house = GardenDecoration("AcornHouse")
        val can = GardenDecoration("WateringCan")
        val before = garden().copy(field = GardenField(
            items = List(40) { when (it) { 0 -> plant; 1 -> house; 2 -> can; else -> null } },
            positions = GardenField().positions.toMutableList().apply {
                this[0] = FieldPosition(-100f, -100f); this[1] = FieldPosition(-30f, -100f); this[2] = FieldPosition(-150f, -600f)
            }), warehouse = List(12) { if (it == 0) GardenPlant(-1, 1, 0xFFABCDEF.toInt(), 12345) else null })
        val legacy = legacySave(before, 8)
        val migrated = GardenSaveCodec.decode(legacy)
        assertEquals(before.field.positions[0], migrated.field.positions[0])
        assertEquals(before.field.positions[2], migrated.field.positions[2])
        assertNotEquals(before.field.positions[1], migrated.field.positions[1])
        assertEquals(before.field.items, migrated.field.items)
        assertEquals(before.warehouse, migrated.warehouse)
        assertEquals(before.copy(field = migrated.field), migrated)
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }

    @Test fun crowdedSizeUpgradePreservesAllItemsEvenWhenWarehouseIsFull() {
        val before = garden().copy(field = GardenField(
            items = List(40) { if (it < 20) GardenDecoration("MushroomHouse") else null },
            positions = List(40) { if (it < 20) FieldPosition(-180f + it % 4 * 130f, -200f - it / 4 * 260f) else GardenPlacement.legacyPosition(it) }),
            warehouse = List(12) { GardenPlant(1, 0, 0) })
        val migrated = GardenSaveCodec.decode(legacySave(before, 8))
        fun inventory(g: MergeGarden) = (g.field.items + g.warehouse).filterNotNull().groupingBy { it }.eachCount()
        assertEquals(inventory(before), inventory(migrated))
        assertTrue(migrated.warehouse.size >= 12)
        assertEquals(before.coins, migrated.coins)
        assertEquals(before.energy, migrated.energy)
        migrated.field.items.forEachIndexed { index, item ->
            if (item != null) assertTrue(migrated.field.canPlace(item, migrated.field.positions[index], index))
        }
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }

}
