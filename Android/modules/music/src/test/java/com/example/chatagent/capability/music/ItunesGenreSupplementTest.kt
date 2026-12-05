package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.metadata.ItunesMetadataEnricher
import com.example.chatagent.capability.music.metadata.ItunesTrackSupplement
import com.example.chatagent.capability.music.capture.CurrentMediaInfo
import com.example.chatagent.capability.music.capture.MediaTrackIdentity
import org.junit.Assert.assertEquals
import org.junit.Test

class ItunesGenreSupplementTest {
    private val original = CapturedMedia(
        title = "밤편지", artist = "아이유", album = "원본 앨범",
        artworkUrl = "/files/media_artwork/art.png", durationMs = 253000L,
        hasMedia = true, playCount = 3
    )

    @Test
    fun supplementsOnlyRequestedFields() {
        val supplement = ItunesTrackSupplement("K-Pop", "2020-01-01T00:00:00Z", "https://example.com/preview.m4a")
        assertEquals(original.copy(genre = supplement.genre, releaseDate = supplement.releaseDate, previewUrl = supplement.previewUrl),
            ItunesMetadataEnricher.supplementMetadata(original, supplement))
    }

    @Test
    fun preservesPlayerGenreAndMissingMatch() {
        val withGenre = original.copy(genre = "Ballad")
        val supplement = ItunesTrackSupplement("K-Pop", "2020-01-01", "https://example.com/preview.m4a")
        assertEquals(withGenre.copy(releaseDate = supplement.releaseDate, previewUrl = supplement.previewUrl),
            ItunesMetadataEnricher.supplementMetadata(withGenre, supplement))
        assertEquals(original, ItunesMetadataEnricher.supplementMetadata(original, ItunesTrackSupplement("", "")))
        val complete = withGenre.copy(releaseDate = "2019-01-01", previewUrl = "https://example.com/original.m4a")
        assertEquals(complete, ItunesMetadataEnricher.supplementMetadata(complete, supplement))
    }

    @Test
    fun emptyUpdatesPreserveFirstArtworkAndGenre() {
        val previous = CurrentMediaInfo(artworkUrl = "/first.png", genre = "Ballad")
        val merged = MediaTrackIdentity.merge(previous, CurrentMediaInfo())
        assertEquals(previous.artworkUrl, merged.artworkUrl)
        assertEquals(previous.genre, merged.genre)
        assertEquals("/first.png", MediaTrackIdentity.merge(previous, CurrentMediaInfo(artworkUrl = "/later.png")).artworkUrl)
    }
}
