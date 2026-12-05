package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePostProcessorTest {
    private fun entry(type: String, status: String, spokenAt: Long?) = ProfileEntryEntity(
        "$type-$status", "l1", "주제", "l2", "세부", type, "대상", "내용", status,
        "[\"claim\"]", spokenAt, 9_999L
    )

    @Test fun currentExpiresExactlySevenDaysAfterSourceMessage() {
        val sourceAt = 1_000L
        val dueAt = sourceAt + ProfilePostProcessor.CURRENT_REVIEW_MS
        val current = entry("current", "active", sourceAt)
        assertEquals(dueAt, ProfilePostProcessor.reviewAt(current.type, current.latestSourceMessageAt))
        assertEquals("active", ProfilePostProcessor.status(current, dueAt - 1))
        assertEquals("stale", ProfilePostProcessor.status(current, dueAt))
        assertEquals("stale", ProfilePostProcessor.evaluate(current, dueAt).status)
        assertEquals(sourceAt, ProfilePostProcessor.evaluate(current, dueAt).latestSourceMessageAt)
        assertEquals("stale", ProfilePostProcessor.status(entry("current", "active", null), sourceAt))
    }

    @Test fun preferenceDoesNotExpireAndConflictsRequireReview() {
        val now = 20 * ProfilePostProcessor.CURRENT_REVIEW_MS
        val preference = entry("preference", "active", 1L)
        val expiredCurrent = entry("current", "active", 1L)
        val conflict = entry("preference", "conflict", 1L)
        val superseded = entry("preference", "superseded", 1L)
        assertEquals("active", ProfilePostProcessor.status(preference, now))
        assertEquals("conflict", ProfilePostProcessor.status(conflict, now))
        assertEquals("superseded", ProfilePostProcessor.status(superseded, now))
        assertEquals(listOf(preference), ProfilePostProcessor.activeEntries(
            listOf(preference, expiredCurrent, conflict, superseded), now))
    }
}
