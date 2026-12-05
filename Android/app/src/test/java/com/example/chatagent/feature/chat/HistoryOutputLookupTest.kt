package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.HistoryOutputLookup
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryOutputLookupTest {
    private val older = HistoryItem(id = "H1", timestamp = 10L)
    private val newer = HistoryItem(id = "H2", timestamp = 20L)
    private val request = QueryRequest(type = "retrieve", outputs = listOf("media"))

    @Test
    fun temporalCandidatesAreProjectedInRecentOrder() {
        assertEquals(listOf("H2", "H1"), HistoryOutputLookup.exactIds(
            request, listOf(older, newer), emptyList(), emptyMap(),
            temporalScopeApplied = true, recencyRequested = false
        ))
    }

    @Test
    fun everyFieldConditionMustHaveSqlEvidence() {
        val condition = QueryCondition("LOCATION", "성수", "성수")
        assertEquals(listOf("H1"), HistoryOutputLookup.exactIds(
            request, listOf(older, newer), listOf(condition), mapOf(condition to setOf("H1")),
            temporalScopeApplied = false, recencyRequested = false
        ))
        assertNull(HistoryOutputLookup.exactIds(
            request, listOf(older, newer), listOf(condition), emptyMap(),
            temporalScopeApplied = true, recencyRequested = false
        ))
    }

    @Test
    fun unsupportedOrUnscopedRequestsKeepExistingRetrieval() {
        assertNull(HistoryOutputLookup.exactIds(
            request, listOf(older), emptyList(), emptyMap(),
            temporalScopeApplied = false, recencyRequested = false
        ))
        assertNull(HistoryOutputLookup.exactIds(
            request.copy(outputs = listOf("record")), listOf(older), emptyList(), emptyMap(),
            temporalScopeApplied = true, recencyRequested = false
        ))
    }

    @Test
    fun sqlLookupKeepsAllFiveCandidatesForSelection() {
        val records = (1..5).map { HistoryItem(id = "H$it", timestamp = it.toLong()) }
        assertEquals(5, HistoryOutputLookup.exactIds(
            request, records, emptyList(), emptyMap(),
            temporalScopeApplied = true, recencyRequested = false
        )?.size)
    }
}
