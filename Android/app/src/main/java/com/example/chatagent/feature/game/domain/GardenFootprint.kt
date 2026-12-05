package com.example.chatagent.feature.game.domain

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Ground occupancy; item rotations are quarter turns, so boxes stay axis-aligned. */
sealed interface GardenFootprint {
    val halfWidth: Float
    val halfDepth: Float

    data class Circle(val radius: Float) : GardenFootprint {
        override val halfWidth get() = radius
        override val halfDepth get() = radius
    }

    data class Box(override val halfWidth: Float, override val halfDepth: Float) : GardenFootprint

    fun overlaps(position: FieldPosition, other: GardenFootprint, otherPosition: FieldPosition,
        gap: Float = GardenPlacement.GAP): Boolean {
        val dx = abs(position.x - otherPosition.x)
        val dz = abs(position.z - otherPosition.z)
        return when {
            this is Circle && other is Circle -> hypot(dx, dz) < radius + other.radius + gap
            this is Box && other is Box -> dx < halfWidth + other.halfWidth + gap && dz < halfDepth + other.halfDepth + gap
            else -> {
                val circle = (this as? Circle) ?: other as Circle
                val box = (this as? Box) ?: other as Box
                hypot(max(0f, dx - box.halfWidth), max(0f, dz - box.halfDepth)) < circle.radius + gap
            }
        }
    }

    fun fitsWithinField(position: FieldPosition): Boolean =
        position.x - halfWidth >= -GardenPlacement.HALF_WIDTH && position.x + halfWidth <= GardenPlacement.HALF_WIDTH &&
            position.z - halfDepth >= GardenPlacement.BACK && position.z + halfDepth <= GardenPlacement.FRONT
}
