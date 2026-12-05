package com.example.chatagent.feature.game.domain

enum class GardenResource(val label: String) {
    COIN("금화"), ENERGY("에너지"), WOOD("나무"), FLOWER("꽃");
    fun balance(garden: MergeGarden): Long = when (this) {
        COIN -> garden.coins
        ENERGY -> garden.energy
        WOOD -> garden.wood
        FLOWER -> garden.flowers
    }
}

/** Current shop packs are free and credit exactly 100 units of one resource. */
object GardenResourceShop {
    const val PACK_AMOUNT = 100L
    const val PRICE_WON = 0L
    fun purchase(garden: MergeGarden, resource: GardenResource): MergeGarden {
        val balance = resource.balance(garden)
        require(balance <= Long.MAX_VALUE - PACK_AMOUNT) { "재화 보유 한도를 초과했습니다." }
        val next = balance + PACK_AMOUNT
        return when (resource) {
            GardenResource.COIN -> garden.copy(coins = next)
            GardenResource.ENERGY -> garden.copy(energy = next)
            GardenResource.WOOD -> garden.copy(wood = next)
            GardenResource.FLOWER -> garden.copy(flowers = next)
        }
    }
}
