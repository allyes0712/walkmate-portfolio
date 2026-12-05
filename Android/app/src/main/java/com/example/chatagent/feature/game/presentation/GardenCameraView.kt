package com.example.chatagent.feature.game.presentation

import com.example.chatagent.capability.garden.scene.GardenProjection

/** View state is independent of the saved decorations and currencies. */
data class GardenCameraView(
    val yaw: Float = 0f,
    val pitch: Float = GardenProjection.FRONT_PITCH.toFloat(),
    val homePreset: Boolean = true,
    val zoom: Float = GardenProjection.FRONT_ZOOM.toFloat(),
    val panX: Float = 0f,
    val panZ: Float = 0f
) {
    fun orbit(yawDelta: Float, pitchDelta: Float): GardenCameraView {
        if (!yawDelta.isFinite() || !pitchDelta.isFinite()) return this
        return copy(yaw = ((yaw + yawDelta) % 360f + 360f) % 360f,
            pitch = (pitch + pitchDelta).coerceIn(GardenProjection.MIN_PITCH.toFloat(), GardenProjection.MAX_PITCH.toFloat()))
    }
    fun panBy(deltaX: Float, deltaZ: Float): GardenCameraView {
        if (!deltaX.isFinite() || !deltaZ.isFinite()) return this
        return copy(panX = (panX + deltaX).coerceIn(-2_000f, 2_000f),
            panZ = (panZ + deltaZ).coerceIn(-3_000f, 2_000f))
    }
    fun zoomBy(scale: Float): GardenCameraView {
        if (!scale.isFinite() || scale <= 0f) return this
        return copy(zoom = (zoom * scale).coerceIn(
            GardenProjection.MIN_ZOOM.toFloat(), GardenProjection.MAX_ZOOM.toFloat()))
    }
    fun togglePreset() = if (homePreset) overhead() else home()

    companion object {
        fun home() = GardenCameraView()
        fun overhead() = GardenCameraView(0f, GardenProjection.DEFAULT_PITCH.toFloat(), false,
            GardenProjection.DEFAULT_ZOOM.toFloat())
    }
}
