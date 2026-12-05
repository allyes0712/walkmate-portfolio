package com.example.chatagent.feature.game.scene;

import android.content.Context;
import android.opengl.Matrix;
import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.Scene3D;
import com.example.chatagent.platform.rendering3d.scene.Actor3DConfig;
import com.google.android.filament.Camera;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;

/** A model-only, consistently lit preview independent of the garden camera and time of day. */
public final class GardenCharacterPreviewScene implements Scene3D {
    private final Actor3DConfig config;
    private FilamentContext ctx;
    private GlbModel model;
    private IndirectLight environment;
    private int light;
    private int idle = -1;
    private float elapsed;
    private final float[] transform = new float[16];
    private float halfSize = .7f;
    private int width = 1, height = 1;

    public GardenCharacterPreviewScene(String characterId) {
        config = Actor3DConfig.forCharacter(characterId);
    }

    @Override public void setup(Context context, FilamentContext context3D) {
        ctx = context3D;
        light = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1f, .98f, .93f).intensity(100000f)
                .direction(-.4f, -1f, -.8f).castShadows(false).build(ctx.engine, light);
        ctx.scene.addEntity(light);
        environment = new IndirectLight.Builder().irradiance(1, new float[]{.65f, .65f, .65f})
                .intensity(35000f).build(ctx.engine);
        ctx.scene.setIndirectLight(environment);
        model = ctx.modelLoader.load(context, config.modelPath);
        float[] center = model.getAsset().getBoundingBox().getCenter();
        float[] extent = model.getAsset().getBoundingBox().getHalfExtent();
        halfSize = Math.max(extent[0], Math.max(extent[1], extent[2])) * 1.35f;
        Matrix.setIdentityM(transform, 0);
        Matrix.rotateM(transform, 0, 12f, 0f, 1f, 0f);
        Matrix.translateM(transform, 0, -center[0], -center[1], -center[2]);
        model.setTransform(transform);
        idle = model.findAnimationIndexContaining("idle");
        if (idle >= 0) model.setPoseTime(idle, 0f);
        model.setTransform(transform);
        setupCamera();
    }

    private void setupCamera() {
        if (ctx == null) return;
        double aspect = (double) width / height;
        double x = halfSize * Math.max(1, aspect);
        double y = halfSize * Math.max(1, 1 / aspect);
        ctx.camera.setProjection(Camera.Projection.ORTHO, -x, x, -y, y, .1, 20);
        ctx.camera.lookAt(0, .15, 3, 0, 0, 0, 0, 1, 0);
    }

    @Override public void onResize(int width, int height) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        setupCamera();
    }

    @Override public void update(float deltaSeconds) {
        elapsed += deltaSeconds;
        if (model != null) {
            if (idle >= 0) model.playLoop(idle, elapsed);
            model.setTransform(transform);
        }
    }

    @Override public void release() {
        if (ctx == null) return;
        ctx.scene.removeEntity(light);
        ctx.engine.destroyEntity(light);
        EntityManager.get().destroy(light);
        ctx.scene.setIndirectLight(null);
        if (environment != null) ctx.engine.destroyIndirectLight(environment);
        model = null;
        environment = null;
        ctx = null;
    }
}
