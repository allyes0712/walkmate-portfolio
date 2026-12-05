package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test

class GardenFixedSignpostTest {
    @Test fun runtimeSignpostExposesBothArrowNodesUsedForPickingAndFraming() {
        val bytes = java.io.File("src/main/assets/models/items/ArrowSignpost.glb").readBytes()
        val jsonLength = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(12)
        val json = String(bytes, 20, jsonLength, Charsets.UTF_8)
        for (action in com.example.chatagent.capability.garden.scene.GardenSignpostAction.values()) {
            assertTrue("Missing arrow node: ${action.nodeName}", json.contains("\"${action.nodeName}\""))
        }
    }

    @Test fun newFieldsUseTheUserSelectedPositionAndSize() {
        val field = MergeGarden().field
        assertEquals(FieldPosition(110f, 300f), field.signpostPosition)
        assertEquals(60, field.signpostScalePercent)
        assertTrue(field.canPlaceSignpost(field.signpostPosition))
    }

    @Test fun previousDefaultIsEnlargedAndMovedOnceWithoutLosingProgress() {
        val before = MergeGarden(coins = 753, energy = 42,
            field = GardenField(signpostPosition = FieldPosition(50.566757f, 519.8151f), signpostScalePercent = 50))
        fun previous(garden: MergeGarden) = GardenSaveCodec.encode(garden).split('|')
            .take(25).toMutableList().apply { this[0] = "18" }.joinToString("|")
        val restored = GardenSaveCodec.decode(previous(before))
        assertEquals(before.copy(field = GardenField()), restored)
        assertEquals(restored, GardenSaveCodec.decode(GardenSaveCodec.encode(restored)))
        val recent = before.copy(field = GardenField(signpostPosition = FieldPosition(50.566757f, 459.8151f), signpostScalePercent = 60))
        val recentSave = GardenSaveCodec.encode(recent).split('|').take(25).toMutableList().apply { this[0] = "19" }.joinToString("|")
        assertEquals(restored, GardenSaveCodec.decode(recentSave))
        val behind = before.copy(field = GardenField(signpostPosition = FieldPosition(160f, 0f), signpostScalePercent = 60))
        val behindSave = GardenSaveCodec.encode(behind).split('|').take(25).toMutableList().apply { this[0] = "22" }.joinToString("|")
        assertEquals(restored, GardenSaveCodec.decode(behindSave))
        val customized = before.copy(field = before.field.copy(signpostPosition = FieldPosition(-400f, -400f)))
        assertEquals(customized, GardenSaveCodec.decode(previous(customized)))
        val blocked = before.copy(field = before.field.place(0, GardenPlant(1, 0, 0), GardenPlacement.signpost))
        assertNotNull(blocked.field.items[0])
        assertEquals(blocked, GardenSaveCodec.decode(previous(blocked)))
    }

    @Test fun version13KeepsPlantsAtTheHomeLandmarkWithoutLosingProgress() {
        val item = GardenPlant(1, 0, 0)
        val field = GardenField(items = List(GardenField.CAPACITY) { if (it == 0) item else null },
            positions = GardenField().positions.toMutableList().apply { this[0] = GardenPlacement.signpost })
        val before = MergeGarden(coins = 753, energy = 42, field = field)
        val old = GardenSaveCodec.encode(before).split('|').take(21).toMutableList().apply { this[0] = "13" }
        val restored = GardenSaveCodec.decode(old.joinToString("|"))
        assertEquals(before, restored.copy(field = before.field))
        assertEquals(item, restored.field.items[0])
        assertEquals(GardenPlacement.signpost, restored.field.positions[0])
        assertTrue(restored.field.isValidSignpostPosition(restored.field.signpostPosition))
        assertEquals(restored, GardenSaveCodec.decode(GardenSaveCodec.encode(restored)))
    }

    @Test fun resizedHomeSignpostPersistsWithoutBlockingFieldPlacement() {
        val position = FieldPosition(-400f, -400f)
        val original = GardenField(signpostPosition = position)
        val enlarged = original.resizeSignpost(150)
        assertEquals(150, enlarged.signpostScalePercent)
        assertEquals(position, enlarged.signpostPosition)
        val plant = GardenPlant(1, 0, 0)
        val near = FieldPosition(-335f, -400f)
        assertTrue(original.canPlace(plant, near))
        assertTrue(enlarged.canPlace(plant, near))
        val occupied = original.place(0, plant, near)
        assertEquals(occupied, occupied.resizeSignpost(150))
        val besideRabbit = GardenField(signpostPosition = FieldPosition(78f, 250f), signpostScalePercent = 100)
        assertEquals(besideRabbit, besideRabbit.resizeSignpost(110))
        assertEquals(enlarged, enlarged.resizeSignpost(40))
        assertEquals(enlarged, enlarged.resizeSignpost(160))
        assertEquals(enlarged, enlarged.resizeSignpost(115))
        val garden = MergeGarden(coins = 234, energy = 56, field = enlarged)
        assertEquals(garden, GardenSaveCodec.decode(GardenSaveCodec.encode(garden)))
        val shrunk = garden.copy(field = enlarged.resizeSignpost(50))
        assertEquals(50, shrunk.field.signpostScalePercent)
        assertEquals(shrunk, GardenSaveCodec.decode(GardenSaveCodec.encode(shrunk)))
    }

    @Test fun version14PreservesUserPositionAndDefaultsToFullSize() {
        val garden = MergeGarden(coins = 876, wood = 32,
            field = GardenField(signpostPosition = FieldPosition(-400f, -400f), signpostScalePercent = 100))
        val previous = GardenSaveCodec.encode(garden).split('|').take(23).toMutableList().apply { this[0] = "14" }
        assertEquals(garden, GardenSaveCodec.decode(previous.joinToString("|")))
    }

    @Test fun movedHomeSignpostPersistsWithoutBlockingFieldPlacement() {
        val garden = MergeGarden(coins = 987, energy = 43,
            field = GardenField().place(0, GardenDecoration("Birdhouse"), FieldPosition(-600f, -600f)))
        val position = FieldPosition(220f, 320f)
        val moved = garden.placeInField(GardenLocation.Signpost, position)
        assertEquals(position, moved.field.signpostPosition)
        assertEquals(garden, moved.copy(field = garden.field))
        assertEquals(garden.field.items, moved.field.items)
        assertEquals(moved, GardenSaveCodec.decode(GardenSaveCodec.encode(moved)))
        val sprout = GardenPlant(1, 0, 0)
        assertTrue(moved.field.canPlace(sprout, position))
        assertTrue(moved.field.canPlace(sprout, GardenPlacement.signpost))
        assertEquals(moved, moved.transfer(GardenLocation.Signpost, GardenLocation.Warehouse(0)))
        assertEquals(moved, moved.transfer(GardenLocation.Signpost, GardenLocation.Board(0)))
    }

    @Test fun signpostRejectsRabbitObjectsAndOutsideGroundWithoutChangingTheSave() {
        val garden = MergeGarden(field = GardenField().place(0, GardenDecoration("Birdhouse"), FieldPosition(-600f, -600f)))
        listOf(GardenPlacement.rabbit, FieldPosition(-600f, -600f), FieldPosition(2000f, 0f), FieldPosition(0f, -3000f)).forEach {
            assertFalse(garden.canPlaceInField(GardenLocation.Signpost, it))
            assertEquals(garden, garden.placeInField(GardenLocation.Signpost, it))
        }
    }

    @Test fun previousSaveUsesTheDefaultSignpostPositionWithoutLosingProgress() {
        val garden = MergeGarden(coins = 876, wood = 32)
        val previous = GardenSaveCodec.encode(garden).split('|').take(21).toMutableList().apply { this[0] = "13" }
        assertEquals(garden, GardenSaveCodec.decode(previous.joinToString("|")))
    }

    @Test fun homeSignpostIsNotForSaleAndItsPositionAllowsFieldPlacement() {
        assertNull(GardenShopCatalog.find("ArrowSignpost"))
        val garden = MergeGarden(coins = 123, wood = 456)
        assertEquals(garden, garden.craft("ArrowSignpost"))
        assertTrue(garden.field.canPlace(GardenPlant(1, 0, 0), GardenPlacement.signpost))
        assertTrue(GardenField().canPlace(GardenDecoration("LogBench"), GardenPlacement.signpost))
        val placed = garden.copy(field = garden.field.place(0, GardenDecoration("LogBench"), GardenPlacement.signpost))
        assertNotNull(placed.field.items[0])
        assertEquals(placed, GardenSaveCodec.decode(GardenSaveCodec.encode(placed)))
    }

    @Test fun oldSignsAreRemovedWithoutResettingItemsResourcesOrFieldTransforms() {
        val plant = GardenPlant(3, 0, 0, appearance = GardenAppearance(130, 2))
        val before = MergeGarden(coins = 987, energy = 43, wood = 65, flowers = 21,
            warehouse = List(12) { if (it == 1) plant else null },
            field = GardenField().place(2, GardenDecoration("Birdhouse", GardenAppearance(120, 3)), FieldPosition(-600f, -600f)))
        for (version in listOf(8, 9, 10, 11, 12)) {
            val saved = GardenSaveCodec.encode(before).split('|').toMutableList()
            saved[0] = version.toString()
            if (version <= 10) {
                listOf(1, 5, 6, 7).forEach { saved[it] += ",0,0,0,0" }
                saved[19] += ",100:0,100:0,100:0,100:0"
            }
            saved[17] = saved[17].split(';').toMutableList().apply { this[0] = "dec:ArrowSignpost:150:3" }.joinToString(";")
            saved[18] = saved[18].split(',').toMutableList().apply { this[0] = "ArrowSignpost"; this[1] = "ArrowSignpost" }.joinToString(",")
            saved[20] = saved[20].split(',').toMutableList().apply { this[0] = "140:2" }.joinToString(",")
            if (version < 10) saved[17] = saved[17].split(';').joinToString(";") {
                if (it == "_") it else it.split(':').dropLast(2).joinToString(":")
            }
            val migrated = GardenSaveCodec.decode(saved.take(if (version < 10) 19 else 21).joinToString("|"))
            val expected = if (version >= 10) before else before.copy(
                warehouse = before.warehouse.map { if (it is GardenPlant) it.copy(appearance = GardenAppearance()) else it },
                field = before.field.copy(items = before.field.items.map { if (it is GardenDecoration) it.copy(appearance = GardenAppearance()) else it }))
            assertEquals("Version $version", expected, migrated)
            assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
        }
    }

    @Test fun objectsAtTheHomeLandmarkKeepTheirPositionsDuringUpgrade() {
        val item = GardenDecoration("LogBench", GardenAppearance(120, 1))
        val field = GardenField(items = List(GardenField.CAPACITY) { if (it == 0) item else null },
            positions = GardenField().positions.toMutableList().apply { this[0] = GardenPlacement.signpost })
        val before = MergeGarden(coins = 123, energy = 45, field = field, warehouse = List(12) { GardenPlant(1, 0, 0) })
        val saved = GardenSaveCodec.encode(before).split('|').toMutableList().apply { this[0] = "12" }
        val migrated = GardenSaveCodec.decode(saved.take(21).joinToString("|"))
        assertEquals(before, migrated.copy(field = before.field))
        assertEquals(item, migrated.field.items[0])
        assertEquals(GardenPlacement.signpost, migrated.field.positions[0])
        assertTrue(migrated.field.canPlace(item, migrated.field.positions[0], 0))
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
    }
}
