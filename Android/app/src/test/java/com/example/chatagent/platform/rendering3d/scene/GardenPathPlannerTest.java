package com.example.chatagent.platform.rendering3d.scene;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class GardenPathPlannerTest {
    @Test public void unobstructedTargetUsesDirectPath() {
        List<float[]> route = GardenPathPlanner.plan(0, 0, 60, 80, new float[0][]);
        assertEquals(1, route.size());
        assertArrayEquals(new float[]{60, 80}, route.get(0), 0.001f);
    }

    @Test public void routeGoesAroundBlockingObjectAndEverySegmentIsClear() {
        float[][] objects = {{0, 40, 15}};
        List<float[]> route = GardenPathPlanner.plan(0, 0, 0, 80, objects);
        assertTrue(route.size() > 1);
        float[] previous = {0, 0};
        boolean detoured = false;
        for (float[] waypoint : route) {
            assertTrue(GardenPathPlanner.clear(previous, waypoint, objects));
            detoured |= Math.abs(waypoint[0]) > 15;
            previous = waypoint;
        }
        assertTrue(detoured);
        assertArrayEquals(new float[]{0, 80}, previous, 0.001f);
    }

    @Test public void targetInsideAnObjectStopsOutsideItsFootprint() {
        float[][] objects = {{0, 40, 15}};
        List<float[]> route = GardenPathPlanner.plan(0, 0, 0, 40, objects);
        assertFalse(route.isEmpty());
        float[] end = route.get(route.size() - 1);
        assertTrue(Math.hypot(end[0], end[1] - 40) >= 15);
    }

    @Test public void overlappingObjectsStillProduceClearWaypoints() {
        float[][] objects = {{0, 40, 15}, {10, 50, 15}};
        List<float[]> route = GardenPathPlanner.plan(0, 0, 0, 100, objects);
        assertFalse(route.isEmpty());
        float[] previous = {0, 0};
        for (float[] next : route) {
            assertTrue(GardenPathPlanner.clear(previous, next, objects));
            previous = next;
        }
    }

    @Test public void actorAvoidsObjectGoingOutAndComingHome() {
        GardenIdleMotion motion = new GardenIdleMotion();
        motion.setObstacles(new float[][]{{0, 40, 15}});
        motion.moveTo(0, 80);
        for (int frame = 0; frame < 1800; frame++) {
            if (frame < 600 && frame % 60 == 0) motion.noteTap();
            motion.update(1f / 60f, false);
            assertTrue("Actor crossed obstacle", Math.hypot(motion.x, motion.z - 40) >= 14.99);
        }
        assertEquals(0f, motion.x, 0.05f);
        assertEquals(0f, motion.z, 0.05f);
    }

    @Test public void changedObjectPlacementReplansBeforeTheNextStep() {
        GardenIdleMotion motion = new GardenIdleMotion();
        motion.moveTo(0, 120);
        for (int i = 0; i < 30; i++) motion.update(1f / 60f, false);
        motion.setObstacles(new float[][]{{0, 70, 15}});
        for (int frame = 0; frame < 900; frame++) {
            if (frame < 300 && frame % 60 == 0) motion.noteTap();
            motion.update(1f / 60f, false);
            assertTrue(Math.hypot(motion.x, motion.z - 70) >= 14.99);
        }
    }
}
