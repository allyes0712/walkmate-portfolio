package com.example.chatagent.platform.rendering3d.engine;

public class InertiaController {
    public float yawDegrees = 0f;
    public float pitchDegrees = 0f;

    private float yawVelocity = 0f;
    private float pitchVelocity = 0f;

    public float sensitivity = 0.35f;
    public float damping = 0.92f;
    public float minPitch = -35f;
    public float maxPitch = 35f;

    public void onDrag(float deltaX, float deltaY) {
        float dyaw = deltaX * sensitivity;
        float dpitch = -deltaY * sensitivity;

        yawDegrees += dyaw;
        pitchDegrees = Math.max(minPitch, Math.min(maxPitch, pitchDegrees + dpitch));

        // Track velocity
        yawVelocity = dyaw * 30f;
        pitchVelocity = dpitch * 30f;
    }

    public void onDragEnd() {
        // Keep inertia momentum
    }

    public void update(float dt) {
        if (dt <= 0f) return;

        if (Math.abs(yawVelocity) > 0.05f) {
            yawDegrees += yawVelocity * dt;
            yawVelocity *= (float) Math.pow(damping, dt * 60.0);
        } else {
            yawVelocity = 0f;
        }

        if (Math.abs(pitchVelocity) > 0.05f) {
            pitchDegrees += pitchVelocity * dt;
            pitchDegrees = Math.max(minPitch, Math.min(maxPitch, pitchDegrees));
            pitchVelocity *= (float) Math.pow(damping, dt * 60.0);
        } else {
            pitchVelocity = 0f;
        }
    }

    public void addSpinImpulse(float impulse) {
        this.yawVelocity += impulse;
    }
}
