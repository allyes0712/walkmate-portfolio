package com.example.chatagent.feature.game

import com.example.chatagent.platform.rendering3d.scene.GardenObjectReaction
import org.junit.Assert.*
import org.junit.Test

class GardenObjectReactionTest {
    @Test fun plantTapSwaysSlowlyInBothDirectionsAndSettlesWithoutAccumulation() {
        val motion = GardenObjectReaction(2)
        assertEquals(0f, motion.swayDegrees(0), 0f)
        motion.tap(0)
        motion.update(.25f)
        assertTrue(motion.swayDegrees(0) > 6f)
        assertEquals(0f, motion.swayDegrees(1), 0f)
        motion.update(.55f)
        assertTrue(motion.swayDegrees(0) < 0f)
        assertEquals(0f, motion.offset(0), 0f)
        repeat(20) {
            motion.tap(0)
            motion.update(.25f)
            assertTrue(motion.swayDegrees(0) in 6f..12f)
        }
        motion.cancel(0)
        assertEquals(0f, motion.swayDegrees(0), 0f)
        motion.tap(0)
        motion.update(2f)
        assertEquals(0f, motion.swayDegrees(0), 0f)
        assertEquals(0f, motion.swayDegrees(-1), 0f)
        assertEquals(0f, motion.swayDegrees(2), 0f)
    }

    @Test fun tappedObjectWigglesThenReturnsExactlyAndRepeatedTapsNeverAccumulate() {
        val motion = GardenObjectReaction(3)
        assertEquals(0f, motion.offset(0), 0f)
        motion.tap(1)
        motion.update(.04f)
        assertTrue(motion.offset(1) > 0f)
        assertEquals(0f, motion.offset(0), 0f)
        motion.update(.09f)
        assertTrue(motion.offset(1) < 0f)
        repeat(30) { motion.tap(1); motion.update(.04f); assertTrue(kotlin.math.abs(motion.offset(1)) < 6f) }
        motion.update(1f)
        assertEquals(0f, motion.offset(1), 0f)
        motion.tap(1); motion.update(.04f); motion.cancel(1)
        assertEquals(0f, motion.offset(1), 0f)
        motion.tap(-1); motion.tap(3); motion.update(Float.NaN)
        assertEquals(0f, motion.offset(1), 0f)
    }
}
