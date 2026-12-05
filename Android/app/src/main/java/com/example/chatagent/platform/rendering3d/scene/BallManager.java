package com.example.chatagent.platform.rendering3d.scene;

import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.ProceduralGlbFactory;
import com.example.chatagent.platform.rendering3d.engine.physics.PhysicsMaterial;
import com.example.chatagent.platform.rendering3d.engine.physics.PhysicsWorld;
import com.example.chatagent.platform.rendering3d.engine.physics.Ray;
import com.example.chatagent.platform.rendering3d.engine.physics.Raycaster;
import com.example.chatagent.platform.rendering3d.engine.physics.RigidBody3D;
import com.example.chatagent.platform.rendering3d.engine.physics.Vector3;
import com.google.android.filament.RenderableManager;
import com.google.android.filament.gltfio.FilamentAsset;

import android.opengl.Matrix;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Owns interactive balls, their physics simulation and input.
 */
public class BallManager {

    private static final String TAG = "BallManager";

    public interface ImpactListener {
        void onImpact(String target, float force, float hitX, float hitY);
    }

    private final FilamentContext ctx;
    private final PhysicsWorld physicsWorld = new PhysicsWorld();
    private final List<InteractiveBall> balls = new ArrayList<>();

    private InteractiveBall grabbedBall;
    private float grabbedDistance = 600f;
    private boolean showBalls = true;

    private ImpactListener impactListener;

    public BallManager(FilamentContext ctx) {
        this.ctx = ctx;
    }

    public void setShowBalls(boolean showBalls) {
        this.showBalls = showBalls;
    }

    public void setImpactListener(ImpactListener listener) {
        this.impactListener = listener;
    }

    public void setup() {
        if (!showBalls) {
            return;
        }

        // 수정: 기존 CatScene의 기본 공 생성 코드를 BallManager로 이동
        spawnBall(
                "Red Rubber Ball",
                32f,
                0.95f, 0.25f, 0.25f,
                0.35f, 0.0f,
                -140f, 35f, 210f,
                1.0f,
                PhysicsMaterial.RUBBER
        );

        spawnBall(
                "Yellow Play Ball",
                30f,
                0.98f, 0.85f, 0.15f,
                0.45f, 0.1f,
                0f, 35f, 240f,
                0.8f,
                PhysicsMaterial.WOOD
        );

        spawnBall(
                "Cyan Metal Ball",
                28f,
                0.2f, 0.75f, 0.95f,
                0.15f, 0.85f,
                140f, 35f, 210f,
                2.5f,
                PhysicsMaterial.METAL
        );
    }

    private void spawnBall(
            String name,
            float radius,
            float r, float g, float b,
            float roughness, float metallic,
            float x, float y, float z,
            float mass,
            PhysicsMaterial material
    ) {
        try {
            byte[] glbBytes = ProceduralGlbFactory.createSphereGlb(
                    radius,
                    20,
                    20,
                    r,
                    g,
                    b,
                    roughness,
                    metallic
            );

            GlbModel model = ctx.modelLoader.loadFromBytes(glbBytes);
            if (model == null || model.getAsset() == null) {
                return;
            }

            enableShadows(model.getAsset());

            RigidBody3D body = new RigidBody3D(
                    x,
                    y,
                    z,
                    radius,
                    mass,
                    material
            );

            physicsWorld.addBody(body);
            balls.add(new InteractiveBall(model, body, name));

            Log.d(TAG, "Spawned " + name + " at (" + x + ", " + y + ", " + z + ")");
        } catch (Exception e) {
            Log.e(TAG, "Failed to spawn ball: " + name, e);
        }
    }

    private void enableShadows(FilamentAsset asset) {
        if (asset == null) {
            return;
        }

        RenderableManager rm = ctx.engine.getRenderableManager();

        for (int entity : asset.getEntities()) {
            if (!rm.hasComponent(entity)) {
                continue;
            }

            int instance = rm.getInstance(entity);
            rm.setCastShadows(instance, true);
            rm.setReceiveShadows(instance, true);
        }
    }

    public boolean tryGrab(Ray ray) {
        grabbedBall = null;
        float closestDist = Float.MAX_VALUE;

        for (InteractiveBall ball : balls) {
            Float hitDist = Raycaster.intersectSphere(
                    ray,
                    ball.body.position,
                    ball.body.radius * 2.2f
            );

            if (hitDist != null && hitDist < closestDist) {
                closestDist = hitDist;
                grabbedBall = ball;
            }
        }

        if (grabbedBall == null) {
            return false;
        }

        grabbedDistance = closestDist;
        grabbedBall.body.isStatic = true;
        grabbedBall.body.velocity.set(0f, 0f, 0f);

        Log.d(TAG, "Grabbed " + grabbedBall.name);
        return true;
    }

    public boolean isDragging() {
        return grabbedBall != null;
    }

    public void moveGrabbed(Ray ray) {
        if (grabbedBall == null) {
            return;
        }

        Vector3 targetPos = ray.getPoint(grabbedDistance);

        grabbedBall.body.position.set(
                targetPos.x,
                Math.max(grabbedBall.body.radius, targetPos.y),
                targetPos.z
        );
    }

    public void releaseGrabbed(float velocityX, float velocityY) {
        if (grabbedBall == null) {
            return;
        }

        float speedScale = 0.85f;
        float throwX = velocityX * speedScale;
        float throwY = Math.max(120f, -velocityY * speedScale);
        float throwZ = -Math.abs(velocityY) * 0.85f - 420f;

        grabbedBall.body.isStatic = false;
        grabbedBall.body.velocity.set(throwX, throwY, throwZ);
        grabbedBall.body.applyTorqueImpulse(
                velocityY * 0.1f,
                velocityX * 0.1f,
                0f
        );

        grabbedBall = null;
    }

    public void update(float deltaSeconds, int screenWidth, int screenHeight) {
        physicsWorld.step(deltaSeconds);
        enforceArenaBounds(screenWidth, screenHeight);
        updateTransforms();
    }

    private void enforceArenaBounds(int screenWidth, int screenHeight) {
        float aspect = (float) screenWidth / Math.max(screenHeight, 1);
        float zoom = Math.max(1.0f, 1.15f / aspect);

        float leftWallX = -250f;
        float rightWallX = 250f;
        float backUIWallZ = -150f;
        float frontUIWallZ = 280f;
        float topCeilingY = 35f + 365f * zoom;

        for (InteractiveBall ball : balls) {
            if (ball.body.isStatic) {
                continue;
            }

            float r = ball.body.radius;
            float restitution = ball.body.material.restitution;

            if (ball.body.position.z - r < backUIWallZ) {
                ball.body.position.z = backUIWallZ + r;

                if (ball.body.velocity.z < 0f) {
                    float impactForce = Math.abs(ball.body.velocity.z);

                    ball.body.velocity.z =
                            -ball.body.velocity.z * restitution;
                    ball.body.velocity.y += 25f;

                    if (ball.body.position.x < -60f) {
                        notifyImpact(
                                "LEFT_TIMELINE",
                                impactForce,
                                ball.body.position.x,
                                ball.body.position.y
                        );
                    } else if (ball.body.position.y > 130f) {
                        notifyImpact(
                                "RIGHT_QUICKSTART",
                                impactForce,
                                ball.body.position.x,
                                ball.body.position.y
                        );
                    } else {
                        notifyImpact(
                                "RIGHT_PROJECTS",
                                impactForce,
                                ball.body.position.x,
                                ball.body.position.y
                        );
                    }
                }
            } else if (ball.body.position.z + r > frontUIWallZ) {
                ball.body.position.z = frontUIWallZ - r;

                if (ball.body.velocity.z > 0f) {
                    float impactForce = Math.abs(ball.body.velocity.z);
                    ball.body.velocity.z =
                            -ball.body.velocity.z * restitution;

                    notifyImpact(
                            "START_BUTTON",
                            impactForce,
                            ball.body.position.x,
                            ball.body.position.y
                    );
                }
            }

            if (ball.body.position.x - r < leftWallX) {
                ball.body.position.x = leftWallX + r;

                if (ball.body.velocity.x < 0f) {
                    ball.body.velocity.x =
                            -ball.body.velocity.x * restitution;
                }
            } else if (ball.body.position.x + r > rightWallX) {
                ball.body.position.x = rightWallX - r;

                if (ball.body.velocity.x > 0f) {
                    ball.body.velocity.x =
                            -ball.body.velocity.x * restitution;
                }
            }

            if (ball.body.position.y + r > topCeilingY) {
                ball.body.position.y = topCeilingY - r;

                if (ball.body.velocity.y > 0f) {
                    float impactForce = Math.abs(ball.body.velocity.y);
                    ball.body.velocity.y =
                            -ball.body.velocity.y * restitution;

                    notifyImpact(
                            "HEADER",
                            impactForce,
                            ball.body.position.x,
                            ball.body.position.y
                    );
                }
            }
        }
    }

    private void notifyImpact(
            String target,
            float force,
            float hitX,
            float hitY
    ) {
        if (impactListener != null) {
            impactListener.onImpact(target, force, hitX, hitY);
        }
    }

    private void updateTransforms() {
        float[] transform = new float[16];

        for (InteractiveBall ball : balls) {
            Matrix.setIdentityM(transform, 0);

            Matrix.translateM(
                    transform,
                    0,
                    ball.body.position.x,
                    ball.body.position.y,
                    ball.body.position.z
            );

            Matrix.rotateM(
                    transform,
                    0,
                    ball.body.rotation.y,
                    0f,
                    1f,
                    0f
            );

            Matrix.rotateM(
                    transform,
                    0,
                    ball.body.rotation.x,
                    1f,
                    0f,
                    0f
            );

            Matrix.rotateM(
                    transform,
                    0,
                    ball.body.rotation.z,
                    0f,
                    0f,
                    1f
            );

            ball.model.setTransform(transform);
        }
    }

    public List<InteractiveBall> getBalls() {
        return Collections.unmodifiableList(balls);
    }

    public void release() {
        if (ctx == null) {
            return;
        }

        for (InteractiveBall ball : balls) {
            ctx.modelLoader.destroy(ball.model);
        }

        balls.clear();
        grabbedBall = null;
    }
}
