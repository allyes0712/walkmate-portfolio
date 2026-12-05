package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.buildSqlFallbackCandidates
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.LightweightContextUpdater
import com.example.chatagent.feature.chat.retrieval.HistoryRequestExecutor
import com.example.chatagent.feature.chat.retrieval.condition.LocationConditionScope
import com.example.chatagent.feature.chat.retrieval.query.QueryAggregation
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.*
import org.junit.Test

class LocationConditionScopeTest {
    private val location = QueryCondition("LOCATION", "낙성대", "낙성대")
    private val walk = QueryCondition("ACTIVITY", "산책", "산책")
    private val note = QueryCondition("NOTE", "고양이", "고양이")

    @Test fun addressAndAliasHitsAreOneBooleanMembershipPerHistory() {
        val scope = LocationConditionScope.resolve(
            listOf("address", "alias", "both", "both", "other"), listOf(location),
            mapOf(location to setOf("address", "alias", "both", "outside-temporal-scope")), false
        )
        assertEquals(setOf("address", "alias", "both"), scope.historyIds)
        assertTrue(scope.applied)
        assertTrue(scope.sqlOnly)
    }

    @Test fun locationAndActivityUseIntersectionNotUnion() {
        val scope = LocationConditionScope.resolve(
            listOf("walk-here", "photo-here", "walk-elsewhere"), listOf(location, walk),
            mapOf(location to setOf("walk-here", "photo-here"), walk to setOf("walk-here", "walk-elsewhere")), false
        )
        assertEquals(setOf("walk-here"), scope.historyIds)
        assertTrue(scope.sqlOnly)
    }

    @Test fun twoLocationConditionsAreBothRequiredButEachCanMatchAnyAlias() {
        val second = QueryCondition("LOCATION", "공원", "공원")
        val scope = LocationConditionScope.resolve(
            listOf("both", "first", "second"), listOf(location, second),
            mapOf(location to setOf("both", "first"), second to setOf("both", "second")), false
        )
        assertEquals(setOf("both"), scope.historyIds)
    }

    @Test fun semanticNoteCanBeRankedOnlyInsideMatchingLocation() {
        val scope = LocationConditionScope.resolve(
            listOf("here", "elsewhere"), listOf(location, note),
            mapOf(location to setOf("here"), note to emptySet()), true
        )
        assertEquals(setOf("here"), scope.historyIds)
        assertFalse(scope.sqlOnly)
    }

    @Test fun semanticDateEvidenceKeepsEmbeddingEvenWithOnlyLocationField() {
        val scope = LocationConditionScope.resolve(
            listOf("here"), listOf(location), mapOf(location to setOf("here")), true
        )
        assertFalse(scope.sqlOnly)
        assertEquals(setOf("here"), scope.historyIds)
    }

    @Test fun noLocationLeavesExistingNoteSearchAlone() {
        val scope = LocationConditionScope.resolve(listOf("a", "b"), listOf(note), emptyMap(), true)
        assertEquals(setOf("a", "b"), scope.historyIds)
        assertFalse(scope.applied)
        assertFalse(scope.sqlOnly)
    }

    @Test fun countUsesAllMatchingHistoriesWithoutCardTopKOrEmbedding() {
        val records = (1..8).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val matches = mapOf(location to records.map { it.id }.toSet())
        val scope = LocationConditionScope.resolve(records.map { it.id }, listOf(location), matches, false)
        val candidates = buildSqlFallbackCandidates(records.filter { it.id in scope.historyIds }, listOf(location), matches)
        val result = HistoryRequestExecutor.execute(
            QueryRequest(type = "aggregate", aggregations = listOf(QueryAggregation("count", "RECORD"))),
            records, candidates + candidates, listOf(location), false, false
        )
        assertEquals("기록은 8개야.", result.directAnswer)
        assertEquals(8, result.matchedHistoryIds.size)
        assertTrue(result.routedHistoryIds.isEmpty())
        assertTrue(candidates.all { it.wholeScore == null && it.matchesAllConditions })
    }

    @Test fun zeroLocationDoesNotRestoreManualOrLexicalCandidate() {
        val records = listOf(HistoryItem(id = "old", locationAddress = "봉천동", note = "낙성대"))
        val scope = LocationConditionScope.resolve(listOf("old"), listOf(location), emptyMap(), false)
        val result = HistoryRequestExecutor.execute(
            QueryRequest(type = "retrieve"), records.filter { it.id in scope.historyIds },
            emptyList(), listOf(location), false, false, listOf("old")
        )
        val context = LightweightContextUpdater.update(
            userMessage = "낙성대 기록 보여줘", histories = records,
            previous = ConversationContext(activeHistoryIds = listOf("old")), manualHistoryId = "old",
            structuredHistoryIds = result.routedHistoryIds, blockUnscopedFallback = scope.applied
        )
        assertTrue(scope.historyIds.isEmpty())
        assertTrue(context.context.activeHistoryIds.isEmpty())
        assertTrue(context.context.candidateHistoryIds.isEmpty())
    }
}
