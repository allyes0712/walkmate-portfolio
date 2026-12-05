package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.analysis.AudioFeatureExtractor
import com.example.chatagent.capability.music.analysis.SignalAudioMoodAnalyzer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioFeatureExtractorTest {

    @Test
    fun oneKilohertzSineProducesExpectedSignalFeatures() = runBlocking {
        val sampleRate = 48_000
        val pcm = ShortArray(sampleRate) { index ->
            (10_000.0 * sin(2.0 * PI * 1_000.0 * index / sampleRate)).toInt().toShort()
        }

        val features = AudioFeatureExtractor().extract(pcm, sampleRate)

        assertTrue(features.rms in 0.20f..0.23f)
        assertTrue(features.peak in 0.30f..0.31f)
        assertTrue(features.spectralCentroidHz in 950f..1_050f)
        assertTrue(features.zeroCrossingRate in 0.03f..0.05f)
    }

    @Test
    fun signalOnlyAnalyzerDoesNotInventMoodOrValence() = runBlocking {
        val pcm = ShortArray(48_000) { 0 }

        val result = SignalAudioMoodAnalyzer().analyze(pcm, 48_000)

        assertEquals(0f, result.energy ?: -1f, 0.0001f)
        assertNull(result.valence)
        assertNull(result.mood)
        assertNull(result.confidence)
    }
}
