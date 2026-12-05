package com.example.chatagent.platform.rendering3d.engine.physics;

public class SpringDamper {
    public float value;
    public float velocity;
    public float targetValue;

    public float stiffness;
    public float damping;

    public SpringDamper(float initialValue, float stiffness, float damping) {
        this.value = initialValue;
        this.targetValue = initialValue;
        this.velocity = 0f;
        this.stiffness = stiffness;
        this.damping = damping;
    }

    public void addImpulse(float impulse) {
        this.velocity += impulse;
    }

    public void update(float dt) {
        if (dt <= 0f) return;
        float safeDt = Math.min(dt, 0.05f);

        float displacement = value - targetValue;
        float springForce = -stiffness * displacement;
        float dampingForce = -damping * velocity;
        float totalAcceleration = springForce + dampingForce;

        velocity += totalAcceleration * safeDt;
        value += velocity * safeDt;

        if (Math.abs(displacement) < 1e-4f && Math.abs(velocity) < 1e-4f) {
            value = targetValue;
            velocity = 0f;
        }
    }
}
