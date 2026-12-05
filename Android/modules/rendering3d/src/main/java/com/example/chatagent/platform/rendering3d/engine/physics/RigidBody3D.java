package com.example.chatagent.platform.rendering3d.engine.physics;

public class RigidBody3D {
    public final Vector3 position = new Vector3();
    public final Vector3 velocity = new Vector3();
    public final Vector3 rotation = new Vector3();
    public final Vector3 angularVelocity = new Vector3();

    public float radius = 10f;
    public float mass = 1.0f;
    public PhysicsMaterial material = PhysicsMaterial.RUBBER;
    public boolean isStatic = false;

    public RigidBody3D() {
    }

    public RigidBody3D(float x, float y, float z, float radius, float mass, PhysicsMaterial material) {
        this.position.set(x, y, z);
        this.radius = radius;
        this.mass = mass;
        this.material = material;
    }

    public void applyImpulse(Vector3 impulse) {
        if (isStatic || mass <= 0f) return;
        this.velocity.x += impulse.x / mass;
        this.velocity.y += impulse.y / mass;
        this.velocity.z += impulse.z / mass;
    }

    public void applyTorqueImpulse(float pitchImpulse, float yawImpulse, float rollImpulse) {
        if (isStatic) return;
        this.angularVelocity.x += pitchImpulse;
        this.angularVelocity.y += yawImpulse;
        this.angularVelocity.z += rollImpulse;
    }

    public void integrate(float dt, Vector3 gravity) {
        if (isStatic) return;

        velocity.x += gravity.x * dt;
        velocity.y += gravity.y * dt;
        velocity.z += gravity.z * dt;

        position.x += velocity.x * dt;
        position.y += velocity.y * dt;
        position.z += velocity.z * dt;

        rotation.x += angularVelocity.x * dt;
        rotation.y += angularVelocity.y * dt;
        rotation.z += angularVelocity.z * dt;

        float damping = (float) Math.pow(0.98, dt * 60.0);
        angularVelocity.multiply(damping);
    }
}
