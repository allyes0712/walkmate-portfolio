package com.example.chatagent.platform.rendering3d.engine.physics;

public class Raycaster {

    public static Ray unproject(
            float screenX,
            float screenY,
            float screenWidth,
            float screenHeight,
            Vector3 cameraPos,
            Vector3 cameraTarget,
            float fovDegrees
    ) {
        float aspect = screenWidth / Math.max(screenHeight, 1f);
        float ndcX = (2f * screenX / screenWidth) - 1f;
        float ndcY = 1f - (2f * screenY / screenHeight);

        Vector3 forward = new Vector3(
                cameraTarget.x - cameraPos.x,
                cameraTarget.y - cameraPos.y,
                cameraTarget.z - cameraPos.z
        ).normalize();

        Vector3 worldUp = new Vector3(0f, 1f, 0f);
        Vector3 right = forward.cross(worldUp).normalize();
        Vector3 up = right.cross(forward).normalize();

        float halfFovTan = (float) Math.tan(Math.toRadians(fovDegrees / 2f));
        float viewX = ndcX * aspect * halfFovTan;
        float viewY = ndcY * halfFovTan;

        Vector3 rayDir = new Vector3(
                forward.x + right.x * viewX + up.x * viewY,
                forward.y + right.y * viewX + up.y * viewY,
                forward.z + right.z * viewX + up.z * viewY
        ).normalize();

        return new Ray(cameraPos.copy(), rayDir);
    }

    public static Float intersectAABB(
            Ray ray,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ
    ) {
        float tmin = (minX - ray.origin.x) / (Math.abs(ray.direction.x) < 1e-6f ? 1e-6f : ray.direction.x);
        float tmax = (maxX - ray.origin.x) / (Math.abs(ray.direction.x) < 1e-6f ? 1e-6f : ray.direction.x);

        if (tmin > tmax) {
            float temp = tmin;
            tmin = tmax;
            tmax = temp;
        }

        float tymin = (minY - ray.origin.y) / (Math.abs(ray.direction.y) < 1e-6f ? 1e-6f : ray.direction.y);
        float tymax = (maxY - ray.origin.y) / (Math.abs(ray.direction.y) < 1e-6f ? 1e-6f : ray.direction.y);

        if (tymin > tymax) {
            float temp = tymin;
            tymin = tymax;
            tymax = temp;
        }

        if ((tmin > tymax) || (tymin > tmax)) {
            return null;
        }

        if (tymin > tmin) {
            tmin = tymin;
        }

        if (tymax < tmax) {
            tmax = tymax;
        }

        float tzmin = (minZ - ray.origin.z) / (Math.abs(ray.direction.z) < 1e-6f ? 1e-6f : ray.direction.z);
        float tzmax = (maxZ - ray.origin.z) / (Math.abs(ray.direction.z) < 1e-6f ? 1e-6f : ray.direction.z);

        if (tzmin > tzmax) {
            float temp = tzmin;
            tzmin = tzmax;
            tzmax = temp;
        }

        if ((tmin > tzmax) || (tzmin > tmax)) {
            return null;
        }

        if (tzmin > tmin) {
            tmin = tzmin;
        }

        if (tzmax < tmax) {
            tmax = tzmax;
        }

        if (tmin < 0 && tmax < 0) {
            return null;
        }

        return tmin >= 0 ? tmin : tmax;
    }

    public static Float intersectSphere(Ray ray, Vector3 center, float radius) {
        Vector3 oc = new Vector3(
                ray.origin.x - center.x,
                ray.origin.y - center.y,
                ray.origin.z - center.z
        );
        float b = 2.0f * oc.dot(ray.direction);
        float c = oc.dot(oc) - radius * radius;
        float discriminant = b * b - 4 * c;

        if (discriminant < 0) {
            return null;
        }

        float sqrtD = (float) Math.sqrt(discriminant);
        float t1 = (-b - sqrtD) / 2.0f;
        float t2 = (-b + sqrtD) / 2.0f;

        if (t1 >= 0) return t1;
        if (t2 >= 0) return t2;
        return null;
    }
}
