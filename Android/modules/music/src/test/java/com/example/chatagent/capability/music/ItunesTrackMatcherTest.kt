package com.example.chatagent.capability.music

import com.example.chatagent.capability.music.metadata.ItunesTrackCandidate
import com.example.chatagent.capability.music.metadata.ItunesTrackMatcher
import com.example.chatagent.capability.music.metadata.ItunesTrackMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ItunesTrackMatcherTest {
    @Test
    fun selectsMatchingTitleArtistAndDuration() {
        val expected = metadata(1, "APT.", "ROSÉ & Bruno Mars", 169_917)
        val result = ItunesTrackMatcher.bestMatch(
            requestedTitle = "APT.",
            requestedArtist = "ROSÉ, Bruno Mars",
            requestedDurationMs = 170_000,
            candidates = listOf(
                ItunesTrackCandidate(metadata(2, "APT.", "Karaoke All Stars", 170_100)),
                ItunesTrackCandidate(expected)
            )
        )

        assertEquals(expected, result)
    }

    @Test
    fun acceptsCommonVersionSuffix() {
        val expected = metadata(1, "Dreams (2018 Remaster)", "Fleetwood Mac", 257_800)
        assertEquals(
            expected,
            ItunesTrackMatcher.bestMatch(
                "Dreams",
                "Fleetwood Mac",
                257_800,
                listOf(ItunesTrackCandidate(expected))
            )
        )
    }

    @Test
    fun acceptsUniqueTitleDurationMatchWithDifferentArtistButRejectsMissingArtist() {
        val candidate = ItunesTrackCandidate(metadata(1, "Hello", "Adele", 295_000))
        assertEquals(candidate.metadata, ItunesTrackMatcher.bestMatch("Hello", "Lionel Richie", 295_000, listOf(candidate)))
        assertNull(ItunesTrackMatcher.bestMatch("Hello", "", 295_000, listOf(candidate)))
    }

    @Test
    fun titleDurationFallbackRejectsAmbiguityDifferentTitlesAndDifferentDurations() {
        val candidate = ItunesTrackCandidate(metadata(1, "밤편지", "IU", 253_293))
        assertEquals(candidate.metadata, ItunesTrackMatcher.bestMatch("밤편지", "아이유", 253_000, listOf(candidate)))
        assertNull(ItunesTrackMatcher.bestMatch("밤편지", "아이유", 253_000, listOf(
            candidate, ItunesTrackCandidate(metadata(2, "밤편지", "Other Artist", 253_100))
        )))
        assertNull(ItunesTrackMatcher.bestMatch("다른 제목", "아이유", 253_000, listOf(candidate)))
        assertNull(ItunesTrackMatcher.bestMatch("밤편지", "아이유", 254_000, listOf(candidate)))
        assertNull(ItunesTrackMatcher.bestMatch("밤편지", "아이유", null, listOf(candidate)))
    }

    @Test
    fun acceptsLocalizedTitleOnlyWhenArtistAndRoundedDurationExactlyMatch() {
        val localized = metadata(1, "For Lovers Who Hesitate", "JANNABI", 265_640)

        assertEquals(
            localized,
            ItunesTrackMatcher.bestMatch(
                "주저하는 연인들을 위해",
                "JANNABI",
                265_600,
                listOf(ItunesTrackCandidate(localized))
            )
        )
        assertNull(
            ItunesTrackMatcher.bestMatch(
                "주저하는 연인들을 위해",
                "JANNABI",
                267_000,
                listOf(ItunesTrackCandidate(localized))
            )
        )
    }

    @Test
    fun rejectsLocalizedTitleWhenDurationIsUnavailable() {
        val localized = metadata(1, "Time of Our Life", "DAY6", 205_120)

        assertNull(
            ItunesTrackMatcher.bestMatch(
                "한 페이지가 될 수 있게",
                "DAY6",
                null,
                listOf(ItunesTrackCandidate(localized))
            )
        )
    }

    @Test
    fun rejectsOrdinaryTitleMatchWhenRoundedDurationDiffersOrIsUnavailable() {
        val candidate = ItunesTrackCandidate(metadata(1, "Hello", "Adele", 295_100))

        assertNull(ItunesTrackMatcher.bestMatch("Hello", "Adele", 297_000, listOf(candidate)))
        assertNull(ItunesTrackMatcher.bestMatch("Hello", "Adele", null, listOf(candidate)))
    }

    private fun metadata(id: Long, title: String, artist: String, durationMs: Long) =
        ItunesTrackMetadata(
            title = title,
            artist = artist,
            genre = "Genre $id",
            durationMs = durationMs
        )
}
