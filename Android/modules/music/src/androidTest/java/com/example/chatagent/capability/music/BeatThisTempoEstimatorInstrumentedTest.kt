package com.example.chatagent.capability.music

import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.capability.music.analysis.BeatThisTempoEstimator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BeatThisTempoEstimatorInstrumentedTest {
    @Test
    fun exportedSmall0ModelLoadsAndRunsOnAndroid() = runBlocking {
        val estimator = BeatThisTempoEstimator(ApplicationProvider.getApplicationContext())
        try {
            val startedAt = SystemClock.elapsedRealtime()
            val result = estimator.estimate(
                // Silence intentionally exercises model loading and the complete frontend
                // without pretending it is a meaningful beat-accuracy fixture.
                pcm = ShortArray(48_000 * 30),
                sampleRate = 48_000
            )
            val elapsedMs = SystemClock.elapsedRealtime() - startedAt
            Log.i("BeatThisTest", "30-second input inference elapsedMs=$elapsedMs result=$result")

            assertEquals(30f, result.analyzedSeconds, 0.001f)
            val bpm = result.bpm
            assertTrue(bpm == null || bpm in 40f..240f)
        } finally {
            estimator.close()
        }
    }
}
