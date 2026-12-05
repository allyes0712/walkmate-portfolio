package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.application.GardenProgressStore
import com.example.chatagent.feature.game.application.GardenSession
import com.example.chatagent.feature.game.domain.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class GardenSessionTest {
    private class MemoryStore(var saved: GardenProgress = GardenProgress()) : GardenProgressStore {
        var writes = 0
        var failWrites = false
        override fun load() = saved
        override fun save(progress: GardenProgress) {
            check(!failWrites) { "Write failed" }
            saved = progress
            writes++
        }
    }

    @Test fun duplicatedHistoryEmissionsAndRestartsNeverPayTwice() {
        val store = MemoryStore()
        val session = GardenSession(store)
        val walk = RewardableWalk("walk-1", 900, listOf(WalkTimeInterval(300_000, 600_000)), distanceMeters = 5000.0)
        assertEquals(0L, session.creditWalks(listOf(walk, walk)))
        assertEquals(1, store.writes)
        assertEquals(setOf("walk-1"), store.saved.rewardedWalkIds)
        assertEquals(0L, session.creditWalks(listOf(walk)))
        val restarted = GardenSession(store)
        assertEquals(0L, restarted.creditWalks(listOf(walk)))
        assertEquals(100L, restarted.garden.coins)
        assertEquals(1, store.writes)
    }

    @Test fun resettingUsesHistoricalTimeGoldAndPreservesRewardReceipts() {
        val store = MemoryStore()
        val session = GardenSession(store)
        session.creditWalks(listOf(RewardableWalk("walk-1", 240, distanceMeters = 2000.0)))
        session.updateGarden { it.plantRandom(0, List(5) { 0xFFFFCC00.toInt() }, 1_000, Random(0)) }
        assertEquals(35L, session.garden.coins)
        assertEquals(MergeGarden.SEED, session.garden.plots[0])
        session.resetGarden()
        val restarted = GardenSession(store)
        assertEquals(MergeGarden(coins = 40, energy = 200), restarted.garden)
        assertEquals(0L, restarted.creditWalks(listOf(RewardableWalk("walk-1", 240, distanceMeters = 2000.0))))
        assertEquals(setOf("walk-1"), store.saved.rewardedWalkIds)
        restarted.updateGarden { it.copy(coins = 900, energy = 7) }
        restarted.resetGarden()
        restarted.resetGarden()
        assertEquals(40L, GardenSession(store).garden.coins)
        assertEquals(200L, GardenSession(store).garden.energy)
    }

    @Test fun initializesHistoryOnceThenOnlyPaysNewRecordsAcrossRestarts() {
        val existing = RewardableWalk("old", 600, distanceMeters = 1000.0)
        val next = RewardableWalk("new", 120, distanceMeters = 200.0)
        val store = MemoryStore(GardenProgress(
            garden = MergeGarden(coins = 999, energy = 17, wood = 8),
            rewardedWalkIds = setOf("old"), energyRewardedWalkIds = setOf("old")))
        val session = GardenSession(store)
        assertEquals(0L, session.creditWalks(listOf(existing, existing)))
        assertEquals(100L, session.garden.coins)
        assertEquals(17L, session.garden.energy)
        assertEquals(8L, session.garden.wood)
        session.updateGarden { it.copy(coins = 40) }
        val restarted = GardenSession(store)
        assertEquals(0L, restarted.creditWalks(listOf(existing)))
        assertEquals(40L, restarted.garden.coins)
        assertEquals(20L, restarted.creditWalks(listOf(existing, next, next)))
        assertEquals(60L, restarted.garden.coins)
        assertEquals(37L, restarted.garden.energy)
        assertEquals(0L, restarted.creditWalks(listOf(existing, next)))
        restarted.resetGarden()
        assertEquals(120L, restarted.garden.coins)
        assertEquals(120L, restarted.garden.energy)
        assertEquals(0L, restarted.creditWalks(listOf(existing, next)))
        assertEquals(120L, GardenSession(store).garden.coins)
    }

    @Test fun emptyHistoryInitializesToZeroAndTheFirstNewWalkPaysNormally() {
        val store = MemoryStore(GardenProgress(garden = MergeGarden(coins = 500)))
        val session = GardenSession(store)
        assertEquals(0L, session.creditWalks(emptyList()))
        assertEquals(0L, session.garden.coins)
        val restarted = GardenSession(store)
        assertEquals(10L, restarted.creditWalks(listOf(RewardableWalk("first", 60, distanceMeters = 100.0))))
        assertEquals(10L, restarted.garden.coins)
        assertEquals(10L, restarted.garden.energy)
    }

    @Test fun zeroRewardsAreRecordedAndOverflowCannotMakeBalanceNegative() {
        val store = MemoryStore(GardenProgress(MergeGarden(coins = Long.MAX_VALUE - 2)))
        val session = GardenSession(store)
        assertEquals(2L, session.creditWalkRewards(listOf(
            WalkReward("zero", -10), WalkReward("large", Long.MAX_VALUE),
            WalkReward("more", 10), WalkReward("", 20)
        )))
        assertEquals(Long.MAX_VALUE, session.garden.coins)
        assertEquals(setOf("zero", "large", "more"), store.saved.rewardedWalkIds)
        assertEquals(0L, session.creditWalkRewards(listOf(WalkReward("zero", 100))))
    }

    @Test fun historyRestoreReportsOnlyNewEnergyAndCapsItAtTheRemainingBalance() {
        // 금화만 지급한 예전 기록을 두 번 읽어도 실제 추가된 에너지만 한 번 표시해야 한다.
        val store = MemoryStore(GardenProgress(
            garden = MergeGarden(coins = 999, energy = Long.MAX_VALUE - 2),
            rewardedWalkIds = setOf("old")
        ))
        val session = GardenSession(store)
        val walk = RewardableWalk("old", 60, distanceMeters = 500.0)
        assertEquals(WalkRewardAmount(0, 2), session.settleWalkHistory(listOf(walk, walk)))
        assertEquals(10L, session.garden.coins)
        assertEquals(Long.MAX_VALUE, session.garden.energy)
        assertEquals(50L, store.saved.historyEnergyTotal)
        assertEquals(WalkRewardAmount(0, 0), GardenSession(store).settleWalkHistory(listOf(walk)))
        assertEquals(1, store.writes)
    }

    @Test fun directPaymentReportsEachCurrencyAgainstItsOwnReceipts() {
        val store = MemoryStore(GardenProgress(
            rewardedWalkIds = setOf("gold-paid"),
            energyRewardedWalkIds = setOf("energy-paid")
        ))
        val session = GardenSession(store)
        val rewards = listOf(WalkReward("gold-paid", 5, 2), WalkReward("energy-paid", 7, 3))
        assertEquals(WalkRewardAmount(7, 2), session.settleWalkRewards(rewards + rewards))
        assertEquals(WalkRewardAmount(0, 0), session.settleWalkRewards(rewards))
        assertEquals(1, store.writes)
    }

    @Test fun failedSaveDoesNotPublishRewardOrConsumeReceipt() {
        val store = MemoryStore()
        val session = GardenSession(store)
        store.failWrites = true
        assertTrue(runCatching { session.creditWalks(listOf(RewardableWalk("walk-1", 60, distanceMeters = 500.0))) }.isFailure)
        assertEquals(0L, session.garden.coins)
        assertTrue(store.saved.rewardedWalkIds.isEmpty())
        store.failWrites = false
        assertEquals(0L, session.creditWalks(listOf(RewardableWalk("walk-1", 60, distanceMeters = 500.0))))
        assertEquals(10L, session.garden.coins)
    }
}
