package com.example.chatagent.feature.history

import com.example.chatagent.feature.history.domain.representativeTrack
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.history.domain.withPlaylistRepresentativeMedia
import com.example.chatagent.feature.history.domain.withRecapturedPlaylistMedia
import com.example.chatagent.capability.music.CapturedMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryRepresentativeTrackTest {
    @Test
    fun `most played track is selected as representative`() {
        val playlist = listOf(
            track("첫 곡", 1),
            track("대표곡", 4),
            track("마지막 곡", 2)
        )

        assertEquals("대표곡", playlist.representativeTrack()?.title)
    }

    @Test
    fun `first recorded track wins when play counts are tied`() {
        val playlist = listOf(
            track("먼저 기록된 곡", 3),
            track("나중에 기록된 곡", 3)
        )

        assertEquals("먼저 기록된 곡", playlist.representativeTrack()?.title)
    }

    @Test
    fun `empty playlist has no representative`() {
        assertNull(emptyList<CapturedMedia>().representativeTrack())
    }

    @Test
    fun `history without captured media is not displayable`() {
        assertFalse(HistoryItem().hasRecordedMedia)
        assertFalse(HistoryItem(mediaTitle = "재생 중인 미디어 없음").hasRecordedMedia)
    }

    @Test
    fun `legacy or playlist metadata is displayable media`() {
        assertTrue(HistoryItem(mediaTitle = "기록된 곡").hasRecordedMedia)
        assertTrue(HistoryItem(playlist = listOf(track("산책 곡", 1))).hasRecordedMedia)
    }

    @Test
    fun `walk representative media fields use most played track`() {
        val record = HistoryItem(
            isWalkRecord = true,
            mediaTitle = "산책 종료 때 재생된 곡",
            mediaArtist = "마지막 아티스트",
            playlist = listOf(
                track("가장 많이 들은 곡", 4).copy(artist = "대표 아티스트", appName = "대표 앱"),
                track("산책 종료 때 재생된 곡", 1).copy(artist = "마지막 아티스트")
            )
        ).withPlaylistRepresentativeMedia()

        assertEquals("가장 많이 들은 곡", record.mediaTitle)
        assertEquals("대표 아티스트", record.mediaArtist)
        assertEquals("대표 앱", record.mediaAppName)
    }

    @Test
    fun `non-walk history keeps its original representative media`() {
        val record = HistoryItem(
            isWalkRecord = false,
            mediaTitle = "직접 기록한 미디어",
            playlist = listOf(track("플레이리스트 곡", 5))
        ).withPlaylistRepresentativeMedia()

        assertEquals("직접 기록한 미디어", record.mediaTitle)
    }

    @Test
    fun `recaptured media replaces matching track and preserves play count`() {
        val saved = track("다시 들을 곡", 3).copy(artist = "아티스트")
        val record = HistoryItem(
            isWalkRecord = true,
            playlist = listOf(saved, track("다른 곡", 1))
        )
        val captured = saved.copy(durationMs = 180_000L, playCount = 1)
        val enriched = captured.copy(
            album = "새 앨범",
            artworkUrl = "https://example.com/art.jpg",
            metadataSource = "ITUNES"
        )

        val updated = record.withRecapturedPlaylistMedia(captured, enriched)!!

        assertEquals(3, updated.playlist.first().playCount)
        assertEquals("새 앨범", updated.playlist.first().album)
        assertEquals("다시 들을 곡", updated.mediaTitle)
    }

    @Test
    fun `recapture appends a different playing track without losing saved music`() {
        val record = HistoryItem(
            isWalkRecord = true,
            playlist = listOf(track("저장된 곡", 1))
        )
        val other = track("다른 곡", 1)

        val updated = record.withRecapturedPlaylistMedia(other, other)
        assertEquals("저장된 곡", updated.mediaTitle)
        assertEquals(listOf(track("저장된 곡", 1), other), updated.playlist)
    }

    private fun track(title: String, playCount: Int) = CapturedMedia(
        title = title,
        hasMedia = true,
        playCount = playCount
    )
}
