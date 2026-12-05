package com.example.chatagent.feature.game.domain

/** Plants can grow and merge; crafted decorations only move between the field and warehouse. */
sealed interface GardenItem {
    val appearance: GardenAppearance
    val canHarvest: Boolean get() = false
    fun grow(now: Long): GardenItem = this
}

data class GardenDecoration(val catalogId: String, override val appearance: GardenAppearance = GardenAppearance()) : GardenItem {
    init { require(GardenShopCatalog.find(catalogId) != null) { "Unknown decoration: $catalogId" } }
    val spec: GardenShopItem get() = requireNotNull(GardenShopCatalog.find(catalogId))
}

/** Craft into persistent storage first, so cancelling placement never loses the item. */
fun MergeGarden.craft(catalogId: String): MergeGarden {
    val spec = GardenShopCatalog.find(catalogId) ?: return this
    val slot = warehouse.indexOfFirst { it == null }
    if (slot < 0 || wood < spec.woodCost || flowers < spec.flowerCost) return this
    return copy(wood = wood - spec.woodCost, flowers = flowers - spec.flowerCost,
        warehouse = warehouse.toMutableList().apply { this[slot] = GardenDecoration(catalogId) })
}

/** Sell only the selected decoration; preserve any tabletop props in storage. */
fun MergeGarden.sellFieldDecoration(index: Int): MergeGarden {
    val item = field.items.getOrNull(index) as? GardenDecoration ?: return this
    val children = field.childrenOf(index)
    val freeSlots = warehouse.indices.filter { warehouse[it] == null }
    if (freeSlots.size < children.size) return this
    val stored = warehouse.toMutableList()
    children.forEachIndexed { i, child -> stored[freeSlots[i]] = field.items[child] }
    return copy(
        wood = wood + minOf(item.spec.woodCost / 2, Long.MAX_VALUE - wood),
        flowers = flowers + minOf(item.spec.flowerCost / 2, Long.MAX_VALUE - flowers),
        warehouse = stored,
        field = field.removeItems((children + index).toSet())
    )
}
