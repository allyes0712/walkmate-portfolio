package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.WindowedSincResampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class WindowedSincResamplerTest {

    @Test
    fun converts48kPcmTo16kNormalizedWaveform() {
        val inputRate = 48_000
        val pcm = ShortArray(inputRate) { index ->
            (16_384.0 * sin(2.0 * PI * 1_000.0 * index / inputRate)).toInt().toShort()
        }

        val output = WindowedSincResampler.pcm16ToFloat(pcm, inputRate, 16_000)
        val rms = sqrt(output.sumOf { it.toDouble() * it } / output.size)

        assertEquals(16_000, output.size)
        assertTrue(rms in 0.34..0.36)
        assertTrue(output.all { it in -1f..1f })
    }
}
