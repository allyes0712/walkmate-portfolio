package com.example.chatagent.feature.chat

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.chat.retrieval.HistoryRequestExecutor
import com.example.chatagent.feature.chat.retrieval.HistoryRequestType
import com.example.chatagent.feature.chat.retrieval.ScoredHistoryCandidate
import com.example.chatagent.feature.chat.retrieval.query.QueryAggregation
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryRequestExecutorTest {
    @Test
    fun retrieveUsesOnlyTopThreeButKeepsFullMatchSet() {
        val records = (1..5).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val ranked = records.reversed().mapIndexed { index, record -> candidate(record, 1f - index * 0.1f) }

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve"),
            scopedRecords = records,
            rankedCandidates = ranked,
            conditions = emptyList(),
            semanticSearchRequested = true,
            temporalScopeApplied = false
        )

        assertEquals(listOf("h5", "h4", "h3"), result.routedHistoryIds)
        assertEquals(5, result.matchedHistoryIds.size)
    }

    @Test
    fun retrieveKeepsTopThreeCandidatesWhenAbsoluteConditionThresholdHasNoStrictMatch() {
        val records = (1..4).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val ranked = records.reversed().mapIndexed { index, record ->
            candidate(record, 0.3f - index * 0.02f)
        }

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve", outputs = listOf("WEATHER")),
            scopedRecords = records,
            rankedCandidates = ranked,
            conditions = listOf(QueryCondition("NOTE", "고양이 만나러 간", "고양이 만나러 간")),
            semanticSearchRequested = false,
            temporalScopeApplied = false
        )

        assertTrue(result.matchedHistoryIds.isEmpty())
        assertEquals(listOf("h4", "h3", "h2"), result.routedHistoryIds)
        assertTrue(result.debug.contains("relaxed=true"))
    }

    @Test
    fun semanticFallbackKeepsCombinedScoreWinnerEvenWhenLowerCandidatesPassStrictThreshold() {
        val records = (1..4).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val ranked = listOf(
            candidate(records[3], 0.44f, matchesAllConditions = false),
            candidate(records[2], 0.40f, matchesAllConditions = true),
            candidate(records[1], 0.38f, matchesAllConditions = true),
            candidate(records[0], 0.36f, matchesAllConditions = true)
        )

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve", outputs = listOf("DATE")),
            scopedRecords = records,
            rankedCandidates = ranked,
            conditions = listOf(QueryCondition("NOTE", "보러간날", "보러간날")),
            semanticSearchRequested = true,
            temporalScopeApplied = false
        )

        assertEquals(listOf("h4", "h3", "h2"), result.routedHistoryIds)
        assertTrue(result.debug.contains("semantic_fallback=true"))
    }

    @Test
    fun retrieveWithSqlEvidenceStillUsesStrictConditionCandidates() {
        val records = (1..4).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val ranked = listOf(
            candidate(records[3], 0.44f, matchesAllConditions = false),
            candidate(records[2], 0.40f, matchesAllConditions = true, sqlMatchedEvidence = listOf("야시장")),
            candidate(records[1], 0.38f, matchesAllConditions = true),
            candidate(records[0], 0.36f, matchesAllConditions = false)
        )

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve", outputs = listOf("DATE")),
            scopedRecords = records,
            rankedCandidates = ranked,
            conditions = listOf(QueryCondition("NOTE", "야시장", "야시장")),
            semanticSearchRequested = true,
            temporalScopeApplied = false
        )

        assertEquals(listOf("h3", "h2"), result.routedHistoryIds)
        assertTrue(result.debug.contains("semantic_fallback=false"))
    }

    @Test
    fun retrieveRoutesTopCandidatesWhenPreviousActiveRanksLower() {
        val records = (1..4).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val ranked = records.reversed().mapIndexed { index, record ->
            candidate(record, 0.8f - index * 0.1f)
        }

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve"),
            scopedRecords = records,
            rankedCandidates = ranked,
            conditions = emptyList(),
            semanticSearchRequested = true,
            temporalScopeApplied = false,
            activeHistoryIds = listOf("h2")
        )

        assertEquals(listOf("h4", "h3", "h2"), result.routedHistoryIds)
        assertTrue(result.debug.contains("retained_active=false"))
    }

    @Test
    fun retrieveKeepsConfirmedActiveWhenItRanksFirst() {
        val records = (1..3).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve"),
            scopedRecords = records,
            rankedCandidates = listOf(records[1], records[2], records[0]).mapIndexed { index, record ->
                candidate(record, 0.8f - index * 0.1f)
            },
            conditions = emptyList(),
            semanticSearchRequested = true,
            temporalScopeApplied = false,
            activeHistoryIds = listOf("h2")
        )

        assertEquals(listOf("h2"), result.routedHistoryIds)
        assertTrue(result.debug.contains("retained_active=true"))
    }

    @Test
    fun retrieveRoutesRankedResultsWithoutStructuredOrSemanticClues() {
        val records = (1..3).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve"),
            scopedRecords = records,
            rankedCandidates = records.reversed().mapIndexed { index, record ->
                candidate(record, 0.8f - index * 0.1f)
            },
            conditions = emptyList(),
            semanticSearchRequested = false,
            temporalScopeApplied = false
        )

        assertEquals(listOf("h3", "h2", "h1"), result.routedHistoryIds)
    }

    @Test
    fun retrieveRoutesNewCandidatesWhenConfirmedActiveIsNotAMatch() {
        val records = (1..4).map { HistoryItem(id = "h$it", timestamp = it.toLong()) }
        val ranked = listOf(records[3], records[2], records[1]).mapIndexed { index, record ->
            candidate(record, 0.8f - index * 0.1f)
        }

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve"),
            scopedRecords = records,
            rankedCandidates = ranked,
            conditions = emptyList(),
            semanticSearchRequested = true,
            temporalScopeApplied = false,
            activeHistoryIds = listOf("h1")
        )

        assertEquals(listOf("h4", "h3", "h2"), result.routedHistoryIds)
        assertTrue(result.debug.contains("retained_active=false"))
    }

    @Test
    fun temporalRetrieveDoesNotRetainPreviousActiveContext() {
        val records = listOf(
            HistoryItem(id = "previous", timestamp = 1L),
            HistoryItem(id = "latest", timestamp = 2L)
        )

        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "retrieve"),
            scopedRecords = records,
            rankedCandidates = listOf(candidate(records[1], 1f)),
            conditions = emptyList(),
            semanticSearchRequested = false,
            temporalScopeApplied = true,
            activeHistoryIds = listOf("previous")
        )

        assertEquals(listOf("latest"), result.routedHistoryIds)
        assertTrue(result.debug.contains("retained_active=false"))
    }

    @Test
    fun existsReturnsCountWithoutRoutingCards() {
        val records = listOf(HistoryItem(id = "h1"), HistoryItem(id = "h2"))
        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "exists"),
            scopedRecords = records,
            rankedCandidates = emptyList(),
            conditions = emptyList(),
            semanticSearchRequested = false,
            temporalScopeApplied = true
        )

        assertEquals(HistoryRequestType.EXISTS, result.type)
        assertTrue(result.routedHistoryIds.isEmpty())
        assertEquals("조건에 맞는 기록이 2개 있어.", result.directAnswer)
    }

    @Test
    fun aggregateTopCountUsesWholeScopedSet() {
        val records = listOf(
            HistoryItem(id = "h1", playlist = listOf(CapturedMedia(title = "백일", artist = "King Gnu", playCount = 2))),
            HistoryItem(id = "h2", playlist = listOf(CapturedMedia(title = "백일", artist = "King Gnu", playCount = 3))),
            HistoryItem(id = "h3", playlist = listOf(CapturedMedia(title = "Creep", artist = "Radiohead", playCount = 1)))
        )
        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(
                type = "aggregate",
                aggregations = listOf(QueryAggregation("top_count", "MEDIA", 1))
            ),
            scopedRecords = records,
            rankedCandidates = emptyList(),
            conditions = emptyList(),
            semanticSearchRequested = false,
            temporalScopeApplied = false
        )

        assertTrue(result.routedHistoryIds.isEmpty())
        assertTrue(result.directAnswer.orEmpty().contains("King Gnu - 백일 5회"))
    }

    @Test
    fun aggregateSumsDistanceAndDurationAcrossAllWalkRecords() {
        val records = listOf(
            HistoryItem(id = "h1", isWalkRecord = true, walkDistanceMeters = 400f, walkDurationSeconds = 660),
            HistoryItem(id = "h2", isWalkRecord = true, walkDistanceMeters = 1600f, walkDurationSeconds = 1740)
        )
        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(
                type = "aggregate",
                outputs = listOf("DISTANCE", "DURATION"),
                aggregations = listOf(QueryAggregation("sum", "DISTANCE"), QueryAggregation("sum", "DURATION"))
            ),
            scopedRecords = records,
            rankedCandidates = emptyList(),
            conditions = emptyList(),
            semanticSearchRequested = false,
            temporalScopeApplied = false
        )

        assertTrue(result.routedHistoryIds.isEmpty())
        assertEquals(2, result.matchedHistoryIds.size)
        assertTrue(result.directAnswer.orEmpty().contains("총 거리: 2.00km"))
        assertTrue(result.directAnswer.orEmpty().contains("총 시간: 40.0분"))
    }

    @Test
    fun summarizeBuildsContextAndNeverRoutesCards() {
        val records = listOf(HistoryItem(id = "h1", note = "야시장 방문"))
        val result = HistoryRequestExecutor.execute(
            request = QueryRequest(type = "summarize"),
            scopedRecords = records,
            rankedCandidates = emptyList(),
            conditions = emptyList(),
            semanticSearchRequested = false,
            temporalScopeApplied = false
        )

        assertTrue(result.routedHistoryIds.isEmpty())
        assertTrue(result.promptContext.orEmpty().contains("note=야시장 방문"))
    }

    private fun candidate(
        record: HistoryItem,
        score: Float,
        matchesAllConditions: Boolean = false,
        sqlMatchedEvidence: List<String> = emptyList()
    ) = ScoredHistoryCandidate(
        historyId = record.id,
        timestamp = record.timestamp,
        semanticQuery = "query",
        combinedScore = score,
        wholeScore = score,
        lexicalScore = 0f,
        fieldScores = emptyMap(),
        sqlMatchedEvidence = sqlMatchedEvidence,
        matchesAllConditions = matchesAllConditions,
        targetScore = null,
        fieldBonusScore = 0f,
        semanticNoteMode = false,
        temporalScore = 0f,
        matchedEvidence = emptyList(),
        matchedFields = emptyList()
    )
}
