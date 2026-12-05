package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.retrieval.ChatHistoryStore
import com.example.chatagent.feature.chat.retrieval.HistorySearchCoordinator
import com.example.chatagent.feature.chat.retrieval.HistorySearchMode
import com.example.chatagent.feature.chat.retrieval.HistorySearchResult
import com.example.chatagent.feature.chat.retrieval.HybridHistorySearchResult
import com.example.chatagent.feature.chat.retrieval.ScoredHistoryCandidate
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorySearchCoordinatorTest {
    @Test
    fun ordinarySearchAutomaticallyIndexesUnseenHistory() = runBlocking {
        val record = HistoryItem(id = "walk", locationAddress = "성수동", note = "야시장 방문", weather = "맑음")
        val store = FakeHistoryStore(listOf(record), emptyList())
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = floatArrayOf(1f, 0f)
        }

        val results = HistorySearchCoordinator(store).searchHybridCandidates(
            queryText = "야시장", extracted = ExtractedSearchQuery(),
            temporal = TemporalQuery(), model = model, topK = 1
        )

        assertEquals(listOf("walk"), store.rebuiltIds)
        assertEquals(listOf("walk"), results.map { it.historyId })
        assertEquals(setOf("LOCATION", "NOTE", "WEATHER"), results.single().fieldScores.keys)
    }

    @Test
    fun eventNoteRebuildsMissingVectorAndFindsCandidate() = runBlocking {
        val target = HistoryItem(id = "market", note = "밤에 야시장에 들렀다")
        val other = HistoryItem(id = "park", note = "낮에 공원에 갔다")
        val store = FakeHistoryStore(listOf(other, target), emptyList())
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray =
                if (text.contains("야시장")) floatArrayOf(1f, 0f) else floatArrayOf(0f, 1f)
        }

        val results = HistorySearchCoordinator(store).searchHybridCandidates(
            queryText = "야시장 간 날 언제지?",
            extracted = ExtractedSearchQuery(conditions = listOf(QueryCondition("NOTE", "야시장 간 날", "야시장 간 날"))),
            semanticSearchRequested = true,
            temporal = TemporalQuery(), model = model, topK = 2
        )

        assertEquals(setOf("market", "park"), store.rebuiltIds.toSet())
        assertEquals("market", results.first().historyId)
        assertTrue(results.first().fieldScores.containsKey("NOTE"))
    }

    @Test
    fun mediaSearchRebuildsOnlyMissingMediaVectorsBeforeScoring() = runBlocking {
        val target = HistoryItem(id = "odd", mediaTitle = "Odd", isWalkRecord = true)
        val other = HistoryItem(id = "other", mediaTitle = "Another Song", isWalkRecord = true)
        val store = FakeHistoryStore(listOf(target, other), emptyList())
        val model = object : TextEmbeddingModel {
            override val cacheKey = "media-model"
            override suspend fun embed(text: String): FloatArray =
                if (text.contains("Odd", ignoreCase = true)) floatArrayOf(1f, 0f) else floatArrayOf(0f, 1f)
        }
        val result = HistorySearchCoordinator(store).searchHybridCandidates(
            queryText = "odd들으면서 산책한 날 언제야?",
            extracted = ExtractedSearchQuery(conditions = listOf(QueryCondition("MEDIA", "odd들으면서", "odd들으면서"))),
            temporal = TemporalQuery(), model = model, topK = 2
        )

        assertEquals(setOf("odd", "other"), store.rebuiltIds.toSet())
        assertEquals("odd", result.first().historyId)
        assertTrue(result.first().conditionScores.containsKey("MEDIA:odd들으면서"))
        assertTrue(result.first().fieldScores.containsKey("MEDIA"))
    }

    @Test
    fun locationSqlScopeStillAppliesWhenNoTemporalSqlWasRun() = runBlocking {
        val location = QueryCondition("LOCATION", "낙성대", "낙성대")
        val note = QueryCondition("NOTE", "고양이", "고양이")
        val records = listOf(HistoryItem(id = "here", note = "고양이"), HistoryItem(id = "elsewhere", note = "고양이"))
        val store = FakeHistoryStore(records, emptyList())
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String) = floatArrayOf(1f, 0f)
        }
        val result = HistorySearchCoordinator(store).searchHybridCandidates(
            queryText = "낙성대에서 고양이 봤던 기록", extracted = ExtractedSearchQuery(conditions = listOf(location, note)),
            semanticSearchRequested = true, temporal = TemporalQuery(), model = model, topK = 5,
            temporalSqlApplied = false, sqlConditionMatches = mapOf(location to setOf("here"))
        )
        assertEquals(listOf("here"), result.map { it.historyId })
    }

    @Test
    fun noLocationMatchesNeverEmbedsOrWidensToAllRecords() = runBlocking {
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray = error("No candidate should be embedded")
        }
        val result = HistorySearchCoordinator(FakeHistoryStore(listOf(HistoryItem(id = "wrong")), emptyList()))
            .searchHybridCandidates(
                queryText = "낙성대", extracted = ExtractedSearchQuery(conditions = listOf(QueryCondition("LOCATION", "낙성대", "낙성대"))),
                temporal = TemporalQuery(), model = model, topK = 5
            )
        assertEquals(emptyList<ScoredHistoryCandidate>(), result)
    }

    @Test
    fun recentSemanticSearchScoresOlderMatchingRecordBeforeTakingTopFive() = runBlocking {
        val now = System.currentTimeMillis()
        val target = HistoryItem(id = "cat", timestamp = now - 7 * 24 * 60 * 60_000L, note = "고양이를 만나러 갔다")
        val recent = (1..5).map { index ->
            HistoryItem(id = "recent-$index", timestamp = now - index * 60_000L, note = "일상 산책 $index")
        }
        val records = recent + target
        val embeddings = records.map { record ->
            val matchesCat = record.id == target.id
            StoredHistoryEmbedding(
                historyId = record.id,
                wholeEmbedding = if (matchesCat) floatArrayOf(1f, 0f) else floatArrayOf(0f, 1f),
                locationEmbedding = null,
                noteEmbedding = if (matchesCat) floatArrayOf(1f, 0f) else floatArrayOf(0f, 1f),
                weatherEmbedding = null,
                mediaEmbedding = null,
                modelKey = "fixture"
            )
        }
        val store = FakeHistoryStore(records, embeddings)
        val model = object : TextEmbeddingModel {
            override val cacheKey = "fixture"
            override suspend fun embed(text: String) = floatArrayOf(1f, 0f)
        }

        val result = HistorySearchCoordinator(store).searchHybridCandidates(
            queryText = "최근 고양이 만나러 갔을 때",
            extracted = ExtractedSearchQuery(
                conditions = listOf(QueryCondition("NOTE", "고양이 만나러 갔을 때", "고양이 만나러 갔을 때"))
            ),
            semanticSearchRequested = true,
            temporal = TemporalQuery(recencyHint = RecencyHint.RECENT),
            model = model,
            topK = records.size
        )

        assertEquals("cat", result.first().historyId)
    }

    private class FakeHistoryStore(
        private val items: List<HistoryItem>,
        initialEmbeddings: List<StoredHistoryEmbedding>
    ) : ChatHistoryStore {
        private val embeddings = initialEmbeddings.toMutableList()
        val rebuiltIds = mutableListOf<String>()
        override val records: StateFlow<List<HistoryItem>> = MutableStateFlow(items)
        override fun getAllRecords() = items
        override suspend fun linkPhoto(historyId: String, uri: String) {
            val record = getAllRecords().single { it.id == historyId }
            updateRecord(record.copy(linkedPhotoUris = (record.linkedPhotoUris + uri).distinct()))
        }
        override suspend fun updateRecord(item: HistoryItem) = Unit
        override suspend fun searchTimestampCandidateIds(temporal: TemporalQuery) = emptyList<String>()
        override suspend fun searchHistorySemantically(query: String, model: TextEmbeddingModel, topK: Int) =
            emptyList<HybridHistorySearchResult>()
        override suspend fun searchHistory(
            query: String,
            mode: HistorySearchMode,
            model: TextEmbeddingModel?,
            temporalEvidence: TemporalEvidence?,
            topK: Int
        ) = emptyList<HistorySearchResult>()
        override suspend fun rebuildAllHistoryEmbeddings(model: TextEmbeddingModel) = Unit
        override suspend fun rebuildHistoryEmbedding(historyId: String, model: TextEmbeddingModel) {
            val record = items.first { it.id == historyId }
            val text = com.example.chatagent.feature.chat.retrieval.HistorySearchTextBuilder.build(record)
            embeddings.removeAll { it.historyId == historyId }
            embeddings += StoredHistoryEmbedding(
                historyId, model.embedDocument(text.whole),
                text.location?.let { model.embedDocument(it) },
                text.note?.let { model.embedDocument(it) },
                text.weather?.let { model.embedDocument(it) },
                text.media?.let { model.embedDocument(it) }, model.cacheKey
            )
            rebuiltIds += historyId
        }
        override suspend fun getStoredHistoryEmbeddings() = embeddings
    }
}
