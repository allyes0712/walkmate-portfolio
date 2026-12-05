package com.example.chatagent.platform.rendering3d.engine.physics;

public class PhysicsMaterial {
    public final float restitution;
    public final float friction;
    public final float density;

    public static final PhysicsMaterial RUBBER = new PhysicsMaterial(0.85f, 0.6f, 1.2f);
    public static final PhysicsMaterial WOOD = new PhysicsMaterial(0.45f, 0.4f, 0.8f);
    public static final PhysicsMaterial METAL = new PhysicsMaterial(0.20f, 0.2f, 7.8f);
    public static final PhysicsMaterial JELLY = new PhysicsMaterial(0.92f, 0.7f, 1.0f);

    public PhysicsMaterial(float restitution, float friction, float density) {
        this.restitution = Math.max(0f, Math.min(1.0f, restitution));
        this.friction = Math.max(0f, Math.min(1.0f, friction));
        this.density = Math.max(0.01f, density);
    }
}
