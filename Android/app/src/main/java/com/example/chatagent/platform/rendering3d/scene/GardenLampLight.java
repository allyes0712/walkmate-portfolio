package com.example.chatagent.platform.rendering3d.scene;

import android.opengl.Matrix;
import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.google.android.filament.EntityManager;
import com.google.android.filament.LightManager;
import com.google.android.filament.MaterialInstance;
import java.util.ArrayList;
import java.util.List;

/** Scene-owned light. The rendered model matrix also handles tabletop height, rotation and dragging. */
final class GardenLampLight {
    private final FilamentContext ctx;
    private final GardenLampSpec spec;
    private final int entity;
    private final List<MaterialInstance> emitters = new ArrayList<>();
    private final float[] local, world = new float[4];
    private float lastBrightness = -1f;
    private boolean attached;
    private final List<Integer> fireParts = new ArrayList<>();
    private boolean fireVisible = true;

    GardenLampLight(FilamentContext ctx, GlbModel model, GardenLampSpec spec) {
        this.ctx = ctx; this.spec = spec;
        local = new float[]{spec.x, spec.y, spec.z, 1f};
        for (MaterialInstance material : model.getAsset().getInstance().getMaterialInstances()) {
            if (spec.materialName.equals(material.getName()) && material.getMaterial().hasParameter("emissiveFactor")) {
                emitters.add(material);
            }
        }
        for (String node : spec.dayHiddenNodes()) {
            int part = model.getAsset().getFirstEntityByName(node);
            if (part != 0) fireParts.add(part);
        }
        setFireVisible(GardenLampSpec.brightness(GardenSceneTime.currentHour()) > 0f);
        entity = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.POINT)
                .color(spec.red, spec.green, spec.blue).intensityCandela(0f)
                .falloff(spec.range).castShadows(false).build(ctx.engine, entity);
    }

    private void setFireVisible(boolean visible) {
        if (fireVisible == visible) return;
        for (int part : fireParts) {
            if (visible) ctx.scene.addEntity(part);
            else ctx.scene.removeEntity(part);
        }
        fireVisible = visible;
    }

    void place(float[] transform, float scale, float brightness) {
        setFireVisible(brightness > 0f);
        LightManager lights = ctx.engine.getLightManager();
        int instance = lights.getInstance(entity);
        if (brightness != lastBrightness) {
            for (MaterialInstance material : emitters) {
                // Keep the bulb's warm color visible instead of saturating it to white.
                float emission = 2f * brightness;
                material.setParameter("emissiveFactor", emission * spec.red, emission * spec.green, emission * spec.blue);
            }
            lastBrightness = brightness;
        }
        if (brightness > 0f) {
            Matrix.multiplyMV(world, 0, transform, 0, local, 0);
            lights.setPosition(instance, world[0], world[1], world[2]);
            // Coordinates are stylized world units, so power scales with area (inverse-square law).
            lights.setIntensityCandela(instance, spec.candela * scale * scale * brightness);
            lights.setFalloff(instance, spec.range * scale);
            if (!attached) { ctx.scene.addEntity(entity); attached = true; }
        } else if (attached) {
            lights.setIntensityCandela(instance, 0f);
            ctx.scene.removeEntity(entity); attached = false;
        }
    }

    void release() {
        if (attached) ctx.scene.removeEntity(entity);
        ctx.engine.destroyEntity(entity);
        EntityManager.get().destroy(entity);
    }
}
