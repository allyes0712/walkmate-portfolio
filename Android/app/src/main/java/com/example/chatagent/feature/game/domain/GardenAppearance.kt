package com.example.chatagent.feature.game.domain

/** Personal display settings follow an item through storage and the merge board. */
data class GardenAppearance(val scalePercent: Int = 100, val quarterTurns: Int = 0) {
    init { require(scalePercent in 50..150 && scalePercent % 10 == 0); require(quarterTurns in 0..3) }
    val scale get() = scalePercent / 100f
    // Negative Y rotation is clockwise when looking down at the field.
    val yawDegrees get() = -90f * quarterTurns
}

/** Plants keep their saved size; only buildings, furniture and non-plant props are resizable. */
val GardenItem.canResizeInField: Boolean
    get() = this is GardenDecoration && spec.category != GardenShopCategory.PLANT

fun GardenItem.withAppearance(appearance: GardenAppearance): GardenItem = when (this) {
    is GardenPlant -> copy(appearance = appearance)
    is GardenDecoration -> copy(appearance = appearance)
}

/** Reject an enlarged footprint atomically; ownership, position and resources never change. */
fun MergeGarden.transformField(index: Int, appearance: GardenAppearance): MergeGarden {
    val item = field.items.getOrNull(index) ?: return this
    if (!item.canResizeInField && appearance.scalePercent != item.appearance.scalePercent) return this
    val updated = item.withAppearance(appearance)
    if (!field.canPlace(updated, field.positions[index], index, field.supports[index])) return this
    return copy(field = field.place(index, updated, field.positions[index], field.supports[index]))
}
