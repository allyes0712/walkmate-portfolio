package com.example.chatagent.capability.music

import java.text.Normalizer
import java.util.Locale

/** Stable content identity shared by walk capture and playback analysis. */
object MusicTrackCanonicalizer {
    fun key(
        title: String,
        artist: String,
        durationMs: Long?,
        externalTrackId: Long? = null
    ): String? {
        externalTrackId?.takeIf { it >= 0L }?.let { return "itunes:$it" }
        val normalizedTitle = normalize(title)
        val normalizedArtist = normalize(artist)
        if (normalizedTitle.isBlank() || normalizedArtist.isBlank()) return null
        val duration = durationMs?.takeIf { it > 0L }?.let(::roundedSeconds) ?: return null
        return "metadata:$normalizedArtist|$normalizedTitle|$duration"
    }

    fun metadataMatches(
        firstTitle: String,
        firstArtist: String,
        firstDurationMs: Long?,
        secondTitle: String,
        secondArtist: String,
        secondDurationMs: Long?
    ): Boolean {
        if (normalize(firstTitle) != normalize(secondTitle) ||
            normalize(firstArtist) != normalize(secondArtist)
        ) return false
        return firstDurationMs != null && secondDurationMs != null &&
            roundedSeconds(firstDurationMs) == roundedSeconds(secondDurationMs)
    }

    fun roundedSeconds(durationMs: Long): Long = (durationMs + 500L) / 1_000L

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")
}
