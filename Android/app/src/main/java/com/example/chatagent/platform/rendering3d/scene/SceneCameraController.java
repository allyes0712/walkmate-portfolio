package com.example.chatagent.platform.rendering3d.scene;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.physics.Vector3;
import com.google.android.filament.Camera;

/**
 * Owns the scene camera and viewport state.
 */
public class SceneCameraController {

    public static final float FOV_DEGREES = 45f;
    private static final float TAN_HALF_FOV = 0.41421356f;
    // Match the route view's initial zoom so its initial actor size is the
    // same as the territory view's fixed-camera actor size.
    private static final float REFERENCE_MAP_ZOOM = 16.0f;
    private static final float BASE_CAMERA_DISTANCE = 979.49f;

    private final FilamentContext ctx;

    private int screenWidth = 1080;
    private int screenHeight = 900;

    private final Vector3 cameraPos = new Vector3(0f, 630f, 750f);
    private final Vector3 cameraTarget = new Vector3(0f, 0f, 0f);

    private boolean mapCameraSynchronized = false;
    private boolean eyeLevelCamera = false;
    private float groundScreenFraction = 0.78f;
    private float mapZoom = REFERENCE_MAP_ZOOM;
    private float mapBearing = 0f;
    private float mapTilt = 40f;

    public SceneCameraController(FilamentContext ctx) {
        this.ctx = ctx;
    }

    public void setup() {
        applyCamera();
    }

    public void onResize(int width, int height) {
        this.screenWidth = width;
        this.screenHeight = height;
        applyCamera();
    }

    public void setMapCamera(
            boolean enabled,
            float zoom,
            float bearing,
            float tilt
    ) {
        if (!Float.isFinite(zoom)
                || !Float.isFinite(bearing)
                || !Float.isFinite(tilt)) {
            return;
        }

        boolean changed = eyeLevelCamera || mapCameraSynchronized != enabled
                || Math.abs(mapZoom - zoom) > 0.0001f
                || Math.abs(mapBearing - bearing) > 0.01f
                || Math.abs(mapTilt - tilt) > 0.01f;

        eyeLevelCamera = false;
        mapCameraSynchronized = enabled;
        mapZoom = zoom;
        mapBearing = bearing;
        mapTilt = tilt;

        if (changed) {
            applyCamera();
        }
    }

    /** Looks horizontally at the actor while keeping its ground point at a chosen screen height. */
    public void setEyeLevelCamera(float groundScreenFraction) {
        if (!Float.isFinite(groundScreenFraction)) return;
        float clamped = Math.max(0.55f, Math.min(0.9f, groundScreenFraction));
        if (eyeLevelCamera && Math.abs(this.groundScreenFraction - clamped) < 0.0001f) return;
        this.groundScreenFraction = clamped;
        eyeLevelCamera = true;
        applyCamera();
    }

    private void applyCamera() {
        if (ctx == null || ctx.camera == null) {
            return;
        }

        float aspect = (float) screenWidth / Math.max(screenHeight, 1);
        float zoom = Math.max(1.0f, 1.15f / aspect);

        if (eyeLevelCamera) {
            float distance = BASE_CAMERA_DISTANCE * zoom;
            float eyeHeight = distance * TAN_HALF_FOV * (2f * groundScreenFraction - 1f);
            cameraPos.set(0f, eyeHeight, distance);
            cameraTarget.set(0f, eyeHeight, 0f);
        } else if (mapCameraSynchronized) {
            cameraTarget.set(0f, 0f, 0f);
            // One MapLibre zoom level doubles/halves the apparent size. Moving
            // Filament's perspective camera by the inverse ratio gives 3D
            // actors and plants the same continuous pinch-zoom response.
            float zoomDistance = (float) Math.pow(
                    2.0,
                    REFERENCE_MAP_ZOOM - mapZoom
            );
            zoomDistance = Math.max(0.35f, Math.min(4.0f, zoomDistance));

            float distance = BASE_CAMERA_DISTANCE * zoom * zoomDistance;
            float clampedTilt = Math.max(0.5f, Math.min(60f, mapTilt));
            double tiltRadians = Math.toRadians(clampedTilt);
            double bearingRadians = Math.toRadians(mapBearing);
            float horizontalDistance = (float) (distance * Math.sin(tiltRadians));
            float height = (float) (distance * Math.cos(tiltRadians));

            // MapLibre bearing increases clockwise. Filament's world camera
            // orbit uses the opposite X-axis sign, so mirror the sine term.
            // With matching conventions, a map point reverse-projected onto
            // the ground keeps the same world position while the map rotates.
            cameraPos.set(
                    (float) (-horizontalDistance * Math.sin(bearingRadians)),
                    height,
                    (float) (horizontalDistance * Math.cos(bearingRadians))
            );
        } else {
            // Legacy free-standing scene camera used outside the route-only view.
            cameraTarget.set(0f, 0f, 0f);
            cameraPos.set(0f, 630f * zoom, 750f * zoom);
        }

        Camera camera = ctx.camera;
        camera.lookAt(
                cameraPos.x, cameraPos.y, cameraPos.z,
                cameraTarget.x, cameraTarget.y, cameraTarget.z,
                0.0, 1.0, 0.0
        );
    }

    public int getScreenWidth() {
        return screenWidth;
    }

    public int getScreenHeight() {
        return screenHeight;
    }

    public float getAspect() {
        return (float) screenWidth / Math.max(screenHeight, 1);
    }

    public Vector3 getCameraPos() {
        return cameraPos;
    }

    public Vector3 getCameraTarget() {
        return cameraTarget;
    }
}
