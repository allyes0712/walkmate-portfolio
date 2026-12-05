package com.example.chatagent.feature.walking

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.walking.domain.WalkState
import com.example.chatagent.feature.walking.service.WalkNotificationFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class WalkNotificationFormatterTest {
    @Test
    fun `active walk formats distance time speed and play counts`() {
        val text = WalkNotificationFormatter.format(
            WalkState(
                totalDistanceMeters = 125.9f,
                durationSeconds = 65L,
                currentSpeedMps = 1.25f,
                isTrackingActive = true,
                playlist = listOf(
                    CapturedMedia(title = "A", artist = "Artist", playCount = 2),
                    CapturedMedia(title = "B", artist = "Artist", playCount = 1)
                )
            )
        )

        assertEquals("산책 기록 중", text.title)
        assertEquals("125m · 1분 5초 · 1.3 m/s · 2곡 3회", text.content)
    }

    @Test
    fun `paused walk has paused title and no music suffix`() {
        val text = WalkNotificationFormatter.format(
            WalkState(durationSeconds = 8L, isTrackingActive = true, isPaused = true)
        )

        assertEquals("산책 일시정지 중", text.title)
        assertEquals("0m · 8초 · 0.0 m/s", text.content)
    }
}
