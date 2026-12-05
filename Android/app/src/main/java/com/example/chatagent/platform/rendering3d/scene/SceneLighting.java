package com.example.chatagent.platform.rendering3d.scene;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;

/**
 * Scene light/environment setup.
 */
public class SceneLighting {

    private final FilamentContext ctx;
    private final float mainLightDirectionX;
    private final float mainLightDirectionY;
    private final float mainLightDirectionZ;
    private final float mainLightIntensity;
    private final float fillLightIntensity;
    private float fillLightDirectionX = 0.5f;
    private float fillLightDirectionY = 0.5f;
    private float fillLightDirectionZ = 1f;

    public SceneLighting(FilamentContext ctx) {
        this(ctx, -0.5f, -1.0f, -0.8f);
    }

    public SceneLighting(FilamentContext ctx, float mainLightDirectionX, float mainLightDirectionY, float mainLightDirectionZ) {
        this(ctx, mainLightDirectionX, mainLightDirectionY, mainLightDirectionZ, 140000f, 60000f);
    }

    public SceneLighting(FilamentContext ctx, float mainLightDirectionX, float mainLightDirectionY,
                         float mainLightDirectionZ, float mainLightIntensity, float fillLightIntensity) {
        this.ctx = ctx;
        this.mainLightDirectionX = mainLightDirectionX;
        this.mainLightDirectionY = mainLightDirectionY;
        this.mainLightDirectionZ = mainLightDirectionZ;
        this.mainLightIntensity = mainLightIntensity;
        this.fillLightIntensity = fillLightIntensity;
    }

    public void setup() {
        setupLights();
        setupEnvironment();
    }

    public void setFillLightDirection(float x, float y, float z) {
        fillLightDirectionX = x;
        fillLightDirectionY = y;
        fillLightDirectionZ = z;
    }

    private void setupLights() {
        int mainLight = EntityManager.get().create();

        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.98f, 0.95f)
                .intensity(mainLightIntensity)
                .direction(mainLightDirectionX, mainLightDirectionY, mainLightDirectionZ)
                .castShadows(true)
                .shadowOptions(new LightManager.ShadowOptions())
                .build(ctx.engine, mainLight);

        ctx.scene.addEntity(mainLight);

        int fillLight = EntityManager.get().create();

        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.9f, 0.95f, 1.0f)
                .intensity(fillLightIntensity)
                .direction(fillLightDirectionX, fillLightDirectionY, fillLightDirectionZ)
                .castShadows(false)
                .build(ctx.engine, fillLight);

        ctx.scene.addEntity(fillLight);
    }

    private void setupEnvironment() {
        float[] shCoefficients = {
                0.6f, 0.6f, 0.6f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f
        };

        IndirectLight ibl = new IndirectLight.Builder()
                .irradiance(3, shCoefficients)
                .intensity(35000.0f)
                .build(ctx.engine);

        ctx.scene.setIndirectLight(ibl);
    }
}
