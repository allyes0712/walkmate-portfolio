package com.example.chatagent.feature.walking.data

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.capability.music.MusicTrackCanonicalizer

/** 곡 전환 시 거의 완주한 곡만 확정하고 현재 곡은 종료 예외를 위해 보관한다. */
internal class WalkMediaAccumulator(
    private val allowedRemainingMs: Long = 10_000L
) {
    private data class Candidate(
        val media: CapturedMedia,
        val isCommitted: Boolean = false
    )

    private var candidate: Candidate? = null

    fun reset() {
        candidate = null
    }

    /**
     * 곡이 변경되면 이전 곡의 남은 시간을 확인한다.
     * 길이 또는 위치를 제공하지 않는 플레이어는 조기 스킵과 완주를 구별할 수 없으므로 제외한다.
     */
    fun observe(media: CapturedMedia): CapturedMedia? {
        if (!media.hasTrackMetadata()) return null

        val current = candidate
        if (current == null || !current.media.isSameTrack(media)) {
            val completedTrack = current
                ?.takeUnless { it.isCommitted }
                ?.media
                ?.takeIf { it.wasPlayedToEnd(allowedRemainingMs) }
            candidate = Candidate(media = media)
            return completedTrack
        }

        // Repeat-one playback does not change title/artist. Detect the position wrapping
        // from the end back to the beginning and commit the completed play separately.
        // 짧은 곡의 시작·종료 허용 구간이 겹쳐도 정상 재생 중의 연속 관측은 한 번만 센다.
        if (current.media.wasPlayedToEnd(allowedRemainingMs) && media.isRestartAfter(current.media)) {
            candidate = Candidate(media = media)
            return current.media.takeUnless { current.isCommitted }
        }

        // 동일 곡의 최신 재생 위치와 전체 길이를 계속 갱신한다.
        candidate = current.copy(media = media)
        return null
    }

    /**
     * At an explicit walk finish, the currently observed track is kept even when
     * it has not reached the normal threshold.
     */
    fun finish(media: CapturedMedia): List<CapturedMedia> {
        if (!media.hasTrackMetadata()) {
            val completed = candidate
                ?.takeUnless { it.isCommitted }
                ?.media
                ?.takeIf { it.wasPlayedToEnd(allowedRemainingMs) }
            // 기록 저장 실패 후 종료를 재시도해도 직전 곡을 두 번 집계하지 않는다.
            if (completed != null) candidate = Candidate(completed, isCommitted = true)
            return listOfNotNull(completed)
        }
        val completedPrevious = observe(media)

        val current = candidate ?: return listOfNotNull(completedPrevious)
        if (current.isCommitted) return listOfNotNull(completedPrevious)

        candidate = current.copy(isCommitted = true)
        return listOfNotNull(completedPrevious, current.media)
    }

    private fun CapturedMedia.wasPlayedToEnd(allowedRemainingMs: Long): Boolean {
        val duration = durationMs?.takeIf { it > 0L } ?: return false
        val position = positionMs?.takeIf { it >= 0L } ?: return false
        return duration - position.coerceAtMost(duration) <= allowedRemainingMs
    }

    private fun CapturedMedia.isRestartAfter(previous: CapturedMedia): Boolean {
        val before = previous.positionMs ?: return false
        val after = positionMs ?: return false
        return after in 0L..REPLAY_START_WINDOW_MS && after < before
    }

    private companion object {
        const val REPLAY_START_WINDOW_MS = 10_000L
    }
}

internal fun mergeMediaPlayCount(
    playlist: List<CapturedMedia>,
    media: CapturedMedia
): List<CapturedMedia> {
    val index = playlist.indexOfFirst { it.isSameTrack(media) }
    // 반복 곡을 합산해도 A → B → A가 보존되도록 확정 이벤트마다 다음 순번을 붙인다.
    val next = 1 + (playlist.maxOfOrNull { it.walkPlayPositions.lastOrNull() ?: 0 } ?: 0)
    if (index < 0) return playlist + media.copy(playCount = media.playCount.coerceAtLeast(1), walkPlayPositions = listOf(next))

    val existing = playlist[index]
    return playlist.toMutableList().apply {
        this[index] = existing.copy(
            walkPlayPositions = existing.walkPlayPositions + next,
            artworkUrl = media.artworkUrl.ifBlank { existing.artworkUrl },
            playCount = (existing.playCount.coerceAtLeast(1).toLong() + media.playCount.coerceAtLeast(1))
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        )
    }
}

private fun durationsAreCompatible(first: Long?, second: Long?): Boolean =
    first == null || second == null ||
        MusicTrackCanonicalizer.roundedSeconds(first) == MusicTrackCanonicalizer.roundedSeconds(second)

private fun CapturedMedia.isSameTrack(other: CapturedMedia): Boolean =
    title.trim().equals(other.title.trim(), ignoreCase = true) &&
        artist.trim().equals(other.artist.trim(), ignoreCase = true) &&
        durationsAreCompatible(durationMs, other.durationMs)

private fun CapturedMedia.hasTrackMetadata(): Boolean =
    isPermissionGranted && hasMedia && title.isNotBlank() &&
        title != "재생 중인 미디어 없음" && title != "오디오 재생 중 (알림 권한 필요)"

internal fun CapturedMedia.isActivelyPlayingTrack(): Boolean = isPlaying && hasTrackMetadata()
