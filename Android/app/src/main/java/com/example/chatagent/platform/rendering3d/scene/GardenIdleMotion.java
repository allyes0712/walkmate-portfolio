package com.example.chatagent.platform.rendering3d.scene;

/** Small, slow steps around the starting point, with a rest between steps. */
final class GardenIdleMotion {
    private static final float SPEED = 12f;
    private static final float TURN_SPEED = 90f;
    private static final float ACCELERATION = 20f;
    private static final float REST_SECONDS = 0.9f;
    private static final float RETURN_DELAY_SECONDS = 10f;
    private static final float[][] STOPS = {
            {12f, 0f}, {24f, 0f}, {24f, 12f}, {12f, 12f},
            {0f, 12f}, {-12f, 12f}, {-12f, 0f}, {-12f, -12f},
            {0f, -12f}, {12f, -12f}, {12f, 0f}, {0f, 0f}
    };
    // Favor repeated short steps toward the user; return along the sides only between approaches.
    // All home waypoints stay in front of the starting position (+Z).
    private static final float[][] HOME_STOPS = {
            {0f, 10f}, {0f, 20f}, {0f, 30f}, {6f, 40f}, {12f, 48f},
            {24f, 28f}, {24f, 8f},
            {18f, 18f}, {12f, 28f}, {6f, 38f}, {0f, 48f},
            {-24f, 28f}, {-24f, 8f},
            {-18f, 18f}, {-12f, 28f}, {-6f, 38f}, {0f, 48f},
            {-18f, 24f}, {0f, 0f}
    };
    private final float[][] stops;

    GardenIdleMotion() { this(false); }

    GardenIdleMotion(boolean preferForward) {
        stops = preferForward ? HOME_STOPS : STOPS;
    }

    float x;
    float z;
    float yaw;
    boolean walking;
    float motionAmount;
    private float speed;
    private float turnSpeed;
    private int stopIndex;
    private float restRemaining = REST_SECONDS;
    private boolean wasPreparing;
    private boolean followingTap;
    private float tapX, tapZ, tapIdleSeconds;
    private float[][] obstacles = new float[0][];
    private java.util.List<float[]> path = java.util.Collections.emptyList();
    private int pathIndex;
    private boolean pathReturning, pathDirty;

    void setObstacles(float[][] next) {
        if (java.util.Arrays.deepEquals(obstacles, next)) return;
        obstacles = new float[next.length][];
        for (int i = 0; i < next.length; i++) obstacles[i] = next[i].clone();
        pathDirty = true;
    }
    boolean followsTap() { return followingTap; }
    private void replan(boolean returning) {
        path = GardenPathPlanner.plan(x, z, returning ? 0 : tapX, returning ? 0 : tapZ, obstacles);
        pathIndex = 0; pathReturning = returning; pathDirty = false;
    }

    void moveTo(float targetX, float targetZ) {
        if (!Float.isFinite(targetX) || !Float.isFinite(targetZ)) return;
        tapX = targetX; tapZ = targetZ; tapIdleSeconds = 0f;
        followingTap = true; restRemaining = 0f;
        replan(false);
    }

    void noteTap() { if (followingTap) tapIdleSeconds = 0f; }
    void advanceTapTimer(float seconds) { if (followingTap) tapIdleSeconds += Math.max(0f, seconds); }


    boolean isHomeFacingForward() {
        return Math.abs(x) < 0.01f && Math.abs(z) < 0.01f
                && Math.abs(yaw) < 0.5f && !walking;
    }

    void resumeAfterRest() {
        restRemaining = 0f;
        wasPreparing = true;
    }

    void update(float seconds, boolean preparing) {
        advanceTapTimer(seconds);
        walking = false;
        motionAmount = 0f;
        if (!followingTap && preparing != wasPreparing) {
            restRemaining = preparing && speed < 0.1f ? REST_SECONDS : 0f;
            wasPreparing = preparing;
        }
        if (restRemaining > 0f) {
            restRemaining = Math.max(0f, restRemaining - seconds);
            return;
        }
        boolean returningHome = followingTap && tapIdleSeconds >= RETURN_DELAY_SECONDS;
        boolean wandering = preparing && !followingTap;
        if (followingTap && (pathDirty || pathReturning != returningHome)) replan(returningHome);
        float[] waypoint = pathIndex < path.size() ? path.get(pathIndex) : null;
        float targetX = followingTap ? waypoint == null ? x : waypoint[0] : wandering ? stops[stopIndex][0] : 0f;
        float targetZ = followingTap ? waypoint == null ? z : waypoint[1] : wandering ? stops[stopIndex][1] : 0f;
        float dx = targetX - x;
        float dz = targetZ - z;
        float distance = (float) Math.hypot(dx, dz);
        if (distance < 0.03f) {
            x = targetX;
            z = targetZ;
            speed = 0f;
            if (followingTap && waypoint != null && pathIndex < path.size() - 1) {
                pathIndex++;
                return;
            }
            if (wandering) {
                stopIndex = (stopIndex + 1) % stops.length;
                restRemaining = REST_SECONDS;
            } else if (!followingTap || returningHome) {
                turnToward(0f, seconds);
                if (returningHome && waypoint != null && Math.abs(yaw) < 0.5f) followingTap = false;
                motionAmount = Math.min(0.35f, Math.abs(turnSpeed) / TURN_SPEED * 0.35f);
                walking = motionAmount > 0.01f;
            }
            return;
        }
        // Slow down through corners and ease into/out of each short step.
        float facing = (float) Math.toDegrees(Math.atan2(dx, dz));
        turnToward(facing, seconds);
        float alignment = Math.max(0f, (float) Math.cos(Math.toRadians(angleDifference(facing, yaw))));
        float travelSpeed = followingTap ? 100f : SPEED;
        float desiredSpeed = Math.min(travelSpeed, distance * 2.5f) * alignment * alignment;
        speed = approach(speed, desiredSpeed, (followingTap ? 180f : ACCELERATION) * seconds);
        float step = Math.min(distance, speed * seconds);
        x += dx / distance * step;
        z += dz / distance * step;
        motionAmount = Math.min(1f, Math.max(speed / travelSpeed, Math.abs(turnSpeed) / TURN_SPEED * 0.35f));
        walking = motionAmount > 0.01f;
        if (step >= distance) {
            x = targetX;
            z = targetZ;
            speed = 0f;
            if (wandering) {
                stopIndex = (stopIndex + 1) % stops.length;
                restRemaining = REST_SECONDS;
            }
        }
    }

    private void turnToward(float target, float seconds) {
        float delta = angleDifference(target, yaw);
        float desiredTurn = Math.max(-TURN_SPEED, Math.min(TURN_SPEED, delta * 4f));
        turnSpeed = approach(turnSpeed, desiredTurn, 180f * seconds);
        float rotation = turnSpeed * seconds;
        if (Math.abs(rotation) > Math.abs(delta) && rotation * delta >= 0f) {
            rotation = delta;
            turnSpeed = 0f;
        }
        yaw += rotation;
        yaw = (yaw + 540f) % 360f - 180f;
    }

    private static float approach(float current, float target, float maxChange) {
        return current + Math.max(-maxChange, Math.min(maxChange, target - current));
    }

    private static float angleDifference(float target, float current) {
        return (target - current + 540f) % 360f - 180f;
    }
}
