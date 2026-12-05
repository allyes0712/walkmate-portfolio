package com.example.chatagent.platform.rendering3d.scene;

/** The same planted garden is viewed from Home and edited from Game. +Z faces the rabbit. */
public final class GardenPlantLayout {
    public static final int SIDE = 6;
    public static final int COUNT = SIDE * SIDE + 4;
    public static final int SEED_LEVEL = -1;
    public static final float PLOT_HALF_SIZE = 38f;
    public static final float SPACING = 92f;
    // Expand toward the back so the front row keeps its distance from the rabbit.
    public static final float CENTER_Z = 102f - (SIDE - 1) * SPACING / 2f;
    public static final float RABBIT_Z = 205f;
    private static final String[] PATHS = {"", "sprout_001", "sprout_001", "bush", "bush", "tree_round", "tree_round"};

    private GardenPlantLayout() {}
    public static String modelPath(int level) { return "models/nature/" + PATHS[level] + ".glb"; }
    public static String modelPath(int level, int kind) {
        if (level == SEED_LEVEL) return "procedural:seed";
        return kind == 0 || level <= 2 ? modelPath(level)
                : "models/nature/" + (kind == 1 ? "daisy" : "tulip") + ".glb";
    }
    public static float plantScale(int level, float[] halfExtent) {
        return plantScale(level, 0, halfExtent);
    }
    public static float plantScale(int level, int kind, float[] halfExtent) {
        if (level == SEED_LEVEL) {
            return 12f / Math.max(0.001f, Math.max(halfExtent[0], Math.max(halfExtent[1], halfExtent[2])) * 2f);
        }
        return GardenModelScale.WORLD_UNITS_PER_METER;
    }

    public static float x(int index) {
        return index < SIDE * SIDE ? (index % SIDE - (SIDE - 1) / 2f) * SPACING
                : ((index - SIDE * SIDE) % 2 == 0 ? -1.5f : 1.5f) * SPACING;
    }
    public static float z(int index) {
        return index < SIDE * SIDE ? (index / SIDE - (SIDE - 1) / 2f) * SPACING + CENTER_Z
                : 102f + (1 + (index - SIDE * SIDE) / 2) * SPACING;
    }
}
