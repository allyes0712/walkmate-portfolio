package com.example.chatagent.platform.rendering3d.scene;

/** Shared front angle; Home reserves extra space below the rabbit for the chat input. */
public final class HomeGardenCamera {
    // Face-height framing: look almost straight at the rabbit instead of down at its head.
    public static final float HOME_ZOOM = 0.90f;
    public static final float EYE_HEIGHT = 80f;
    public static final float TARGET_HEIGHT = 55f;
    public static final float EYE_Z = 720f;
    public static final float HALF_WIDTH = 185f;
    public static final float HALF_HEIGHT = 165f;
    public static final double PITCH_DEGREES = Math.toDegrees(Math.atan2(EYE_HEIGHT - TARGET_HEIGHT, EYE_Z));
    // The perspective frustum matches the previous framing at the foreground rabbit's feet.
    public static final double FRAMING_DISTANCE = Math.hypot(EYE_HEIGHT - TARGET_HEIGHT, EYE_Z)
            + TARGET_HEIGHT * Math.sin(Math.toRadians(PITCH_DEGREES))
            - GardenPlantLayout.RABBIT_Z * Math.cos(Math.toRadians(PITCH_DEGREES));

    /** The field's front view keeps only a small foreground margin. */
    public static double frontVerticalCenterOffset(double halfHeight) {
        return verticalCenterOffset(halfHeight, 0.92);
    }

    /** Leave 30% beneath the rabbit in Home so the chat controls do not cover its feet. */
    public static double homeVerticalCenterOffset(double halfHeight) {
        return verticalCenterOffset(halfHeight, 0.70);
    }

    private static double verticalCenterOffset(double halfHeight, double footY) {
        double pitch = Math.toRadians(PITCH_DEGREES);
        double rabbitUp = -TARGET_HEIGHT * Math.cos(pitch) - GardenPlantLayout.RABBIT_Z * Math.sin(pitch);
        return rabbitUp + (footY - 0.5) * 2.0 * halfHeight;
    }
    private HomeGardenCamera() {}
}
