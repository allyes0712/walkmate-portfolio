package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery

internal fun shouldLimitRecentCandidates(
    hybridMode: Boolean,
    recency: RecencyHint,
    extractionFailed: Boolean,
    hasSearchFieldCondition: Boolean,
    hasTemporalSemanticEvidence: Boolean
): Boolean = hybridMode && recency != RecencyHint.NONE && !extractionFailed &&
    !hasSearchFieldCondition && !hasTemporalSemanticEvidence

/** null means no SQL restriction; empty means a verified empty result and must stay empty. */
internal fun scopeTemporalCandidates(
    records: List<HistoryItem>,
    sqlCandidateIds: List<String>?,
    hybridMode: Boolean,
    temporal: TemporalQuery,
    recentLimit: Int?
): List<HistoryItem> {
    val allowed = sqlCandidateIds?.toSet()
    val scoped = records.filter {
        (allowed == null || it.id in allowed) && (!hybridMode || temporal.matchesTimestamp(it.timestamp))
    }
    return if (recentLimit != null) scoped.sortedByDescending { it.timestamp }.take(recentLimit) else scoped
}

/** 조회에서 구조화 조건의 교집합이 비면 의미 검색 후보를 평가한다. */
internal fun shouldSkipWeatherEmbeddingForSqlIntersection(
    requestType: HistoryRequestType,
    records: List<com.example.chatagent.feature.history.domain.HistoryItem>,
    conditions: List<com.example.chatagent.feature.chat.retrieval.query.QueryCondition>,
    matches: Map<com.example.chatagent.feature.chat.retrieval.query.QueryCondition, Set<String>>
): Boolean = requestType != HistoryRequestType.RETRIEVE || records.any { record ->
    conditions.all { condition -> record.id in matches[condition].orEmpty() }
}

internal fun buildSqlFallbackCandidates(
    records: List<com.example.chatagent.feature.history.domain.HistoryItem>,
    conditions: List<com.example.chatagent.feature.chat.retrieval.query.QueryCondition>,
    matches: Map<com.example.chatagent.feature.chat.retrieval.query.QueryCondition, Set<String>>
): List<ScoredHistoryCandidate> {
    if (conditions.isEmpty()) return emptyList()
    return records.mapNotNull { record ->
        val hitConditions = conditions.filter { record.id in matches[it].orEmpty() }
        if (hitConditions.isEmpty()) return@mapNotNull null
        val score = hitConditions.size.toFloat() / conditions.size
        ScoredHistoryCandidate(
            historyId = record.id,
            timestamp = record.timestamp,
            semanticQuery = "-",
            combinedScore = score,
            wholeScore = null,
            lexicalScore = score,
            fieldScores = emptyMap(),
            sqlMatchedEvidence = hitConditions.map { it.evidence.ifBlank { it.value } },
            matchesAllConditions = hitConditions.size == conditions.size,
            targetScore = null,
            fieldBonusScore = 0f,
            semanticNoteMode = false,
            temporalScore = 0f,
            matchedEvidence = hitConditions.map { it.evidence.ifBlank { it.value } },
            matchedFields = hitConditions.map { it.field }.distinct()
        )
    }.sortedWith(compareByDescending<ScoredHistoryCandidate> { it.combinedScore }.thenByDescending { it.timestamp })
}

/**
 * 기간 없는 RECENT 조회는 의미 유사도로 재정렬하지 않는다. 최신 5개로 제한된
 * [records] 순서를 timestamp 기준으로 확정하고, ACTIVITY SQL 근거만 함께 보존한다.
 */
internal fun buildRecencyOrderedCandidates(
    records: List<com.example.chatagent.feature.history.domain.HistoryItem>,
    conditions: List<com.example.chatagent.feature.chat.retrieval.query.QueryCondition>,
    matches: Map<com.example.chatagent.feature.chat.retrieval.query.QueryCondition, Set<String>>
): List<ScoredHistoryCandidate> {
    val ordered = records.sortedByDescending { it.timestamp }
    return ordered.mapIndexed { index, record ->
        val hitConditions = conditions.filter { record.id in matches[it].orEmpty() }
        val rankScore = 1f - index.toFloat() / ordered.size.coerceAtLeast(1) * 0.1f
        ScoredHistoryCandidate(
            historyId = record.id,
            timestamp = record.timestamp,
            semanticQuery = "-",
            combinedScore = rankScore,
            wholeScore = null,
            lexicalScore = if (conditions.isEmpty()) 0f else hitConditions.size.toFloat() / conditions.size,
            fieldScores = emptyMap(),
            sqlMatchedEvidence = hitConditions.map { it.evidence.ifBlank { it.value } },
            matchesAllConditions = conditions.isNotEmpty() && hitConditions.size == conditions.size,
            targetScore = null,
            fieldBonusScore = 0f,
            semanticNoteMode = false,
            temporalScore = rankScore,
            matchedEvidence = hitConditions.map { it.evidence.ifBlank { it.value } },
            matchedFields = hitConditions.map { it.field }.distinct()
        )
    }
}
