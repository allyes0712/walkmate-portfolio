package com.example.chatagent.capability.music.capture

/** Builds and compares stable identities from MediaSession metadata that may arrive in stages. */
object MediaTrackIdentity {
    fun keyOrNull(media: CurrentMediaInfo): String? {
        if (!media.hasMedia || media.sourcePackage.isBlank()) return null
        val mediaId = media.mediaId.normalized()
        if (mediaId.isNotBlank()) return "${media.sourcePackage}|id:$mediaId"

        val title = media.title.normalized()
        val artist = media.artist.normalized()
        if (title.isBlank() && artist.isBlank()) return null
        return "${media.sourcePackage}|meta:$title|$artist"
    }

    fun isSameTrack(first: CurrentMediaInfo, second: CurrentMediaInfo): Boolean {
        if (first.sourcePackage.isBlank() ||
            !first.sourcePackage.equals(second.sourcePackage, ignoreCase = true)
        ) return false

        val firstTitle = first.title.normalized()
        val secondTitle = second.title.normalized()
        val firstArtist = first.artist.normalized()
        val secondArtist = second.artist.normalized()

        // Title/artist equality wins even when MediaSession publishes mediaId later.
        val hasComparableTitle = firstTitle.isNotBlank() && secondTitle.isNotBlank()
        val artistsCompatible = firstArtist == secondArtist ||
            firstArtist.isBlank() || secondArtist.isBlank()
        val durationsCompatible = first.durationMs == null || second.durationMs == null ||
            roundedSeconds(first.durationMs) == roundedSeconds(second.durationMs)
        if (hasComparableTitle && firstTitle == secondTitle && artistsCompatible && durationsCompatible) {
            return true
        }

        val firstId = first.mediaId.normalized()
        val secondId = second.mediaId.normalized()
        return firstId.isNotBlank() && firstId == secondId
    }

    fun merge(previous: CurrentMediaInfo, latest: CurrentMediaInfo): CurrentMediaInfo = latest.copy(
        sourcePackage = latest.sourcePackage.ifBlank { previous.sourcePackage },
        sourceAppName = latest.sourceAppName.ifBlank { previous.sourceAppName },
        mediaId = latest.mediaId.ifBlank { previous.mediaId },
        title = latest.title.ifBlank { previous.title },
        artist = latest.artist.ifBlank { previous.artist },
        album = latest.album.ifBlank { previous.album },
        // 수정: 같은 곡의 첫 이미지와 이미 받은 장르는 빈 갱신으로 지우지 않는다.
        artworkUrl = previous.artworkUrl.ifBlank { latest.artworkUrl },
        genre = latest.genre.ifBlank { previous.genre },
        durationMs = latest.durationMs ?: previous.durationMs
    )

    /** Distinguishes repeat-one playback from an ordinary seek using the known track end. */
    fun isReplayBoundary(previous: CurrentMediaInfo, current: CurrentMediaInfo): Boolean {
        if (!isSameTrack(previous, current)) return false
        val previousPosition = previous.playbackPositionMs ?: return false
        val currentPosition = current.playbackPositionMs ?: return false
        val duration = current.durationMs ?: previous.durationMs ?: return false
        val wasNearEnd = previousPosition >= (duration - REPLAY_END_TOLERANCE_MS).coerceAtLeast(0L)
        return duration >= MIN_REPLAY_DURATION_MS &&
            wasNearEnd &&
            currentPosition <= REPLAY_START_TOLERANCE_MS &&
            currentPosition < previousPosition
    }

    private fun String.normalized(): String = trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")

    private fun roundedSeconds(durationMs: Long): Long = (durationMs + 500L) / 1_000L

    private const val REPLAY_END_TOLERANCE_MS = 15_000L
    private const val REPLAY_START_TOLERANCE_MS = 5_000L
    private const val MIN_REPLAY_DURATION_MS = 30_000L
}
