package com.example.chatagent.feature.chat.scene;

import com.example.chatagent.platform.rendering3d.scene.Actor3DConfig;
import com.example.chatagent.platform.rendering3d.scene.GardenActorMotion;

import android.content.Context;
import android.opengl.Matrix;
import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.ProceduralGlbFactory;
import com.example.chatagent.platform.rendering3d.engine.Scene3D;
import com.example.chatagent.platform.rendering3d.engine.physics.Vector3;
import com.google.android.filament.Camera;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.google.android.filament.LightManager;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.gltfio.FilamentAsset;

import java.util.ArrayList;
import java.util.List;

/**
 * 채팅 화면 전용 모델 장면. 카메라, 조명과 움직임은 홈 장면과 독립적이다.
 */
public class ChatModelScene implements Scene3D {
    private static final String TAG = "ChatModelScene";

    private FilamentContext ctx;
    private final Actor3DConfig actorConfig;
    private GlbModel actorModel;
    private GlbModel groundModel;

    // Viewport dimensions
    private int screenWidth = 1080;
    private int screenHeight = 1920;

    private float groundScreenFraction = 0.98f;
    private static final float CAMERA_DOWN_ANGLE_DEGREES = 7f;
    private static final float GARDEN_HALF_WIDTH = 200f;
    private final Vector3 cameraPos = new Vector3(0f, 0f, 720f);
    private final Vector3 cameraTarget = new Vector3(0f, 0f, 0f);
    private static final float ACTOR_X = 0f;
    private static final float ACTOR_Z = 205f;
    private static final float GROUND_RADIUS = 650f;
    private static final float ACTOR_SCALE = 85f;
    private static final float NATURE_MODEL_WORLD_SCALE = 100f;
    // Actor3DConfig contract: +Z is forward. Camera is on +Z, so zero yaw faces the user.
    private static final float ACTOR_YAW = 0f;
    private float animTime = 0f;
    private int actorIdleAnimationIndex = -1;
    private int actorWalkAnimationIndex = -1;
    private boolean responsePreparing = false;
    private final GardenActorMotion actorMotion = new GardenActorMotion();

    // Flower items
    public static class FlowerItem {
        public final String modelPath;
        public final float x, y, z;
        public final float baseYaw;
        public final float phase;
        public final float scale;
        public GlbModel model;
        public float touchTime = -1f;

        public FlowerItem(String modelPath, float x, float y, float z,
                          float baseYaw, float phase) {
            this(modelPath, x, y, z, baseYaw, phase, 1f);
        }

        public FlowerItem(String modelPath, float x, float y, float z,
                          float baseYaw, float phase, float scale) {
            this.scale = scale;
            this.modelPath = modelPath;
            this.x = x;
            this.y = y;
            this.z = z;
            this.baseYaw = baseYaw;
            this.phase = phase;
        }
    }

    private final List<FlowerItem> flowerItems = new ArrayList<>();

    public ChatModelScene() {
        actorConfig = Actor3DConfig.defaultActor();
        flowerItems.add(new FlowerItem("models/nature/tree_round.glb", 120f, 0f, -100f, -18f, 0.5f, 0.55f));
        flowerItems.add(new FlowerItem("models/nature/tulip.glb", -112f, 0f, -12f, -18f, 1.2f));
        flowerItems.add(new FlowerItem("models/nature/daisy.glb", -43f, 0f, -65f, 32f, 2.5f));
        flowerItems.add(new FlowerItem("models/nature/daisy.glb", 62f, 0f, -35f, -24f, 0.8f));
        flowerItems.add(new FlowerItem("models/nature/tulip.glb", 132f, 0f, 35f, 18f, 2.1f));
        flowerItems.add(new FlowerItem("models/nature/sprout_001.glb", -110f, 0f, 105f, 12f, 1.7f));
        flowerItems.add(new FlowerItem("models/nature/sprout_001.glb", 82f, 0f, 120f, -22f, 3.2f));
    }

    @Override
    public void setup(Context context, FilamentContext ctx) {
        this.ctx = ctx;

        setupLight();
        setupEnv();

        // 1. 캐릭터 모델 로드
        actorModel = ctx.modelLoader.load(context, actorConfig.modelPath);
        if (actorModel != null && actorModel.getAsset() != null) {
            enableShadows(actorModel.getAsset());
            actorIdleAnimationIndex = actorModel.findAnimationIndexContaining("idle");
            actorWalkAnimationIndex = actorModel.findAnimationIndexContaining("walk");
            if (actorIdleAnimationIndex >= 0) {
                actorModel.setPoseTime(actorIdleAnimationIndex, 0f);
            } else {
                Log.w(TAG, "No idle animation in " + actorConfig.modelPath + "; keeping bind pose");
            }
        }

        // A large sphere provides a curved ground surface for the model and flowers.
        try {
            byte[] groundBytes = ProceduralGlbFactory.createSphereGlb(
                    1f, 32, 48, 0.105f, 0.420f, 0.075f, 0.68f, 0f
            );
            groundModel = ctx.modelLoader.loadFromBytes(groundBytes);
            if (groundModel != null && groundModel.getAsset() != null) {
                RenderableManager rm = ctx.engine.getRenderableManager();
                for (int entity : groundModel.getAsset().getEntities()) {
                    if (rm.hasComponent(entity)) {
                        int instance = rm.getInstance(entity);
                        rm.setCastShadows(instance, false);
                        rm.setReceiveShadows(instance, true);
                    }
                }
                float[] transform = new float[16];
                Matrix.setIdentityM(transform, 0);
                Matrix.translateM(transform, 0, ACTOR_X, -GROUND_RADIUS, ACTOR_Z);
                Matrix.scaleM(transform, 0, GROUND_RADIUS, GROUND_RADIUS, GROUND_RADIUS);
                groundModel.setTransform(transform);
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load chat ground sphere", e);
        }

        // 3. 정원 꽃 모델 로드
        for (FlowerItem item : flowerItems) {
            try {
                item.model = ctx.modelLoader.load(context, item.modelPath);
                if (item.model != null && item.model.getAsset() != null) {
                    enableShadows(item.model.getAsset());
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to load flower model: " + item.modelPath, e);
            }
        }

        setupCamera();
    }

    private void enableShadows(FilamentAsset asset) {
        if (asset == null || ctx == null) return;
        RenderableManager rm = ctx.engine.getRenderableManager();
        for (int entity : asset.getEntities()) {
            if (rm.hasComponent(entity)) {
                int instance = rm.getInstance(entity);
                rm.setCastShadows(instance, true);
                rm.setReceiveShadows(instance, true);
            }
        }
    }

    @Override
    public void onResize(int width, int height) {
        this.screenWidth = width;
        this.screenHeight = height;
        setupCamera();
    }

    private void setupCamera() {
        if (ctx == null || ctx.camera == null) return;

        float aspect = (float) Math.max(screenWidth, 1) / Math.max(screenHeight, 1);
        // Keep the world width fixed so resizing for the keyboard does not change model scale.
        double halfWidth = GARDEN_HALF_WIDTH;
        double halfHeight = halfWidth / aspect;
        double downAngle = Math.toRadians(CAMERA_DOWN_ANGLE_DEGREES);
        float targetHeight = (float) ((2.0 * halfHeight * (groundScreenFraction - 0.5f)
                - ACTOR_Z * Math.sin(downAngle)) / Math.cos(downAngle));
        cameraTarget.y = targetHeight;
        cameraPos.y = targetHeight + (float) (cameraPos.z * Math.tan(downAngle));
        ctx.camera.setProjection(Camera.Projection.ORTHO,
                -halfWidth, halfWidth, -halfHeight, halfHeight, 1.0, 5000.0);

        ctx.camera.lookAt(
                cameraPos.x, cameraPos.y, cameraPos.z,
                cameraTarget.x, cameraTarget.y, cameraTarget.z,
                0.0, 1.0, 0.0
        );
    }

    private void setupLight() {
        // 따뜻한 햇살 Direct Light
        int mainLight = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1.0f, 0.98f, 0.93f)
                .intensity(130000.0f)
                .direction(-0.4f, -1.0f, -0.7f)
                .castShadows(true)
                .shadowOptions(new LightManager.ShadowOptions())
                .build(ctx.engine, mainLight);
        ctx.scene.addEntity(mainLight);

        // 부드러운 하늘 반사 Fill Light
        int fillLight = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.92f, 0.96f, 1.0f)
                .intensity(50000.0f)
                .direction(0.4f, 0.6f, 0.9f)
                .castShadows(false)
                .build(ctx.engine, fillLight);
        ctx.scene.addEntity(fillLight);
    }

    private void setupEnv() {
        float[] shCoefficients = {
                0.6f, 0.6f, 0.6f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f
        };

        IndirectLight ibl = new IndirectLight.Builder()
                .irradiance(3, shCoefficients)
                .intensity(32000.0f)
                .build(ctx.engine);

        ctx.scene.setIndirectLight(ibl);
    }

    @Override
    public void onTap(float screenX, float screenY) {
        // Picking is handled after rendering, through onEntityTapped.
    }

    /** A picked renderable must belong to the actor GLB, not the garden or its shadow. */
    public boolean isActorEntity(int entity) {
        if (actorModel == null || actorModel.getAsset() == null) return false;
        for (int actorEntity : actorModel.getAsset().getEntities()) {
            if (actorEntity == entity) return true;
        }
        return false;
    }

    public void onEntityTapped(int entity) {
        if (ctx == null) return;
        if (isActorEntity(entity)) {
            actorMotion.tap();
            return;
        }
        for (FlowerItem item : flowerItems) {
            if (item.model == null || item.model.getAsset() == null) continue;
            for (int plantEntity : item.model.getAsset().getEntities()) {
                if (plantEntity == entity) {
                    item.touchTime = 0f;
                    return;
                }
            }
        }
    }

    /** Move the actor while the model prepares a response. */
    public void setResponsePreparing(boolean preparing) {
        responsePreparing = preparing;
    }

    public void setGroundScreenFraction(float fraction) {
        if (!Float.isFinite(fraction)) return;
        float clamped = Math.max(0.2f, Math.min(0.98f, fraction));
        if (Math.abs(groundScreenFraction - clamped) < 0.001f) return;
        groundScreenFraction = clamped;
        setupCamera();
    }

    @Override
    public void update(float deltaSeconds) {
        float frameSeconds = Math.max(0f, Math.min(deltaSeconds, 0.06f));
        animTime += frameSeconds;
        actorMotion.update(frameSeconds, responsePreparing, actorModel,
                actorIdleAnimationIndex, actorWalkAnimationIndex);
        for (FlowerItem item : flowerItems) {
            if (item.touchTime >= 0f) {
                item.touchTime += frameSeconds;
                if (item.touchTime > 2f) item.touchTime = -1f;
            }
        }
        updateActorTransform();
        updateFlowerTransforms();
    }

    private void updateActorTransform() {
        if (actorModel == null) return;
        float[] transform = new float[16];
        Matrix.setIdentityM(transform, 0);
        float actorX = ACTOR_X + actorMotion.x();
        float actorZ = ACTOR_Z + actorMotion.z();
        Matrix.translateM(transform, 0, actorX, groundHeight(actorX, actorZ) + actorMotion.jumpHeight(), actorZ);
        Matrix.rotateM(transform, 0, ACTOR_YAW + actorMotion.yaw(), 0f, 1f, 0f);
        Matrix.scaleM(transform, 0, ACTOR_SCALE, ACTOR_SCALE, ACTOR_SCALE);
        actorModel.setTransform(transform);
    }

    private float groundHeight(float x, float z) {
        float dx = x - ACTOR_X;
        float dz = z - ACTOR_Z;
        float radiusSquared = GROUND_RADIUS * GROUND_RADIUS;
        return (float) (Math.sqrt(Math.max(0f, radiusSquared - dx * dx - dz * dz))
                - GROUND_RADIUS);
    }

    private void updateFlowerTransforms() {
        for (FlowerItem item : flowerItems) {
            if (item.model == null) continue;

            float[] transform = new float[16];
            Matrix.setIdentityM(transform, 0);

            // 1. 꽃 위치 지정
            Matrix.translateM(transform, 0, item.x, groundHeight(item.x, item.z) + item.y, item.z);

            // 2. 기본 방향 회전
            Matrix.rotateM(transform, 0, item.baseYaw, 0f, 1f, 0f);

            // 3. 산들바람에 살랑살랑 흔들리는 애니메이션
            float swayAngle = (float) Math.sin(animTime * 2.2f + item.phase) * 3.5f;
            if (item.touchTime >= 0f) {
                swayAngle += 20f * (float) Math.exp(-2.5f * item.touchTime)
                        * (float) Math.sin(14f * item.touchTime);
            }
            Matrix.rotateM(transform, 0, swayAngle, 0f, 0f, 1f);

            // 4. Blender에서 맞춘 모델 크기를 공통 장면 단위로 변환
            Matrix.scaleM(
                    transform,
                    0,
                    NATURE_MODEL_WORLD_SCALE * item.scale,
                    NATURE_MODEL_WORLD_SCALE * item.scale,
                    NATURE_MODEL_WORLD_SCALE * item.scale
            );

            item.model.setTransform(transform);
        }
    }

    @Override
    public void release() {
        if (ctx != null && ctx.modelLoader != null) {
            if (actorModel != null) {
                ctx.modelLoader.destroy(actorModel);
                actorModel = null;
            }
            if (groundModel != null) {
                ctx.modelLoader.destroy(groundModel);
                groundModel = null;
            }
            for (FlowerItem item : flowerItems) {
                if (item.model != null) {
                    ctx.modelLoader.destroy(item.model);
                    item.model = null;
                }
            }
        }
        ctx = null;
    }
}
