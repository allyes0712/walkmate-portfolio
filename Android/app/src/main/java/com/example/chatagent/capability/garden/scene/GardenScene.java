package com.example.chatagent.capability.garden.scene;

import android.content.Context;
import androidx.annotation.Nullable;
import com.example.chatagent.platform.rendering3d.scene.HomeGardenSurface;
import com.example.chatagent.platform.rendering3d.scene.HomeGardenCamera;
import android.opengl.Matrix;
import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.Scene3D;
import com.example.chatagent.platform.rendering3d.scene.Actor3DConfig;
import com.example.chatagent.platform.rendering3d.scene.GardenPlantLayout;
import com.example.chatagent.platform.rendering3d.scene.GardenGroundMaterial;
import com.example.chatagent.platform.rendering3d.scene.GardenPlantRenderer;
import com.google.android.filament.Camera;
import com.google.android.filament.EntityManager;
import com.google.android.filament.IndirectLight;
import com.example.chatagent.platform.rendering3d.scene.GardenTimeLighting;
import com.google.android.filament.LightManager;
import java.util.Arrays;

/** An orbit-camera garden. Dragging changes only the visual pose until the drop is accepted. */
public final class GardenScene implements Scene3D {
    private static final int COUNT = GardenPlantLayout.COUNT;
    private final int[] levels = new int[COUNT];
    private final int[] renderedLevels = new int[COUNT];
    private final GardenPlantRenderer gardenPlants = new GardenPlantRenderer();
    private final com.example.chatagent.platform.rendering3d.scene.GardenFixedSignpost signpost =
            new com.example.chatagent.platform.rendering3d.scene.GardenFixedSignpost();
    private final float[] popTimes = new float[COUNT];
    private FilamentContext ctx;
    private GlbModel ground, rabbit;
    private final float[] positionsX = new float[COUNT];
    private final float[] positionsZ = new float[COUNT];
    private IndirectLight environment;
    private final GardenTimeLighting timeLighting = new GardenTimeLighting();
    private int light, fillLight;
    private int idle = -1, walkAnimation = -1;
    private final com.example.chatagent.platform.rendering3d.scene.GardenActorMotion actorMotion =
            com.example.chatagent.platform.rendering3d.scene.GardenActorMotion.forHome();
    private final float[] rabbitTransform = new float[16];
    private int selected = -1;
    private final GardenProjection projection = new GardenProjection();
    private boolean cameraDirty;
    private int viewportWidth = 1, viewportHeight = 1;
    private float navigationHeight, signpostPixelHeight = 180f, signpostOverlap = 12f;
    private final float[] pinnedSignpostTransform = new float[16];
    public void setSignpostScreenLayout(float navigationHeight, float height, float overlap) {
        this.navigationHeight = navigationHeight;
        signpostPixelHeight = height;
        signpostOverlap = overlap;
    }
    private int dragged = -1, returning = -1;
    private float dragX, dragY, dragZ, returnX, returnY, returnZ, returnTime;
    private final int[] supports = new int[COUNT];
    private final float[] supportHeights = new float[COUNT];
    private final float[] tableHeights = new float[COUNT], tableRadii = new float[COUNT];
    private final Actor3DConfig actorConfig;
    private final boolean showSignpost;
    private boolean signpostVisible = true;
    public void setSignpostVisible(boolean visible) {
        if (signpostVisible == visible) return;
        signpostVisible = visible;
        updateSignpostVisibility();
    }
    private void updateSignpostVisibility() {
        if (ctx == null || signpost.model() == null) return;
        int[] entities = signpost.model().getAsset().getEntities();
        if (signpostVisible) ctx.scene.addEntities(entities);
        else ctx.scene.removeEntities(entities);
    }
    private boolean responsePreparing;
    public void setResponsePreparing(boolean preparing) { responsePreparing = preparing; }
    public GardenScene() { this(Actor3DConfig.defaultActor()); }
    public GardenScene(Actor3DConfig config) { this(config, true); }
    public GardenScene(Actor3DConfig config, boolean showSignpost) {
        actorConfig = config;
        this.showSignpost = showSignpost;
        Arrays.fill(supports, -1);
    }
    public void setSupports(int[] parents, float[] heights, float[] tops, float[] radii) {
        if (parents.length != COUNT || heights.length != COUNT || tops.length != COUNT || radii.length != COUNT) return;
        System.arraycopy(parents, 0, supports, 0, COUNT);
        gardenPlants.setSupports(parents);
        System.arraycopy(heights, 0, supportHeights, 0, COUNT);
        System.arraycopy(tops, 0, tableHeights, 0, COUNT);
        System.arraycopy(radii, 0, tableRadii, 0, COUNT);
    }
    private float surfaceY(float x, float z, int support) {
        return support >= 0 && support < COUNT ? projection.groundHeight(x(support), z(support)) + tableHeights[support]
                : projection.groundHeight(x, z);
    }
    @Nullable public float[] tableAtScreen(float screenX, float screenY) {
        float[] hit = null;
        double nearest = -Double.MAX_VALUE;
        for (int i = 0; i < COUNT; i++) {
            if (tableRadii[i] <= 0) continue;
            float y = surfaceY(x(i), z(i), i);
            float[] point = projection.pointAtHeight(screenX, screenY, y);
            if (point == null || Math.hypot(point[0] - x(i), point[1] - z(i)) > tableRadii[i]) continue;
            double depth = projection.depth(point[0], y, point[1]);
            if (depth > nearest) { nearest = depth; hit = point; }
        }
        return hit;
    }
    private final float[] transform = new float[16];

    public void setSignpostPosition(float x, float z) { signpost.setPosition(x, z); }
    public void setSignpostScale(float scale) { signpost.setScale(scale); }
    public void setSignpostTypeface(android.graphics.Typeface typeface) { signpost.setTypeface(typeface); }

    public void setPositions(float[] x, float[] z) {
        if (x.length != COUNT || z.length != COUNT) return;
        System.arraycopy(x, 0, positionsX, 0, COUNT);
        System.arraycopy(z, 0, positionsZ, 0, COUNT);
    }
    public void setCamera(double yaw, double pitch, double zoom) {
        projection.setView(yaw, pitch, zoom);
        cameraDirty = true;
    }
    public void setPan(float x, float z) { projection.setPan(x, z); cameraDirty = true; }
    public void setFramingOffsetY(double fraction) {
        projection.setFramingOffsetY(fraction);
        cameraDirty = true;
    }
    public float[] panGround(float deltaX, float deltaY) { return projection.panGround(deltaX, deltaY); }
    @Nullable public float[] groundAtScreen(float x, float y) { return projection.ground(x, y); }
    public float[] dragGround(float originX, float originZ, float deltaX, float deltaY) {
        return projection.dragGround(originX, originZ, deltaX, deltaY);
    }
    public float[] footprint(float x, float z, float radius, int support) {
        float[] points = new float[64];
        for (int i = 0; i < 32; i++) {
            double angle = i * Math.PI / 16;
            float px = x + radius * (float) Math.cos(angle);
            float pz = z + radius * (float) Math.sin(angle);
            float[] screen = projection.project(px, surfaceY(px, pz, support), pz);
            points[i * 2] = screen[0]; points[i * 2 + 1] = screen[1];
        }
        return points;
    }

    public float[] rectangularFootprint(float x, float z, float halfWidth, float halfDepth, int support) {
        float[] points = new float[8];
        for (int i = 0; i < 4; i++) {
            float px = x + (i == 0 || i == 3 ? -halfWidth : halfWidth);
            float pz = z + (i < 2 ? -halfDepth : halfDepth);
            float[] screen = projection.project(px, surfaceY(px, pz, support), pz);
            points[i * 2] = screen[0]; points[i * 2 + 1] = screen[1];
        }
        return points;
    }

    public void setDecorations(String[] paths) {
        gardenPlants.setDecorations(paths);
    }

    public void setTransforms(float[] scales, float[] yawDegrees) { gardenPlants.setTransforms(scales, yawDegrees); }

    public void setBoard(int[] next, int[] kinds, int[] colors, int selectionIndex) {
        if (next.length != COUNT) return;
        gardenPlants.setPlants(next, kinds, colors);
        System.arraycopy(next, 0, levels, 0, COUNT);
        selected = selectionIndex;
    }

    /** Pick the frontmost visible object at its saved free position. */
    public int plotAtScreen(float screenX, float screenY, int ignoredPlant) {
        if (ctx == null || !projection.insideViewport(screenX, screenY)) return -1;
        int hit = -1;
        double frontDepth = -Double.MAX_VALUE;
        for (int i = COUNT - 1; i >= 0; i--) {
            GlbModel model = gardenPlants.model(i);
            if (i == ignoredPlant || model == null) continue;
            double depth = hitDepth(model, gardenPlants.worldTransform(i), screenX, screenY);
            if (depth > frontDepth) { hit = i; frontDepth = depth; }
        }
        return hit;
    }

    private double hitDepth(GlbModel model, float[] matrix, float screenX, float screenY) {
        if (model == null || !projection.insideViewport(screenX, screenY)) return -Double.MAX_VALUE;
        float[] half = model.getAsset().getBoundingBox().getHalfExtent();
        float[] center = model.getAsset().getBoundingBox().getCenter();
        float[] local = new float[4], world = new float[4];
        float left = Float.MAX_VALUE, right = -Float.MAX_VALUE, top = Float.MAX_VALUE, bottom = -Float.MAX_VALUE;
        for (int corner = 0; corner < 8; corner++) {
            local[0] = center[0] + ((corner & 1) == 0 ? -1 : 1) * half[0];
            local[1] = center[1] + ((corner & 2) == 0 ? -1 : 1) * half[1];
            local[2] = center[2] + ((corner & 4) == 0 ? -1 : 1) * half[2];
            local[3] = 1f;
            Matrix.multiplyMV(world, 0, matrix, 0, local, 0);
            float[] point = projection.project(world[0], world[1], world[2]);
            if (!Float.isFinite(point[0]) || !Float.isFinite(point[1])) return -Double.MAX_VALUE;
            left = Math.min(left, point[0]); right = Math.max(right, point[0]);
            top = Math.min(top, point[1]); bottom = Math.max(bottom, point[1]);
        }
        if (screenX < left || screenX > right || screenY < top || screenY > bottom) return -Double.MAX_VALUE;
        local[0] = center[0]; local[1] = center[1]; local[2] = center[2];
        Matrix.multiplyMV(world, 0, matrix, 0, local, 0);
        return projection.depth(world[0], world[1], world[2]);
    }

    /** Only route touches over the signpost to Filament; the picked renderable decides the action. */
    public boolean isSignpostAtScreen(float x, float y) {
        if (!signpostVisible) return false;
        GlbModel model = signpost.model();
        return model != null && hitDepth(model, pinnedSignpostTransform, x, y) != -Double.MAX_VALUE;
    }

    @Nullable public com.example.chatagent.capability.garden.scene.GardenSignpostAction signpostActionForEntity(int entity) {
        if (!signpostVisible) return null;
        GlbModel model = signpost.model();
        if (entity == 0 || model == null) return null;
        for (var action : com.example.chatagent.capability.garden.scene.GardenSignpostAction.values()) {
            if (model.getAsset().getFirstEntityByName(action.nodeName) == entity) return action;
        }
        return null;
    }

    /** Screen centers of the upper walk arrow and lower game arrow. */
    @Nullable public float[] signpostActionScreenPositions() {
        if (!signpostVisible) return null;
        GlbModel model = signpost.model();
        if (ctx == null || model == null) return null;
        float[] walk = signpostArrowCenter(model.getAsset().getFirstEntityByName(
                com.example.chatagent.capability.garden.scene.GardenSignpostAction.WALK.nodeName), 0.4f);
        float[] game = signpostArrowCenter(model.getAsset().getFirstEntityByName(
                com.example.chatagent.capability.garden.scene.GardenSignpostAction.GAME.nodeName), -0.4f);
        if (walk == null || game == null || !projection.insideViewport(walk[0], walk[1]) ||
                !projection.insideViewport(game[0], game[1])) return null;
        return new float[]{walk[0], walk[1], game[0], game[1]};
    }

    @Nullable private float[] signpostArrowCenter(int entity, float arrowSide) {
        if (entity == 0) return null;
        var renderables = ctx.engine.getRenderableManager();
        int instance = renderables.getInstance(entity);
        if (instance == 0) return null;
        var bounds = renderables.getAxisAlignedBoundingBox(instance, null);
        float[] center = bounds.getCenter();
        center[0] += bounds.getHalfExtent()[0] * arrowSide;
        var transforms = ctx.engine.getTransformManager();
        int transform = transforms.getInstance(entity);
        if (transform == 0) return null;
        float[] matrix = new float[16], world = new float[4];
        transforms.getWorldTransform(transform, matrix);
        Matrix.multiplyMV(world, 0, matrix, 0, new float[]{center[0], center[1], center[2], 1f}, 0);
        return projection.project(world[0], world[1], world[2]);
    }

    public void noteTap() { actorMotion.noteTap(); }
    public void moveCharacterToGroundAtScreen(float x, float y) {
        float[] target = projection.ground(x, y);
        if (target != null) actorMotion.moveTo(target[0], target[1] - GardenPlantLayout.RABBIT_Z);
    }

    public boolean tapRabbitAtScreen(float x, float y) {
        double depth = hitDepth(rabbit, rabbitTransform, x, y);
        if (depth == -Double.MAX_VALUE) return false;
        int plant = plotAtScreen(x, y, -1);
        if (plant >= 0 && hitDepth(gardenPlants.model(plant), gardenPlants.worldTransform(plant), x, y) > depth) return false;
        actorMotion.tap();
        return true;
    }
    public void tapPlant(int index) { gardenPlants.tap(index); }
    @Nullable public float[] getRabbitHeadScreenPosition() {
        if (rabbit == null) return null;
        float[] center = rabbit.getAsset().getBoundingBox().getCenter();
        float[] half = rabbit.getAsset().getBoundingBox().getHalfExtent();
        float[] world = new float[4];
        Matrix.multiplyMV(world, 0, rabbitTransform, 0, new float[]{center[0], center[1] + half[1], center[2], 1f}, 0);
        return projection.project(world[0], world[1], world[2]);
    }

    public void dragPlantTo(int index, float worldX, float worldZ, int support) {
        if (ctx == null || index < 0 || index >= COUNT || gardenPlants.model(index) == null) return;
        returning = -1;
        gardenPlants.cancelTap(index);
        dragged = index;
        dragX = worldX;
        dragZ = worldZ;
        dragY = surfaceY(worldX, worldZ, support);
    }

    public void finishDrag(boolean accepted) {
        if (dragged >= 0 && !accepted) {
            returning = dragged;
            returnX = dragX;
            returnY = dragY;
            returnZ = dragZ;
            returnTime = 0f;
        }
        dragged = -1;
    }

    @Override public void setup(Context context, FilamentContext context3D) {
        ctx = context3D;
        gardenPlants.setup(context, ctx);
        if (showSignpost) signpost.setup(context, ctx);
        updateSignpostVisibility();
        // The navigation signpost is shown only on Home.
        Arrays.fill(renderedLevels, Integer.MIN_VALUE);
        light = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(1f, 0.98f, 0.93f).intensity(130000f)
                .direction(-0.4f, -1f, -0.7f).castShadows(true).build(ctx.engine, light);
        ctx.scene.addEntity(light);
        fillLight = EntityManager.get().create();
        new LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .color(0.92f, 0.96f, 1f).intensity(50000f)
                .direction(0.4f, 0.6f, 0.9f).castShadows(false).build(ctx.engine, fillLight);
        ctx.scene.addEntity(fillLight);
        environment = new IndirectLight.Builder().irradiance(1, new float[]{0.6f, 0.6f, 0.6f})
                .intensity(32000f).build(ctx.engine);
        ctx.scene.setIndirectLight(environment);
        timeLighting.reset();
        timeLighting.update(ctx, light, fillLight, environment);

        ground = ctx.modelLoader.loadFromBytes(GardenGroundMaterial.createSphere(
                1f, HomeGardenSurface.RINGS, HomeGardenSurface.SECTORS));
        var renderables = ctx.engine.getRenderableManager();
        for (int entity : ground.getAsset().getEntities()) {
            if (renderables.hasComponent(entity)) {
                int instance = renderables.getInstance(entity);
                renderables.setCastShadows(instance, false);
                renderables.setReceiveShadows(instance, true);
            }
        }
        resizeGround();
        rabbit = ctx.modelLoader.load(context, actorConfig.modelPath);
        idle = rabbit.findAnimationIndexContaining("idle");
        walkAnimation = rabbit.findAnimationIndexContaining("run");
        if (walkAnimation < 0) walkAnimation = rabbit.findAnimationIndexContaining("walk");
        if (walkAnimation < 0) walkAnimation = rabbit.findAnimationIndexContaining("hop");
        placeRabbit();
        setupCamera();
        update(0);
    }

    private void resizeGround() {
        if (ground == null) return;
        place(ground, 0, HomeGardenSurface.CENTER_Y, 0,
                HomeGardenSurface.RADIUS, HomeGardenSurface.RADIUS, HomeGardenSurface.RADIUS);
    }

    private void placeRabbit() {
        if (rabbit == null) return;
        float scale = actorConfig.homeScale;
        float x = actorMotion.x(), z = GardenPlantLayout.RABBIT_Z + actorMotion.z();
        Matrix.setIdentityM(transform, 0);
        Matrix.translateM(transform, 0, x, HomeGardenSurface.height(x, z) + actorMotion.jumpHeight(), z);
        Matrix.rotateM(transform, 0, actorMotion.yaw(), 0f, 1f, 0f);
        Matrix.scaleM(transform, 0, scale, scale, scale);
        rabbit.setTransform(transform);
        System.arraycopy(transform, 0, rabbitTransform, 0, 16);
    }

    @Override public void update(float deltaSeconds) {
        if (ctx == null) return;
        timeLighting.update(ctx, light, fillLight, environment);
        if (cameraDirty) { resizeGround(); placeRabbit(); setupCamera(); cameraDirty = false; }
        gardenPlants.sync();
        if (showSignpost) {
            signpost.sync();
            pinSignpostToNavigation();
        }
        float dt = Math.max(0f, Math.min(deltaSeconds, 0.05f));
        gardenPlants.advanceBreeze(dt);
        returnTime = Math.min(1f, returnTime + dt / 0.22f);
        if (returnTime >= 1f) returning = -1;
        for (int i = 0; i < COUNT; i++) {
            if (renderedLevels[i] != levels[i]) {
                boolean firstFrame = renderedLevels[i] == Integer.MIN_VALUE;
                renderedLevels[i] = levels[i];
                popTimes[i] = firstFrame ? 1f : 0f;
            }
            if (gardenPlants.model(i) != null) {
                popTimes[i] = Math.min(1f, popTimes[i] + dt);
                float pop = 1f + 0.18f * (float) Math.sin(popTimes[i] * Math.PI * 3f)
                        * (1f - popTimes[i]);
                // Table and props share a stable base, including during a cancelled drag.
                int parent = supports[i];
                int moving = i == dragged || parent == dragged && parent >= 0 ? dragged
                        : i == returning || parent == returning && parent >= 0 ? returning : -1;
                float px = x(i), pz = z(i);
                float py = parent >= 0 ? projection.groundHeight(x(parent), z(parent)) + supportHeights[i]
                        : projection.groundHeight(px, pz);
                if (moving >= 0) {
                    float ease = moving == dragged ? 0f : 1f - (float) Math.pow(1f - returnTime, 3);
                    float mx = moving == dragged ? dragX : returnX + (x(moving) - returnX) * ease;
                    float mz = moving == dragged ? dragZ : returnZ + (z(moving) - returnZ) * ease;
                    if (i == moving) {
                        px = mx; pz = mz;
                        py = moving == dragged ? dragY : returnY + (py - returnY) * ease;
                    } else {
                        px += mx - x(moving); pz += mz - z(moving);
                        py = projection.groundHeight(mx, mz) + supportHeights[i];
                    }
                }
                boolean attached = parent >= 0 || tableHeights[i] > 0;
                float lift = !attached && moving < 0 && i == selected ? 3f : 0f;
                gardenPlants.place(i, px, py + lift, pz, attached || moving >= 0 ? 1f : pop);
            }
        }
        float clearance = 4f;
        if (rabbit != null && rabbit.getAsset() != null) {
            float[] half = rabbit.getAsset().getBoundingBox().getHalfExtent();
            clearance += (float) Math.hypot(half[0], half[2]) * actorConfig.homeScale * 0.8f;
        }
        actorMotion.setObstacles(gardenPlants.navigationObstacles(positionsX, positionsZ, 0, GardenPlantLayout.RABBIT_Z, clearance));
        actorMotion.update(dt, responsePreparing, rabbit, idle, walkAnimation);
        placeRabbit();
    }

    private void pinSignpostToNavigation() {
        GlbModel model = signpost.model();
        if (model == null) return;
        final double distance = 100;
        float[] center = model.getAsset().getBoundingBox().getCenter();
        float[] extent = model.getAsset().getBoundingBox().getHalfExtent();
        double scale = signpostPixelHeight / viewportHeight * 2 * projection.halfHeight()
                * distance / HomeGardenCamera.FRAMING_DISTANCE / Math.max(.001, extent[1] * 2);
        double yaw = Math.toRadians(projection.yawDegrees()), pitch = Math.toRadians(projection.pitchDegrees());
        double sy = Math.sin(yaw), cy = Math.cos(yaw), sp = Math.sin(pitch), cp = Math.cos(pitch);
        // Face the camera in its own coordinate system, keeping the silhouette and size fixed.
        float[] matrix = pinnedSignpostTransform;
        Matrix.setIdentityM(matrix, 0);
        matrix[0] = (float) (cy * scale); matrix[1] = 0; matrix[2] = (float) (-sy * scale);
        matrix[4] = (float) (-sy * sp * scale); matrix[5] = (float) (cp * scale); matrix[6] = (float) (-cy * sp * scale);
        matrix[8] = (float) (sy * cp * scale); matrix[9] = (float) (sp * scale); matrix[10] = (float) (cy * cp * scale);
        float anchorX = viewportWidth - signpostPixelHeight * .55f;
        float anchorY = viewportHeight - navigationHeight + signpostOverlap;
        float[] anchor = projection.pointAtCameraDepth(anchorX, anchorY, distance);
        float bottom = center[1] - extent[1];
        for (int axis = 0; axis < 3; axis++) {
            matrix[12 + axis] = anchor[axis] - matrix[axis] * center[0]
                    - matrix[4 + axis] * bottom - matrix[8 + axis] * center[2];
        }
        model.setTransform(matrix);
    }

    private void place(GlbModel model, float x, float y, float z, float sx, float sy, float sz) {
        Matrix.setIdentityM(transform, 0);
        Matrix.translateM(transform, 0, x, y, z);
        Matrix.scaleM(transform, 0, sx, sy, sz);
        model.setTransform(transform);
    }

    private float x(int index) { return positionsX[index]; }
    private float z(int index) { return positionsZ[index]; }

    @Override public void onResize(int width, int height) {
        viewportWidth = Math.max(1, width); viewportHeight = Math.max(1, height);
        projection.resize(width, height);
        resizeGround();
        setupCamera();
    }

    private void setupCamera() {
        if (ctx == null) return;
        double halfHeight = projection.halfHeight() / HomeGardenCamera.FRAMING_DISTANCE;
        double halfWidth = projection.halfWidth() / HomeGardenCamera.FRAMING_DISTANCE;
        double centerY = projection.verticalCenterOffset() / HomeGardenCamera.FRAMING_DISTANCE;
        ctx.camera.setProjection(Camera.Projection.PERSPECTIVE, -halfWidth, halfWidth,
                centerY - halfHeight, centerY + halfHeight, 1, 10000);
        ctx.camera.lookAt(projection.eyeX(), projection.eyeY(), projection.eyeZ(),
                projection.targetX(), projection.targetY(), projection.targetZ(), 0, 1, 0);
    }

    @Override public void release() {
        if (ctx == null) return;
        if (showSignpost) signpost.release();
        gardenPlants.release();
        ctx.modelLoader.destroy(ground);
        ctx.modelLoader.destroy(rabbit);
        ctx.scene.setIndirectLight(null);
        ctx.engine.destroyIndirectLight(environment);
        ctx.scene.removeEntity(light);
        ctx.engine.destroyEntity(light);
        EntityManager.get().destroy(light);
        ctx.scene.removeEntity(fillLight);
        ctx.engine.destroyEntity(fillLight);
        EntityManager.get().destroy(fillLight);
        ground = rabbit = null;
        dragged = returning = -1;
        ctx = null;
    }
}
