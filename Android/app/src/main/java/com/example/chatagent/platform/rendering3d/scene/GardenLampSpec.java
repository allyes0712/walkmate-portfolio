package com.example.chatagent.platform.rendering3d.scene;

/** Only the glass/bulb glows; wood, stems and shades keep their original materials. */
public enum GardenLampSpec {
    LANTERN("models/items/GardenLantern.glb", "Garden_Garden_Lantern_Glass_Yellow",
            0f, .107841f, 0f, 175f, 18000000f, 1f, .58f, .20f),
    FLOWER("models/items/FlowerLamp.glb", "Garden_Yellow",
            -.203046f, .706202f, 0f, 230f, 40000000f, 1f, .73f, .38f),
    STREET("models/items/WoodlandStreetLamp.glb", "WoodlandLights_HoneyGlow",
            .305865f, 1.148229f, 0f, 230f, 40000000f, 1f, .56f, .13f),
    CAMPFIRE("models/items/WoodlandCampfire.glb", "Campfire_Gold",
            0f, .20f, 0f, 175f, 18000000f, 1f, .53f, .045f);

    public final String path, materialName;
    public final float x, y, z, range, candela, red, green, blue;
    GardenLampSpec(String path, String materialName, float x, float y, float z,
                   float range, float candela, float red, float green, float blue) {
        this.path = path; this.materialName = materialName;
        this.x = x; this.y = y; this.z = z; this.range = range; this.candela = candela;
        this.red = red; this.green = green; this.blue = blue;
    }
    /** Only the campfire's fire geometry disappears during daylight. */
    public String[] dayHiddenNodes() {
        if (this != CAMPFIRE) return new String[0];
        String[] parts = new String[15];
        String[] flames = {"FlameCore", "FlameGold", "FlameLeft", "FlameRight", "FlameTall"};
        for (int i = 0; i < flames.length; i++) parts[i] = "WoodlandCampfire_" + flames[i] + "__export";
        for (int i = 0; i < 3; i++) parts[5 + i] = "WoodlandCampfire_Spark" + i + "__export";
        for (int i = 0; i < 7; i++) parts[8 + i] = "WoodlandCampfire_Ember" + i + "__export";
        return parts;
    }

    public static GardenLampSpec forPath(String path) {
        for (GardenLampSpec spec : values()) if (spec.path.equals(path)) return spec;
        return null;
    }
    public static float brightness(float phaseHour) {
        if (!Float.isFinite(phaseHour)) return 0f;
        float value = phaseHour < 6f || phaseHour >= 19f ? 1f
                : phaseHour < 7f ? 7f - phaseHour
                : phaseHour < 17f ? 0f : (phaseHour - 17f) / 2f;
        return value * value * (3f - 2f * value);
    }
}
