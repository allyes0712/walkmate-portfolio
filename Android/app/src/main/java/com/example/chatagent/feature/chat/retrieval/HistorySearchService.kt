package com.example.chatagent.feature.chat.retrieval

import android.content.Context
import com.example.chatagent.feature.chat.retrieval.condition.HistoryConditionMatcher
import com.example.chatagent.feature.chat.retrieval.condition.NoteLexicalMatcher
import com.example.chatagent.feature.chat.retrieval.condition.WeatherSemanticNormalizer
import com.example.chatagent.feature.chat.retrieval.embedding.EmbeddingHistorySearch
import com.example.chatagent.feature.chat.retrieval.embedding.HistoryEmbeddingIndexer
import com.example.chatagent.feature.chat.retrieval.embedding.HistoryEmbeddingIndexPlanner
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalMlInterpreter
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQueryResolver
import com.example.chatagent.feature.history.data.alias.LocationAliasNormalizer
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.database.HistoryRecordMapping
import java.util.concurrent.Callable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads source, temporal projection and embeddings from the same committed DB snapshot. */
class HistorySearchService internal constructor(private val database: AppDatabase) {
    constructor(context: Context) : this(AppDatabase.getInstance(context))
    private suspend fun snapshot(model: TextEmbeddingModel? = null, temporal: TemporalQuery? = null) =
        withContext(Dispatchers.IO) {
            if (model != null) {
                val indexer = HistoryEmbeddingIndexer(database, model)
                val all = HistoryRecordMapping.read(database)
                val indexRecords = if (temporal == null) all else {
                    val ids = candidateIds(temporal).toSet()
                    all.filter { it.id in ids }
                }
                HistoryEmbeddingIndexPlanner.missing(indexRecords, indexer.loadAll(), model.cacheKey)
                    .forEach { indexer.rebuildEmbedding(it) }
            }
            database.runInTransaction(Callable {
                val all = HistoryRecordMapping.read(database)
                val records = if (temporal == null) all else {
                    val ids = candidateIds(temporal).toSet()
                    all.filter { it.id in ids }
                }
                records to HistoryEmbeddingIndexer(database, model).loadAll()
            })
        }
    private fun candidateIds(temporal: TemporalQuery): List<String> = database.historySearchDao().findTimestampCandidateIds(
        temporal.hardStartTimestamp ?: 0L, temporal.hardEndTimestamp ?: Long.MAX_VALUE,
        temporal.hourRange?.first ?: -1, temporal.hourRange?.last ?: -1,
        temporal.clockStartMinuteOfDay ?: -1, temporal.clockEndMinuteOfDay ?: -1,
        if (temporal.recurringWeekdays.isEmpty()) "" else temporal.recurringWeekdays.sorted().joinToString(",", ",", ","),
        if (temporal.daysOfMonth.isEmpty()) "" else temporal.daysOfMonth.sorted().joinToString(",", ",", ","),
        Int.MAX_VALUE
    )
    suspend fun searchTimestampCandidateIds(temporal: TemporalQuery): List<String> =
        withContext(Dispatchers.IO) { candidateIds(temporal) }

    /**
     * QExtractor의 필드 evidence를 Room projection에 그대로 대조한다.
     *
     * 결과는 모든 필드의 ranking/debug 근거로 사용한다. 집계·존재 확인에서는
     * HistoryConditionMatcher 정책에 따라 구조화 필드의 strict membership이 되며,
     * NOTE/ROUTE/MOOD만 SQL 미일치를 embedding으로 보완할 수 있다.
     */
    suspend fun searchFieldConditionMatches(
        candidateIds: List<String>,
        conditions: List<QueryCondition>
    ): Map<QueryCondition, Set<String>> = withContext(Dispatchers.IO) {
        if (candidateIds.isEmpty() || conditions.isEmpty()) return@withContext emptyMap()
        val dao = database.historySearchDao()
        conditions.associateWith { condition ->
            val evidence = condition.evidence.ifBlank { condition.value }.trim()
            if (evidence.isBlank()) return@associateWith emptySet()
            when (condition.field.uppercase()) {
                "LOCATION" -> database.locationAliasDao().findLocationOrAliasMatchIds(
                    candidateIds, evidence, LocationAliasNormalizer.normalize(evidence)
                )
                "NOTE", "ROUTE", "MOOD" -> NoteLexicalMatcher.findBestMatches(evidence) { term ->
                    dao.findNoteMatchIds(candidateIds, term).toSet()
                }.toList()
                "WEATHER" -> WeatherSemanticNormalizer.canonicalValue(condition.value)?.let { canonical ->
                    dao.findWeatherConditionMatchIds(candidateIds, canonical)
                } ?: dao.findWeatherMatchIds(candidateIds, evidence)
                "ACTIVITY" -> if (evidence.contains("산책") || evidence.contains("걷")) {
                    dao.findWalkMatchIds(candidateIds)
                } else emptyList()
                "MEDIA" -> database.historyRecordDao().findRecordedMediaMatchIds(candidateIds, evidence) +
                    database.mediaAnalysisDao().findHistoryIdsMatchingMedia(candidateIds, evidence)
                else -> emptyList()
            }.toSet()
        }
    }
    private suspend fun unchangedIds(snapshot: List<HistoryItem>): Set<String> = withContext(Dispatchers.IO) {
        val current = HistoryRecordMapping.read(database).associateBy { it.id }
        snapshot.filter { current[it.id] == it }.map { it.id }.toSet()
    }
    suspend fun searchHistorySemantically(query: String, model: TextEmbeddingModel, topK: Int = 5): List<HybridHistorySearchResult> {
        val (records, embeddings) = snapshot(model)
        val results = HistorySearchEngine(EmbeddingHistorySearch(model)).search(query, records, embeddings, topK = topK)
        val unchanged = unchangedIds(records)
        return results.filter { it.semantic.historyId in unchanged }
    }
    suspend fun searchHistory(query: String, mode: HistorySearchMode, model: TextEmbeddingModel? = null,
        temporalEvidence: TemporalEvidence? = null, topK: Int = 5): List<HistorySearchResult> {
        val embedding = model ?: return emptyList()
        val temporal = if (mode == HistorySearchMode.TEMPORAL_EMBEDDING) {
            val interpretation = withContext(Dispatchers.Default) {
                TemporalMlInterpreter.interpret(temporalEvidence ?: MinimalTemporalExtractor.extract(query))
            }
            TemporalQueryResolver.resolve(interpretation.conditions, interpretation.lexical)
        } else TemporalQuery()
        val (records, vectors) = snapshot(embedding, if (mode == HistorySearchMode.TEMPORAL_EMBEDDING) temporal else null)
        val results = HistorySearchEngine(EmbeddingHistorySearch(embedding)).search(query, records, vectors, temporal, topK)
        val unchanged = unchangedIds(records)
        return results.filter { it.semantic.historyId in unchanged }.map { result ->
            result.semantic.let { HistorySearchResult(it.historyId, result.fusedScore, it.wholeScore,
                it.locationScore, it.noteScore, it.weatherScore, it.mediaScore) }
        }
    }
    suspend fun rebuildHistoryEmbedding(historyId: String, model: TextEmbeddingModel) = withContext(Dispatchers.IO) {
        val item = HistoryRecordMapping.read(database).firstOrNull { it.id == historyId } ?: return@withContext
        HistoryEmbeddingIndexer(database, model).rebuildEmbedding(item)
    }
    suspend fun rebuildAllHistoryEmbeddings(model: TextEmbeddingModel) = withContext(Dispatchers.IO) {
        HistoryEmbeddingIndexer(database, model).rebuildAllEmbeddings(HistoryRecordMapping.read(database))
    }
    suspend fun getStoredHistoryEmbeddings(): List<StoredHistoryEmbedding> = withContext(Dispatchers.IO) {
        HistoryEmbeddingIndexer(database).loadAll()
    }
}
