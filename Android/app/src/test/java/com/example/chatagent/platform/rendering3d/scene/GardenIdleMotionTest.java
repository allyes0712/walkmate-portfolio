package com.example.chatagent.platform.rendering3d.scene;

import org.junit.Test;
import static org.junit.Assert.*;

public class GardenIdleMotionTest {
    @Test public void waitingStaysNearbyMovesBothAxesAndRests() {
        GardenIdleMotion motion = new GardenIdleMotion();
        float minX = 0f, maxX = 0f, minZ = 0f, maxZ = 0f;
        int walkingFrames = 0, restingFrames = 0, restRun = 0, longestRest = 0;
        for (int i = 0; i < 7200; i++) {
            float previousX = motion.x, previousZ = motion.z;
            motion.update(1f / 60f, true);
            assertTrue(Math.hypot(motion.x - previousX, motion.z - previousZ) <= 0.201);
            assertTrue(Math.abs(motion.x) <= 24.01f);
            assertTrue(Math.abs(motion.z) <= 12.01f);
            minX = Math.min(minX, motion.x); maxX = Math.max(maxX, motion.x);
            minZ = Math.min(minZ, motion.z); maxZ = Math.max(maxZ, motion.z);
            if (motion.walking) {
                walkingFrames++;
                restRun = 0;
            } else {
                restingFrames++;
                longestRest = Math.max(longestRest, ++restRun);
            }
        }
        assertTrue(minX < -10f && maxX > 10f);
        assertTrue(minZ < -10f && maxZ > 10f);
        assertTrue(walkingFrames > 0 && restingFrames > 0);
        assertTrue("Keep a short rest between steps", longestRest >= 48);
    }

    @Test public void completionReturnsSlowlyAndFacesForward() {
        GardenIdleMotion motion = new GardenIdleMotion();
        for (int i = 0; i < 480; i++) motion.update(1f / 60f, true);
        assertTrue(Math.hypot(motion.x, motion.z) > 1f);
        for (int i = 0; i < 1800; i++) {
            float previousX = motion.x, previousZ = motion.z;
            motion.update(1f / 60f, false);
            assertTrue(Math.hypot(motion.x - previousX, motion.z - previousZ) <= 0.201);
        }
        assertEquals(0f, motion.x, 0.01f);
        assertEquals(0f, motion.z, 0.01f);
        assertEquals(0f, motion.yaw, 0.01f);
        assertFalse(motion.walking);
    }

    @Test public void restartingWhileReturningDoesNotTeleport() {
        GardenIdleMotion motion = new GardenIdleMotion();
        for (int i = 0; i < 1000; i++) {
            float previousX = motion.x, previousZ = motion.z;
            motion.update(1f / 60f, i < 400 || i >= 430);
            assertTrue(Math.hypot(motion.x - previousX, motion.z - previousZ) <= 0.201);
        }
    }

    @Test public void turnsAndMotionWeightChangeGradually() {
        GardenIdleMotion motion = new GardenIdleMotion();
        for (int i = 0; i < 3600; i++) {
            float oldYaw = motion.yaw;
            float oldAmount = motion.motionAmount;
            motion.update(1f / 60f, i < 1800 || i >= 1830);
            float yawChange = (motion.yaw - oldYaw + 540f) % 360f - 180f;
            assertTrue(Math.abs(yawChange) <= 1.51f);
            assertTrue(Math.abs(motion.motionAmount - oldAmount) < 0.1f);
            assertTrue(motion.motionAmount >= 0f && motion.motionAmount <= 1f);
        }
    }

    @Test public void homeApproachesTheUserMoreOftenWithoutSpeedingUp() {
        GardenIdleMotion home = new GardenIdleMotion(true);
        GardenIdleMotion chat = new GardenIdleMotion();
        int homeFrontFrames = 0, chatFrontFrames = 0;
        float maxForward = 0f;
        for (int i = 0; i < 18000; i++) {
            float previousX = home.x, previousZ = home.z;
            home.update(1f / 60f, true);
            chat.update(1f / 60f, true);
            assertTrue(Math.hypot(home.x - previousX, home.z - previousZ) <= 0.201);
            assertTrue(Math.abs(home.x) <= 24.01f);
            assertTrue(home.z >= -0.01f && home.z <= 48.01f);
            if (home.z > 1f) homeFrontFrames++;
            if (chat.z > 1f) chatFrontFrames++;
            maxForward = Math.max(maxForward, home.z);
        }
        assertTrue(homeFrontFrames > chatFrontFrames);
        assertTrue(homeFrontFrames > 18000 * 0.85f);
        assertTrue(maxForward > 47f);
        for (int i = 0; i < 1800; i++) home.update(1f / 60f, false);
        assertTrue(home.isHomeFacingForward());
    }
}
