package com.example.chatagent.platform.rendering3d.scene;

import android.util.Log;

import java.util.List;

/**
 * Resolves collisions between the main actor and BallManager balls.
 */
public class ActorCollisionController {

    private static final String TAG = "ActorCollision";

    private final Actor3DController actor;
    private final BallManager ballManager;

    public ActorCollisionController(
            Actor3DController actor,
            BallManager ballManager
    ) {
        this.actor = actor;
        this.ballManager = ballManager;
    }

    public void update() {
        checkActorBallCollisions();
    }

    private void checkActorBallCollisions() {
        float jumpY = actor.getJumpY();
        float actorYaw = actor.getFacingYaw();
        float userScale = actor.getUserScaleMultiplier();

        Actor3DConfig config = actor.getConfig();

        float rad =
                (float) Math.toRadians(actorYaw);

        float cosYaw =
                (float) Math.cos(rad);

        float sinYaw =
                (float) Math.sin(rad);

        float s1X =
                actor.getPosX()
                        + sinYaw
                        * config.frontHitOffset;

        float s1Y =
                jumpY
                        + config.frontHitY
                        * userScale;

        float s1Z =
                actor.getPosZ()
                        + cosYaw
                        * config.frontHitOffset;

        float s1Radius =
                config.frontHitRadius
                        * userScale;

        float s2X =
                actor.getPosX()
                        + sinYaw
                        * config.rearHitOffset;

        float s2Y =
                jumpY
                        + config.rearHitY
                        * userScale;

        float s2Z =
                actor.getPosZ()
                        + cosYaw
                        * config.rearHitOffset;

        float s2Radius =
                config.rearHitRadius
                        * userScale;

        List<InteractiveBall> balls =
                ballManager.getBalls();

        for (InteractiveBall ball : balls) {
            if (ball.body.isStatic) {
                continue;
            }

            float d1x =
                    ball.body.position.x - s1X;
            float d1y =
                    ball.body.position.y - s1Y;
            float d1z =
                    ball.body.position.z - s1Z;

            float dist1Sq =
                    d1x * d1x
                            + d1y * d1y
                            + d1z * d1z;

            float minDist1 =
                    s1Radius
                            + ball.body.radius;

            float d2x =
                    ball.body.position.x - s2X;
            float d2y =
                    ball.body.position.y - s2Y;
            float d2z =
                    ball.body.position.z - s2Z;

            float dist2Sq =
                    d2x * d2x
                            + d2y * d2y
                            + d2z * d2z;

            float minDist2 =
                    s2Radius
                            + ball.body.radius;

            boolean hit1 =
                    dist1Sq
                            < minDist1 * minDist1
                            && dist1Sq > 1e-4f;

            boolean hit2 =
                    dist2Sq
                            < minDist2 * minDist2
                            && dist2Sq > 1e-4f;

            if (!hit1 && !hit2) {
                continue;
            }

            boolean useFront =
                    hit1
                            && (!hit2
                            || dist1Sq <= dist2Sq);

            float targetDist =
                    (float) Math.sqrt(
                            useFront
                                    ? dist1Sq
                                    : dist2Sq
                    );

            float targetMinDist =
                    useFront
                            ? minDist1
                            : minDist2;

            float targetDx =
                    useFront
                            ? d1x
                            : d2x;

            float targetDy =
                    useFront
                            ? d1y
                            : d2y;

            float targetDz =
                    useFront
                            ? d1z
                            : d2z;

            if (targetDist <= 1e-4f) {
                continue;
            }

            float nx =
                    targetDx / targetDist;
            float ny =
                    targetDy / targetDist;
            float nz =
                    targetDz / targetDist;

            float overlap =
                    targetMinDist
                            - targetDist;

            ball.body.position.x +=
                    nx * overlap;

            ball.body.position.y +=
                    ny * overlap;

            ball.body.position.z +=
                    nz * overlap;

            float rvx =
                    ball.body.velocity.x;
            float rvy =
                    ball.body.velocity.y;
            float rvz =
                    ball.body.velocity.z;

            float velAlongNormal =
                    rvx * nx
                            + rvy * ny
                            + rvz * nz;

            if (velAlongNormal >= 0f) {
                continue;
            }

            float restitution =
                    ball.body.material.restitution
                            * 1.25f;

            float impulse =
                    -(1f + restitution)
                            * velAlongNormal;

            ball.body.velocity.x +=
                    impulse * nx;

            ball.body.velocity.y +=
                    impulse * ny + 80f;

            ball.body.velocity.z +=
                    impulse * nz;

            float speed =
                    (float) Math.sqrt(
                            rvx * rvx
                                    + rvy * rvy
                                    + rvz * rvz
                    );

            Log.d(
                    TAG,
                    "Actor hit by "
                            + ball.name
                            + ", speed="
                            + speed
            );

            float dirX = -nx;
            float dirZ = -nz;

            float len =
                    (float) Math.hypot(
                            dirX,
                            dirZ
                    );

            if (len > 1e-4f) {
                dirX /= len;
                dirZ /= len;
            }

            actor.onBallImpact(
                    dirX,
                    dirZ,
                    speed
            );
        }
    }
}
