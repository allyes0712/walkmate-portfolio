package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.chat.retrieval.condition.LocationConditionScope
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.embedding.HistoryEmbeddingIndexPlanner
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.history.domain.HistoryItem
import kotlinx.coroutines.CancellationException

/**
 * ChatViewModel에서 History routing 세부 구현을 분리한다.
 * 모델 lifecycle(load/unload)은 native coordinator가 담당하고,
 * 이 클래스는 repository 검색 경로만 조합한다.
 */
class HistorySearchCoordinator(
    private val repository: ChatHistoryStore
) {
    suspend fun search(
        query: String,
        mode: HistorySearchMode,
        model: TextEmbeddingModel,
        temporalEvidence: TemporalEvidence? = null,
        topK: Int = 5
    ): List<HistorySearchResult> = repository.searchHistory(
        query = query,
        mode = mode,
        model = model,
        temporalEvidence = temporalEvidence,
        topK = topK
    )

    suspend fun searchHybridCandidates(
        queryText: String,
        extracted: ExtractedSearchQuery,
        semanticEvidence: List<String> = emptyList(),
        semanticSearchRequested: Boolean = false,
        temporal: TemporalQuery,
        model: TextEmbeddingModel,
        topK: Int,
        temporalSqlApplied: Boolean = false,
        temporalSqlCandidateIds: List<String>? = null,
        sqlConditionMatches: Map<QueryCondition, Set<String>> = emptyMap()
    ): List<ScoredHistoryCandidate> {
        val allRecords = repository.getAllRecords()
        SearchDebugLogger.d("initial records=${allRecords.size}")
        // null은 날짜/시간 조건 없음이므로 전체 기록 lexical+embedding ranking,
        // empty는 Temporal SQL을 실행했지만 0건이므로 다른 날짜 fallback을 금지한다.
        val temporalCandidateIds = if (temporalSqlApplied) {
            temporalSqlCandidateIds.orEmpty().toSet()
        } else null
        SearchDebugLogger.d(
            "temporal candidates=${temporalCandidateIds?.size ?: "not-applied"}, " +
                SearchDebugLogger.describeTemporal(temporal)
        )
        val candidateIds = temporalCandidateIds ?: allRecords.map(HistoryItem::id).toSet()
        val locationScope = LocationConditionScope.resolve(
            candidateIds, extracted.conditions, sqlConditionMatches, semanticSearchRequested
        )
        val candidates = allRecords
            .filter { it.id in locationScope.historyIds && temporal.matchesTimestamp(it.timestamp) }
        if (candidates.isEmpty()) return emptyList()
        // RECENT 후보 제한 여부는 request/condition을 모두 알고 있는 상위 retrieval
        // coordinator가 결정한다. 여기서 다시 최신 5개로 자르면 `최근 + 고양이`처럼
        // 의미 조건이 붙은 검색이 오래된 정답 기록을 평가하지 못한다.
        var embeddings = repository.getStoredHistoryEmbeddings()
        val missingFieldRecords = HistoryEmbeddingIndexPlanner.missing(candidates, embeddings, model.cacheKey)
        if (missingFieldRecords.isNotEmpty()) {
            var refreshed = 0
            missingFieldRecords.forEach { record ->
                try {
                    repository.rebuildHistoryEmbedding(record.id, model)
                    refreshed++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    SearchDebugLogger.d("field embedding rebuild failed id=${record.id}: ${error.message}")
                }
            }
            if (refreshed > 0) embeddings = repository.getStoredHistoryEmbeddings()
            SearchDebugLogger.d("field embedding missing=${missingFieldRecords.size} refreshed=$refreshed")
        }
        val embeddingCandidates = embeddings.count { it.historyId in candidates.map(HistoryItem::id).toSet() }
        SearchDebugLogger.d("user query=$queryText")
        SearchDebugLogger.d("semantic evidence=$semanticEvidence")
        SearchDebugLogger.d("candidate scoring mode=${if (semanticSearchRequested) "SEMANTIC_NOTE" else "DEFAULT"}")
        SearchDebugLogger.d("embedding corpus=$embeddingCandidates")
        if (embeddingCandidates == 0) {
            SearchDebugLogger.d("embedding index unavailable: stored embeddings do not match current histories")
        }
        val results = HybridHistoryCandidateScorer(model).score(
            queryText = queryText,
            extracted = extracted,
            semanticEvidence = semanticEvidence,
            semanticSearchRequested = semanticSearchRequested,
            records = candidates,
            storedEmbeddings = embeddings,
            sqlConditionMatches = sqlConditionMatches,
            temporal = temporal,
            topK = topK
        )
        SearchDebugLogger.d("embedding query=${results.firstOrNull()?.semanticQuery ?: "-"}")
        SearchDebugLogger.d("embedding results=${results.size}")
        results.take(5).forEachIndexed { index, candidate ->
            SearchDebugLogger.d(
                "rank=${index + 1} id=${candidate.historyId} total=${"%.3f".format(candidate.combinedScore)} " +
                    "whole=${candidate.wholeScore?.let { "%.3f".format(it) } ?: "-"} " +
                    "lexical=${"%.3f".format(candidate.lexicalScore)} " +
                    "fields=${candidate.fieldScores.mapValues { "%.3f".format(it.value) }} " +
                    "conditions=${candidate.conditionScores.mapValues { "%.3f".format(it.value) }} " +
                    "overlap_x2=${candidate.boostedConditionScores.mapValues { "%.3f".format(it.value) }} " +
                    "media_name_overlap=${candidate.mediaNameOverlap} " +
                    "media_rank_score=${candidate.mediaRankingScore?.let { "%.3f".format(it) } ?: "-"} " +
                    "sql=${candidate.sqlMatchedEvidence} all=${candidate.matchesAllConditions}"
            )
        }
        return results
    }
}
