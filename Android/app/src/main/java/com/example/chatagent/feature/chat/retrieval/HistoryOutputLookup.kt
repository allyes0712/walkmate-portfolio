package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.chat.prompt.ResolvedHistoryAnswerBuilder
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.domain.HistoryItem

/** Temporal/field SQL에서 검증된 기록만 factual output 경로로 보낸다. */
object HistoryOutputLookup {
    fun exactIds(
        request: QueryRequest,
        records: List<HistoryItem>,
        conditions: List<QueryCondition>,
        sqlConditionMatches: Map<QueryCondition, Set<String>>,
        temporalScopeApplied: Boolean,
        recencyRequested: Boolean
    ): List<String>? {
        if (HistoryRequestType.from(request.type) != HistoryRequestType.RETRIEVE ||
            !ResolvedHistoryAnswerBuilder.supportsAll(request.outputs) ||
            !(temporalScopeApplied || recencyRequested || conditions.isNotEmpty())
        ) return null

        val matched = records.filter { record ->
            conditions.all { condition -> record.id in sqlConditionMatches[condition].orEmpty() }
        }
        // SQL 문자열이 일치하지 않았지만 의미적으로 맞을 수 있는 질의는 기존
        // embedding 경로에 맡긴다. Temporal SQL 자체가 0건일 때만 빈 결과를 확정한다.
        if (conditions.isNotEmpty() && matched.isEmpty() && records.isNotEmpty()) return null
        return matched.sortedByDescending(HistoryItem::timestamp).map(HistoryItem::id)
    }
}
