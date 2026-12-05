package com.example.chatagent.platform.rendering3d.scene;

import org.junit.Test;
import static org.junit.Assert.*;

public class GardenTapMoveTest {
    private void advance(GardenIdleMotion motion, float seconds) {
        for (int frame = 0; frame < Math.round(seconds * 60); frame++) motion.update(1f / 60f, false);
    }

    @Test public void walksTowardTappedPointThenReturnsAfterTenIdleSeconds() {
        GardenIdleMotion motion = new GardenIdleMotion();
        motion.moveTo(0, 80);
        advance(motion, 9f);
        assertEquals(80f, motion.z, 1f);
        advance(motion, 12f);
        assertEquals(0f, motion.x, 0.05f);
        assertEquals(0f, motion.z, 0.05f);
        assertEquals(0f, motion.yaw, 0.5f);
    }

    @Test public void anotherTapResetsTheTenSecondCountdown() {
        GardenIdleMotion motion = new GardenIdleMotion();
        motion.moveTo(0, 80);
        advance(motion, 4f);
        motion.noteTap();
        advance(motion, 9f);
        assertEquals(80f, motion.z, 1f);
        advance(motion, 12f);
        assertEquals(0f, motion.z, 0.05f);
    }

    @Test public void retargetingDoesNotTeleportAndLatestTargetWins() {
        GardenIdleMotion motion = new GardenIdleMotion();
        motion.moveTo(0, 80);
        advance(motion, 2f);
        float oldX = motion.x, oldZ = motion.z;
        motion.moveTo(60, 80);
        assertEquals(oldX, motion.x, 0f);
        assertEquals(oldZ, motion.z, 0f);
        motion.update(1f / 60f, false);
        assertTrue(Math.hypot(motion.x - oldX, motion.z - oldZ) <= 1.67);
        advance(motion, 4f);
        assertEquals(60f, motion.x, 2f);
        assertEquals(80f, motion.z, 2f);
    }

    @Test public void invalidCoordinatesDoNotMoveTheActor() {
        GardenIdleMotion motion = new GardenIdleMotion();
        motion.moveTo(Float.NaN, Float.POSITIVE_INFINITY);
        advance(motion, 8f);
        assertEquals(0f, motion.x, 0f);
        assertEquals(0f, motion.z, 0f);
    }
}
