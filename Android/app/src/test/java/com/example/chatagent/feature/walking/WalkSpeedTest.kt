package com.example.chatagent.feature.walking

import com.example.chatagent.feature.walking.domain.WalkState
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class WalkSpeedTest {

    @Test
    fun testWalkStateDefaultSpeedIsZero() {
        val state = WalkState()
        assertEquals(0f, state.currentSpeedMps, 0.001f)
    }

    @Test
    fun testSpeedFormattingInMps() {
        val speed1 = 1.25f
        val formatted1 = String.format(Locale.KOREA, "%.1f m/s", speed1)
        assertEquals("1.3 m/s", formatted1)

        val speed2 = 0.0f
        val formatted2 = String.format(Locale.KOREA, "%.1f m/s", speed2)
        assertEquals("0.0 m/s", formatted2)
    }

    @Test
    fun testAverageSpeedCalculation() {
        val distance = 300f // 300 meters
        val duration = 200L // 200 seconds
        val avgMps = distance / duration
        assertEquals(1.5f, avgMps, 0.001f)
    }
}
