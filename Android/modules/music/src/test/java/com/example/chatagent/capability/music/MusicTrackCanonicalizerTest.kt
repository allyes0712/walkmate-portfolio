package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.MusicTrackCanonicalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicTrackCanonicalizerTest {
    @Test
    fun itunesIdIsTheStrongestCanonicalIdentity() {
        assertEquals(
            "itunes:1234",
            MusicTrackCanonicalizer.key("제목", "가수", 200_000L, externalTrackId = 1234L)
        )
    }

    @Test
    fun metadataIdentityRequiresKnownDuration() {
        assertNull(MusicTrackCanonicalizer.key("Title", "Artist", null))
        assertEquals(
            MusicTrackCanonicalizer.key(" Title ", "ARTIST", 180_100L),
            MusicTrackCanonicalizer.key("Title", "artist", 180_300L)
        )
    }

    @Test
    fun metadataMatchRequiresEqualRoundedDuration() {
        assertTrue(
            MusicTrackCanonicalizer.metadataMatches(
                "Song", "Artist", 180_100L,
                " song ", "ARTIST", 180_300L
            )
        )
        assertFalse(
            MusicTrackCanonicalizer.metadataMatches(
                "Song", "Artist", 180_100L,
                "Song", "Artist", 181_000L
            )
        )
    }
}
