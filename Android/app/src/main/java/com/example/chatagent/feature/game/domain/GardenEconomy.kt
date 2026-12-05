package com.example.chatagent.feature.game.domain

/** All currency tuning lives here; storage and screens consume these rules. */
object GardenEconomy {
    const val SPROUT_COST = 5L
    const val SEED_ENERGY_COST = 0L

    fun mergeEnergyCost(level: Int): Long {
        require(level in 1 until MergeGarden.MAX_LEVEL)
        return 1L shl (level - 1)
    }
    const val WALK_GOLD_PER_MINUTE = 10L
    const val WALK_ENERGY_PER_DISTANCE_UNIT = 10L
    const val DISTANCE_UNIT_METERS = 100.0

    val SPROUT_HARVEST_GOLD = listOf(10L, 20L)
    val GRASS_HARVEST_WOOD = listOf(10L, 20L, 50L, 100L)
    val FLOWER_HARVEST_FLOWERS = listOf(5L, 10L, 30L)

    fun harvestReward(level: Int, kind: Int): GardenHarvestReward = when {
        level in 1..2 -> GardenHarvestReward(coins = SPROUT_HARVEST_GOLD[level - 1])
        kind == MergeGarden.GRASS -> GardenHarvestReward(wood = GRASS_HARVEST_WOOD.getOrNull(level - 3) ?: 0)
        kind in MergeGarden.DAISY..MergeGarden.TULIP -> GardenHarvestReward(flowers = FLOWER_HARVEST_FLOWERS.getOrNull(level - 3) ?: 0)
        else -> GardenHarvestReward()
    }
}
