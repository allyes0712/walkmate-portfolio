package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.graphics.PointF;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.Scene3D;
import com.example.chatagent.platform.rendering3d.engine.physics.Ray;

import java.util.List;

/**
 * Scene orchestrator.
 *
 * Responsibilities intentionally kept here:
 * - Scene3D lifecycle
 * - routing input to actor/balls
 * - wiring actor/ball collision
 * - Plant3DManager bridge methods
 *
 * Actor behavior, ball physics, camera, projection and lighting live
 * in dedicated classes.
 */
public class ActorScene implements Scene3D {

    public interface ActorEventListener {
        void onActorStateChanged(
                ActorState state,
                String message
        );
    }

    private FilamentContext ctx;
    private Context appContext;

    private final Actor3DConfig actorConfig;

    private Actor3DController actorController;
    private BallManager ballManager;
    private ActorCollisionController collisionController;

    private SceneCameraController cameraController;
    private SceneProjection projection;
    private SceneLighting sceneLighting;
    private MapShadowReceiver mapShadowReceiver;

    private final Plant3DManager plant3DManager =
            new Plant3DManager();
    private boolean plantManagerSetup = false;

    private ActorEventListener actorEventListener;

    private com.example.chatagent.platform.rendering3d.engine.UiImpactListener
            uiImpactListener;

    private long lastUiImpactTimeMs = 0L;

    private boolean showBalls = true;
    private float userScale = 1.0f;
    private float mainLightDirectionX = -0.5f;
    private float mainLightDirectionY = -1.0f;
    private float mainLightDirectionZ = -0.8f;
    private float mainLightIntensity = 140000f;
    private float fillLightIntensity = 60000f;
    private float shadowOpacity = 0.42f;
    private float fillLightDirectionX = 0.5f;
    private float fillLightDirectionY = 0.5f;
    private float fillLightDirectionZ = 1f;
    private boolean actorReceivesShadows = true;
    private boolean idleAnimationEnabled = false;

    public ActorScene() {
        this(Actor3DConfig.defaultActor());
    }

    public ActorScene(Actor3DConfig actorConfig) {
        this.actorConfig = actorConfig;
    }

    @Override
    public void setup(
            Context context,
            FilamentContext ctx
    ) {
        this.ctx = ctx;
        this.appContext = context.getApplicationContext();

        cameraController =
                new SceneCameraController(ctx);

        projection =
                new SceneProjection(cameraController);

        sceneLighting =
                new SceneLighting(
                        ctx,
                        mainLightDirectionX,
                        mainLightDirectionY,
                        mainLightDirectionZ,
                        mainLightIntensity,
                        fillLightIntensity
                );

        sceneLighting.setFillLightDirection(
                fillLightDirectionX,
                fillLightDirectionY,
                fillLightDirectionZ
        );
        sceneLighting.setup();
        cameraController.setup();

        mapShadowReceiver = new MapShadowReceiver(shadowOpacity);
        mapShadowReceiver.setup(context, ctx);

        actorController =
                new Actor3DController(actorConfig);

        actorController.setReceiveShadows(actorReceivesShadows);
        actorController.setIdleAnimationEnabled(idleAnimationEnabled);

        actorController.setup(
                context,
                ctx,
                projection
        );

        actorController.setUserScale(userScale);

        actorController.setEventListener(
                (state, message) -> {
                    if (actorEventListener != null) {
                        actorEventListener.onActorStateChanged(
                                state,
                                message
                        );
                    }
                }
        );

        actorController.setImpactListener(
                this::notifyUiImpact
        );

        ballManager =
                new BallManager(ctx);

        ballManager.setShowBalls(showBalls);
        ballManager.setImpactListener(
                this::notifyUiImpact
        );

        ballManager.setup();

        collisionController =
                new ActorCollisionController(
                        actorController,
                        ballManager
                );

    }

    public void setActorEventListener(
            ActorEventListener listener
    ) {
        this.actorEventListener = listener;
    }

    public ActorState getActorState() {
        if (actorController == null) {
            return ActorState.IDLE;
        }

        return actorController.getState();
    }

    public boolean isActorInteracting() {
        return actorController != null
                && actorController.isInteracting();
    }

    public PointF getActorScreenPosition() {
        if (actorController == null) {
            return null;
        }

        return actorController.getScreenPosition();
    }

    public void setAnchorScreenPosition(
            float screenX,
            float screenY,
            float yawDegrees
    ) {
        if (actorController == null) {
            return;
        }

        actorController.setAnchorScreenPosition(
                screenX,
                screenY,
                yawDegrees
        );
    }

    public void setExternalWalking(
            boolean walking,
            float headingDegrees
    ) {
        if (actorController == null) {
            return;
        }

        actorController.setExternalWalking(
                walking,
                headingDegrees
        );
    }

    public void setShowBalls(boolean show) {
        showBalls = show;

        if (ballManager != null) {
            ballManager.setShowBalls(show);
        }
    }

    public void setUserScale(float scale) {
        userScale =
                Math.max(
                        0.05f,
                        Math.min(2.0f, scale)
                );

        if (actorController != null) {
            actorController.setUserScale(
                    userScale
            );
        }
    }

    /** Set before setup so this scene's cast shadow can have its own direction. */
    public void setMainLightDirection(float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        mainLightDirectionX = x;
        mainLightDirectionY = y;
        mainLightDirectionZ = z;
    }

    /** Set before setup to light the actor from a scene-specific direction. */
    public void setFillLightDirection(float x, float y, float z) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return;
        fillLightDirectionX = x;
        fillLightDirectionY = y;
        fillLightDirectionZ = z;
    }

    /** Keep the actor's cast shadow while disabling shadows falling on the model. */
    public void setActorReceivesShadows(boolean receivesShadows) {
        actorReceivesShadows = receivesShadows;
        if (actorController != null) {
            actorController.setReceiveShadows(receivesShadows);
        }
    }

    public void setIdleAnimationEnabled(boolean enabled) {
        idleAnimationEnabled = enabled;
        if (actorController != null) {
            actorController.setIdleAnimationEnabled(enabled);
        }
    }

    /** Set before setup to tune contrast and the received shadow for this scene. */
    public void setLighting(float mainIntensity, float fillIntensity, float shadowOpacity) {
        if (!Float.isFinite(mainIntensity) || !Float.isFinite(fillIntensity)
                || !Float.isFinite(shadowOpacity)) return;
        this.mainLightIntensity = Math.max(0f, mainIntensity);
        this.fillLightIntensity = Math.max(0f, fillIntensity);
        this.shadowOpacity = Math.max(0f, Math.min(1f, shadowOpacity));
    }

    public void setMapCamera(
            boolean enabled,
            float zoom,
            float bearing,
            float tilt
    ) {
        if (cameraController != null) {
            cameraController.setMapCamera(
                    enabled,
                    zoom,
                    bearing,
                    tilt
            );
        }
    }

    public void setEyeLevelCamera(float groundScreenFraction) {
        if (cameraController != null) {
            cameraController.setEyeLevelCamera(groundScreenFraction);
        }
    }

    public void setUiImpactListener(
            com.example.chatagent.platform.rendering3d.engine.UiImpactListener listener
    ) {
        this.uiImpactListener = listener;
    }

    private void notifyUiImpact(
            String target,
            float force,
            float hitX,
            float hitY
    ) {
        long now =
                System.currentTimeMillis();

        if (now - lastUiImpactTimeMs <= 60L) {
            return;
        }

        if (uiImpactListener == null) {
            return;
        }

        lastUiImpactTimeMs = now;

        uiImpactListener.onUiImpact(
                target,
                force,
                hitX,
                hitY
        );
    }

    @Override
    public void onResize(
            int width,
            int height
    ) {
        if (cameraController != null) {
            cameraController.onResize(
                    width,
                    height
            );
        }
    }

    @Override
    public void onTouchDown(
            float screenX,
            float screenY
    ) {
        if (projection == null
                || actorController == null
                || ballManager == null) {
            return;
        }

        Ray ray =
                projection.screenToRay(
                        screenX,
                        screenY
                );

        // 수정: 공 입력을 먼저 처리하여 기존 우선순위 보존
        if (ballManager.tryGrab(ray)) {
            return;
        }

        if (actorController.hitTest(ray)) {
            return;
        }

        actorController.hitTestScreen(
                screenX,
                screenY
        );
    }

    @Override
    public void onLongPress(
            float screenX,
            float screenY
    ) {
        if (actorController == null
                || ballManager == null) {
            return;
        }

        if (ballManager.isDragging()) {
            return;
        }

        actorController.beginGrab();
    }

    @Override
    public void onTouchMove(
            float screenX,
            float screenY,
            float deltaX,
            float deltaY
    ) {
        if (projection == null
                || actorController == null
                || ballManager == null) {
            return;
        }

        if (ballManager.isDragging()) {
            Ray ray =
                    projection.screenToRay(
                            screenX,
                            screenY
                    );

            ballManager.moveGrabbed(ray);
            return;
        }

        if (actorController.getState()
                == ActorState.GRABBED) {

            actorController.moveGrabbed(
                    screenX,
                    screenY,
                    deltaX,
                    deltaY
            );
        }
    }

    @Override
    public void onTouchUp(
            float screenX,
            float screenY,
            float velocityX,
            float velocityY
    ) {
        if (actorController == null
                || ballManager == null) {
            return;
        }

        if (ballManager.isDragging()) {
            ballManager.releaseGrabbed(
                    velocityX,
                    velocityY
            );
            return;
        }

        if (actorController.getState()
                == ActorState.GRABBED) {

            actorController.releaseGrab(
                    velocityX,
                    velocityY
            );
            return;
        }

        actorController
                .handleTouchReleaseWithoutGrab();
    }

    @Override
    public void onTap(
            float screenX,
            float screenY
    ) {
        if (actorController == null
                || ballManager == null) {
            return;
        }

        if (!ballManager.isDragging()
                && actorController.getState()
                == ActorState.IDLE) {

            actorController.tap();
        }
    }

    @Override
    public void update(float deltaSeconds) {
        if (cameraController == null
                || actorController == null
                || ballManager == null
                || collisionController == null) {
            return;
        }

        // 수정: 각 시스템의 update 순서를 명시적으로 유지
        actorController.update(
                deltaSeconds,
                cameraController.getScreenWidth(),
                cameraController.getScreenHeight()
        );

        ballManager.update(
                deltaSeconds,
                cameraController.getScreenWidth(),
                cameraController.getScreenHeight()
        );

        collisionController.update();

        plant3DManager.update(
                cameraController.getScreenWidth(),
                cameraController.getScreenHeight(),
                deltaSeconds
        );
    }

    public void updatePlantAnchors(
            List<Plant3DManager.PlantAnchor> anchors
    ) {
        if (!plantManagerSetup
                && anchors != null
                && !anchors.isEmpty()
                && appContext != null
                && ctx != null
                && projection != null) {
            plant3DManager.setup(
                    appContext,
                    ctx,
                    projection,
                    anchors
            );
            plantManagerSetup = true;
        }
        plant3DManager.updateAnchors(anchors);
    }

    public void clearPlantAnchors() {
        plant3DManager.clearAnchors();
    }

    public Plant3DManager.PlantAnchor hitTestPlant(
            float touchX,
            float touchY,
            float hitRadiusPx
    ) {
        return plant3DManager.hitTest(
                touchX,
                touchY,
                hitRadiusPx
        );
    }

    public Plant3DManager getPlant3DManager() {
        return plant3DManager;
    }

    public Actor3DController getActorController() {
        return actorController;
    }

    public BallManager getBallManager() {
        return ballManager;
    }

    @Override
    public void release() {
        plant3DManager.destroy();
        if (mapShadowReceiver != null) {
            mapShadowReceiver.release();
            mapShadowReceiver = null;
        }

        if (ballManager != null) {
            ballManager.release();
            ballManager = null;
        }

        if (actorController != null) {
            actorController.release();
            actorController = null;
        }

        collisionController = null;
        projection = null;
        cameraController = null;
        sceneLighting = null;
        appContext = null;
        plantManagerSetup = false;
        ctx = null;
    }
}
