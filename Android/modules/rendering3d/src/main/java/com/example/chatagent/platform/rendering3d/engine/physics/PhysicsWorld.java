package com.example.chatagent.platform.rendering3d.engine.physics;

import java.util.ArrayList;
import java.util.List;

public class PhysicsWorld {
    public final Vector3 gravity = new Vector3(0f, -980f, 0f);
    public float groundY = 0f;

    private final List<RigidBody3D> bodies = new ArrayList<>();

    public void addBody(RigidBody3D body) {
        if (!bodies.contains(body)) {
            bodies.add(body);
        }
    }

    public void removeBody(RigidBody3D body) {
        bodies.remove(body);
    }

    public void step(float dt) {
        if (dt <= 0f) return;
        float safeDt = Math.min(dt, 0.033f);

        for (RigidBody3D body : bodies) {
            if (body.isStatic) continue;

            body.integrate(safeDt, gravity);

            // Ground Collision
            float bottom = body.position.y - body.radius;
            if (bottom < groundY) {
                body.position.y = groundY + body.radius;

                if (body.velocity.y < 0f) {
                    float restitution = body.material.restitution;
                    body.velocity.y = -body.velocity.y * restitution;

                    // Stop micro bounces
                    if (Math.abs(body.velocity.y) < 15f) {
                        body.velocity.y = 0f;
                    }
                }

                // Ground friction
                float frictionFactor = Math.max(0f, 1f - body.material.friction * 5f * safeDt);
                body.velocity.x *= frictionFactor;
                body.velocity.z *= frictionFactor;
            }
        }

        // Body vs Body Collision Resolution
        for (int i = 0; i < bodies.size(); i++) {
            RigidBody3D b1 = bodies.get(i);
            for (int j = i + 1; j < bodies.size(); j++) {
                RigidBody3D b2 = bodies.get(j);
                resolveCollision(b1, b2);
            }
        }
    }

    private void resolveCollision(RigidBody3D b1, RigidBody3D b2) {
        float dx = b2.position.x - b1.position.x;
        float dy = b2.position.y - b1.position.y;
        float dz = b2.position.z - b1.position.z;

        float distSq = dx * dx + dy * dy + dz * dz;
        float minDist = b1.radius + b2.radius;

        if (distSq < minDist * minDist && distSq > 1e-6f) {
            float dist = (float) Math.sqrt(distSq);
            float nx = dx / dist;
            float ny = dy / dist;
            float nz = dz / dist;

            // Penetration correction (push apart)
            float overlap = minDist - dist;
            if (!b1.isStatic && !b2.isStatic) {
                b1.position.x -= nx * overlap * 0.5f;
                b1.position.y -= ny * overlap * 0.5f;
                b1.position.z -= nz * overlap * 0.5f;

                b2.position.x += nx * overlap * 0.5f;
                b2.position.y += ny * overlap * 0.5f;
                b2.position.z += nz * overlap * 0.5f;
            } else if (!b1.isStatic) {
                b1.position.x -= nx * overlap;
                b1.position.y -= ny * overlap;
                b1.position.z -= nz * overlap;
            } else if (!b2.isStatic) {
                b2.position.x += nx * overlap;
                b2.position.y += ny * overlap;
                b2.position.z += nz * overlap;
            }

            // Relative velocity
            float rvx = b2.velocity.x - b1.velocity.x;
            float rvy = b2.velocity.y - b1.velocity.y;
            float rvz = b2.velocity.z - b1.velocity.z;

            float velAlongNormal = rvx * nx + rvy * ny + rvz * nz;

            // Moving away
            if (velAlongNormal > 0f) return;

            // Combined restitution (elasticity)
            float e = Math.min(b1.material.restitution, b2.material.restitution);

            // Impulse scalar
            float invMass1 = b1.isStatic ? 0f : (1f / b1.mass);
            float invMass2 = b2.isStatic ? 0f : (1f / b2.mass);
            float invMassSum = invMass1 + invMass2;

            if (invMassSum <= 0f) return;

            float j = -(1f + e) * velAlongNormal / invMassSum;

            // Apply impulse
            if (!b1.isStatic) {
                b1.velocity.x -= j * nx * invMass1;
                b1.velocity.y -= j * ny * invMass1;
                b1.velocity.z -= j * nz * invMass1;
            }
            if (!b2.isStatic) {
                b2.velocity.x += j * nx * invMass2;
                b2.velocity.y += j * ny * invMass2;
                b2.velocity.z += j * nz * invMass2;
            }
        }
    }
}
