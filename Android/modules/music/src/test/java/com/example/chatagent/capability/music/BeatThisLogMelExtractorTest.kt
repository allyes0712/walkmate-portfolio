package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.BeatThisLogMelExtractor
import org.junit.Assert.assertEquals
import org.junit.Test

class BeatThisLogMelExtractorTest {
    @Test
    fun matchesOfficialTorchaudioFrontendFixture() {
        val pcm = ShortArray(5_000) { index -> ((index * 7_919) % 24_001 - 12_000).toShort() }

        val result = BeatThisLogMelExtractor.extract(pcm, inputSampleRate = 22_050)

        assertEquals(12, result.frameCount)
        assertClose(4.7175102f, result.values[cell(0, 0)])
        assertClose(4.7930722f, result.values[cell(0, 64)])
        assertClose(5.5814824f, result.values[cell(0, 127)])
        assertClose(4.0376153f, result.values[cell(3, 17)])
        assertClose(4.4169235f, result.values[cell(6, 92)])
        assertClose(5.6725001f, result.values[cell(11, 127)])
        assertEquals(6_674.7251, result.values.sumOf { it.toDouble() }, 0.1)
    }

    private fun cell(frame: Int, mel: Int): Int = frame * BeatThisLogMelExtractor.MEL_BINS + mel

    private fun assertClose(expected: Float, actual: Float) {
        assertEquals(expected.toDouble(), actual.toDouble(), 1e-3)
    }
}
