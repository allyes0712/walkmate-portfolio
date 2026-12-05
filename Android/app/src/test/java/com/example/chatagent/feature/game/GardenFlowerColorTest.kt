package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.data.GardenSaveCodec
import com.example.chatagent.feature.game.domain.*
import com.example.chatagent.platform.rendering3d.scene.GardenFlowerColor
import org.junit.Assert.*
import org.junit.Test

class GardenFlowerColorTest {
    @Test fun blueAndWhiteBreedVisibleLightBlue() {
        val bed = FlowerBed(List(FlowerBed.CAPACITY) { index -> when (index) {
            0 -> FlowerBedPlant(GardenPlant(5, MergeGarden.DAISY, 0xFF239DCA.toInt()), 0)
            1 -> FlowerBedPlant(GardenPlant(5, MergeGarden.DAISY, 0xFFFFFFFF.toInt()), 0)
            else -> null
        } }).refresh(FlowerBed.BREEDING_MILLIS)
        val child = bed.slots.filterNotNull().single { it.plant.level == 3 }.plant
        assertEquals(0xFF91CEE4.toInt(), child.color)
        assertNotEquals(0xFFFFFFFF.toInt(), GardenFlowerColor.petalTint(child.color))
        assertNotEquals(0xFFFFFFFF.toInt(), GardenFlowerColor.petalTint(0xFF358F7F.toInt()))
    }

    @Test fun legacyWhiteFlowersMigrateOnceAcrossAllLocations() {
        val plant = GardenPlant(5, MergeGarden.DAISY, 0xFF488234.toInt())
        val garden = MergeGarden().plant(0, plant.kind, plant.color).copy(
            warehouse = List(12) { if (it == 0) plant else null },
            field = GardenField(List(GardenField.CAPACITY) { if (it == 0) plant else null }),
            flowerBed = FlowerBed(List(16) { if (it == 0) FlowerBedPlant(plant, 123) else null }))
        val oldSave = GardenSaveCodec.encode(garden).replaceFirst("25|", "24|")
        val migrated = GardenSaveCodec.decode(oldSave)
        assertEquals(-1, migrated.colors[0])
        assertEquals(-1, (migrated.warehouse[0] as GardenPlant).color)
        assertEquals(-1, (migrated.field.items[0] as GardenPlant).color)
        assertEquals(-1, migrated.flowerBed.slots[0]!!.plant.color)
        assertEquals(123L, migrated.flowerBed.slots[0]!!.stageStartedAtMillis)
        assertEquals(migrated, GardenSaveCodec.decode(GardenSaveCodec.encode(migrated)))
        assertEquals(garden, GardenSaveCodec.decode(GardenSaveCodec.encode(garden)))
    }
}
