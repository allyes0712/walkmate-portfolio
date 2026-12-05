package com.example.chatagent.feature.walking.scene;

import com.example.chatagent.platform.rendering3d.scene.Actor3DConfig;

import android.content.Context;
import android.opengl.Matrix;
import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.Scene3D;
import com.google.android.filament.Camera;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.RenderableManager;

/** 앱 밖 산책 오버레이에 현재 Actor3DConfig 모델의 정면만 보여주는 경량 씬. */
public class PetOverlayScene implements Scene3D {
    private static final String TAG = "PetOverlayScene";

    private final Actor3DConfig actorConfig;
    private FilamentContext ctx;
    private GlbModel actorModel;
    private int walkAnimationIndex;
    private int runAnimationIndex;
    private int idleAnimationIndex;
    private float animationTime;
    private boolean walking;
    private boolean running;
    private float playbackRate = 0.65f;
    private float headingDegrees;
    private boolean mapPresentation;
    private int width = 1;
    private int height = 1;

    public PetOverlayScene(Actor3DConfig actorConfig) {
        this.actorConfig = actorConfig;
    }

    public void setMotion(boolean walking, boolean running, float playbackRate) {
        boolean nextRunning = walking && running;
        if (this.walking != walking || this.running != nextRunning) {
            this.walking = walking;
            this.running = nextRunning;
            animationTime = 0f;
        }
        this.playbackRate = Math.max(0.5f, Math.min(1.8f, playbackRate));
    }

    /** Rotates the map actor toward the user's latest GPS bearing. */
    public void setHeadingDegrees(float headingDegrees) {
        this.headingDegrees = headingDegrees;
        updateTransform();
    }

    /** Uses a slightly elevated camera so the actor visually stands on a tilted map plane. */
    public void setMapPresentation(boolean mapPresentation) {
        this.mapPresentation = mapPresentation;
        setupCamera();
    }

    @Override
    public void setup(Context context, FilamentContext ctx) {
        this.ctx = ctx;
        setupLighting();

        actorModel = ctx.modelLoader.load(context, actorConfig.modelPath);
        if (actorModel == null || actorModel.getAsset() == null) {
            Log.e(TAG, "Unable to load overlay actor: " + actorConfig.modelPath);
            return;
        }

        int namedWalk = actorModel.findAnimationIndexContaining("walk");
        int namedRun = actorModel.findAnimationIndexContaining("run");
        if (namedRun < 0) namedRun = actorModel.findAnimationIndexContaining("hop");
        int namedIdle = actorModel.findAnimationIndexContaining("idle");
        walkAnimationIndex = namedWalk >= 0 ? namedWalk : 0;
        runAnimationIndex = namedRun >= 0 ? namedRun : walkAnimationIndex;
        idleAnimationIndex = namedIdle >= 0 ? namedIdle : walkAnimationIndex;

        RenderableManager renderableManager = ctx.engine.getRenderableManager();
        for (int entity : actorModel.getAsset().getEntities()) {
            if (renderableManager.hasComponent(entity)) {
                int instance = renderableManager.getInstance(entity);
                renderableManager.setCastShadows(instance, false);
                renderableManager.setReceiveShadows(instance, false);
            }
        }
        updateTransform();
        setupCamera();
    }

    private void setupLighting() {
        int keyLight = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.97f, 0.93f)
                .intensity(115000.0f)
                .direction(-0.45f, -0.7f, -0.65f)
                .castShadows(false)
                .build(ctx.engine, keyLight);
        ctx.scene.addEntity(keyLight);

        float[] sh = {
                0.65f, 0.65f, 0.65f,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f,
                0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f
        };
        ctx.scene.setIndirectLight(new IndirectLight.Builder()
                .irradiance(3, sh)
                .intensity(38000.0f)
                .build(ctx.engine));
    }

    private void setupCamera() {
        if (ctx == null || ctx.camera == null) return;
        float aspect = (float) width / Math.max(height, 1);
        float scale = actorConfig.homeScale;
        ctx.camera.setProjection(32.0, aspect, 1.0, scale * 12.0, Camera.Fov.VERTICAL);
        // 정규화 규약(+Y 위, +Z 정면)에 맞춰 +Z 쪽에서 바라본다.
        if (mapPresentation) {
            ctx.camera.lookAt(
                    0.0, scale * 0.98, scale * 2.55,
                    0.0, scale * 0.42, 0.0,
                    0.0, 1.0, 0.0
            );
        } else {
            ctx.camera.lookAt(
                    0.0, scale * 0.55, scale * 2.55,
                    0.0, scale * 0.52, 0.0,
                    0.0, 1.0, 0.0
            );
        }
    }

    private void updateTransform() {
        if (actorModel == null) return;
        float[] transform = new float[16];
        Matrix.setIdentityM(transform, 0);
        // 창은 좌측 끝에 있어도 모델 자체의 투명 여백이 남으므로 화면 안에서 살짝 왼쪽으로 당긴다.
        Matrix.translateM(transform, 0, -actorConfig.homeScale * 0.12f, 0f, 0f);
        Matrix.rotateM(transform, 0, headingDegrees, 0f, 1f, 0f);
        Matrix.scaleM(transform, 0, actorConfig.homeScale, actorConfig.homeScale, actorConfig.homeScale);
        actorModel.setTransform(transform);
    }

    @Override
    public void update(float deltaSeconds) {
        if (actorModel == null) return;
        deltaSeconds = Math.min(deltaSeconds, 0.06f);
        animationTime += deltaSeconds * playbackRate;
        int animationIndex = running
                ? runAnimationIndex
                : (walking ? walkAnimationIndex : idleAnimationIndex);
        actorModel.playLoop(animationIndex, animationTime);
    }

    @Override
    public void onResize(int width, int height) {
        this.width = Math.max(width, 1);
        this.height = Math.max(height, 1);
        setupCamera();
    }

    @Override
    public void release() {
        if (ctx != null && ctx.modelLoader != null && actorModel != null) {
            ctx.modelLoader.destroy(actorModel);
            actorModel = null;
        }
    }
}
