package com.example.chatagent.platform.rendering3d.scene;

/** Shared fixed landmark geometry; independent of inventory and camera settings. */
public final class GardenSignpostLayout {
    public static final String ID = "ArrowSignpost";
    public static final String ASSET_PATH = "models/items/ArrowSignpost.glb";
    // Foreground placement beside the character; Home anchors its arrows above the chat input.
    public static final float X = 110f;
    public static final float Z = 300f;
    public static final int DEFAULT_SCALE_PERCENT = 60;
    public static final float HEIGHT = 123.271591f;
    public static final float RADIUS = 43.977999f;
    private GardenSignpostLayout() {}
}
