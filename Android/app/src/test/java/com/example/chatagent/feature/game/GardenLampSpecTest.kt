package com.example.chatagent.feature.game

import com.example.chatagent.platform.rendering3d.scene.GardenLampSpec
import com.example.chatagent.platform.rendering3d.scene.GardenSceneTime
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GardenLampSpecTest {
    @Test fun lampsFadeAtSeasonalDuskAndDawnAndStayOffDuringDay() {
        val date = LocalDate.of(2026, 10, 15)
        fun light(hour: Int, minute: Int) = GardenLampSpec.brightness(GardenSceneTime.phaseHour(
            date.atTime(hour, minute).atZone(ZoneId.of("Asia/Seoul")).toInstant().toEpochMilli()))
        assertEquals(1f, light(0, 0), 0f)
        assertEquals(.5f, light(6, 25), .001f)
        assertEquals(0f, light(6, 40), 0f)
        assertEquals(0f, light(12, 0), 0f)
        assertEquals(0f, light(17, 10), 0f)
        assertEquals(.5f, light(17, 55), .001f)
        assertEquals(1f, light(18, 25), 0f)
        assertEquals(0f, GardenLampSpec.brightness(Float.NaN), 0f)
    }
    @Test fun daylightHidesOnlyFirePartsPresentInTheRuntimeCampfire() {
        val bytes = java.io.File("src/main/assets/models/items/WoodlandCampfire.glb").readBytes()
        val jsonLength = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(12)
        val json = String(bytes, 20, jsonLength, Charsets.UTF_8)
        val parts = GardenLampSpec.CAMPFIRE.dayHiddenNodes()
        assertEquals(15, parts.toSet().size)
        assertTrue(parts.all { json.contains("\"$it\"") })
        assertTrue(parts.none { it.contains("Log") || it.contains("RiverStone") || it.contains("AshBed") })
        for (spec in GardenLampSpec.values().filter { it != GardenLampSpec.CAMPFIRE }) {
            assertTrue(spec.dayHiddenNodes().isEmpty())
        }
        assertEquals(0f, GardenLampSpec.brightness(12f), 0f)
        assertTrue(GardenLampSpec.brightness(17.01f) > 0f)
        assertEquals(1f, GardenLampSpec.brightness(20f), 0f)
    }

    @Test fun onlyCatalogLampsHaveLightSources() {
        val lamps = com.example.chatagent.feature.game.domain.GardenShopCatalog.items.filter {
            GardenLampSpec.forPath(it.modelAsset) != null
        }
        assertEquals(setOf("GardenLantern", "FlowerLamp", "WoodlandStreetLamp", "WoodlandCampfire"), lamps.map { it.id }.toSet())
        assertNull(GardenLampSpec.forPath(null))
    }
}
