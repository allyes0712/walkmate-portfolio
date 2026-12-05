package com.example.chatagent.capability.music.metadata

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

internal data class ItunesTrackCandidate(
    val metadata: ItunesTrackMetadata
)

internal object ItunesTrackMatcher {
    fun bestMatch(
        requestedTitle: String,
        requestedArtist: String,
        requestedDurationMs: Long?,
        candidates: List<ItunesTrackCandidate>
    ): ItunesTrackMetadata? {
        if (requestedTitle.isBlank() || requestedArtist.isBlank()) return null

        val normalMatch = candidates
            .map { candidate -> candidate.metadata to score(requestedTitle, requestedArtist, requestedDurationMs, candidate.metadata) }
            .filter { (_, score) -> score.accepted }
            .maxByOrNull { (_, score) -> score.total }
            ?.first
        if (normalMatch != null) return normalMatch

        val normalizedTitle = normalize(requestedTitle)
        if (normalizedTitle.isBlank() || requestedDurationMs == null || requestedDurationMs <= 0L) return null
        return candidates.map { it.metadata }.filter {
            normalize(it.title) == normalizedTitle &&
                it.durationMs != null && it.durationMs > 0L &&
                roundedSeconds(it.durationMs) == roundedSeconds(requestedDurationMs)
        }.singleOrNull()
    }

    private fun score(
        requestedTitle: String,
        requestedArtist: String,
        requestedDurationMs: Long?,
        candidate: ItunesTrackMetadata
    ): MatchScore {
        val requestedTitleNormalized = normalize(requestedTitle)
        val candidateTitleNormalized = normalize(candidate.title)

        val titleScore = when {
            requestedTitleNormalized == candidateTitleNormalized -> 60

            comparableTitle(requestedTitleNormalized) ==
                    comparableTitle(candidateTitleNormalized) -> 50

            requestedTitleNormalized.contains(candidateTitleNormalized) ||
                    candidateTitleNormalized.contains(requestedTitleNormalized) -> 35

            else -> 0
        }

        val requestedArtistNormalized = normalize(requestedArtist)
        val candidateArtistNormalized = normalize(candidate.artist)

        val artistScore = when {
            requestedArtistNormalized == candidateArtistNormalized -> 30

            requestedArtistNormalized.contains(candidateArtistNormalized) ||
                    candidateArtistNormalized.contains(requestedArtistNormalized) -> 22

            artistTokens(requestedArtistNormalized)
                .intersect(artistTokens(candidateArtistNormalized))
                .isNotEmpty() -> 16

            else -> 0
        }

        // 수정: duration 차이를 실제 tolerance로 사용
        val durationDiff = if (
            requestedDurationMs != null &&
            candidate.durationMs != null
        ) {
            abs(requestedDurationMs - candidate.durationMs)
        } else {
            null
        }

        val durationScore = when {
            durationDiff == null -> 0
            durationDiff <= 3_000 -> 10
            durationDiff <= 10_000 -> 5
            else -> 0
        }

        val exactDuration = requestedDurationMs != null && requestedDurationMs > 0L &&
            candidate.durationMs != null && candidate.durationMs > 0L &&
            roundedSeconds(requestedDurationMs) == roundedSeconds(candidate.durationMs)

        val normalMatch =
            titleScore >= 35 &&
                    artistScore >= 22 &&
                    exactDuration

        // 수정: storefront에 따라 제목이 번역/현지화된 경우에만 duration을 강하게 사용
        val localizedTitleMatch =
            titleScore == 0 &&
                    artistScore == 30 &&
                    exactDuration

        return MatchScore(
            total = titleScore + artistScore + durationScore,
            accepted = normalMatch || localizedTitleMatch
        )
    }
    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKD)
        .lowercase(Locale.ROOT)
        .replace(Regex("\\p{M}+"), "")
        .replace('&', ' ')
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    private fun comparableTitle(value: String): String = value
        .replace(Regex("\\b(remaster(ed)?|live|radio edit|single version|album version)\\b.*$"), "")
        .trim()

    private fun artistTokens(value: String): Set<String> = value
        .split(' ')
        .filter { it.length >= 2 }
        .toSet()

    private fun roundedSeconds(durationMs: Long): Long = (durationMs + 500L) / 1_000L

    private data class MatchScore(val total: Int, val accepted: Boolean)
}
