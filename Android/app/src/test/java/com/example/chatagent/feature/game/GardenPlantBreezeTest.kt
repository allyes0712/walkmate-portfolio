package com.example.chatagent.feature.game

import com.example.chatagent.platform.rendering3d.scene.GardenPlantBreeze
import org.junit.Assert.*
import org.junit.Test

class GardenPlantBreezeTest {
    @Test fun allShopPlantsUseRootPivotTapMotionButFurnitureDoesNot() {
        assertTrue(GardenPlantBreeze.isLivingPlant(null))
        for (id in listOf("CloverPatch", "Fern", "Lavender", "MushroomCluster", "SucculentPot", "Sunflower"))
            assertTrue(GardenPlantBreeze.isLivingPlant("models/items/$id.glb"))
        for (id in listOf("Cottage", "FlowerLamp", "LowWoodenPlatform"))
            assertFalse(GardenPlantBreeze.isLivingPlant("models/items/$id.glb"))
    }

    @Test fun onlyMatureFlowersTreesAndLivingFlowerDecorationsSway() {
        for (level in listOf(-1, 0, 1, 2)) for (kind in 0..2)
            assertEquals(0f, GardenPlantBreeze.amplitudeDegrees(level, kind, null), 0f)
        for (level in 3..5) for (kind in 1..2)
            assertTrue(GardenPlantBreeze.amplitudeDegrees(level, kind, null) > 0f)
        assertEquals(0f, GardenPlantBreeze.amplitudeDegrees(4, 0, null), 0f)
        assertTrue(GardenPlantBreeze.amplitudeDegrees(6, 0, null) > 0f)
        for (id in listOf("LeafNestBed", "LowWoodenPlatform", "FlowerLamp", "Cottage"))
            assertEquals(0f, GardenPlantBreeze.amplitudeDegrees(5, 1, "models/items/$id.glb"), 0f)
        for (id in listOf("Sunflower", "Lavender"))
            assertTrue(GardenPlantBreeze.amplitudeDegrees(0, 0, "models/items/$id.glb") > 0f)
    }

    @Test fun motionIsGentleContinuousAndDifferentBetweenPlants() {
        val amplitude = GardenPlantBreeze.amplitudeDegrees(5, 1, null)
        var positive = false
        var negative = false
        for (frame in 1..1800) {
            val time = frame / 60.0
            val angle = GardenPlantBreeze.angle(time, 2, amplitude)
            assertTrue(kotlin.math.abs(angle) <= amplitude)
            assertTrue(kotlin.math.abs(angle - GardenPlantBreeze.angle(time - 1.0 / 60, 2, amplitude)) < .07f)
            positive = positive || angle > .5f
            negative = negative || angle < -.5f
        }
        assertTrue(positive && negative)
        assertNotEquals(GardenPlantBreeze.angle(2.0, 1, amplitude), GardenPlantBreeze.angle(2.0, 2, amplitude))
    }
}
