package com.example.colorfind

import kotlin.math.abs

data class ColorFamilyConfig(
    val maxHueDistance: Float = 18f,
    val minSaturation: Float = 0.25f,
    val minValue: Float = 0.12f,
    val minCoveragePercent: Int = 5,
    val sampleMaxDimension: Int = 150,
    val decodeMaxDimension: Int = 600
) {
    init {
        require(maxHueDistance in 0f..180f)
        require(minSaturation in 0f..1f && minValue in 0f..1f)
        require(minCoveragePercent in 1..100)
        require(sampleMaxDimension > 0 && decodeMaxDimension > 0)
    }
}

/** Saturation and brightness may vary; grayscale and near-black pixels are excluded. */
class ColorFamilyMatcher(val config: ColorFamilyConfig = ColorFamilyConfig()) {
    fun matches(targetHue: Float, hue: Float, saturation: Float, value: Float): Boolean {
        if (saturation < config.minSaturation || value < config.minValue) return false
        val distance = abs(hue - targetHue)
        return minOf(distance, 360f - distance) <= config.maxHueDistance
    }
}
