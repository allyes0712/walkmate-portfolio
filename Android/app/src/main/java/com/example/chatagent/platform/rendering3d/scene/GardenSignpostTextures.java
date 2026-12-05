package com.example.chatagent.platform.rendering3d.scene;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.google.android.filament.Engine;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.Texture;
import com.google.android.filament.TextureSampler;
import com.google.android.filament.android.TextureHelper;

/** Scene-owned text atlases matching ArrowSignpost.glb's front/back UVs. */
public final class GardenSignpostTextures {
    private final Texture[] textures = new Texture[2];
    private final TextureSampler sampler = new TextureSampler(TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
            TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.CLAMP_TO_EDGE);
    private Typeface typeface = Typeface.DEFAULT;
    private boolean dirty = true;

    public void setTypeface(Typeface next) {
        if (!typeface.equals(next)) {
            typeface = next;
            dirty = true;
        }
    }

    public void apply(Engine engine, GlbModel model) {
        if (dirty) {
            for (int i = 0; i < textures.length; i++) {
                if (textures[i] == null) textures[i] = new Texture.Builder()
                        .width(2048).height(512).levels(12).sampler(Texture.Sampler.SAMPLER_2D)
                        .usage(Texture.Usage.DEFAULT | Texture.Usage.GEN_MIPMAPPABLE)
                        .format(Texture.InternalFormat.SRGB8_A8).build(engine);
                Bitmap bitmap = createAtlas(typeface, i == 0);
                TextureHelper.setBitmap(engine, textures[i], 0, bitmap,
                        new Handler(Looper.getMainLooper()), bitmap::recycle);
                textures[i].generateMipmaps(engine);
            }
            dirty = false;
        }
        for (MaterialInstance material : model.getAsset().getInstance().getMaterialInstances()) {
            String name = material.getName();
            int index = "Garden_Arrow_Signpost_Arrow_Right_Teal".equals(name) ? 0
                    : "Garden_Arrow_Signpost_Arrow_Left_Terracotta".equals(name) ? 1 : -1;
            if (index >= 0 && material.getMaterial().hasParameter("baseColorMap"))
                material.setParameter("baseColorMap", textures[index], sampler);
        }
    }

    public boolean needsUpdate() { return dirty; }

    public static Bitmap createAtlas(Typeface typeface, boolean upper) {
        Bitmap bitmap = Bitmap.createBitmap(2048, 512, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        paint.setTypeface(typeface);
        paint.setColor(Color.rgb(24, 26, 20));
        String label = upper ? "산책가기" : "게임하기";
        float minX = upper ? -.3023254871f : -.3499841690f;
        float width = .6523094177f;
        Rect bounds = new Rect();
        // Fit the font's actual ink bounds, keeping clear of the arrow edge and central peg.
        for (int size = 170; size >= 16; size--) {
            paint.setTextSize(size);
            paint.getTextBounds(label, 0, label.length(), bounds);
            boolean fits = bounds.width() <= .39f / width * 1024 && bounds.height() <= .082f / .27576548f * 512;
            for (int i = 0; i < label.length() && fits; i++) {
                paint.getTextBounds(label, i, i + 1, bounds);
                fits = bounds.width() <= .08f / width * 1024;
            }
            if (fits) break;
        }
        paint.getTextBounds(label, 0, label.length(), bounds);
        float baseline = 256f - (bounds.top + bounds.bottom) / 2f;
        float[] offsets = {-.17f, -.085f, .085f, .17f};
        for (int side = 0; side < 2; side++) {
            float centerU = (.012f - minX) / width;
            if (side == 1) centerU = 1f - centerU;
            for (int i = 0; i < label.length(); i++) {
                paint.getTextBounds(label, i, i + 1, bounds);
                float center = (side + centerU) * 1024 + offsets[i] / width * 1024;
                canvas.drawText(label, i, i + 1, center - (bounds.left + bounds.right) / 2f, baseline, paint);
            }
        }
        return bitmap;
    }

    public void release(Engine engine) {
        for (int i = 0; i < textures.length; i++) {
            if (textures[i] != null) engine.destroyTexture(textures[i]);
            textures[i] = null;
        }
        dirty = true;
    }
}
