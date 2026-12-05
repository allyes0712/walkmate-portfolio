package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.HybridHistoryCandidateScorer
import com.example.chatagent.feature.chat.retrieval.HistoryRequestExecutor
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridHistoryCandidateScorerTest {
    @Test
    fun extractedNoteOverlapDoublesOnlyItsConditionRankingScore() = runBlocking {
        val condition = QueryCondition("NOTE", "야시장 간 날", "야시장 간 날")
        val target = HistoryItem(id = "market", note = "밤에 야시장에 들렀다")
        val other = HistoryItem(id = "other", note = "밤에 카페에 들렀다")
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }
        val result = HybridHistoryCandidateScorer(model).score(
            queryText = "야시장 간 날 언제지?",
            extracted = ExtractedSearchQuery(conditions = listOf(condition)),
            semanticSearchRequested = true,
            records = listOf(other, target),
            storedEmbeddings = listOf(
                StoredHistoryEmbedding(target.id, floatArrayOf(0.75f, 0.661438f), null,
                    floatArrayOf(0.75f, 0.661438f), null, null, model.cacheKey),
                StoredHistoryEmbedding(other.id, floatArrayOf(0.8f, 0.6f), null,
                    floatArrayOf(0.8f, 0.6f), null, null, model.cacheKey)
            ),
            topK = 2
        )

        assertEquals("market", result.first().historyId)
        assertTrue(result[1].conditionScores.getValue("NOTE:야시장 간 날") >
            result.first().conditionScores.getValue("NOTE:야시장 간 날"))
        assertEquals(1.5f, result.first().boostedConditionScores["NOTE:야시장 간 날"] ?: 0f, 0.0001f)
        assertTrue(result[1].boostedConditionScores.isEmpty())

        val withoutExtractedField = HybridHistoryCandidateScorer(model).score(
            queryText = "야시장 간 날 언제지?",
            extracted = ExtractedSearchQuery(),
            semanticEvidence = listOf("야시장 간 날"),
            semanticSearchRequested = true,
            records = listOf(other, target),
            storedEmbeddings = listOf(
                StoredHistoryEmbedding(target.id, floatArrayOf(0.75f, 0.661438f), null,
                    floatArrayOf(0.75f, 0.661438f), null, null, model.cacheKey),
                StoredHistoryEmbedding(other.id, floatArrayOf(0.8f, 0.6f), null,
                    floatArrayOf(0.8f, 0.6f), null, null, model.cacheKey)
            ),
            topK = 2
        )
        assertTrue(withoutExtractedField.all { it.boostedConditionScores.isEmpty() })
    }

    @Test
    fun eventPhraseNormalizedToNoteUsesNoteEmbedding() = runBlocking {
        val question = "야시장 간 날 언제지?"
        val event = QueryCondition("NOTE", "야시장 간 날", "야시장 간 날")
        val target = HistoryItem(id = "market", note = "밤에 포장마차를 방문했다")
        val other = HistoryItem(id = "park", note = "공원에서 산책했다")
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }
        val results = HybridHistoryCandidateScorer(model).score(
            queryText = question,
            extracted = ExtractedSearchQuery(conditions = listOf(event)),
            semanticSearchRequested = true,
            records = listOf(other, target),
            storedEmbeddings = listOf(target to floatArrayOf(1f, 0f), other to floatArrayOf(0f, 1f))
                .map { (record, vector) -> StoredHistoryEmbedding(
                    record.id, vector, null, vector, null, null, model.cacheKey
                ) },
            topK = 2
        )

        assertEquals("market", results.first().historyId)
        assertEquals(1f, results.first().conditionScores["NOTE:야시장 간 날"] ?: 0f, 0.0001f)
    }

    @Test
    fun mediaTokenOverlapDoublesItsConditionScore() = runBlocking {
        val question = "odd들으면서 산책한 날이 언제지?"
        val condition = QueryCondition("MEDIA", "odd들으면서", "odd들으면서")
        val target = HistoryItem(id = "odd-walk", mediaTitle = "Odd (Live)", isWalkRecord = true)
        val distractors = (1..4).map {
            HistoryItem(id = "other-$it", mediaTitle = "Different Song", isWalkRecord = true)
        }
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }
        val embeddings = listOf(
            StoredHistoryEmbedding(target.id, floatArrayOf(0.6f, 0.8f), null, null, null,
                floatArrayOf(0.6f, 0.8f), model.cacheKey)
        ) + distractors.map {
            StoredHistoryEmbedding(it.id, floatArrayOf(1f, 0f), null, null, null,
                floatArrayOf(1f, 0f), model.cacheKey)
        }

        val results = HybridHistoryCandidateScorer(model).score(
            queryText = question,
            extracted = ExtractedSearchQuery(conditions = listOf(condition)),
            records = distractors + target,
            storedEmbeddings = embeddings,
            topK = 3
        )

        assertEquals("odd-walk", results.first().historyId)
        assertTrue(results.first().mediaNameOverlap)
        assertTrue(results.drop(1).all { !it.mediaNameOverlap })
        assertTrue(results[1].fieldScores.getValue("MEDIA") >
            results.first().fieldScores.getValue("MEDIA"))
        assertEquals(1.2f, results.first().mediaRankingScore ?: 0f, 0.0001f)
        assertEquals(1f, results[1].mediaRankingScore ?: 0f, 0.0001f)
        assertTrue(results.first().combinedScore > results[1].combinedScore)
        val routed = HistoryRequestExecutor.execute(
            QueryRequest(type = "retrieve", outputs = listOf("DATE")),
            distractors + target, results, listOf(condition), false, false
        )
        assertEquals("odd-walk", routed.routedHistoryIds.first())
    }

    @Test
    fun mediaNameOverlapStillRoutesCandidateWhenMediaEmbeddingIsMissing() = runBlocking {
        val condition = QueryCondition("MEDIA", "odd들으면서", "odd들으면서")
        val target = HistoryItem(id = "odd-walk", mediaTitle = "Odd", isWalkRecord = true)
        val unrelated = HistoryItem(id = "other-walk", mediaTitle = "Oddity", isWalkRecord = true)
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }

        val candidates = HybridHistoryCandidateScorer(model).score(
            queryText = "odd들으면서 산책한 날이 언제지?",
            extracted = ExtractedSearchQuery(conditions = listOf(condition)),
            records = listOf(unrelated, target),
            storedEmbeddings = emptyList(),
            topK = 3
        )

        assertEquals(listOf("odd-walk"), candidates.map { it.historyId })
        assertFalse(candidates.single().matchesAllConditions)
        val routed = HistoryRequestExecutor.execute(
            QueryRequest(type = "retrieve", outputs = listOf("DATE")),
            listOf(unrelated, target), candidates, listOf(condition), false, false
        )
        assertEquals(listOf("odd-walk"), routed.routedHistoryIds)
    }

    @Test
    fun mediaConditionEmbeddingBeatsWholeQuestionWhenNoTitleOverlapExists() = runBlocking {
        val question = "odd들으면서 산책한 날이 언제지?"
        val condition = QueryCondition("MEDIA", "odd들으면서", "odd들으면서")
        val walk = QueryCondition("ACTIVITY", "산책한", "산책한")
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = when (text) {
                question -> floatArrayOf(1f, 0f)
                "odd들으면서" -> floatArrayOf(0f, 1f)
                else -> error("Unexpected query: $text")
            }
        }
        val target = HistoryItem(id = "odd-walk", mediaTitle = "Odd (Live)", isWalkRecord = true)
        val distractors = (1..4).map { HistoryItem(id = "other-$it", mediaTitle = "Different Song", isWalkRecord = true) }
        val embeddings = listOf(
            StoredHistoryEmbedding(target.id, floatArrayOf(0f, 1f), null, null, null,
                floatArrayOf(0f, 1f), model.cacheKey)
        ) + distractors.map {
            StoredHistoryEmbedding(it.id, floatArrayOf(1f, 0f), null, null, null,
                floatArrayOf(1f, 0f), model.cacheKey)
        }

        val results = HybridHistoryCandidateScorer(model).score(
            queryText = question,
            extracted = ExtractedSearchQuery(conditions = listOf(condition, walk)),
            records = distractors + target,
            storedEmbeddings = embeddings,
            sqlConditionMatches = mapOf(walk to (distractors + target).map { it.id }.toSet()),
            topK = 3
        )

        assertEquals("odd-walk", results.first().historyId)
        assertTrue(results.first().conditionScores.getValue("MEDIA:odd들으면서") >
            results.last().conditionScores.getValue("MEDIA:odd들으면서"))
        assertFalse(results.first().matchesAllConditions)
        val routed = HistoryRequestExecutor.execute(
            QueryRequest(type = "retrieve", outputs = listOf("DATE")),
            distractors + target, results, listOf(condition, walk), false, false
        )
        assertEquals("odd-walk", routed.routedHistoryIds.first())
    }

    @Test
    fun keepsWeatherConditionScoreButDoesNotUseItAsStrictMembership() = runBlocking {
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = when (text) {
                "흐린 날에 산책한 적 있어?" -> floatArrayOf(0.5f, 0.5f)
                "흐린 날" -> floatArrayOf(1f, 0f)
                else -> floatArrayOf(0f, 1f)
            }
        }
        val record = HistoryItem(id = "cloudy", weather = "흐림", isWalkRecord = true)

        val result = HybridHistoryCandidateScorer(model).score(
            queryText = "흐린 날에 산책한 적 있어?",
            extracted = ExtractedSearchQuery(
                conditions = listOf(
                    QueryCondition("WEATHER", "흐린 날", "흐린 날"),
                    QueryCondition("ACTIVITY", "산책한", "산책한")
                )
            ),
            records = listOf(record),
            storedEmbeddings = listOf(
                StoredHistoryEmbedding(
                    historyId = record.id,
                    wholeEmbedding = floatArrayOf(0.5f, 0.5f),
                    locationEmbedding = null,
                    noteEmbedding = null,
                    weatherEmbedding = floatArrayOf(1f, 0f),
                    mediaEmbedding = null,
                    modelKey = model.cacheKey
                )
            ),
            sqlConditionMatches = mapOf(
                QueryCondition("ACTIVITY", "산책한", "산책한") to setOf(record.id)
            )
        ).single()

        assertEquals(1f, result.conditionScores["WEATHER:흐린 날"] ?: 0f, 0.0001f)
        // WEATHER는 구조화 필드이므로 높은 cosine은 순위에만 반영되고,
        // Room weather 조건이 직접 일치하지 않으면 집계 대상에는 포함되지 않는다.
        assertFalse(result.matchesAllConditions)
    }

    @Test
    fun doesNotReturnArbitraryZeroScoreCandidatesWithoutEmbeddings() = runBlocking {
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }

        val results = HybridHistoryCandidateScorer(model).score(
            queryText = "야시장 간 날",
            extracted = ExtractedSearchQuery(
                conditions = listOf(QueryCondition("NOTE", "야시장 간 날", "야시장 간 날"))
            ),
            records = listOf(
                HistoryItem(id = "unrelated-1", note = "공원 산책"),
                HistoryItem(id = "unrelated-2", note = "카페 방문")
            ),
            storedEmbeddings = emptyList()
        )

        assertTrue(results.isEmpty())
    }

    @Test
    fun keepsLexicalSqlCandidateWhenStoredEmbeddingIsMissing() = runBlocking {
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }
        val record = HistoryItem(
            id = "matched-date-record",
            timestamp = 1_000L,
            note = "저녁에 야시장에 들렀다가 산책함"
        )

        val results = HybridHistoryCandidateScorer(model).score(
            queryText = "야시장 간 날",
            extracted = ExtractedSearchQuery(
                conditions = listOf(QueryCondition("NOTE", "야시장", "야시장"))
            ),
            records = listOf(record),
            storedEmbeddings = emptyList()
        )

        assertEquals(listOf("matched-date-record"), results.map { it.historyId })
        assertEquals(1f, results.single().lexicalScore, 0.0001f)
        assertTrue(results.single().fieldScores.isEmpty())
    }

    @Test
    fun rawUserQueryDrivesWholeAndFieldRanking() = runBlocking {
        val rawQuery = "그때가 언제지?"
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray =
                if (text == rawQuery) floatArrayOf(1f, 0f) else floatArrayOf(0f, 1f)
        }
        val target = HistoryItem(id = "night-market", note = "야시장에서 양꼬치를 먹었다")
        val other = HistoryItem(id = "other", note = "공원에서 산책했다")

        val results = HybridHistoryCandidateScorer(model).score(
            queryText = rawQuery,
            extracted = ExtractedSearchQuery(),
            semanticEvidence = listOf("야시장 간 날"),
            records = listOf(other, target),
            storedEmbeddings = listOf(
                StoredHistoryEmbedding("night-market", floatArrayOf(1f, 0f), null, floatArrayOf(1f, 0f), null, null, model.cacheKey),
                StoredHistoryEmbedding("other", floatArrayOf(0f, 1f), null, floatArrayOf(0f, 1f), null, null, model.cacheKey)
            )
        )

        assertEquals("night-market", results.first().historyId)
        assertEquals(rawQuery, results.first().semanticQuery)
        assertEquals(1f, results.first().wholeScore ?: 0f, 0.0001f)
        assertEquals(1f, results.first().fieldScores["NOTE"] ?: 0f, 0.0001f)
    }

    @Test
    fun semanticClassificationUsesFullQueryAndNoteAsCoreScore() = runBlocking {
        val rawQuery = "야시장 간 날이 언제지?"
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = when (text) {
                rawQuery, "야시장" -> floatArrayOf(1f, 0f)
                else -> error("semantic-note mode must embed the original query: $text")
            }
        }
        val target = HistoryItem(id = "night-market", note = "야시장에서 양꼬치를 먹었다")
        val wholeOnlyDistractor = HistoryItem(id = "whole-only", note = "공원 산책")

        val results = HybridHistoryCandidateScorer(model).score(
            queryText = rawQuery,
            extracted = ExtractedSearchQuery(
                conditions = listOf(QueryCondition("NOTE", "야시장", "야시장"))
            ),
            semanticSearchRequested = true,
            records = listOf(wholeOnlyDistractor, target),
            storedEmbeddings = listOf(
                StoredHistoryEmbedding(
                    historyId = "night-market",
                    wholeEmbedding = floatArrayOf(0.2f, 0.98f),
                    locationEmbedding = null,
                    noteEmbedding = floatArrayOf(1f, 0f),
                    weatherEmbedding = null,
                    mediaEmbedding = null,
                    modelKey = model.cacheKey
                ),
                StoredHistoryEmbedding(
                    historyId = "whole-only",
                    wholeEmbedding = floatArrayOf(1f, 0f),
                    locationEmbedding = null,
                    noteEmbedding = floatArrayOf(0f, 1f),
                    weatherEmbedding = null,
                    mediaEmbedding = floatArrayOf(1f, 0f),
                    modelKey = model.cacheKey
                )
            )
        )

        assertEquals("night-market", results.first().historyId)
        assertEquals(rawQuery, results.first().semanticQuery)
        assertTrue(results.first().semanticNoteMode)
        assertEquals(1f, results.first().targetScore ?: 0f, 0.0001f)
        assertEquals(1f, results.first().fieldBonusScore, 0.0001f)
    }
}
