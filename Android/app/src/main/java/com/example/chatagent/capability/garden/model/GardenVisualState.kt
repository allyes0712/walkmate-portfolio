package com.example.chatagent.capability.garden.model

import com.example.chatagent.platform.rendering3d.scene.HomeGardenCamera

/** A snapshot of visible objects, independent of game rules, currencies and storage. */
data class GardenVisualState(
    val objects: List<GardenObjectVisual>,
    val signpostX: Float,
    val signpostZ: Float,
    val signpostScale: Float,
)

data class GardenObjectVisual(
    val x: Float,
    val z: Float,
    val level: Int,
    val kind: Int,
    val color: Int,
    val decorationPath: String?,
    val scale: Float,
    val yawDegrees: Float,
    val support: Int,
    val supportHeight: Float,
    val tableHeight: Float,
    val tableRadius: Float,
)

/** The default front camera is fixed unless the owning screen supplies another pose. */
data class GardenCamera(
    val yaw: Double = 0.0,
    val pitch: Double = HomeGardenCamera.PITCH_DEGREES,
    val zoom: Double = HomeGardenCamera.HOME_ZOOM.toDouble(),
    val panX: Float = 0f,
    val panZ: Float = 0f,
    /** Fraction of viewport height; positive values move the scene down without rotating it. */
    val framingOffsetY: Double = 0.0,
)
