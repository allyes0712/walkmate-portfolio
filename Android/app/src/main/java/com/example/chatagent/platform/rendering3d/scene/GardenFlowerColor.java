package com.example.chatagent.platform.rendering3d.scene;

/** Display-only petal tint; saved colors remain stable for matching and merging plants. */
public final class GardenFlowerColor {
    private GardenFlowerColor() {}

    public static int petalTint(int color) {
        if (color == 0) return 0;
        int red = (color >>> 16) & 255;
        int green = (color >>> 8) & 255;
        int blue = color & 255;
        // Keep coral and other red/pink hues vivid; yellow and purple still become pastel.
        if (red >= green + 30 && red >= blue + 30 && Math.abs(green - blue) < 50) return color;
        return (color & 0xFF000000) | (pastel(red) << 16) | (pastel(green) << 8) | pastel(blue);
    }

    private static int pastel(int channel) { return Math.round(channel * .65f + 255f * .35f); }
}
