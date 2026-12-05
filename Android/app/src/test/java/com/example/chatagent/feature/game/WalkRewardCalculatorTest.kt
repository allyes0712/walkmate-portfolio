package com.example.chatagent.feature.game

import com.example.chatagent.feature.game.domain.WalkReward
import com.example.chatagent.feature.game.domain.RewardableWalk
import com.example.chatagent.feature.game.domain.WalkRewardCalculator
import com.example.chatagent.feature.game.domain.WalkTimeInterval
import org.junit.Assert.*
import org.junit.Test

class WalkRewardCalculatorTest {
    private fun segment(start: Long, end: Long) = WalkTimeInterval(start, end)
    private fun walk(seconds: Long, vararg segments: WalkTimeInterval) =
        RewardableWalk("walk-1", seconds, segments.toList())

    @Test fun subtractsFastTimeAndAwardsTenGoldPerMinute() {
        val reward = WalkRewardCalculator.calculate(walk(900,
            segment(300_000, 600_000)))
        assertEquals(WalkReward("walk-1", 100, 0), reward)
    }

    @Test fun overlappingFastRangesAreSubtractedOnlyOnce() {
        assertEquals(50L, WalkRewardCalculator.calculate(walk(600,
            segment(0, 180_000), segment(120_000, 300_000)))!!.coins)
    }

    @Test fun oldWalkWithoutClassificationUsesItsRecordedDurationAndRoundsDownGold() {
        assertEquals(100L, WalkRewardCalculator.calculate(walk(600))!!.coins)
        assertEquals(11L, WalkRewardCalculator.calculate(walk(71))!!.coins)
        assertEquals(12L, WalkRewardCalculator.calculate(walk(72))!!.coins)
    }

    @Test fun blankIdsAndInvalidDurationsCannotCreateGold() {
        assertNull(WalkRewardCalculator.calculate(RewardableWalk("", 600)))
        assertEquals(0L, WalkRewardCalculator.calculate(walk(-1))!!.coins)
        assertEquals(0L, WalkRewardCalculator.calculate(walk(60, segment(0, 500_000)))!!.coins)
        assertEquals(10L, WalkRewardCalculator.calculate(walk(60, segment(500_000, 0)))!!.coins)
    }
    @Test fun paysTenEnergyPerHundredMetersAndRoundsDownFractionalEnergy() {
        for ((distance, energy) in listOf(0.0 to 0L, 9.9 to 0L, 10.0 to 1L, 19.9 to 1L, 20.0 to 2L, 99.9 to 9L, 100.0 to 10L,
            199.9 to 19L, 200.0 to 20L, 1000.0 to 100L, 1250.0 to 125L)) {
            val reward = WalkRewardCalculator.calculate(RewardableWalk("walk", 60, distanceMeters = distance))!!
            assertEquals(energy, reward.energy)
            assertEquals(10L, reward.coins)
        }
    }

}
