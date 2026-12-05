package com.example.chatagent.feature.game.domain

internal data class WalkRewardAmount(val coins: Long, val energy: Long)

/** 잔액과 지급 이력을 함께 저장할 수 있도록 한 번의 정산으로 계산한다. */
internal data class WalkRewardSettlement(val progress: GardenProgress, val credited: WalkRewardAmount)

internal fun GardenProgress.settleWalkHistory(walks: List<RewardableWalk>): WalkRewardSettlement {
    val rewards = walks.mapNotNull(WalkRewardCalculator::calculate).distinctBy { it.recordId }
    val historyTotal = WalkRewardAmount(
        coins = rewards.fold(0L) { sum, reward -> sum.credit(reward.coins) },
        energy = rewards.fold(0L) { sum, reward -> sum.credit(reward.energy) }
    )
    return settleWalkRewards(rewards, historyTotal)
}

internal fun GardenProgress.settleWalkRewards(
    rewards: List<WalkReward>,
    historyTotal: WalkRewardAmount? = null
): WalkRewardSettlement {
    // 최초 기록 동기화는 금화 잔액을 복원한다. 화면에 표시할 신규 지급액에서는 제외한다.
    val initializeGold = historyTotal != null && !walkGoldInitialized
    val startingCoins = if (initializeGold) requireNotNull(historyTotal).coins else garden.coins
    var coins = startingCoins
    var energy = garden.energy
    val goldReceipts = rewardedWalkIds.toMutableSet()
    val energyReceipts = energyRewardedWalkIds.toMutableSet()
    for (reward in rewards) {
        if (reward.recordId.isBlank()) continue
        // 예전 저장 데이터에는 금화 이력만 있을 수 있어 두 재화의 중복 지급을 독립적으로 판정한다.
        if (goldReceipts.add(reward.recordId) && !initializeGold) coins = coins.credit(reward.coins)
        if (energyReceipts.add(reward.recordId)) energy = energy.credit(reward.energy)
    }
    val updated = copy(
        garden = garden.copy(coins = coins, energy = energy),
        rewardedWalkIds = goldReceipts,
        energyRewardedWalkIds = energyReceipts,
        walkGoldInitialized = walkGoldInitialized || initializeGold,
        historyGoldTotal = historyTotal?.coins ?: historyGoldTotal,
        historyEnergyTotal = historyTotal?.energy ?: historyEnergyTotal
    )
    return WalkRewardSettlement(updated, WalkRewardAmount(coins - startingCoins, energy - garden.energy))
}

private fun Long.credit(amount: Long): Long = this + amount.coerceIn(0L, Long.MAX_VALUE - this)
