package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.MoodAnalysisPlanner
import com.example.chatagent.capability.music.analysis.MoodAnalysisWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodAnalysisPlannerTest {
    @Test
    fun usesOne20To40SecondWindowForTracksUpToThreeMinutes() {
        val plan = MoodAnalysisPlanner.create(180_000L)
        assertEquals(1, plan.size)
        assertEquals(MoodAnalysisWindow.FIXED_20_TO_40, plan.single().window)
        assertEquals(20_000L, plan.single().startMs)
        assertEquals(20, plan.single().durationSeconds)
    }

    @Test
    fun usesThreePercentageWindowsForLongMedia() {
        val plan = MoodAnalysisPlanner.create(300_000L)
        assertEquals(listOf(60_000L, 120_000L, 180_000L), plan.map { it.startMs })
        assertTrue(plan.all { it.durationSeconds == 10 })
    }

    @Test
    fun usesFixedFallbackWhenDurationIsMissing() {
        assertEquals(MoodAnalysisWindow.FIXED_20_TO_40, MoodAnalysisPlanner.create(null).single().window)
    }

    @Test
    fun rejectsTracksShorterThanThirtySeconds() {
        assertTrue(MoodAnalysisPlanner.create(29_999L).isEmpty())
    }
}
