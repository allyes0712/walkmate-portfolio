package com.example.chatagent.platform.rendering3d.scene;

import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.physics.RigidBody3D;

/**
 * Render model + physics body pair for an interactive ball.
 */
public class InteractiveBall {

    public final GlbModel model;
    public final RigidBody3D body;
    public final String name;

    public InteractiveBall(GlbModel model, RigidBody3D body, String name) {
        this.model = model;
        this.body = body;
        this.name = name;
    }
}
