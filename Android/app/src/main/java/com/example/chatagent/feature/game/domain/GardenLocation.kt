package com.example.chatagent.feature.game.domain

/** Container addresses stay stable for the entire drag; no item is removed before an accepted drop. */
sealed interface GardenLocation {
    data object Signpost : GardenLocation
    data class Board(val index: Int) : GardenLocation
    data class Warehouse(val index: Int) : GardenLocation
    data class Field(val index: Int) : GardenLocation
}

const val WAREHOUSE_INITIAL_SLOTS = 12

fun MergeGarden.itemAt(location: GardenLocation): GardenItem? = when (location) {
    GardenLocation.Signpost -> null
    is GardenLocation.Board -> plantAt(location.index)
    is GardenLocation.Warehouse -> warehouse.getOrNull(location.index)
    is GardenLocation.Field -> field.items.getOrNull(location.index)
}

internal fun MergeGarden.withItem(location: GardenLocation, plant: GardenItem?): MergeGarden = when (location) {
    GardenLocation.Signpost -> this
    is GardenLocation.Board -> {
        require(plant == null || plant is GardenPlant)
        val seed = plant as? GardenPlant
        copy(
        plots = plots.toMutableList().apply { this[location.index] = seed?.level ?: 0 },
        kinds = kinds.toMutableList().apply { this[location.index] = seed?.kind ?: 0 },
        colors = colors.toMutableList().apply { this[location.index] = seed?.color ?: 0 },
        sproutsAtMillis = sproutsAtMillis.toMutableList().apply { this[location.index] = seed?.sproutsAtMillis ?: 0 },
        appearances = appearances.toMutableList().apply { this[location.index] = seed?.appearance ?: GardenAppearance() })
    }
    is GardenLocation.Warehouse -> copy(warehouse = warehouse.toMutableList().apply { this[location.index] = plant })
    is GardenLocation.Field -> copy(field = if (plant == null) field.removeItems(setOf(location.index))
        else field.copy(items = field.items.toMutableList().apply { this[location.index] = plant }))
}

fun MergeGarden.transfer(from: GardenLocation, to: GardenLocation): MergeGarden {
    val plant = itemAt(from) ?: return this
    if (from == to || to is GardenLocation.Field) return this // Field drops use world coordinates.
    val valid = when (to) {
        is GardenLocation.Board -> to.index in plots.indices
        is GardenLocation.Warehouse -> to.index in warehouse.indices
        else -> false
    }
    if (!valid || (to is GardenLocation.Board && plant !is GardenPlant)) return this
    if (from is GardenLocation.Field && field.childrenOf(from.index).isNotEmpty()) {
        return if (to is GardenLocation.Warehouse) storeFieldGroup(from.index, to.index) else this
    }
    val target = itemAt(to)
    if (target == null) return withItem(from, null).withItem(to, plant)
    if (to is GardenLocation.Board && plant is GardenPlant && target is GardenPlant && plant.canMergeInto(target)) {
        val cost = GardenEconomy.mergeEnergyCost(plant.level)
        if (energy < cost) return this
        return withItem(from, null).withItem(to, target.copy(level = target.level + 1))
            .copy(energy = energy - cost, merges = (merges.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }
    // Both destinations must support the exchanged items; field placement uses its own geometry.
    if (from !is GardenLocation.Board && from !is GardenLocation.Warehouse) return this
    if (from is GardenLocation.Board && target !is GardenPlant) return this
    return withItem(from, target).withItem(to, plant)
}

fun MergeGarden.canPlaceInField(from: GardenLocation, position: FieldPosition): Boolean {
    if (from == GardenLocation.Signpost) return field.canPlaceSignpost(position)
    val plant = itemAt(from) ?: return false
    val ignored = (from as? GardenLocation.Field)?.index ?: -1
    return (ignored >= 0 || field.items.any { it == null }) && field.canPlace(plant, position, ignored)
}

fun MergeGarden.placeInField(from: GardenLocation, position: FieldPosition): MergeGarden {
    if (!canPlaceInField(from, position)) return this
    if (from == GardenLocation.Signpost) return copy(field = field.moveSignpost(position))
    val plant = itemAt(from) ?: return this
    val index = (from as? GardenLocation.Field)?.index ?: field.items.indexOfFirst { it == null }
    if (from is GardenLocation.Field) return copy(field = field.place(index, plant, position))
    val cleared = withItem(from, null)
    return cleared.copy(field = cleared.field.place(index, plant, position))
}

/** Preserve every legacy item: relocate overlaps, and keep overflow in extra warehouse slots. */
fun MergeGarden.migrateFreeField(): MergeGarden {
    var migrated = GardenField()
    val overflow = mutableListOf<GardenItem>()
    field.items.forEachIndexed { index, plant ->
        if (plant != null) {
            val position = migrated.nearestFreePosition(plant, field.positions[index])
            if (position == null) overflow += plant else migrated = migrated.place(index, plant, position)
        }
    }
    val slots = warehouse.toMutableList()
    overflow.forEach { plant ->
        var index = slots.indexOfFirst { it == null }
        if (index < 0) { index = slots.size; repeat(6) { slots.add(null) } }
        slots[index] = plant
    }
    return copy(field = migrated, warehouse = slots)
}

/** Make room for the permanent signpost while preserving all other items and their appearance. */
fun MergeGarden.migrateFixedSignpost(): MergeGarden {
    val pending = field.items.indices.filter { i ->
        field.items[i]?.let { GardenPlacement.overlapsSignpost(it, field.positions[i], field.signpostPosition, field.signpostRadius) } == true
    }
    if (pending.isEmpty()) return this
    var cleared = field.copy(items = field.items.mapIndexed { i, item -> if (i in pending) null else item })
    val slots = warehouse.toMutableList()
    for (index in pending) {
        val item = requireNotNull(field.items[index])
        val position = cleared.nearestFreePosition(item, field.positions[index])
        if (position != null) cleared = cleared.place(index, item, position)
        else {
            var slot = slots.indexOfFirst { it == null }
            if (slot < 0) { slot = slots.size; repeat(MergeGarden.SIDE) { slots.add(null) } }
            slots[slot] = item
        }
    }
    return copy(field = cleared, warehouse = slots)
}

/** Adopt Blender dimensions without resetting user scale, rotation, resources or ownership. */
fun MergeGarden.migrateAuthoredModels(): MergeGarden {
    if (field.isValidSignpostPosition(field.signpostPosition) && field.items.indices.all(field::isValidPlacement)) return this
    var adapted = field.copy(items = List(field.items.size) { null }, supports = List(field.items.size) { -1 })
    val pending = mutableListOf<Int>()
    // Keep plants and ground furniture first, then restore props on their existing support.
    val indices = field.items.indices.sortedBy { when {
        field.supports[it] >= 0 -> 3
        (field.items[it] as? GardenDecoration)?.spec?.category in setOf(GardenShopCategory.FURNITURE, GardenShopCategory.SHELTER) -> 2
        field.items[it] is GardenDecoration -> 1
        else -> 0
    } }
    for (index in indices) {
        val item = field.items[index] ?: continue
        val parent = field.supports[index]
        if (adapted.canPlace(item, field.positions[index], support = parent))
            adapted = adapted.place(index, item, field.positions[index], parent)
        else pending += index
    }
    val slots = warehouse.toMutableList()
    for (index in pending) {
        val item = requireNotNull(field.items[index])
        val position = adapted.nearestFreePosition(item, field.positions[index])
        if (position != null) adapted = adapted.place(index, item, position)
        else {
            var slot = slots.indexOfFirst { it == null }
            if (slot < 0) { slot = slots.size; repeat(MergeGarden.SIDE) { slots.add(null) } }
            slots[slot] = item
        }
    }
    return copy(field = adapted, warehouse = slots)
}
