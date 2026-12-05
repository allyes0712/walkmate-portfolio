package com.example.chatagent.feature.walking

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.walking.data.WalkMediaAccumulator
import com.example.chatagent.feature.walking.data.mergeMediaPlayCount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WalkMediaAccumulatorTest {
    @Test fun repeatedTracksRetainConfirmedOrderAlongsideCounts() {
        val a = track("A", positionMs = 170_000L)
        val b = track("B", positionMs = 170_000L)
        val playlist = listOf(a, b, a).fold(emptyList<CapturedMedia>(), ::mergeMediaPlayCount)
        assertEquals(listOf(1, 3), playlist.first().walkPlayPositions)
        assertEquals(listOf(2), playlist.last().walkPlayPositions)
        assertEquals(2, playlist.first().playCount)
    }

    @Test
    fun `track skipped with more than ten seconds remaining is excluded`() {
        val accumulator = WalkMediaAccumulator()
        val skipped = track("넘긴 곡", positionMs = 120_000L)
        val next = track("다음 곡", positionMs = 0L)

        assertNull(accumulator.observe(skipped))
        assertNull(accumulator.observe(next))
    }

    @Test
    fun `track changed with ten seconds remaining is included`() {
        val accumulator = WalkMediaAccumulator()
        val almostFinished = track("거의 다 들은 곡", positionMs = 170_000L)
        val next = track("다음 곡", positionMs = 0L)

        assertNull(accumulator.observe(almostFinished))
        assertEquals(almostFinished, accumulator.observe(next))
    }

    @Test
    fun `latest playback position is used when track changes`() {
        val accumulator = WalkMediaAccumulator()
        val initial = track("끝까지 들은 곡", positionMs = 120_000L)
        val nearEnd = initial.copy(positionMs = 176_000L)
        val next = track("다음 곡", positionMs = 0L)

        assertNull(accumulator.observe(initial))
        assertNull(accumulator.observe(nearEnd))
        assertEquals(nearEnd, accumulator.observe(next))
    }

    @Test
    fun `track without duration is conservatively excluded on change`() {
        val accumulator = WalkMediaAccumulator()
        val unknownDuration = track("길이 미제공 곡", positionMs = 170_000L).copy(durationMs = null)

        assertNull(accumulator.observe(unknownDuration))
        assertNull(accumulator.observe(track("다음 곡", positionMs = 0L)))
    }

    @Test
    fun `current track is included when walk finishes regardless of remaining time`() {
        val accumulator = WalkMediaAccumulator()
        val current = track("종료 시 듣던 곡", positionMs = 20_000L)

        assertNull(accumulator.observe(current))
        assertEquals(listOf(current), accumulator.finish(current))
        assertEquals(emptyList<CapturedMedia>(), accumulator.finish(current))
    }

    @Test
    fun `near complete previous and new current are both included at finish`() {
        val accumulator = WalkMediaAccumulator()
        val previous = track("거의 끝난 곡", positionMs = 175_000L)
        val current = track("막 시작한 곡", positionMs = 2_000L)

        assertNull(accumulator.observe(previous))
        assertEquals(listOf(previous, current), accumulator.finish(current))
    }

    @Test
    fun `repeat one wrap commits the completed play`() {
        val accumulator = WalkMediaAccumulator()
        val nearEnd = track("반복 곡", positionMs = 178_000L)
        val restarted = nearEnd.copy(positionMs = 2_000L)

        assertNull(accumulator.observe(nearEnd))
        assertEquals(nearEnd, accumulator.observe(restarted))
        assertEquals(listOf(restarted), accumulator.finish(restarted))
    }

    @Test
    fun `same track plays are merged into one item with count`() {
        val track = track("여러 번 들은 곡", positionMs = 178_000L)
        val once = mergeMediaPlayCount(emptyList(), track)
        val twice = mergeMediaPlayCount(once, track.copy(positionMs = 179_000L))

        assertEquals(1, twice.size)
        assertEquals(2, twice.single().playCount)
    }

    @Test
    fun `same title and artist with different known durations stay separate`() {
        val first = track("Intro", positionMs = 89_000L).copy(durationMs = 90_000L)
        val second = track("Intro", positionMs = 119_000L).copy(durationMs = 120_000L)

        val merged = mergeMediaPlayCount(listOf(first), second)

        assertEquals(2, merged.size)
    }

    @Test fun shortTrackProgressAndRepeatedFinishCountOnePlay() {
        val accumulator = WalkMediaAccumulator()
        val short = track("짧은 곡", positionMs = 0).copy(durationMs = 8_000)
        assertNull(accumulator.observe(short))
        val later = short.copy(positionMs = 4_000)
        assertNull(accumulator.observe(later))
        assertEquals(listOf(later), accumulator.finish(later))
        assertEquals(emptyList<CapturedMedia>(), accumulator.finish(later))
    }

    @Test fun permissionPlaceholderAtFinishOnlyCommitsThePreviousTrackOnce() {
        val accumulator = WalkMediaAccumulator()
        val previous = track("실제 곡", positionMs = 178_000)
        val placeholder = track("오디오 재생 중 (알림 권한 필요)", positionMs = 0)
            .copy(isPermissionGranted = false)
        accumulator.observe(previous)
        assertEquals(listOf(previous), accumulator.finish(placeholder))
        assertEquals(emptyList<CapturedMedia>(), accumulator.finish(placeholder))
    }

    @Test fun storedPlayCountCannotWrapAfterAnotherPlay() {
        val item = track("반복 곡", positionMs = 0)
        assertEquals(Int.MAX_VALUE,
            mergeMediaPlayCount(listOf(item.copy(playCount = Int.MAX_VALUE)), item).single().playCount)
    }

    private fun track(title: String, positionMs: Long) = CapturedMedia(
        title = title,
        artist = "아티스트",
        appName = "플레이어",
        isPlaying = true,
        hasMedia = true,
        durationMs = 180_000L,
        positionMs = positionMs
    )
}
