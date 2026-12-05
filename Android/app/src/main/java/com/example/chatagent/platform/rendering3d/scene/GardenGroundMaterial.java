package com.example.chatagent.platform.rendering3d.scene;

import com.example.chatagent.platform.rendering3d.engine.ProceduralGlbFactory;

/** Shared ground material for the home garden and route map. Creates no renderer resources. */
public final class GardenGroundMaterial {
    private static final float RED = 0.105f;
    private static final float GREEN = 0.420f;
    private static final float BLUE = 0.075f;
    private static final float ROUGHNESS = 0.68f;

    private GardenGroundMaterial() {}

    public static byte[] createSphere(float radius, int rings, int sectors) {
        return ProceduralGlbFactory.createSphereGlb(
                radius, rings, sectors, RED, GREEN, BLUE, ROUGHNESS, 0f
        );
    }

    public static float[] clearColor() {
        return new float[]{RED, GREEN, BLUE, 1f};
    }
}
