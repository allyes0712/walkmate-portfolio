package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.graphics.PointF;
import android.opengl.Matrix;
import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.physics.Ray;
import com.example.chatagent.platform.rendering3d.engine.physics.Raycaster;
import com.example.chatagent.platform.rendering3d.engine.physics.SpringDamper;
import com.example.chatagent.platform.rendering3d.engine.physics.Vector3;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.gltfio.FilamentAsset;

/**
 * Owns the main 3D actor state, movement, animation and transforms.
 */
public class Actor3DController {

    private static final String TAG = "Actor3DController";

    private static final float ANIM_SPEED = 1.2f;
    private static final float WALK_SPEED = 100f;

    public interface EventListener {
        void onActorStateChanged(ActorState state, String message);
    }

    public interface ImpactListener {
        void onImpact(String target, float force, float hitX, float hitY);
    }

    private final Actor3DConfig config;

    private FilamentContext ctx;
    private GlbModel actorModel;

    private SceneProjection projection;

    private ActorState state = ActorState.IDLE;
    private EventListener eventListener;
    private ImpactListener impactListener;

    private float animTime = 0f;
    private float animDuration = 1f;
    private int walkAnimationIndex = 0;
    private int idleAnimationIndex = 0;
    private boolean idleAnimationEnabled = false;

    private float posX = 0f;
    private float posZ = 0f;
    private float facingYaw = 0f;
    private float targetYaw = 0f;

    private boolean isWalking = false;
    private boolean isReturningToRest = false;
    private boolean isExternalWalking = false;

    private float walkTimer = 0f;
    private float walkVelX = 0f;
    private float walkVelZ = 0f;

    private final SpringDamper jumpSpring =
            new SpringDamper(0f, 38f, 5.0f);

    private final SpringDamper squashSpring =
            new SpringDamper(0f, 55f, 5.5f);

    private boolean isTouched = false;
    private float grabDistance = 600f;

    private float userScaleMultiplier = 1.0f;

    private boolean isAnchorMode = false;
    private boolean isVisible = true;

    private float anchorPosX = 0f;
    private float anchorPosZ = 0f;
    private float anchorYaw = 0f;

    private float airY = 0f;
    private float throwVelX = 0f;
    private float throwVelY = 0f;
    private float throwVelZ = 0f;

    private float tumblePitch = 0f;
    private float tumbleRoll = 0f;
    private float spinVelPitch = 0f;
    private float spinVelRoll = 0f;

    private int bounceCount = 0;
    private float returnWaitTimer = 0f;

    public Actor3DController(Actor3DConfig config) {
        this.config = config;
    }

    public void setup(
            Context context,
            FilamentContext ctx,
            SceneProjection projection
    ) {
        this.ctx = ctx;
        this.projection = projection;

        loadActor(context);
    }

    private void loadActor(Context context) {
        actorModel = ctx.modelLoader.load(context, config.modelPath);

        if (actorModel == null || actorModel.getAsset() == null) {
            Log.e(TAG, "Failed to load actor model: " + config.modelPath);
            return;
        }

        applyShadows(actorModel.getAsset());

        if (actorModel.getAnimationCount() > 0) {
            int namedWalkIndex = actorModel.findAnimationIndexContaining("walk");
            int namedIdleIndex = actorModel.findAnimationIndexContaining("idle");
            walkAnimationIndex = namedWalkIndex >= 0 ? namedWalkIndex : 0;
            idleAnimationIndex = namedIdleIndex >= 0 ? namedIdleIndex : walkAnimationIndex;
            animDuration = actorModel.getAnimationDuration(walkAnimationIndex);

            if (animDuration <= 0f) {
                animDuration = 1f;
            }
        } else {
            animDuration = 1f;
        }

        actorModel.setPoseTime(idleAnimationIndex, 0f);
    }

    private boolean receiveShadows = true;

    public void setReceiveShadows(boolean receiveShadows) {
        this.receiveShadows = receiveShadows;
        if (actorModel != null) {
            applyShadows(actorModel.getAsset());
        }
    }

    public void setIdleAnimationEnabled(boolean enabled) {
        idleAnimationEnabled = enabled;
    }

    private void applyShadows(FilamentAsset asset) {
        if (asset == null || ctx == null) {
            return;
        }

        RenderableManager rm = ctx.engine.getRenderableManager();

        for (int entity : asset.getEntities()) {
            if (!rm.hasComponent(entity)) {
                continue;
            }

            int instance = rm.getInstance(entity);
            rm.setCastShadows(instance, true);
            rm.setReceiveShadows(instance, receiveShadows);
        }
    }

    public void setEventListener(EventListener listener) {
        this.eventListener = listener;
    }

    public void setImpactListener(ImpactListener listener) {
        this.impactListener = listener;
    }

    public ActorState getState() {
        return state;
    }

    public boolean isInteracting() {
        return state != ActorState.IDLE;
    }

    private void setState(ActorState newState, String message) {
        state = newState;

        if (eventListener != null) {
            eventListener.onActorStateChanged(newState, message);
        }
    }

    public void setExternalWalking(
            boolean walking,
            float headingDegrees
    ) {
        if (isExternalWalking && !walking) {
            isReturningToRest = true;
        }

        isExternalWalking = walking;
        targetYaw = headingDegrees;
    }

    public void setUserScale(float scale) {
        userScaleMultiplier =
                Math.max(0.05f, Math.min(2.0f, scale));
    }

    public PointF getScreenPosition() {
        if (projection == null) {
            return null;
        }

        float jumpY =
                Math.max(0f, jumpSpring.value) + airY;

        return projection.worldToScreen(
                posX,
                jumpY + 25f * userScaleMultiplier,
                posZ
        );
    }

    public void setAnchorScreenPosition(
            float screenX,
            float screenY,
            float yawDegrees
    ) {
        isAnchorMode = true;

        if (projection == null) {
            return;
        }

        Vector3 p =
                projection.screenToPlane(
                        screenX,
                        screenY,
                        0f
                );

        if (p == null) {
            isVisible = false;
            return;
        }

        isVisible = true;

        anchorPosX = p.x;
        anchorPosZ = p.z;
        anchorYaw = yawDegrees;

        if (state == ActorState.IDLE) {
            posX = anchorPosX;
            posZ = anchorPosZ;
            targetYaw = yawDegrees;
        }
    }

    public boolean hitTest(Ray ray) {
        float currentY =
                airY + Math.max(0f, jumpSpring.value);

        float rad =
                (float) Math.toRadians(getRenderedFacingYaw());

        float cosYaw =
                (float) Math.cos(rad);

        float sinYaw =
                (float) Math.sin(rad);

        float frontX =
                posX + sinYaw * config.frontHitOffset;

        float frontY =
                currentY
                        + config.frontHitY
                        * userScaleMultiplier;

        float frontZ =
                posZ + cosYaw * config.frontHitOffset;

        float rearX =
                posX + sinYaw * config.rearHitOffset;

        float rearY =
                currentY
                        + config.rearHitY
                        * userScaleMultiplier;

        float rearZ =
                posZ + cosYaw * config.rearHitOffset;

        Float hitFront =
                Raycaster.intersectSphere(
                        ray,
                        new Vector3(frontX, frontY, frontZ),
                        config.frontHitRadius
                                * userScaleMultiplier
                                * 1.6f
                );

        Float hitRear =
                Raycaster.intersectSphere(
                        ray,
                        new Vector3(rearX, rearY, rearZ),
                        config.rearHitRadius
                                * userScaleMultiplier
                                * 1.6f
                );

        if (hitFront == null && hitRear == null) {
            return false;
        }

        isTouched = true;

        grabDistance =
                hitFront != null
                        ? hitFront
                        : hitRear;

        return true;
    }

    public boolean hitTestScreen(
            float screenX,
            float screenY
    ) {
        PointF actorScreen = getScreenPosition();

        if (actorScreen == null) {
            return false;
        }

        float dx = screenX - actorScreen.x;
        float dy = screenY - actorScreen.y;

        float hitRadius = 90f;

        boolean hit =
                dx * dx + dy * dy
                        <= hitRadius * hitRadius;

        if (hit) {
            isTouched = true;
            grabDistance = 700f;
        }

        return hit;
    }

    public void beginGrab() {
        isTouched = true;

        setState(
                ActorState.GRABBED,
                "잡힘"
        );

        grabDistance = 700f;

        throwVelX = 0f;
        throwVelY = 0f;
        throwVelZ = 0f;

        spinVelPitch = 0f;
        spinVelRoll = 0f;

        tumblePitch = 0f;
        tumbleRoll = 0f;

        airY = 30f;

        squashSpring.addImpulse(-0.35f);
        jumpSpring.addImpulse(60f);
    }

    public void moveGrabbed(
            float screenX,
            float screenY,
            float deltaX,
            float deltaY
    ) {
        if (state != ActorState.GRABBED || projection == null) {
            return;
        }

        Ray ray =
                projection.screenToRay(
                        screenX,
                        screenY
                );

        float targetPlaneY = 35f;

        if (Math.abs(ray.direction.y) > 1e-4f) {
            float t =
                    (targetPlaneY - ray.origin.y)
                            / ray.direction.y;

            if (t > 0f) {
                Vector3 p = ray.getPoint(t);

                posX = p.x;
                airY = targetPlaneY;
                posZ = p.z;
            }
        } else {
            Vector3 p = ray.getPoint(grabDistance);

            posX = p.x;
            airY = Math.max(20f, p.y);
            posZ = p.z;
        }

        float dragDist =
                (float) Math.hypot(
                        deltaX,
                        deltaY
                );

        if (dragDist > 1.5f) {
            float moveAngle =
                    (float) Math.toDegrees(
                            Math.atan2(
                                    deltaX,
                                    -deltaY
                            )
                    );

            float yawDiff =
                    normalizeAngle(
                            moveAngle - facingYaw
                    );

            facingYaw += yawDiff * 0.3f;
            targetYaw = facingYaw;
        }

        animTime +=
                Math.max(
                        0.01f,
                        dragDist * 0.018f
                );

        if (actorModel != null) {
            actorModel.playLoop(walkAnimationIndex, animTime);
        }
    }

    public void releaseGrab(
            float velocityX,
            float velocityY
    ) {
        if (state != ActorState.GRABBED) {
            return;
        }

        float swipeSpeed =
                (float) Math.hypot(
                        velocityX,
                        velocityY
                );

        if (swipeSpeed > 200f) {
            setState(
                    ActorState.THROWN,
                    "던져짐"
            );

            float speedScale = 0.45f;

            throwVelX =
                    velocityX * speedScale;

            throwVelY =
                    Math.min(
                            850f,
                            Math.max(
                                    220f,
                                    -velocityY * 0.55f + 160f
                            )
                    );

            throwVelZ =
                    velocityY * 0.50f
                            - swipeSpeed * 0.20f;

            spinVelPitch =
                    -velocityY * 0.35f;

            spinVelRoll =
                    velocityX * 0.30f;

            bounceCount = 0;

            jumpSpring.addImpulse(
                    Math.min(
                            300f,
                            swipeSpeed * 0.15f
                    )
            );

            squashSpring.addImpulse(-0.35f);
        } else {
            setState(
                    ActorState.THROWN,
                    "가볍게 놓임"
            );

            throwVelX = 0f;
            throwVelY = 80f;
            throwVelZ = 0f;

            spinVelPitch = 0f;
            spinVelRoll = 0f;

            bounceCount = 1;
        }

        isTouched = false;
    }

    public void handleTouchReleaseWithoutGrab() {
        if (!isTouched) {
            return;
        }

        jumpSpring.addImpulse(240f);
        squashSpring.addImpulse(-0.25f);
        isTouched = false;
    }

    public void tap() {
        if (state != ActorState.IDLE) {
            return;
        }

        jumpSpring.addImpulse(220f);
        squashSpring.addImpulse(-0.20f);

        setState(
                ActorState.IDLE,
                "탭"
        );
    }

    public void update(
            float deltaSeconds,
            int screenWidth,
            int screenHeight
    ) {
        // 수정: 기존 CatScene.update()의 actor 상태 머신을 이 클래스로 이동
        switch (state) {
            case THROWN:
                updateThrown(
                        deltaSeconds,
                        screenWidth,
                        screenHeight
                );
                break;

            case RETURNING:
                updateReturning(deltaSeconds);
                break;

            case GRABBED:
                updateGrabbed(deltaSeconds);
                break;

            case IDLE:
            default:
                updateIdleMovement(deltaSeconds);
                break;
        }

        updateFacing(deltaSeconds);

        jumpSpring.update(deltaSeconds);
        squashSpring.update(deltaSeconds);

        updateActorTransform();
    }

    private void updateThrown(
            float deltaSeconds,
            int screenWidth,
            int screenHeight
    ) {
        throwVelY -= 760f * deltaSeconds;

        float drag =
                (float) Math.pow(
                        0.965,
                        deltaSeconds * 60f
                );

        throwVelX *= drag;
        throwVelZ *= drag;

        posX += throwVelX * deltaSeconds;
        airY += throwVelY * deltaSeconds;
        posZ += throwVelZ * deltaSeconds;

        tumblePitch +=
                spinVelPitch * deltaSeconds;

        tumbleRoll +=
                spinVelRoll * deltaSeconds;

        spinVelPitch *= drag;
        spinVelRoll *= drag;

        animTime += deltaSeconds * 4.0f;

        if (actorModel != null) {
            actorModel.playLoop(walkAnimationIndex, animTime);
        }

        posX =
                Math.max(
                        -500f,
                        Math.min(500f, posX)
                );

        posZ =
                Math.max(
                        -450f,
                        Math.min(500f, posZ)
                );

        if (airY > 0f) {
            return;
        }

        airY = 0f;
        tumblePitch = 0f;
        tumbleRoll = 0f;

        if (Math.abs(throwVelY) > 90f
                && bounceCount < 2) {

            bounceCount++;

            throwVelY =
                    -throwVelY * 0.42f;

            throwVelX *= 0.60f;
            throwVelZ *= 0.60f;

            squashSpring.addImpulse(-0.35f);

            jumpSpring.addImpulse(
                    Math.abs(throwVelY) * 0.15f
            );

            if (impactListener != null) {
                impactListener.onImpact(
                        "ACTOR_BOUNCE",
                        1.0f,
                        screenWidth / 2f,
                        screenHeight / 2f
                );
            }

            return;
        }

        throwVelX = 0f;
        throwVelY = 0f;
        throwVelZ = 0f;

        returnWaitTimer = 0.35f;

        setState(
                ActorState.RETURNING,
                "복귀 중"
        );

        squashSpring.addImpulse(0.25f);
        jumpSpring.addImpulse(100f);
    }

    private void updateReturning(float deltaSeconds) {
        airY = 0f;
        tumblePitch = 0f;
        tumbleRoll = 0f;

        if (returnWaitTimer > 0f) {
            returnWaitTimer -= deltaSeconds;

            float dx = anchorPosX - posX;
            float dz = anchorPosZ - posZ;

            if (Math.hypot(dx, dz) > 1e-3) {
                targetYaw =
                        (float) Math.toDegrees(
                                Math.atan2(dx, dz)
                        );
            }

            return;
        }

        float dx = anchorPosX - posX;
        float dz = anchorPosZ - posZ;
        float dist =
                (float) Math.hypot(dx, dz);

        if (dist > 6f) {
            targetYaw =
                    (float) Math.toDegrees(
                            Math.atan2(dx, dz)
                    );

            float speed =
                    Math.max(
                            180f,
                            Math.min(
                                    420f,
                                    dist * 2.5f
                            )
                    );

            posX +=
                    (dx / dist)
                            * speed
                            * deltaSeconds;

            posZ +=
                    (dz / dist)
                            * speed
                            * deltaSeconds;

            isWalking = true;

            animTime +=
                    deltaSeconds
                            * (ANIM_SPEED * 1.8f);

            if (actorModel != null) {
                actorModel.playLoop(walkAnimationIndex, animTime);
            }

            return;
        }

        posX = anchorPosX;
        posZ = anchorPosZ;
        targetYaw = anchorYaw;

        setState(
                ActorState.IDLE,
                "도착"
        );

        isWalking = false;

        jumpSpring.addImpulse(220f);
        squashSpring.addImpulse(-0.30f);

        animTime = 0f;

        if (actorModel != null) {
            actorModel.setPoseTime(idleAnimationIndex, 0f);
        }
    }

    private void updateGrabbed(float deltaSeconds) {
        animTime += deltaSeconds * 3.0f;

        if (actorModel != null) {
            actorModel.playLoop(walkAnimationIndex, animTime);
        }
    }

    private void updateIdleMovement(float deltaSeconds) {
        if (isExternalWalking) {
            isWalking = true;
            isReturningToRest = false;

            animTime +=
                    deltaSeconds * ANIM_SPEED;

            if (actorModel != null) {
                actorModel.playLoop(walkAnimationIndex, animTime);
            }

            return;
        }

        if (walkTimer > 0f) {
            walkTimer -= deltaSeconds;

            isWalking = true;
            isReturningToRest = false;

            animTime +=
                    deltaSeconds * ANIM_SPEED;

            if (actorModel != null) {
                actorModel.playLoop(walkAnimationIndex, animTime);
            }

            if (!isAnchorMode) {
                posX += walkVelX * deltaSeconds;
                posZ += walkVelZ * deltaSeconds;

                posX =
                        Math.max(
                                -200f,
                                Math.min(200f, posX)
                        );

                posZ =
                        Math.max(
                                -130f,
                                Math.min(140f, posZ)
                        );
            }

            if (walkTimer <= 0f) {
                walkTimer = 0f;
                walkVelX = 0f;
                walkVelZ = 0f;
                isReturningToRest = true;
            }

            return;
        }

        if (isReturningToRest) {
            animTime +=
                    deltaSeconds
                            * (ANIM_SPEED * 1.2f);

            float phase =
                    animTime % animDuration;

            if (phase
                    < deltaSeconds
                    * ANIM_SPEED
                    * 1.5f
                    || phase
                    > animDuration - 0.05f) {

                animTime = 0f;
                isReturningToRest = false;
                isWalking = false;

                if (actorModel != null) {
                    actorModel.setPoseTime(idleAnimationIndex, 0f);
                }
            } else if (actorModel != null) {
                actorModel.playLoop(walkAnimationIndex, animTime);
            }

            return;
        }

        isWalking = false;

        if (actorModel != null) {
            if (idleAnimationEnabled) {
                animTime += Math.max(0f, Math.min(deltaSeconds, 0.06f));
                actorModel.playLoop(idleAnimationIndex, animTime);
            } else {
                actorModel.setPoseTime(idleAnimationIndex, 0f);
            }
        }
    }

    private void updateFacing(float deltaSeconds) {
        float yawDiff =
                normalizeAngle(
                        targetYaw - facingYaw
                );

        facingYaw +=
                yawDiff
                        * Math.min(
                                1f,
                                deltaSeconds * 12.0f
                        );
    }

    private float normalizeAngle(float degrees) {
        while (degrees > 180f) {
            degrees -= 360f;
        }

        while (degrees < -180f) {
            degrees += 360f;
        }

        return degrees;
    }

    private float getRenderedFacingYaw() {
        return facingYaw + config.modelForwardYawOffset;
    }

    private void updateActorTransform() {
        if (actorModel == null) {
            return;
        }

        if (!isVisible && state == ActorState.IDLE) {
            hideModel(actorModel);
            return;
        }

        float jumpY =
                Math.max(0f, jumpSpring.value)
                        + airY;

        float squash =
                squashSpring.value;

        float waddleRoll =
                isWalking
                        ? (float) Math.sin(
                                animTime * 14.0f
                        ) * 6.5f
                        : 0f;

        float waddleBobY =
                isWalking
                        ? (float) Math.abs(
                                Math.sin(
                                        animTime * 14.0f
                                )
                        ) * 4.0f
                        : 0f;

        float[] transform = new float[16];
        Matrix.setIdentityM(transform, 0);

        Matrix.translateM(
                transform,
                0,
                posX,
                jumpY + waddleBobY,
                posZ
        );

        Matrix.rotateM(
                transform,
                0,
                getRenderedFacingYaw(),
                0f,
                1f,
                0f
        );

        if (state == ActorState.THROWN) {
            Matrix.rotateM(
                    transform,
                    0,
                    tumblePitch,
                    1f,
                    0f,
                    0f
            );

            Matrix.rotateM(
                    transform,
                    0,
                    tumbleRoll,
                    0f,
                    0f,
                    1f
            );
        } else if (isWalking) {
            Matrix.rotateM(
                    transform,
                    0,
                    waddleRoll,
                    0f,
                    0f,
                    1f
            );
        }

        float effectiveBaseScale =
                config.mapScale
                        * userScaleMultiplier;

        float scaleY =
                Math.max(
                        0.2f,
                        1.0f + squash
                ) * effectiveBaseScale;

        float scaleXZ =
                (1.0f
                        / (float) Math.sqrt(
                                Math.max(
                                        0.1f,
                                        1.0f + squash
                                )
                        ))
                        * effectiveBaseScale;

        Matrix.scaleM(
                transform,
                0,
                scaleXZ,
                scaleY,
                scaleXZ
        );

        actorModel.setTransform(transform);
    }

    private void hideModel(GlbModel model) {
        float[] hidden = new float[16];
        Matrix.setIdentityM(hidden, 0);
        Matrix.translateM(
                hidden,
                0,
                0f,
                -99999f,
                0f
        );
        model.setTransform(hidden);
    }

    /**
     * Called by ActorCollisionController when a moving ball hits the actor.
     */
    public void onBallImpact(
            float directionX,
            float directionZ,
            float speed
    ) {
        isWalking = true;
        isReturningToRest = false;

        walkTimer = 2.0f;
        walkVelX = directionX * WALK_SPEED;
        walkVelZ = directionZ * WALK_SPEED;

        targetYaw =
                (float) Math.toDegrees(
                        Math.atan2(
                                directionX,
                                directionZ
                        )
                );

        jumpSpring.addImpulse(
                Math.min(
                        240f,
                        90f + speed * 0.20f
                )
        );

        squashSpring.addImpulse(-0.30f);
    }

    public float getPosX() {
        return posX;
    }

    public float getPosZ() {
        return posZ;
    }

    public float getFacingYaw() {
        return getRenderedFacingYaw();
    }

    public float getJumpY() {
        return Math.max(0f, jumpSpring.value);
    }

    public float getUserScaleMultiplier() {
        return userScaleMultiplier;
    }

    public float getAnimationTime() {
        return animTime;
    }

    public Actor3DConfig getConfig() {
        return config;
    }

    public void release() {
        if (ctx == null) {
            return;
        }

        if (actorModel != null) {
            ctx.modelLoader.destroy(actorModel);
            actorModel = null;
        }
    }
}
