package com.example.chatagent.feature.game.domain

import kotlin.math.abs
import kotlin.math.hypot

/** Flat surfaces measured from the authored scene_scale table exports. */
object GardenTabletop {
    private val props = setOf("AppleBasket", "HayBasket", "VegetableDish", "SucculentPot", "GardenLantern", "WateringCan")
    private data class Surface(val height: Float, val radius: Float)
    private val surfaces = mapOf(
        "StumpTable" to Surface(.354273647f, .3062005f),
        "MushroomTeaTable" to Surface(.278579831f, .23639488f)
    )
    private fun surface(item: GardenItem?): Surface? =
        (item as? GardenDecoration)?.let { surfaces[it.catalogId] }
    fun accepts(item: GardenItem?) = item is GardenDecoration && item.catalogId in props
    fun isTable(item: GardenItem?) = surface(item) != null
    fun height(item: GardenItem?): Float = surface(item)?.let {
        it.height * com.example.chatagent.platform.rendering3d.scene.GardenModelScale.WORLD_UNITS_PER_METER * item!!.appearance.scale
    } ?: 0f
    fun radius(item: GardenItem?): Float = surface(item)?.let {
        it.radius * .9f * com.example.chatagent.platform.rendering3d.scene.GardenModelScale.WORLD_UNITS_PER_METER * item!!.appearance.scale
    } ?: 0f

    fun fits(item: GardenItem, position: FieldPosition, table: GardenItem?, tablePosition: FieldPosition): Boolean {
        if (!accepts(item) || !isTable(table)) return false
        item as GardenDecoration
        val width = item.spec.modelWidth * item.appearance.scale / 2f
        val depth = item.spec.modelDepth * item.appearance.scale / 2f
        val turned = item.appearance.quarterTurns % 2 != 0
        return hypot(abs(position.x - tablePosition.x) + if (turned) depth else width,
            abs(position.z - tablePosition.z) + if (turned) width else depth) <= radius(table)
    }
}

fun GardenField.childrenOf(index: Int) = supports.indices.filter { supports[it] == index }

/** -1 is ground. Only listed props attach; trees and furniture never become stacked objects. */
fun GardenField.supportAt(item: GardenItem, position: FieldPosition, ignoredIndex: Int = -1): Int =
    if (!GardenTabletop.accepts(item)) -1 else items.indices.firstOrNull {
        it != ignoredIndex && supports[it] == -1 && GardenTabletop.isTable(items[it]) &&
            position.distanceTo(positions[it]) <= GardenTabletop.radius(items[it])
    } ?: -1

internal fun GardenField.canPlaceAt(item: GardenItem, position: FieldPosition, index: Int, support: Int): Boolean {
    val shape = GardenPlacement.footprint(item)
    if (support >= 0) {
        if (support !in items.indices || support == index || supports[support] != -1 ||
            !GardenTabletop.fits(item, position, items[support], positions[support])) return false
        return items.indices.all { other -> other == index || supports[other] != support || items[other]?.let {
            !shape.overlaps(position, GardenPlacement.footprint(it), positions[other])
        } != false }
    }
    if (support != -1 || !shape.fitsWithinField(position) ||
        shape.overlaps(position, GardenPlacement.rabbitFootprint, GardenPlacement.rabbit)) return false
    return items.indices.all { other -> other == index || supports[other] >= 0 || items[other]?.let {
        !shape.overlaps(position, GardenPlacement.footprint(it), positions[other])
    } != false }
}

/** World coordinates remain explicit in the save; move/rotate a table and its children atomically. */
internal fun GardenField.withPlacement(index: Int, item: GardenItem, position: FieldPosition, support: Int): GardenField {
    val placedItems = items.toMutableList()
    val placedPositions = positions.toMutableList()
    val old = items[index]
    placedItems[index] = item
    placedPositions[index] = position
    if (old != null) {
        val turns = (item.appearance.quarterTurns - old.appearance.quarterTurns + 4) % 4
        val scale = item.appearance.scale / old.appearance.scale
        for (child in childrenOf(index)) {
            var dx = (positions[child].x - positions[index].x) * scale
            var dz = (positions[child].z - positions[index].z) * scale
            repeat(turns) { val x = dx; dx = -dz; dz = x }
            placedPositions[child] = FieldPosition(position.x + dx, position.z + dz)
            val prop = requireNotNull(items[child])
            placedItems[child] = prop.withAppearance(prop.appearance.copy(quarterTurns = (prop.appearance.quarterTurns + turns) % 4))
        }
    }
    return copy(items = placedItems, positions = placedPositions,
        supports = supports.toMutableList().apply { this[index] = support })
}

fun GardenField.isValidPlacement(index: Int): Boolean = items.getOrNull(index)?.let {
    canPlaceAt(it, positions[index], index, supports[index])
} ?: (supports.getOrNull(index) == -1)

/** Removal is explicit so a stored prop cannot retain a stale link to a reused field slot. */
internal fun GardenField.removeItems(indices: Set<Int>): GardenField = copy(
    items = items.mapIndexed { i, item -> if (i in indices) null else item },
    supports = supports.mapIndexed { i, parent -> if (i in indices || parent in indices) -1 else parent })

internal fun MergeGarden.storeFieldGroup(index: Int, targetSlot: Int): MergeGarden {
    val group = listOf(index) + field.childrenOf(index)
    if (targetSlot !in warehouse.indices || warehouse[targetSlot] != null) return this
    val free = listOf(targetSlot) + warehouse.indices.filter { it != targetSlot && warehouse[it] == null }
    if (free.size < group.size) return this
    val stored = warehouse.toMutableList()
    group.forEachIndexed { i, source -> stored[free[i]] = field.items[source] }
    return copy(warehouse = stored, field = field.removeItems(group.toSet()))
}
