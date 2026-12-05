package com.example.chatagent.feature.game.application

import com.example.chatagent.feature.game.domain.GardenProgress
import com.example.chatagent.feature.game.domain.MergeGarden
import com.example.chatagent.feature.game.domain.RewardableWalk
import com.example.chatagent.feature.game.domain.WalkReward
import com.example.chatagent.feature.game.domain.WalkRewardAmount
import com.example.chatagent.feature.game.domain.WalkRewardSettlement
import com.example.chatagent.feature.game.domain.settleWalkHistory
import com.example.chatagent.feature.game.domain.settleWalkRewards

/** One session per shared Home/Game ViewModel. All mutations run on its main thread. */
class GardenSession(
    private val store: GardenProgressStore,
    private val nowMillis: () -> Long = System::currentTimeMillis
) {
    private var progress = store.load()
    val garden: MergeGarden get() = progress.garden

    init { refreshGrowth() }

    fun refreshGrowth(): MergeGarden {
        val now = nowMillis()
        return updateGarden { it.growSeeds(now).let { grown -> grown.copy(flowerBed = grown.flowerBed.refresh(now)) } }
    }

    fun plantSeed(index: Int, palette: List<Int>): MergeGarden =
        updateGarden { it.plantRandom(index, palette, nowMillis()) }

    fun updateGarden(transform: (MergeGarden) -> MergeGarden): MergeGarden {
        persist(progress.copy(garden = transform(garden)))
        return garden
    }

    fun resetGarden(): MergeGarden = updateGarden { MergeGarden(coins = progress.historyGoldTotal, energy = progress.historyEnergyTotal) }

    fun creditWalks(walks: List<RewardableWalk>): Long = settleWalkHistory(walks).coins

    fun creditWalkRewards(rewards: List<WalkReward>): Long = settleWalkRewards(rewards).coins

    internal fun settleWalkHistory(walks: List<RewardableWalk>): WalkRewardAmount =
        commit(progress.settleWalkHistory(walks))

    internal fun settleWalkRewards(rewards: List<WalkReward>): WalkRewardAmount =
        commit(progress.settleWalkRewards(rewards))

    private fun commit(settlement: WalkRewardSettlement): WalkRewardAmount {
        // 저장 실패 시 같은 산책을 재시도할 수 있도록 지급 결과는 저장한 뒤에만 반환한다.
        persist(settlement.progress)
        return settlement.credited
    }

    private fun persist(next: GardenProgress) {
        if (next == progress) return
        store.save(next)
        progress = next
    }
}
