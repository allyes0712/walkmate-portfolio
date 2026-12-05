package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.graphics.Typeface;
import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;

/** Each scene owns one permanent signpost, outside the editable field slots. */
public final class GardenFixedSignpost {
    private final GardenSignpostTextures textures = new GardenSignpostTextures();
    private final float[] transform = new float[16];
    private FilamentContext ctx;
    private GlbModel model;
    private float x = GardenSignpostLayout.X, z = GardenSignpostLayout.Z, scale, sizeMultiplier = GardenSignpostLayout.DEFAULT_SCALE_PERCENT / 100f;
    private boolean positionDirty = true;

    public float scale() { return scale * sizeMultiplier; }
    public void setScale(float value) {
        if (!Float.isFinite(value) || value < 0.5f || value > 1.5f) return;
        if (sizeMultiplier != value) { sizeMultiplier = value; positionDirty = true; }
    }
    public void setPosition(float x, float z) {
        if (this.x != x || this.z != z) { this.x = x; this.z = z; positionDirty = true; }
    }

    public GlbModel model() { return model; }
    public void setTypeface(Typeface typeface) { textures.setTypeface(typeface); }

    public void setup(Context context, FilamentContext ctx) {
        this.ctx = ctx;
        model = ctx.modelLoader.load(context, GardenSignpostLayout.ASSET_PATH);
        scale = GardenModelScale.WORLD_UNITS_PER_METER;
        positionDirty = true;
        sync();
    }

    public void sync() {
        if (model != null && positionDirty) {
            GardenPlantRenderer.placeAtScale(model, x, HomeGardenSurface.height(x, z), z, scale(), 0f, transform);
            positionDirty = false;
        }
        if (ctx != null && model != null && textures.needsUpdate()) textures.apply(ctx.engine, model);
    }

    public void release() {
        if (ctx == null) return;
        ctx.modelLoader.destroy(model);
        textures.release(ctx.engine);
        model = null;
        ctx = null;
    }
}
