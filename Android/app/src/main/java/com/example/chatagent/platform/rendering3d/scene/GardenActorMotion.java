package com.example.chatagent.platform.rendering3d.scene;

import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.google.android.filament.gltfio.Animator;

/** Shared slow wandering, touch bounce, return and animation blending for garden scenes. */
public final class GardenActorMotion {
    private final GardenIdleMotion motion;
    private final GardenTapReaction reaction = new GardenTapReaction();
    private float idleTime;
    private float walkTime;
    private float walkBlend;
    private GlbModel animationModel;
    private int popcorn = -1;

    public GardenActorMotion() { this(false); }

    private GardenActorMotion(boolean preferForward) {
        motion = new GardenIdleMotion(preferForward);
    }

    public static GardenActorMotion forHome() { return new GardenActorMotion(true); }

    public void tap() { motion.noteTap(); reaction.tap(); }
    public void noteTap() { motion.noteTap(); }
    public void moveTo(float x, float z) { motion.moveTo(x, z); }
    public void setObstacles(float[][] obstacles) { motion.setObstacles(obstacles); }
    public float x() { return motion.x; }
    public float z() { return motion.z; }
    public float yaw() { return motion.yaw; }
    public float jumpHeight() { return reaction.height(); }

    public void update(float seconds, boolean roaming, GlbModel model, int idle, int walk) {
        boolean jumping = reaction.isJumping();
        boolean wasAllowed = reaction.allowsRoaming();
        reaction.update(seconds, motion.isHomeFacingForward());
        if (!wasAllowed && reaction.allowsRoaming()) motion.resumeAfterRest();
        if (!jumping) motion.update(seconds, roaming && reaction.allowsRoaming());
        else motion.advanceTapTimer(seconds);
        idleTime += seconds * 0.8f;
        walkBlend += ((jumping ? 0f : motion.motionAmount) - walkBlend)
                * (1f - (float) Math.exp(-seconds / 0.22f));
        walkTime += seconds * (motion.followsTap() ? 1f : 0.2f + 0.25f * walkBlend);
        if (model == null) return;
        if (animationModel != model) {
            animationModel = model;
            popcorn = model.findAnimationIndexContaining("popcorn");
        }
        if (reaction.isJumping() && popcorn >= 0) {
            // Play the entire authored reaction once, synchronized to the existing high bounce.
            float progress = reaction.progress();
            float duration = model.getAnimationDuration(popcorn);
            Animator animator = model.getAnimator();
            animator.applyAnimation(popcorn, progress * duration);
            if (idle >= 0) {
                float blend = Math.min(1f, Math.min(progress / .12f, (1f - progress) / .16f));
                animator.applyCrossFade(idle, loopTime(model, idle, idleTime), blend);
            }
            animator.updateBoneMatrices();
            return;
        }
        if (walk >= 0 && idle >= 0) {
            Animator animator = model.getAnimator();
            animator.applyAnimation(walk, loopTime(model, walk, walkTime));
            animator.applyCrossFade(idle, loopTime(model, idle, idleTime), walkBlend);
            animator.updateBoneMatrices();
        } else {
            int animation = idle >= 0 ? idle : walk;
            if (animation >= 0) model.playLoop(animation, idleTime);
        }
    }

    private static float loopTime(GlbModel model, int animation, float time) {
        float duration = model.getAnimationDuration(animation);
        return duration > 0f ? time % duration : time;
    }
}
