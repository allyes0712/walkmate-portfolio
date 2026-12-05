package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenBoardResizeTest {
    private fun legacy(garden: MergeGarden, tail: List<GardenPlant?>): MutableList<String> =
        GardenSaveCodec.encode(garden).split('|').take(21).toMutableList().apply {
            require(tail.size == 4)
            this[0] = "10"
            this[1] += tail.joinToString(",", prefix = ",") { (it?.level ?: 0).toString() }
            this[5] += tail.joinToString(",", prefix = ",") { (it?.kind ?: 0).toString() }
            this[6] += tail.joinToString(",", prefix = ",") { (it?.color ?: 0).toString() }
            this[7] += tail.joinToString(",", prefix = ",") { (it?.sproutsAtMillis ?: 0).toString() }
            this[19] += tail.joinToString(",", prefix = ",") { "${it?.appearance?.scalePercent ?: 100}:${it?.appearance?.quarterTurns ?: 0}" }
        }

    @Test fun removedRowPreservesSeedDeadlineColorAppearanceAndWalletEvenWithFullWarehouse() {
        val retained = MergeGarden(coins = 987, energy = 65, wood = 43, flowers = 21, merges = 9, harvestedTrees = 7,
            warehouse = List(12) { GardenDecoration("LogBench") },
            field = GardenField().place(39, GardenDecoration("Birdhouse"), FieldPosition(900f, -800f)))
        val tail = listOf(GardenPlant(-1, 2, 0xFFFF99AA.toInt(), 123456, GardenAppearance(120, 3)),
            GardenPlant(6, 0, 0, appearance = GardenAppearance(150, 1)),
            GardenPlant(5, 1, 0xFF99AAFF.toInt()), null)
        val migrated = GardenSaveCodec.decode(legacy(retained, tail).joinToString("|"))
        assertEquals(36, migrated.plots.size)
        assertEquals(retained, migrated.copy(warehouse = retained.warehouse))
        assertEquals(retained.warehouse, migrated.warehouse.take(12))
        assertEquals(tail.filterNotNull(), migrated.warehouse.drop(12).filterNotNull())
        assertEquals(18, migrated.warehouse.size)
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }

    @Test fun migrationUsesExistingEmptySlotsAndKeepsFortyFieldLocations() {
        val retained = MergeGarden(warehouse = List(12) { if (it == 1) GardenPlant(1, 0, 0) else null })
        val item = GardenPlant(4, 0, 0)
        val migrated = GardenSaveCodec.decode(legacy(retained, listOf(item, null, null, null)).joinToString("|"))
        assertEquals(item, migrated.warehouse[0])
        assertEquals(retained.warehouse[1], migrated.warehouse[1])
        assertEquals(12, migrated.warehouse.size)
        assertEquals(40, migrated.field.items.size)
    }

    @Test fun legacySeedsFromRemovedRowKeepGrowingWithoutDuplicatingOldFieldPlants() {
        val saved = legacy(MergeGarden(plots = List(36) { 0 }), listOf(GardenPlant(-1, 0, 0, 20000), GardenPlant(3, 0, 0), null, null))
        saved[0] = "5"
        val migrated = GardenSaveCodec.decode(saved.take(8).joinToString("|"))
        assertEquals(listOf(GardenPlant(-1, 0, 0, 20000)), migrated.warehouse.filterNotNull())
        assertEquals(1, migrated.field.items.filterNotNull().size)
        assertEquals(GardenPlant(1, 0, 0), migrated.growSeeds(20000).warehouse[0])
    }
}
