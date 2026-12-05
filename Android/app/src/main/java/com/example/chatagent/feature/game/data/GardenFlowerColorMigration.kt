package com.example.chatagent.feature.game.data

import com.example.chatagent.feature.game.domain.GardenItem
import com.example.chatagent.feature.game.domain.GardenPlant
import com.example.chatagent.feature.game.domain.MergeGarden

/** Old green-dominant flower colors were displayed as white. Preserve that identity once. */
internal fun MergeGarden.migrateWhiteFlowers(): MergeGarden {
    fun color(kind: Int, value: Int): Int {
        if (kind == MergeGarden.GRASS || value == 0) return value
        val red = value ushr 16 and 255
        val green = value ushr 8 and 255
        val blue = value and 255
        return if (green > red && green > blue) 0xFFFFFFFF.toInt() else value
    }
    fun item(value: GardenItem?): GardenItem? = if (value is GardenPlant)
        value.copy(color = color(value.kind, value.color)) else value
    return copy(
        colors = colors.mapIndexed { index, value -> color(kinds[index], value) },
        warehouse = warehouse.map(::item),
        field = field.copy(items = field.items.map(::item)),
        flowerBed = flowerBed.copy(slots = flowerBed.slots.map { slot ->
            slot?.copy(plant = item(slot.plant) as GardenPlant)
        })
    )
}
