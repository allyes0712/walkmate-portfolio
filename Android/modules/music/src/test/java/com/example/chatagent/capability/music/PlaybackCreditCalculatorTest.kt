package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.data.PlaybackCreditCalculator
import com.example.chatagent.capability.music.data.PlaybackInterval
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackCreditCalculatorTest {
    @Test
    fun overlappingAnalysisPlaybackIsNotCountedTwice() {
        val credited = PlaybackCreditCalculator.creditedWalkPlayCount(
            observedPlayCount = 3,
            walkStartedAtEpochMs = 1_000L,
            walkEndedAtEpochMs = 100_000L,
            analysisPlaybacks = listOf(
                PlaybackInterval(5_000L, 30_000L, 1),
                PlaybackInterval(40_000L, 70_000L, 1)
            )
        )

        assertEquals(1, credited)
    }

    @Test
    fun playbackOutsideWalkDoesNotReduceWalkCount() {
        val credited = PlaybackCreditCalculator.creditedWalkPlayCount(
            observedPlayCount = 2,
            walkStartedAtEpochMs = 100_000L,
            walkEndedAtEpochMs = 200_000L,
            analysisPlaybacks = listOf(PlaybackInterval(1_000L, 50_000L, 1))
        )

        assertEquals(2, credited)
    }
}
