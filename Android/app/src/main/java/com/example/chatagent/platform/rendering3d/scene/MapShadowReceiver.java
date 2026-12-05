package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.opengl.Matrix;
import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.ProceduralGlbFactory;
import com.google.android.filament.Material;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.RenderableManager;

import java.io.InputStream;
import java.nio.ByteBuffer;

/** Invisible ground that composites directional cast shadows over the map. */
final class MapShadowReceiver {
    private static final String TAG = "MapShadowReceiver";
    private static final String MATERIAL_PATH = "materials/invisible_shadow_receiver.filamat";
    private static final float RECEIVER_RADIUS = 14_000f;
    private final float shadowOpacity;

    MapShadowReceiver(float shadowOpacity) {
        this.shadowOpacity = shadowOpacity;
    }

    private FilamentContext ctx;
    private GlbModel receiverModel;
    private Material receiverMaterial;
    private MaterialInstance receiverMaterialInstance;

    void setup(Context context, FilamentContext ctx) {
        this.ctx = ctx;
        try {
            byte[] planeBytes = ProceduralGlbFactory.createShadowPlaneGlb(
                    1f,
                    1f,
                    1,
                    48,
                    0f
            );
            receiverModel = ctx.modelLoader.loadFromBytes(planeBytes);

            byte[] materialBytes;
            try (InputStream input = context.getAssets().open(MATERIAL_PATH)) {
                materialBytes = new byte[input.available()];
                int totalRead = 0;
                while (totalRead < materialBytes.length) {
                    int read = input.read(materialBytes, totalRead, materialBytes.length - totalRead);
                    if (read < 0) break;
                    totalRead += read;
                }
                if (totalRead != materialBytes.length) {
                    throw new IllegalStateException("Incomplete shadow material read");
                }
            }

            ByteBuffer payload = ByteBuffer.allocateDirect(materialBytes.length);
            payload.put(materialBytes).flip();
            receiverMaterial = new Material.Builder()
                    .payload(payload, payload.remaining())
                    .build(ctx.engine);
            receiverMaterialInstance = receiverMaterial.createInstance();
            receiverMaterialInstance.setParameter("shadowOpacity", shadowOpacity);

            RenderableManager renderableManager = ctx.engine.getRenderableManager();
            for (int entity : receiverModel.getAsset().getEntities()) {
                if (!renderableManager.hasComponent(entity)) continue;
                int instance = renderableManager.getInstance(entity);
                int primitiveCount = renderableManager.getPrimitiveCount(instance);
                for (int primitive = 0; primitive < primitiveCount; primitive++) {
                    renderableManager.setMaterialInstanceAt(
                            instance,
                            primitive,
                            receiverMaterialInstance
                    );
                }
                renderableManager.setCastShadows(instance, false);
                renderableManager.setReceiveShadows(instance, true);
            }

            float[] transform = new float[16];
            Matrix.setIdentityM(transform, 0);
            Matrix.translateM(transform, 0, 0f, -0.5f, 0f);
            Matrix.scaleM(transform, 0, RECEIVER_RADIUS, 1f, RECEIVER_RADIUS);
            receiverModel.setTransform(transform);
        } catch (Exception exception) {
            Log.e(TAG, "Unable to create the cast-shadow receiver", exception);
            release();
        }
    }

    void release() {
        if (ctx == null) return;
        if (receiverModel != null) {
            ctx.modelLoader.destroy(receiverModel);
            receiverModel = null;
        }
        if (receiverMaterialInstance != null) {
            ctx.engine.destroyMaterialInstance(receiverMaterialInstance);
            receiverMaterialInstance = null;
        }
        if (receiverMaterial != null) {
            ctx.engine.destroyMaterial(receiverMaterial);
            receiverMaterial = null;
        }
        ctx = null;
    }
}
