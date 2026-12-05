package com.example.chatagent.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Test

class GardenSkyStarsTest {
    @Test fun cloudsDriftLeftAndWrapBeyondTheScreenEdges() {
        assertEquals(.25f, gardenCloudX(.25f, 0f, 180f), .001f)
        assertEquals(0f, gardenCloudX(.25f, 30f, 180f), .001f)
        assertEquals(.25f, gardenCloudX(.25f, 180f, 180f), .001f)
        assertEquals(-.24f, gardenCloudX(.25f, 58.8f, 180f), .001f)
        assertEquals(1.24f, gardenCloudX(.25f, 61.2f, 180f), .001f)
    }

    @Test fun cloudsAppearInDaylightAndDisappearAtNight() {
        assertEquals(0f, gardenCloudOpacity(0f), 0f)
        assertEquals(.5f, gardenCloudOpacity(6.5f), 0f)
        assertEquals(1f, gardenCloudOpacity(12f), 0f)
        assertEquals(1f, gardenCloudOpacity(17.5f), 0f)
        assertEquals(.5f, gardenCloudOpacity(18.5f), 0f)
        assertEquals(0f, gardenCloudOpacity(20f), 0f)
    }

    @Test fun starsFadeInAfterSunsetAndOutAtDawn() {
        assertEquals(0f, gardenStarOpacity(12f), 0f)
        assertEquals(0f, gardenStarOpacity(17.5f), 0f)
        assertEquals(0f, gardenStarOpacity(18f), 0f)
        assertEquals(.5f, gardenStarOpacity(18.5f), 0f)
        assertEquals(1f, gardenStarOpacity(20f), 0f)
        assertEquals(1f, gardenStarOpacity(0f), 0f)
        assertEquals(.5f, gardenStarOpacity(6.5f), 0f)
        assertEquals(0f, gardenStarOpacity(7f), 0f)
    }
}
