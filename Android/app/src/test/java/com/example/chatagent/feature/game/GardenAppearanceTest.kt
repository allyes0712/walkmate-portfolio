package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenAppearanceTest {
    private val position = FieldPosition(-600f, -400f)
    private val field = GardenLocation.Field(0)
    private val storage = GardenLocation.Warehouse(0)
    private fun garden(item: GardenItem) = MergeGarden(plots = List(MergeGarden.PLOT_COUNT) { 0 }, coins = 72, energy = 4, wood = 6, flowers = 8,
        warehouse = List(12) { if (it == 0) item else null }).placeInField(storage, position)
    private fun roundTrip(g: MergeGarden) { assertEquals(g, GardenSaveCodec.decode(GardenSaveCodec.encode(g))) }

    @Test fun sizeAndClockwiseRotationSurviveStorageAndReloadForPlantsAndFurniture() {
        for (item in listOf(GardenDecoration("LogBench"), GardenPlant(5, MergeGarden.TULIP, 0xFFFF99AA.toInt(), appearance = GardenAppearance(130)))) {
            val before = garden(item)
            var edited = before.transformField(0, GardenAppearance(130, 1))
            assertEquals(-90f, edited.field.yawDegrees[0], 0f)
            assertEquals(1.3f, edited.field.scales[0], .001f)
            assertEquals(GardenPlacement.radius(item.withAppearance(GardenAppearance())) * 1.3f, GardenPlacement.radius(edited.itemAt(field)!!), .001f)
            assertEquals(before.copy(field = edited.field), edited)
            roundTrip(edited)
            val stored = edited.transfer(field, storage)
            roundTrip(stored)
            assertEquals(edited, stored.placeInField(storage, position))
            repeat(3) { edited = edited.transformField(0, edited.itemAt(field)!!.appearance.let {
                it.copy(quarterTurns = (it.quarterTurns + 1) % 4)
            }) }
            assertEquals(0, edited.itemAt(field)!!.appearance.quarterTurns)
            assertEquals(130, edited.itemAt(field)!!.appearance.scalePercent)
        }
    }

    @Test fun plantsRejectSizeChangesButKeepRotationAndExistingSavedSizes() {
        val plants = listOf<GardenItem>(GardenPlant(-1, 0, 0, 1000), GardenPlant(1, 0, 0),
            GardenPlant(6, 0, 0), GardenPlant(5, MergeGarden.TULIP, 0)) +
            GardenShopCatalog.items.filter { it.category == GardenShopCategory.PLANT }.map { GardenDecoration(it.id) }
        for (plant in plants) {
            val item = plant.withAppearance(GardenAppearance(120))
            val before = garden(item)
            assertEquals(item, before.field.items[0])
            assertFalse(item.canResizeInField)
            assertEquals(before, before.transformField(0, GardenAppearance(110)))
            assertEquals(before, before.transformField(0, GardenAppearance(130, 1)))
            val rotated = before.transformField(0, GardenAppearance(120, 1))
            assertEquals(120, rotated.field.items[0]!!.appearance.scalePercent)
            assertEquals(1, rotated.field.items[0]!!.appearance.quarterTurns)
            roundTrip(rotated)
        }
        for (id in listOf("AcornHouse", "LogBench", "WateringCan")) {
            val item = GardenDecoration(id)
            assertTrue(item.canResizeInField)
            val resized = garden(item).transformField(0, GardenAppearance(110))
            assertEquals(110, resized.field.items[0]!!.appearance.scalePercent)
        }
    }

    @Test fun growingAndMergingKeepTheDestinationAppearanceWithoutChangingRewards() {
        val seed = GardenPlant(-1, 0, 0, 1000, GardenAppearance(70, 3))
        val g = garden(seed).transfer(field, GardenLocation.Board(0))
        roundTrip(g)
        val grown = g.growSeeds(1000)
        assertEquals(seed.appearance, grown.plantAt(0)!!.appearance)
        val merged = grown.plant(1).combineOrMove(1, 0)
        assertEquals(2, merged.plantAt(0)!!.level)
        assertEquals(seed.appearance, merged.plantAt(0)!!.appearance)
        roundTrip(merged)
        assertEquals(merged.coins + 20, merged.harvest(0).coins)
        assertEquals(GardenAppearance(), merged.harvest(0).appearances[0])
    }

    @Test fun enlargementRejectsNeighborsRabbitAndEdgesWithoutMutatingState() {
        val bench = GardenDecoration("LogBench")
        val before = garden(bench)
        val crowded = before.copy(field = before.field.place(1, GardenPlant(1, 0, 0), FieldPosition(position.x + GardenPlacement.radius(bench) + 25f, position.z)))
        assertNotNull(crowded.field.items[1])
        assertEquals(crowded, crowded.transformField(0, GardenAppearance(150)))
        assertNotEquals(crowded, crowded.transformField(0, GardenAppearance(50)))
        val nearRabbit = before.placeInField(field, FieldPosition(-(GardenPlacement.footprint(bench).halfWidth + GardenPlacement.rabbitFootprint.halfWidth + 7f), 205f))
        assertEquals(-(GardenPlacement.footprint(bench).halfWidth + GardenPlacement.rabbitFootprint.halfWidth + 7f), nearRabbit.field.positions[0].x, 0f)
        assertEquals(nearRabbit, nearRabbit.transformField(0, GardenAppearance(150)))
        val nearEdge = before.placeInField(field, FieldPosition(GardenPlacement.HALF_WIDTH - GardenPlacement.footprint(bench).halfWidth - 5f, -400f))
        assertEquals(nearEdge, nearEdge.transformField(0, GardenAppearance(150)))
        assertNotEquals(crowded, crowded.transformField(0, GardenAppearance(100, 1)))
    }

    @Test fun versionNineLoadsAtOriginalScaleAndDirectionWithoutLosingWalletOrItems() {
        val before = garden(GardenDecoration("LogBench")).copy(warehouse = List(12) {
            if (it == 0) GardenPlant(-1, 1, 0xFFFF99AA.toInt(), 12345) else null
        })
        val parts = GardenSaveCodec.encode(before).split('|').take(19).toMutableList()
        parts[0] = "9"
        listOf(1, 5, 6, 7).forEach { parts[it] += ",0,0,0,0" }
        parts[17] = parts[17].split(';').joinToString(";") { if (it == "_") it else it.split(':').dropLast(2).joinToString(":") }
        assertEquals(before, GardenSaveCodec.decode(parts.joinToString("|")))
    }
}
