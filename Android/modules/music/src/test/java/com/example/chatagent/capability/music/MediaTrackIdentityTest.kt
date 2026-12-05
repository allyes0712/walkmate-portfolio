package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.MediaTrackIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTrackIdentityTest {
    @Test
    fun sameMetadataRemainsSameWhenMediaIdAppears() {
        val initial = media(title = " Creep ", artist = "Radiohead")
        val enriched = media(mediaId = "youtube-id", title = "creep", artist = "RADIOHEAD")

        assertTrue(MediaTrackIdentity.isSameTrack(initial, enriched))
    }

    @Test
    fun changedTitleAndIdIsDifferentTrack() {
        val first = media(mediaId = "one", title = "Creep", artist = "Radiohead")
        val second = media(mediaId = "two", title = "Karma Police", artist = "Radiohead")

        assertFalse(MediaTrackIdentity.isSameTrack(first, second))
    }

    @Test
    fun sameTitleAndArtistWithDifferentKnownDurationIsDifferentTrack() {
        val first = media(title = "Intro", artist = "Artist").copy(durationMs = 90_000L)
        val second = media(title = "Intro", artist = "Artist").copy(durationMs = 120_000L)

        assertFalse(MediaTrackIdentity.isSameTrack(first, second))
    }

    @Test
    fun keyRequiresUsableMetadata() {
        assertEquals(null, MediaTrackIdentity.keyOrNull(media(title = "", artist = "")))
    }

    @Test
    fun positionReturningFromTrackEndToStartIsReplay() {
        val nearEnd = media(title = "Creep", artist = "Radiohead").copy(
            durationMs = 210_000L,
            playbackPositionMs = 205_000L
        )
        val restarted = nearEnd.copy(playbackPositionMs = 1_000L)

        assertTrue(MediaTrackIdentity.isReplayBoundary(nearEnd, restarted))
    }

    @Test
    fun ordinaryBackwardSeekIsNotReplay() {
        val middle = media(title = "Creep", artist = "Radiohead").copy(
            durationMs = 210_000L,
            playbackPositionMs = 100_000L
        )
        val seeked = middle.copy(playbackPositionMs = 1_000L)

        assertFalse(MediaTrackIdentity.isReplayBoundary(middle, seeked))
    }

    private fun media(
        mediaId: String = "",
        title: String,
        artist: String
    ) = CurrentMediaInfo(
        sourcePackage = "com.google.android.apps.youtube.music",
        mediaId = mediaId,
        title = title,
        artist = artist,
        playbackState = "PLAYING",
        hasMedia = true
    )
}
