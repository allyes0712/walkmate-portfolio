package com.example.chatagent.feature.memory

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import com.example.chatagent.feature.memory.profile.ProfileTimestampRecovery
import com.example.chatagent.feature.memory.profile.AtomicMemoryTimePolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileTimestampRecoveryTest {
    @Test fun effectiveTimePrefersLinkedHistoryThenChatThenExtraction() {
        assertEquals(100L, AtomicMemoryTimePolicy.resolve(100L, 200L, 300L))
        assertEquals(200L, AtomicMemoryTimePolicy.resolve(null, 200L, 300L))
        assertEquals(300L, AtomicMemoryTimePolicy.resolve(null, null, 300L))
        assertEquals(200L, AtomicMemoryTimePolicy.resolve(0L, 200L, 300L))
    }

    @Test fun orphanedRecentCurrentUsesClaimTimeButOldClaimStaysStale() {
        val now = 10 * ProfilePostProcessor.CURRENT_REVIEW_MS
        fun entry(id: String) = ProfileEntryEntity(id, "HEALTH", "건강", "cold", "감기",
            "current", "감기", "감기가 오래가고 있다", "stale", "[\"$id\"]", null, now)
        val entries = listOf(entry("recent"), entry("old"))
        assertEquals(listOf("recent", "old"), ProfileTimestampRecovery.sourceClaimIds(entries))
        val restored = ProfileTimestampRecovery.evaluate(entries,
            mapOf("recent" to now - 1000, "old" to now - ProfilePostProcessor.CURRENT_REVIEW_MS - 1), now)
        assertEquals("active", restored[0].status)
        assertEquals(now - 1000, restored[0].latestSourceMessageAt)
        assertEquals("stale", restored[1].status)
    }

    @Test fun linkedHistoryOverridesPreviouslyStoredChatTime() {
        val now = 10 * ProfilePostProcessor.CURRENT_REVIEW_MS
        val entry = ProfileEntryEntity("linked", "ACTIVITY", "활동", "walk", "산책",
            "current", "산책", "요즘 산책 중이다", "active", "[\"claim\"]", now - 1000, now)
        val result = ProfileTimestampRecovery.evaluate(listOf(entry),
            mapOf("claim" to now - ProfilePostProcessor.CURRENT_REVIEW_MS - 1), now).single()
        assertEquals("stale", result.status)
    }
}
