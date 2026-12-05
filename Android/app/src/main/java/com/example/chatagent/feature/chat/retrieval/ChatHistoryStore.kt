package com.example.chatagent.feature.chat.retrieval

import android.content.Context
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.flow.StateFlow

interface ChatHistoryStore {
    val records: StateFlow<List<HistoryItem>>
    fun getAllRecords(): List<HistoryItem>
    suspend fun linkPhoto(historyId: String, uri: String)
    suspend fun updateRecord(item: HistoryItem)
    suspend fun searchTimestampCandidateIds(temporal: TemporalQuery): List<String>
    suspend fun searchFieldConditionMatches(
        candidateIds: List<String>,
        conditions: List<QueryCondition>
    ): Map<QueryCondition, Set<String>> = emptyMap()
    suspend fun searchHistorySemantically(query: String, model: TextEmbeddingModel, topK: Int = 5): List<HybridHistorySearchResult>
    suspend fun searchHistory(query: String, mode: HistorySearchMode, model: TextEmbeddingModel? = null, temporalEvidence: TemporalEvidence? = null, topK: Int = 5): List<HistorySearchResult>
    suspend fun rebuildAllHistoryEmbeddings(model: TextEmbeddingModel)
    suspend fun rebuildHistoryEmbedding(historyId: String, model: TextEmbeddingModel)
    suspend fun getStoredHistoryEmbeddings(): List<StoredHistoryEmbedding>
}

class RepositoryChatHistoryStore(
    context: Context,
    private val repository: HistoryRepository
) : ChatHistoryStore {
    private val search = HistorySearchService(context.applicationContext)

    override val records get() = repository.records
    override fun getAllRecords() = repository.getAllRecords()
    override suspend fun linkPhoto(historyId: String, uri: String) {
        // 최신 기록을 트랜잭션 안에서 수정해 연속 탭이나 동시 메모 편집에도 중복·유실을 막는다.
        repository.updateRecords(setOf(historyId)) { record ->
            record.copy(linkedPhotoUris = (record.linkedPhotoUris + uri).distinct())
        }
    }
    override suspend fun updateRecord(item: HistoryItem) = repository.updateRecord(item)
    override suspend fun searchTimestampCandidateIds(temporal: TemporalQuery) = search.searchTimestampCandidateIds(temporal)
    override suspend fun searchFieldConditionMatches(candidateIds: List<String>, conditions: List<QueryCondition>) =
        search.searchFieldConditionMatches(candidateIds, conditions)
    override suspend fun searchHistorySemantically(query: String, model: TextEmbeddingModel, topK: Int) = search.searchHistorySemantically(query, model, topK)
    override suspend fun searchHistory(query: String, mode: HistorySearchMode, model: TextEmbeddingModel?, temporalEvidence: TemporalEvidence?, topK: Int) = search.searchHistory(query, mode, model, temporalEvidence, topK)
    override suspend fun rebuildAllHistoryEmbeddings(model: TextEmbeddingModel) = search.rebuildAllHistoryEmbeddings(model)
    override suspend fun rebuildHistoryEmbedding(historyId: String, model: TextEmbeddingModel) =
        search.rebuildHistoryEmbedding(historyId, model)
    override suspend fun getStoredHistoryEmbeddings() = search.getStoredHistoryEmbeddings()
}
