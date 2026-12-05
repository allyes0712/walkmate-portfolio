package com.example.chatagent.feature.walking

import com.example.chatagent.feature.walking.data.WalkStepAccumulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalkStepAccumulatorTest {
    @Test fun detectorCountsOnlyWhileWalking() {
        val steps = WalkStepAccumulator()
        steps.reset(3L)

        assertEquals(4L, steps.onDetectorStep(1f))
        steps.pause()
        assertNull(steps.onDetectorStep(1f))
        steps.resume()
        assertEquals(5L, steps.onDetectorStep(1f))
    }

    @Test fun counterUsesDifferencesAndResetsBaselineAfterPauseOrReboot() {
        val steps = WalkStepAccumulator()
        steps.reset(8L)

        assertNull(steps.onCounterReading(100L))
        assertEquals(12L, steps.onCounterReading(104L))
        steps.pause()
        assertNull(steps.onCounterReading(109L))
        steps.resume()
        assertNull(steps.onCounterReading(110L))
        assertEquals(14L, steps.onCounterReading(112L))
        assertNull(steps.onCounterReading(1L))
        assertEquals(15L, steps.onCounterReading(2L))
    }
}
