package com.example.chatagent.platform.rendering3d.scene;

/** Broad, almost flat spherical ground shared by Home and every decorating camera angle. */
public final class HomeGardenSurface {
    public static final float RADIUS = 6_500f;
    // Keep the large sphere smooth near its pole so objects do not float above coarse triangles.
    public static final int RINGS = 320;
    public static final int SECTORS = 64;
    public static final float CENTER_Y = -(float) Math.sqrt(
            (double) RADIUS * RADIUS - (double) GardenPlantLayout.RABBIT_Z * GardenPlantLayout.RABBIT_Z);

    private HomeGardenSurface() {}

    public static float height(float x, float z) {
        return (float) (CENTER_Y + Math.sqrt(Math.max(0.0,
                (double) RADIUS * RADIUS - (double) x * x - (double) z * z)));
    }
}
