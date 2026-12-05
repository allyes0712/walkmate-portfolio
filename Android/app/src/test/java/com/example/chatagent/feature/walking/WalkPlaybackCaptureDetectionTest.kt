package com.example.chatagent.feature.walking

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.walking.data.isActivelyPlayingTrack
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkPlaybackCaptureDetectionTest {
    @Test
    fun `playing track with metadata can trigger capture request`() {
        assertTrue(track(title = "걷는 동안 듣는 곡", isPlaying = true).isActivelyPlayingTrack())
    }

    @Test
    fun `paused track does not trigger capture request`() {
        assertFalse(track(title = "멈춘 곡", isPlaying = false).isActivelyPlayingTrack())
    }

    @Test
    fun `generic audio fallback does not trigger capture request`() {
        assertFalse(
            track(
                title = "오디오 재생 중 (알림 권한 필요)",
                isPlaying = true
            ).isActivelyPlayingTrack()
        )
    }

    private fun track(title: String, isPlaying: Boolean) = CapturedMedia(
        title = title,
        artist = "아티스트",
        hasMedia = true,
        isPlaying = isPlaying
    )
}
