package com.example.chatagent.capability.garden.scene;

/** The upper teal arrow points right; the lower terracotta arrow points left. */
public enum GardenSignpostAction {
    WALK("ArrowSignpost_ArrowRight__export"), GAME("ArrowSignpost_ArrowLeft__export");

    public final String nodeName;
    GardenSignpostAction(String nodeName) { this.nodeName = nodeName; }
}
