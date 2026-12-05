package com.example.chatagent.capability.music

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.music.analysis.YamnetAudioClassifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YamnetAudioClassifierInstrumentedTest {

    @Test
    fun officialModelLoadsAndReturns521DerivedResults() = runBlocking {
        val classifier = YamnetAudioClassifier(ApplicationProvider.getApplicationContext())
        try {
            assertTrue(classifier.assetsAvailable())

            val result = classifier.classify(
                pcm = ShortArray(48_000 * 10),
                sampleRate = 48_000
            )

            assertEquals(10, result.segmentCount)
            assertEquals(9.75f, result.analyzedSeconds, 0.001f)
            assertEquals(20, result.topClasses.size)
            assertEquals(YamnetAudioClassifier.MUSIC_MOOD_LABELS, result.musicMoodScores.map { it.label })
            assertTrue(result.topClasses.all { it.score in 0f..1f })
            assertTrue(result.musicMoodScores.all { it.score in 0f..1f })
        } finally {
            classifier.close()
        }
    }
}
