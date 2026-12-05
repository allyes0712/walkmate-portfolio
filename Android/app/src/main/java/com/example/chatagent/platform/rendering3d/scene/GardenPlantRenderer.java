package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.opengl.Matrix;
import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.ProceduralGlbFactory;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import com.google.android.filament.Colors;
import com.google.android.filament.MaterialInstance;

/** Each scene owns its GPU resources; only the persisted board and plant specification are shared. */
public final class GardenPlantRenderer {
    private final int[] levels = new int[GardenPlantLayout.COUNT];
    private final int[] rendered = new int[GardenPlantLayout.COUNT];
    private final int[] kinds = new int[GardenPlantLayout.COUNT];
    private final int[] colors = new int[GardenPlantLayout.COUNT];
    private final int[] renderedKinds = new int[GardenPlantLayout.COUNT];
    private final int[] renderedColors = new int[GardenPlantLayout.COUNT];
    private final GlbModel[] models = new GlbModel[GardenPlantLayout.COUNT];
    private final String[] decorations = new String[GardenPlantLayout.COUNT];
    private final String[] renderedDecorations = new String[GardenPlantLayout.COUNT];
    private final float[] itemScales = new float[GardenPlantLayout.COUNT];
    private final float[] itemYaw = new float[GardenPlantLayout.COUNT];
    private final Map<String, byte[]> bytes = new HashMap<>();
    private final float[] transform = new float[16];
    private final float[][] worldTransforms = new float[GardenPlantLayout.COUNT][16];
    private double breezeTime;
    private final GardenObjectReaction taps = new GardenObjectReaction(GardenPlantLayout.COUNT);
    private int[] supports;
    public void setSupports(int[] parents) { supports = parents.clone(); }
    public void tap(int index) { if (index >= 0 && index < models.length && models[index] != null) taps.tap(index); }
    public void cancelTap(int index) { taps.cancel(index); }
    public boolean tapEntity(int entity) {
        for (int i = 0; i < models.length; i++) if (models[i] != null) {
            for (int candidate : models[i].getAsset().getEntities()) if (candidate == entity) { tap(i); return true; }
        }
        return false;
    }
    private final GardenLampLight[] lamps = new GardenLampLight[GardenPlantLayout.COUNT];
    private float lampBrightness;
    private boolean bloomEnabled;
    private FilamentContext ctx;
    private Context context;

    public GardenPlantRenderer() { Arrays.fill(itemScales, 1f); }


    public void setTransforms(float[] scales, float[] yawDegrees) {
        if (scales.length != levels.length || yawDegrees.length != levels.length)
            throw new IllegalArgumentException("Expected transforms for every slot");
        System.arraycopy(scales, 0, itemScales, 0, scales.length);
        System.arraycopy(yawDegrees, 0, itemYaw, 0, yawDegrees.length);
    }

    public float yawDegrees(int index) { return itemYaw[index]; }

    public void setDecorations(String[] paths) {
        if (paths.length != levels.length)
            throw new IllegalArgumentException("Expected decoration metadata for every slot");
        System.arraycopy(paths, 0, decorations, 0, paths.length);
    }

    public void setPlants(int[] next, int[] nextKinds, int[] nextColors) {
        if (next.length != levels.length) throw new IllegalArgumentException("Expected " + levels.length + " garden plots");
        if (nextKinds.length != levels.length || nextColors.length != levels.length)
            throw new IllegalArgumentException("Expected plant metadata for every plot");
        for (int level : next) if (level < GardenPlantLayout.SEED_LEVEL || level > 6) throw new IllegalArgumentException("Invalid plant level");
        for (int kind : nextKinds) if (kind < 0 || kind > 2) throw new IllegalArgumentException("Invalid plant kind");
        System.arraycopy(next, 0, levels, 0, levels.length);
        System.arraycopy(nextKinds, 0, kinds, 0, levels.length);
        System.arraycopy(nextColors, 0, colors, 0, levels.length);
    }

    public void setup(Context context, FilamentContext ctx) {
        this.context = context.getApplicationContext();
        this.ctx = ctx;
        Arrays.fill(rendered, Integer.MIN_VALUE);
        sync();
    }

    public void sync() {
        if (ctx == null) return;
        for (int i = 0; i < levels.length; i++) {
            if (rendered[i] == levels[i] && renderedKinds[i] == kinds[i] && renderedColors[i] == colors[i]
                    && Objects.equals(renderedDecorations[i], decorations[i])) continue;
            taps.cancel(i);
            if (lamps[i] != null) { lamps[i].release(); lamps[i] = null; }
            if (models[i] != null) ctx.modelLoader.destroy(models[i]);
            models[i] = null;
            if (levels[i] != 0 || decorations[i] != null) {
                String path = decorations[i] != null ? decorations[i] : GardenPlantLayout.modelPath(levels[i], kinds[i]);
                if (!bytes.containsKey(path)) bytes.put(path, decorations[i] == null && levels[i] == GardenPlantLayout.SEED_LEVEL
                        ? ProceduralGlbFactory.createSphereGlb(1f, 10, 16, 0.24f, 0.095f, 0.028f, 0.9f, 0f)
                        : readAsset(path));
                models[i] = ctx.modelLoader.loadFromBytes(bytes.get(path));
                GardenLampSpec lamp = GardenLampSpec.forPath(decorations[i]);
                if (lamp != null) lamps[i] = new GardenLampLight(ctx, models[i], lamp);
                if (decorations[i] == null && levels[i] >= 3) applyColor(models[i], kinds[i], colors[i]);
            }
            rendered[i] = levels[i];
            renderedKinds[i] = kinds[i];
            renderedColors[i] = colors[i];
            renderedDecorations[i] = decorations[i];
        }
        lampBrightness = GardenLampSpec.brightness(GardenSceneTime.currentHour());
        boolean hasLamp = false;
        for (GardenLampLight lamp : lamps) if (lamp != null) { hasLamp = true; break; }
        boolean enable = hasLamp && lampBrightness > 0f;
        if (enable != bloomEnabled) {
            com.google.android.filament.View.BloomOptions bloom = ctx.view.getBloomOptions();
            bloom.enabled = enable;
            bloom.strength = .075f;
            bloom.threshold = true;
            ctx.view.setBloomOptions(bloom);
            bloomEnabled = enable;
        }
    }

    public GlbModel model(int index) { return models[index]; }
    public String decorationPath(int index) { return decorations[index]; }
    public int level(int index) { return levels[index]; }
    public float scale(int index) {
        if (decorations[index] != null) return itemScales[index] * GardenModelScale.WORLD_UNITS_PER_METER;
        return itemScales[index] * GardenPlantLayout.plantScale(levels[index], kinds[index],
                models[index].getAsset().getBoundingBox().getHalfExtent());
    }

    /** Reduced ground footprints allow passage beneath foliage; retain scaling and actor clearance. */
    public float[][] navigationObstacles(float[] x, float[] z, float homeX, float homeZ, float clearance) {
        java.util.List<float[]> result = new java.util.ArrayList<>();
        for (int i = 0; i < models.length; i++) {
            if (models[i] == null || (supports != null && supports[i] >= 0)) continue;
            com.google.android.filament.Box bounds = models[i].getAsset().getBoundingBox();
            float[] half = bounds.getHalfExtent(), center = bounds.getCenter();
            float scale = scale(i);
            double yaw = Math.toRadians(itemYaw[i]);
            float cx = x[i] + scale * (float) (center[0] * Math.cos(yaw) + center[2] * Math.sin(yaw));
            float cz = z[i] + scale * (float) (-center[0] * Math.sin(yaw) + center[2] * Math.cos(yaw));
            // Full model bounds include foliage and decorative edges beyond the ground footprint.
            float radius = (float) Math.hypot(half[0], half[2]) * scale * 0.65f + clearance;
            if (Float.isFinite(radius) && radius > 0) result.add(new float[]{cx - homeX, cz - homeZ, radius});
        }
        return result.toArray(new float[0][]);
    }

    private void applyColor(GlbModel model, int kind, int color) {
        // Flower petal assets have a white base without a colored texture, so this tint stays clean.
        // Grass, bushes and trees always use the model's original soft green foliage.
        if (kind == 0 || color == 0) return;
        color = GardenFlowerColor.petalTint(color);
        for (MaterialInstance material : model.getAsset().getInstance().getMaterialInstances()) {
            String name = material.getName().toLowerCase(Locale.ROOT);
            boolean tint = name.contains("petal") || name.contains("flower");
            if (tint && material.getMaterial().hasParameter("baseColorFactor")) {
                material.setParameter("baseColorFactor", Colors.RgbaType.SRGB,
                        ((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f, 1f);
            }
        }
    }

    public void advanceBreeze(float deltaSeconds) {
        if (Float.isFinite(deltaSeconds)) {
            float dt = Math.max(0f, Math.min(deltaSeconds, 0.06f));
            breezeTime += dt;
            taps.update(dt);
        }
    }

    /** Actual rendered transform, including breeze, for matching touch picking. */
    public float[] worldTransform(int index) { return worldTransforms[index]; }

    public void place(int index, float x, float y, float z, float scale) {
        if (models[index] != null) {
            float plantScale = scale(index);
            float amplitude = GardenPlantBreeze.amplitudeDegrees(levels[index], kinds[index], decorations[index]);
            float roll = GardenPlantBreeze.angle(breezeTime, index, amplitude);
            float pitch = GardenPlantBreeze.angle(breezeTime + 1.3, index, amplitude * 0.35f);
            boolean livingPlant = GardenPlantBreeze.isLivingPlant(decorations[index]);
            float touchSway = livingPlant ? taps.swayDegrees(index) : 0f;
            roll += touchSway;
            pitch += touchSway * 0.25f;
            float shake = livingPlant ? 0f : taps.offset(index) * itemScales[index];
            int parent = supports != null && index < supports.length ? supports[index] : -1;
            if (parent >= 0 && parent < itemScales.length) shake += taps.offset(parent) * itemScales[parent];
            placeAtScale(models[index], x + shake, y + (levels[index] == GardenPlantLayout.SEED_LEVEL && decorations[index] == null ? 6f : 0f), z, plantScale * scale, itemYaw[index], pitch, roll, transform);
            System.arraycopy(transform, 0, worldTransforms[index], 0, 16);
            if (lamps[index] != null) lamps[index].place(transform, itemScales[index] * scale, lampBrightness);
        }
    }

    static void placeAtScale(GlbModel model, float x, float y, float z, float scale, float yaw, float[] matrix) {
        placeAtScale(model, x, y, z, scale, yaw, 0f, 0f, matrix);
    }

    private static void placeAtScale(GlbModel model, float x, float y, float z, float scale, float yaw,
                                     float pitch, float roll, float[] matrix) {
        Matrix.setIdentityM(matrix, 0);
        Matrix.translateM(matrix, 0, x, y, z);
        Matrix.rotateM(matrix, 0, roll, 0f, 0f, 1f);
        Matrix.rotateM(matrix, 0, pitch, 1f, 0f, 0f);
        Matrix.rotateM(matrix, 0, yaw, 0f, 1f, 0f);
        Matrix.scaleM(matrix, 0, scale, scale, scale);
        // Exported GLBs already have a ground-centered origin.
        model.setTransform(matrix);
    }

    private byte[] readAsset(String path) {
        try (InputStream input = context.getAssets().open(path);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load garden plant: " + path, failure);
        }
    }

    public void release() {
        if (ctx != null) {
            for (int i = 0; i < models.length; i++) {
                taps.cancel(i);
                if (lamps[i] != null) { lamps[i].release(); lamps[i] = null; }
                if (models[i] != null) ctx.modelLoader.destroy(models[i]);
                models[i] = null;
            }
        }
        if (ctx != null && bloomEnabled) {
            com.google.android.filament.View.BloomOptions bloom = ctx.view.getBloomOptions();
            bloom.enabled = false;
            ctx.view.setBloomOptions(bloom);
        }
        bloomEnabled = false;
        bytes.clear();
        ctx = null;
        context = null;
    }
}
