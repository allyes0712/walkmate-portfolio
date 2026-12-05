package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.opengl.Matrix;
import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModel;
import com.example.chatagent.platform.rendering3d.engine.ProceduralGlbFactory;
import com.example.chatagent.platform.rendering3d.engine.Scene3D;
import com.google.android.filament.Renderer;

/** Home garden green ground rendered underneath the transparent route map. */
public final class RouteGroundScene implements Scene3D {
    private static final String TAG = "RouteGroundScene";
    private static final float GROUND_RED = 0.195f;
    private static final float GROUND_GREEN = 0.478f;
    private static final float GROUND_BLUE = 0.168f;

    private FilamentContext ctx;
    private GlbModel groundModel;
    private SceneCameraController cameraController;

    private float pendingZoom = 16.0f;
    private float pendingBearing = 0f;
    private float pendingTilt = 40f;

    @Override
    public void setup(Context context, FilamentContext ctx) {
        this.ctx = ctx;
        cameraController = new SceneCameraController(ctx);
        new SceneLighting(ctx).setup();

        Renderer.ClearOptions clearOptions = ctx.renderer.getClearOptions();
        clearOptions.clear = true;
        clearOptions.clearColor = new float[]{GROUND_RED, GROUND_GREEN, GROUND_BLUE, 1f};
        ctx.renderer.setClearOptions(clearOptions);

        try {
            byte[] groundBytes = ProceduralGlbFactory.createSphereGlb(
                    1f, 64, 96, GROUND_RED, GROUND_GREEN, GROUND_BLUE, 0.68f, 0f
            );
            groundModel = ctx.modelLoader.loadFromBytes(groundBytes);
        } catch (Exception exception) {
            Log.e(TAG, "Unable to create route ground", exception);
        }

        cameraController.setup();
        cameraController.setMapCamera(
                true,
                pendingZoom,
                pendingBearing,
                pendingTilt
        );
        updateGroundTransform();
    }

    public void setMapCamera(float zoom, float bearing, float tilt) {
        pendingZoom = zoom;
        pendingBearing = bearing;
        pendingTilt = tilt;
        if (cameraController != null) {
            cameraController.setMapCamera(true, zoom, bearing, tilt);
        }
    }

    @Override
    public void onResize(int width, int height) {
        if (cameraController != null) {
            cameraController.onResize(width, height);
        }
    }

    @Override
    public void update(float deltaSeconds) {
        updateGroundTransform();
    }

    private void updateGroundTransform() {
        if (groundModel == null) {
            return;
        }
        float[] transform = new float[16];
        Matrix.setIdentityM(transform, 0);
        Matrix.translateM(transform, 0, 0f, -800f, 0f);
        Matrix.scaleM(transform, 0, 12000f, 800f, 12000f);
        groundModel.setTransform(transform);
    }

    @Override
    public void release() {
        if (ctx != null && groundModel != null) {
            ctx.modelLoader.destroy(groundModel);
        }
        groundModel = null;
        cameraController = null;
        ctx = null;
    }
}
