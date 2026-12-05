package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.ArtworkTrackIdentity
import org.junit.Assert.*
import org.junit.Test

class ArtworkTrackIdentityTest {
    @Test fun lateIdAndArtistDoNotChangeTrack() {
        val first = ArtworkTrackIdentity("", "Song", "")
        val updated = ArtworkTrackIdentity("id1", "Song", "Artist")
        assertTrue(first.matches(updated))
        assertEquals(updated, first.merge(updated))
    }

    @Test fun differentTrackDoesNotReuseArtwork() {
        val first = ArtworkTrackIdentity("id1", "Song", "Artist")
        assertFalse(first.matches(first.copy(mediaId = "id2")))
        assertFalse(first.matches(first.copy(title = "Another song")))
        assertFalse(first.matches(first.copy(artist = "Another artist")))
    }

    @Test fun sameIdWithTemporarilyMissingTextStillMatches() {
        val first = ArtworkTrackIdentity("id1", "Song", "Artist")
        assertTrue(first.matches(ArtworkTrackIdentity("id1", "", "")))
        assertFalse(first.matches(ArtworkTrackIdentity("", "", "")))
    }
}
