package com.example.chatagent.platform.rendering3d.engine.physics;

public class Ray {
    public final Vector3 origin;
    public final Vector3 direction;

    public Ray(Vector3 origin, Vector3 direction) {
        this.origin = origin;
        this.direction = direction.copy().normalize();
    }

    public Vector3 getPoint(float distance) {
        return new Vector3(
                origin.x + direction.x * distance,
                origin.y + direction.y * distance,
                origin.z + direction.z * distance
        );
    }
}
