package com.example.chatagent.platform.rendering3d.scene;

import java.util.Arrays;

/** Visual-only reactions: a brief object wiggle or a slower root-pivot plant sway. */
public final class GardenObjectReaction {
    private static final float WIGGLE_DURATION = .65f;
    private static final float SWAY_DURATION = 1.8f;
    private final float[] elapsed;
    public GardenObjectReaction(int count) { elapsed = new float[count]; Arrays.fill(elapsed, SWAY_DURATION); }
    public void tap(int index) { if (index >= 0 && index < elapsed.length) elapsed[index] = 0f; }
    public void cancel(int index) { if (index >= 0 && index < elapsed.length) elapsed[index] = SWAY_DURATION; }
    public void update(float seconds) {
        if (!Float.isFinite(seconds) || seconds < 0f) return;
        for (int i = 0; i < elapsed.length; i++) elapsed[i] = Math.min(SWAY_DURATION, elapsed[i] + seconds);
    }
    public float swayDegrees(int index) {
        if (index < 0 || index >= elapsed.length || elapsed[index] >= SWAY_DURATION) return 0f;
        float t = elapsed[index] / SWAY_DURATION;
        // Broad, slow swings ease back into the ambient breeze without moving the roots.
        return 12f * (float) Math.sin(t * Math.PI * 3) * (1f - t) * (1f - t);
    }

    public float offset(int index) {
        if (index < 0 || index >= elapsed.length || elapsed[index] >= WIGGLE_DURATION) return 0f;
        float t = elapsed[index] / WIGGLE_DURATION;
        return 6f * (float) Math.sin(t * Math.PI * 6) * (1f - t) * (1f - t);
    }
}
