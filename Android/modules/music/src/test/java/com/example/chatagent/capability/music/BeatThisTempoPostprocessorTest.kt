package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.BeatThisTempoPostprocessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BeatThisTempoPostprocessorTest {
    @Test fun estimates50BpmFromRegularBeatLogits() = assertRegularTempo(50)

    @Test fun estimates100BpmFromRegularBeatLogits() = assertRegularTempo(100)

    @Test fun estimates150BpmFromRegularBeatLogits() = assertRegularTempo(150)

    @Test
    fun returnsNullWhenNoBeatWasDetected() {
        val result = BeatThisTempoPostprocessor.estimate(FloatArray(3_000) { -5f }, 60f)
        assertNull(result.bpm)
        assertEquals("Beat This! detected too few beat positions", result.uncertaintyMessage)
    }

    private fun assertRegularTempo(expectedBpm: Int) {
        val logits = FloatArray(3_000) { -5f }
        val frameInterval = (50f * 60f / expectedBpm).toInt()
        for (frame in 25 until logits.size step frameInterval) logits[frame] = 5f

        val result = BeatThisTempoPostprocessor.estimate(logits, 60f)

        assertEquals(expectedBpm.toDouble(), result.bpm!!.toDouble(), 0.01)
        assertEquals(true, result.isConfident)
    }
}
