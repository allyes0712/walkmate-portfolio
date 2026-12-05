package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.chat.retrieval.embedding.EmbeddingHistorySearch
import com.example.chatagent.feature.chat.retrieval.embedding.HistorySemanticSearchResult
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalScoring
import com.example.chatagent.feature.history.domain.HistoryItem

data class HybridHistorySearchResult(
    val semantic: HistorySemanticSearchResult,
    val temporalScore: Float,
    val fusedScore: Float
)

/** Room timestamp 후보와 독립적으로 호출할 수 있는 embedding ranking baseline. */
class HistorySearchEngine(
    private val semanticSearch: EmbeddingHistorySearch
) {
    suspend fun search(
        query: String,
        records: List<HistoryItem>,
        storedEmbeddings: List<StoredHistoryEmbedding>,
        temporal: TemporalQuery = TemporalQuery(),
        topK: Int = 5,
        now: Long = System.currentTimeMillis()
    ): List<HybridHistorySearchResult> {
        val candidates = records
            .filter { record -> temporal.matchesTimestamp(record.timestamp) }
            .let { filtered ->
                if (temporal.recencyHint != RecencyHint.NONE) {
                    filtered.sortedByDescending { it.timestamp }.take(5)
                } else filtered
            }
        if (candidates.isEmpty()) return emptyList()
        val candidateIds = candidates.map { it.id }.toSet()
        val semantic = semanticSearch.search(query, candidates, storedEmbeddings.filter { it.historyId in candidateIds }, topK = candidates.size)
        val ranked = semantic.map { result ->
            val timestamp = candidates.first { it.id == result.historyId }.timestamp
            val recency = if (temporal.recencyRequested) {
                TemporalScoring.recencyScore(timestamp, now, RECENCY_TAU_MILLIS)
            } else 0f
            val fused = if (temporal.recencyRequested) {
                0.85f * result.score + 0.15f * recency
            } else result.score
            HybridHistorySearchResult(result, recency, fused)
        }
        return if (temporal.recencyHint != RecencyHint.NONE) {
            ranked.sortedByDescending { it.fusedScore }
                .take(topK.coerceAtMost(5).coerceAtLeast(0))
        } else {
            ranked.sortedByDescending { it.fusedScore }.take(topK.coerceAtLeast(0))
        }
    }

    companion object {
        private const val RECENCY_TAU_MILLIS = 6 * 60 * 60 * 1_000L
    }
}
