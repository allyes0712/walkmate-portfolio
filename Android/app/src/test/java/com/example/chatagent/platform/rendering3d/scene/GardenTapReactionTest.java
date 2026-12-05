package com.example.chatagent.platform.rendering3d.scene;

import org.junit.Test;
import static org.junit.Assert.*;

public class GardenTapReactionTest {
    @Test public void tapBouncesOnceAndRepeatedAirborneTapsDoNotRestart() {
        GardenTapReaction reaction = new GardenTapReaction();
        reaction.tap();
        assertEquals(0f, reaction.height(), 0f);
        assertEquals(0f, reaction.progress(), 0f);
        reaction.update(0.325f, false);
        assertEquals(28f, reaction.height(), 0.01f);
        assertEquals(.5f, reaction.progress(), .001f);
        reaction.tap();
        reaction.update(0.325f, false);
        assertFalse(reaction.isJumping());
        assertEquals(1f, reaction.progress(), 0f);
        assertEquals(0f, reaction.height(), 0f);
        assertFalse(reaction.allowsRoaming());
        reaction.update(10f, false);
        assertEquals(0f, reaction.height(), 0f);
        assertFalse(reaction.allowsRoaming());
        reaction.update(4.9f, true);
        assertFalse(reaction.allowsRoaming());
        reaction.update(0.11f, true);
        assertTrue(reaction.allowsRoaming());
    }

    @Test public void afterLandingRabbitRestsAtHomeThenResumes() {
        GardenIdleMotion motion = new GardenIdleMotion();
        GardenTapReaction reaction = new GardenTapReaction();
        for (int i = 0; i < 480; i++) motion.update(1f / 60f, true);
        assertTrue(Math.hypot(motion.x, motion.z) > 1f);
        reaction.tap();
        float startX = motion.x, startZ = motion.z;
        int homeFrames = 0;
        boolean resumed = false;
        for (int i = 0; i < 2400; i++) {
            boolean jumping = reaction.isJumping();
            boolean wasAllowed = reaction.allowsRoaming();
            boolean atHome = motion.isHomeFacingForward();
            if (atHome && !jumping && !wasAllowed) homeFrames++;
            reaction.update(1f / 60f, atHome);
            if (!wasAllowed && reaction.allowsRoaming()) {
                assertTrue(homeFrames >= 300 && homeFrames <= 302);
                motion.resumeAfterRest();
                resumed = true;
            }
            if (!jumping) motion.update(1f / 60f, reaction.allowsRoaming());
            if (jumping) {
                assertEquals(startX, motion.x, 0f);
                assertEquals(startZ, motion.z, 0f);
            }
        }
        assertTrue(resumed);
        assertTrue(reaction.allowsRoaming());
    }
}
