package com.example.chatagent.platform.rendering3d.scene;

/**
 * Model-specific configuration for the main 3D actor.
 *
 * GLB assets are expected to use +Y up, +Z forward, and a ground-centered origin.
 */
public class Actor3DConfig {

    public final String modelPath;
    public final float mapScale;
    public final float homeScale;
    public final float modelForwardYawOffset;
    public final String tapSpeechText;

    public final float frontHitOffset;
    public final float rearHitOffset;
    public final float frontHitY;
    public final float rearHitY;
    public final float frontHitRadius;
    public final float rearHitRadius;

    public Actor3DConfig(
            String modelPath,
            float mapScale,
            float homeScale,
            float modelForwardYawOffset,
            String tapSpeechText,
            float frontHitOffset,
            float rearHitOffset,
            float frontHitY,
            float rearHitY,
            float frontHitRadius,
            float rearHitRadius
    ) {
        this.modelPath = modelPath;
        this.mapScale = mapScale;
        this.homeScale = homeScale;
        this.modelForwardYawOffset = modelForwardYawOffset;
        this.tapSpeechText = tapSpeechText;
        this.frontHitOffset = frontHitOffset;
        this.rearHitOffset = rearHitOffset;
        this.frontHitY = frontHitY;
        this.rearHitY = rearHitY;
        this.frontHitRadius = frontHitRadius;
        this.rearHitRadius = rearHitRadius;
    }

    public static Actor3DConfig forCharacter(String id) {
        if ("guinea".equals(id)) return new Actor3DConfig(
                "models/animal/guinea.glb", 250f, GardenModelScale.WORLD_UNITS_PER_METER, 0f, "뀨!",
                52f, -52f, 96f, 86f, 116f, 108f);
        return defaultActor();
    }

    /** Default rabbit actor configuration. */
    public static Actor3DConfig defaultActor() {
        return new Actor3DConfig(
                "models/animal/rabbit.glb",
                250.0f,
                GardenModelScale.WORLD_UNITS_PER_METER,
                0.0f,
                "꾸잉!",
                52f,
                -52f,
                116f,
                102f,
                116f,
                108f
        );
    }
}
