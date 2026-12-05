package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.*
import com.example.chatagent.feature.chat.retrieval.temporal.*
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.*
import org.junit.Test

class HistoryCandidatePolicyTest {
    private val records = (1..8).map { HistoryItem(id = "$it", timestamp = it.toLong()) }
    @Test fun emptySqlResultDoesNotExpandToAllHistory() {
        assertTrue(scopeTemporalCandidates(records, emptyList(), true, TemporalQuery(), 5).isEmpty())
        assertEquals(8, scopeTemporalCandidates(records, null, true, TemporalQuery(), null).size)
    }
    @Test fun temporalScopeIsAppliedBeforeRecentLimit() {
        assertEquals(listOf("5", "4"), scopeTemporalCandidates(records, null, true,
            TemporalQuery(hardStartTimestamp = 3, hardEndTimestamp = 6), 2).map { it.id })
    }
    @Test fun recentSemanticSearchKeepsOlderCandidates() {
        assertFalse(shouldLimitRecentCandidates(true, RecencyHint.RECENT, false, true, false))
        assertFalse(shouldLimitRecentCandidates(true, RecencyHint.RECENT, false, false, true))
        assertFalse(shouldLimitRecentCandidates(true, RecencyHint.RECENT, true, false, false))
        assertTrue(shouldLimitRecentCandidates(true, RecencyHint.RECENT, false, false, false))
    }
}
