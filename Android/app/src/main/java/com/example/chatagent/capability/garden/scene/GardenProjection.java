package com.example.chatagent.capability.garden.scene;

import com.example.chatagent.platform.rendering3d.scene.HomeGardenCamera;
import com.example.chatagent.platform.rendering3d.scene.HomeGardenSurface;
import com.example.chatagent.platform.rendering3d.scene.GardenPlantLayout;
import androidx.annotation.Nullable;

/** Perspective presets share spherical ground; the overhead view shows a wider area. */
public final class GardenProjection {
    public static final double DEFAULT_PITCH = 55.0;
    public static final double OVERHEAD_ZOOM_OUT = 1.3;
    public static final double DEFAULT_ZOOM = 0.85;
    public static final double MIN_ZOOM = 0.35, MAX_ZOOM = 2.5;
    public static final double FRONT_ZOOM = HomeGardenCamera.HOME_ZOOM;
    public static final double FRONT_PITCH = HomeGardenCamera.PITCH_DEGREES;
    public static final double MIN_PITCH = 0.0, MAX_PITCH = 80.0;
    private int width = 1, height = 1;
    private double halfHeight = HomeGardenCamera.HALF_HEIGHT, halfWidth = HomeGardenCamera.HALF_WIDTH;
    private double verticalCenterOffset;
    private double framingOffsetY;
    private double yaw, pitch = DEFAULT_PITCH;
    private double zoom = DEFAULT_ZOOM;
    private double panX, panZ;

    public void setView(double yawDegrees, double pitchDegrees) {
        setView(yawDegrees, pitchDegrees, DEFAULT_ZOOM);
    }
    public void setView(double yawDegrees, double pitchDegrees, double zoomFactor) {
        if (!Double.isFinite(yawDegrees) || !Double.isFinite(pitchDegrees)
                || !Double.isFinite(zoomFactor) || zoomFactor <= 0.0) return;
        yaw = ((yawDegrees % 360) + 360) % 360;
        pitch = Math.max(MIN_PITCH, Math.min(MAX_PITCH, pitchDegrees));
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoomFactor));
        resize(width, height);
    }
    public void setPan(double x, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(z)) return;
        panX = x; panZ = z;
    }
    /** Shift the framing by a viewport-height fraction, preserving camera pose and scale. */
    public void setFramingOffsetY(double fraction) {
        if (!Double.isFinite(fraction)) return;
        framingOffsetY = fraction;
        resize(width, height);
    }
    /** Move the camera opposite the dragged ground so the field follows the finger. */
    public float[] panGround(float deltaX, float deltaY) {
        float originX = (float) panX, originZ = (float) panZ + GardenPlantLayout.RABBIT_Z;
        float[] moved = dragGround(originX, originZ, deltaX, deltaY);
        return new float[] {originX - moved[0], originZ - moved[1]};
    }
    public void homeView() { setView(0, FRONT_PITCH, FRONT_ZOOM); }
    public void defaultView() { setView(0, DEFAULT_PITCH); }
    public double yawDegrees() { return yaw; }
    public double pitchDegrees() { return pitch; }
    public float groundHeight(float x, float z) { return HomeGardenSurface.height(x, z); }
    private double sinYaw() { return Math.sin(Math.toRadians(yaw)); }
    private double cosYaw() { return Math.cos(Math.toRadians(yaw)); }
    private double sinPitch() { return Math.sin(Math.toRadians(pitch)); }
    private double cosPitch() { return Math.cos(Math.toRadians(pitch)); }
    // Rotate the entire Home camera pose around the rabbit, keeping it at the same
    // screen position instead of pushing it beneath the warehouse as pitch increases.
    private double pitchDelta() { return Math.toRadians(pitch - HomeGardenCamera.PITCH_DEGREES); }
    private double targetForward() {
        return -HomeGardenCamera.TARGET_HEIGHT * Math.sin(pitchDelta())
                - GardenPlantLayout.RABBIT_Z * Math.cos(pitchDelta());
    }
    public double targetX() { return panX + targetForward() * sinYaw(); }
    public double targetY() {
        return HomeGardenCamera.TARGET_HEIGHT * Math.cos(pitchDelta())
                - GardenPlantLayout.RABBIT_Z * Math.sin(pitchDelta());
    }
    public double targetZ() { return panZ + GardenPlantLayout.RABBIT_Z + targetForward() * cosYaw(); }
    private double distance() { return Math.hypot(HomeGardenCamera.EYE_HEIGHT - HomeGardenCamera.TARGET_HEIGHT, HomeGardenCamera.EYE_Z); }
    public double eyeX() { return targetX() + distance() * sinYaw() * cosPitch(); }
    public double eyeY() { return targetY() + distance() * sinPitch(); }
    public double eyeZ() { return targetZ() + distance() * cosYaw() * cosPitch(); }

    public void resize(int width, int height) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        double aspect = (double) this.width / this.height;
        // Ease into the wider framing while orbiting upward; keep low/front views unchanged.
        double overhead = Math.max(0.0, Math.min(1.0, (pitch - 30.0) / (DEFAULT_PITCH - 30.0)));
        double zoomOut = 1.0 + (OVERHEAD_ZOOM_OUT - 1.0) * overhead;
        halfHeight = Math.max(HomeGardenCamera.HALF_HEIGHT, HomeGardenCamera.HALF_WIDTH / aspect) * zoomOut / zoom;
        halfWidth = halfHeight * aspect;
        // Shift the front framing upward without tilting away from the rabbit's face.
        // Match Home framing and blend back to centered framing when orbiting up.
        double front = Math.max(0.0, Math.min(1.0, (30.0 - pitch) / (30.0 - FRONT_PITCH)));
        front = front * front * (3.0 - 2.0 * front);
        verticalCenterOffset = front * HomeGardenCamera.homeVerticalCenterOffset(halfHeight)
                + framingOffsetY * 2.0 * halfHeight;
    }
    public double halfWidth() { return halfWidth; }
    public double halfHeight() { return halfHeight; }
    public double verticalCenterOffset() { return verticalCenterOffset; }

    /** Move from the original base, preserving where on the object's silhouette it was grabbed.
     * Low angles use a bounded camera-relative depth gain instead of a near-horizontal ground ray.
     * Thus dragging up always moves away from the viewer, including when the finger crosses sky.
     */
    public float[] dragGround(float originX, float originZ, float deltaX, float deltaY) {
        if (pitch >= 30.0) {
            float[] base = project(originX, groundHeight(originX, originZ), originZ);
            float[] ground = ground(base[0] + deltaX, base[1] + deltaY);
            if (ground != null) return ground;
        }
        double right = deltaX * 2.0 * halfWidth / width;
        double forward = deltaY * 2.0 * halfHeight / height / Math.max(0.5, sinPitch());
        return new float[] {
                (float) (originX + right * cosYaw() + forward * sinYaw()),
                (float) (originZ - right * sinYaw() + forward * cosYaw())
        };
    }

    public float[] project(float x, float y, float z) {
        double right = (x - targetX()) * cosYaw() - (z - targetZ()) * sinYaw();
        double up = (y - targetY()) * cosPitch() - ((x - targetX()) * sinYaw() + (z - targetZ()) * cosYaw()) * sinPitch();
        double cameraDepth = distance() - depth(x, y, z);
        if (cameraDepth <= 1.0) return new float[]{Float.NaN, Float.NaN};
        double perspective = HomeGardenCamera.FRAMING_DISTANCE / cameraDepth;
        return new float[] {(float) (width * (0.5 + right * perspective / (2 * halfWidth))),
                (float) (height * (0.5 - (up * perspective - verticalCenterOffset) / (2 * halfHeight)))};
    }
    /** Returns the nearest upper-sphere intersection, or null when pointing at the sky. */
    @Nullable public float[] ground(float screenX, float screenY) {
        double right = (screenX / width - 0.5) * 2 * halfWidth;
        double up = (0.5 - screenY / height) * 2 * halfHeight + verticalCenterOffset;
        double nx = sinYaw() * cosPitch(), ny = sinPitch(), nz = cosYaw() * cosPitch();
        double horizontal = right / HomeGardenCamera.FRAMING_DISTANCE;
        double vertical = up / HomeGardenCamera.FRAMING_DISTANCE;
        double dx = -nx + horizontal * cosYaw() - vertical * sinYaw() * sinPitch();
        double dy = -ny + vertical * cosPitch();
        double dz = -nz - horizontal * sinYaw() - vertical * cosYaw() * sinPitch();
        double ox = eyeX(), oy = eyeY() - HomeGardenSurface.CENTER_Y, oz = eyeZ();
        double a = dx * dx + dy * dy + dz * dz;
        double b = ox * dx + oy * dy + oz * dz;
        double c = ox * ox + oy * oy + oz * oz - (double) HomeGardenSurface.RADIUS * HomeGardenSurface.RADIUS;
        double discriminant = b * b - a * c;
        if (discriminant < 0) return null;
        double travel = (-b - Math.sqrt(discriminant)) / a;
        if (travel < 1 || travel > 10000 || oy + travel * dy < 0) return null;
        return new float[]{(float) (ox + travel * dx), (float) (oz + travel * dz)};
    }

    /** Intersect a tabletop plane with the same perspective ray used for ground picking. */
    @Nullable public float[] pointAtHeight(float screenX, float screenY, float heightY) {
        if (!insideViewport(screenX, screenY) || !Float.isFinite(heightY)) return null;
        double horizontal = (screenX / width - 0.5) * 2 * halfWidth / HomeGardenCamera.FRAMING_DISTANCE;
        double vertical = ((0.5 - screenY / height) * 2 * halfHeight + verticalCenterOffset) / HomeGardenCamera.FRAMING_DISTANCE;
        double dx = -sinYaw() * cosPitch() + horizontal * cosYaw() - vertical * sinYaw() * sinPitch();
        double dy = -sinPitch() + vertical * cosPitch();
        double dz = -cosYaw() * cosPitch() - horizontal * sinYaw() - vertical * cosYaw() * sinPitch();
        if (Math.abs(dy) < 1e-8) return null;
        double travel = (heightY - eyeY()) / dy;
        if (!Double.isFinite(travel) || travel < 1 || travel > 10000) return null;
        return new float[]{(float) (eyeX() + travel * dx), (float) (eyeZ() + travel * dz)};
    }

    /** A screen anchor at a fixed camera depth, independent of orbit, pan and zoom. */
    public float[] pointAtCameraDepth(float screenX, float screenY, double distance) {
        double horizontal = (screenX / width - .5) * 2 * halfWidth * distance / HomeGardenCamera.FRAMING_DISTANCE;
        double vertical = ((.5 - screenY / height) * 2 * halfHeight + verticalCenterOffset)
                * distance / HomeGardenCamera.FRAMING_DISTANCE;
        return new float[]{
                (float) (eyeX() - distance * sinYaw() * cosPitch() + horizontal * cosYaw() - vertical * sinYaw() * sinPitch()),
                (float) (eyeY() - distance * sinPitch() + vertical * cosPitch()),
                (float) (eyeZ() - distance * cosYaw() * cosPitch() - horizontal * sinYaw() - vertical * cosYaw() * sinPitch())};
    }

    public double depth(float x, float y, float z) {
        return ((x - targetX()) * sinYaw() + (z - targetZ()) * cosYaw()) * cosPitch() + (y - targetY()) * sinPitch();
    }
    public boolean insideViewport(float x, float y) { return x >= 0 && y >= 0 && x < width && y < height; }
}
