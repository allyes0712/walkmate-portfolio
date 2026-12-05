package com.example.colorfind

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TodayColorFindCompletionTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 9, 15)
    private val timestamp = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test fun completionFollowsMatchingPhotoEvidence() {
        val success = ColorFindEvidence(timestamp, "#397FE7", true, hasPhoto = true)
        assertTrue(TodayColorFindCompletion.wasFound("#397FE7", listOf(success), today, zone))
        assertFalse(TodayColorFindCompletion.wasFound("#397FE7",
            listOf(success.copy(hasPhoto = false, matched = null)), today, zone))
        assertFalse(TodayColorFindCompletion.wasFound("#397FE7",
            listOf(success.copy(eligible = false)), today, zone))
        assertFalse(TodayColorFindCompletion.wasFound("#397FE7",
            listOf(success.copy(timestampMillis = timestamp - 24 * 60 * 60 * 1000L)), today, zone))
    }
}
