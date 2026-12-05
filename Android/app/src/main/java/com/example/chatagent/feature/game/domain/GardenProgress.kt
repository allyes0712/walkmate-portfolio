package com.example.chatagent.feature.game.domain

/** The garden and reward receipts form one persistence unit. */
data class GardenProgress(
    val garden: MergeGarden = MergeGarden(),
    val rewardedWalkIds: Set<String> = emptySet(),
    val energyRewardedWalkIds: Set<String> = emptySet(),
    val walkGoldInitialized: Boolean = false,
    val historyGoldTotal: Long = 0,
    val historyEnergyTotal: Long = 0
)
