package com.example.chatagent.feature.game.domain

enum class GardenShopCategory(val label: String) {
    SHELTER("집과 쉼터"), FURNITURE("가구"), PLANT("식물"), DECORATION("소품")
}

/** Crafting costs and physical sizes live in the catalog, independently of saved ownership. */
data class GardenShopItem(
    val id: String,
    val name: String,
    val category: GardenShopCategory,
    val height: Float,
    val radius: Float,
    val widthPerHeight: Float,
    val depthPerHeight: Float,
    val woodCost: Long,
    val flowerCost: Long
) {
    init { require(woodCost in 10L..1000L && flowerCost in 0L..500L) }
    init { require(height.isFinite() && height > 0f && radius.isFinite() && radius > 0f) }
    init { require(widthPerHeight.isFinite() && widthPerHeight > 0 && depthPerHeight.isFinite() && depthPerHeight > 0) }
    // Physical dimensions of the authored model; no automatic size fitting.
    val modelHeight get() = height
    val modelWidth get() = height * widthPerHeight
    val modelDepth get() = height * depthPerHeight
    val modelAsset get() = "models/items/$id.glb"
    val previewAsset get() = "models/items/previews/$id.png"
}
