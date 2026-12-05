package com.example.chatagent.platform.rendering3d.scene;

/** One bounce per tap, then five seconds at home before roaming resumes. */
final class GardenTapReaction {
    private static final float DURATION = 0.65f;
    private float elapsed = DURATION;
    private boolean suppressRoaming;
    private float homeRestSeconds;

    void tap() {
        if (isJumping()) return;
        elapsed = 0f;
        suppressRoaming = true;
        homeRestSeconds = 0f;
    }

    float progress() { return elapsed / DURATION; }

    boolean allowsRoaming() { return !suppressRoaming; }
    boolean isJumping() { return elapsed < DURATION; }
    void update(float seconds, boolean atHome) {
        boolean jumping = isJumping();
        elapsed = Math.min(DURATION, elapsed + seconds);
        if (suppressRoaming && !jumping) {
            homeRestSeconds = atHome ? homeRestSeconds + seconds : 0f;
            if (homeRestSeconds >= 5f) suppressRoaming = false;
        }
    }

    float height() {
        if (!isJumping()) return 0f;
        float arc = (float) Math.sin(Math.PI * elapsed / DURATION);
        return 28f * arc * arc;
    }
}
