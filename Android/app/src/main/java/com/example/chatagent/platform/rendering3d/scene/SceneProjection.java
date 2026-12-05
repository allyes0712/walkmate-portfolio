package com.example.chatagent.platform.rendering3d.scene;

import android.graphics.PointF;

import com.example.chatagent.platform.rendering3d.engine.physics.Ray;
import com.example.chatagent.platform.rendering3d.engine.physics.Raycaster;
import com.example.chatagent.platform.rendering3d.engine.physics.Vector3;

/**
 * Converts between screen coordinates and the simple scene world.
 */
public class SceneProjection {

    private static final float TAN_HALF_FOV = 0.41421356f; // tan(22.5 deg)

    private final SceneCameraController camera;

    public SceneProjection(SceneCameraController camera) {
        this.camera = camera;
    }

    public Ray screenToRay(float screenX, float screenY) {
        return Raycaster.unproject(
                screenX,
                screenY,
                camera.getScreenWidth(),
                camera.getScreenHeight(),
                camera.getCameraPos(),
                camera.getCameraTarget(),
                SceneCameraController.FOV_DEGREES
        );
    }

    /**
     * Intersects the screen ray with a horizontal plane.
     */
    public Vector3 screenToPlane(float screenX, float screenY, float planeY) {
        Ray ray = screenToRay(screenX, screenY);

        if (Math.abs(ray.direction.y) <= 1e-4f) {
            return null;
        }

        float t = (planeY - ray.origin.y) / ray.direction.y;
        if (t <= 0f) {
            return null;
        }

        return ray.getPoint(t);
    }

    public Vector3 getCameraPosition() {
        return camera.getCameraPos();
    }

    public PointF worldToScreen(float worldX, float worldY, float worldZ) {
        int screenWidth = camera.getScreenWidth();
        int screenHeight = camera.getScreenHeight();

        if (screenWidth <= 0 || screenHeight <= 0) {
            return null;
        }

        Vector3 cameraPosition = camera.getCameraPos();
        Vector3 target = camera.getCameraTarget();
        Vector3 forward = new Vector3(
                target.x - cameraPosition.x,
                target.y - cameraPosition.y,
                target.z - cameraPosition.z
        ).normalize();
        Vector3 right = forward.cross(new Vector3(0f, 1f, 0f)).normalize();
        Vector3 up = right.cross(forward).normalize();

        if (forward.lengthSquared() <= 1e-5f
                || right.lengthSquared() <= 1e-5f
                || up.lengthSquared() <= 1e-5f) {
            return null;
        }

        Vector3 relative = new Vector3(
                worldX - cameraPosition.x,
                worldY - cameraPosition.y,
                worldZ - cameraPosition.z
        );
        float depth = relative.dot(forward);
        if (depth <= 0.1f) {
            return null;
        }

        float camX = relative.dot(right);
        float camY = relative.dot(up);

        float rcx = camX / depth;
        float rcy = camY / depth;

        float aspect = camera.getAspect();

        float ndcX = rcx / (TAN_HALF_FOV * aspect);
        float ndcY = rcy / TAN_HALF_FOV;

        float sx = (ndcX + 1.0f) * 0.5f * screenWidth;
        float sy = (1.0f - ndcY) * 0.5f * screenHeight;

        return new PointF(sx, sy);
    }
}
