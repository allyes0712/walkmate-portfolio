package com.example.chatagent.platform.rendering3d.scene;

/** Gentle root-pivot motion for living flowers and trees, independent of saved placement. */
public final class GardenPlantBreeze {
    private GardenPlantBreeze() {}

    public static boolean isLivingPlant(String decoration) {
        if (decoration == null) return true;
        switch (decoration) {
            case "models/items/CloverPatch.glb":
            case "models/items/Fern.glb":
            case "models/items/Lavender.glb":
            case "models/items/MushroomCluster.glb":
            case "models/items/SucculentPot.glb":
            case "models/items/Sunflower.glb": return true;
            default: return false;
        }
    }

    public static float amplitudeDegrees(int level, int kind, String decoration) {
        if (decoration != null) {
            return decoration.equals("models/items/Sunflower.glb") || decoration.equals("models/items/Lavender.glb")
                    ? 3.3f : 0f;
        }
        if (kind == 0 && level >= 5) return 1.2f;
        return kind != 0 && level >= 3 ? 3.3f : 0f;
    }

    public static float angle(double seconds, int slot, float amplitude) {
        // A shared slow breeze with a small per-plant offset avoids synchronized rocking.
        double phase = slot * 0.73;
        return amplitude * (float) (0.72 * Math.sin(seconds * 1.15 + phase)
                + 0.28 * Math.sin(seconds * 0.47 + phase * 1.7));
    }
}
