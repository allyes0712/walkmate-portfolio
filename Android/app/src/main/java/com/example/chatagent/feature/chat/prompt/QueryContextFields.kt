package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import java.util.Locale

/** Only extractor fields for this request authorize structured record details. */
object QueryContextFields {
    fun from(query: ExtractedSearchQuery?): Set<String> {
        if (query == null) return emptySet()
        return buildSet {
            addAll(query.conditions.map { it.field.uppercase(Locale.ROOT) })
            addAll(query.request.outputs.map { it.uppercase(Locale.ROOT) })
            addAll(query.request.aggregations.map { it.field.uppercase(Locale.ROOT) })
            query.target?.field?.let { add(it.uppercase(Locale.ROOT)) }
            if (query.dateEvidence.isNotEmpty()) add("DATE")
            if (query.timeEvidence.isNotEmpty()) add("TIME")
        }
    }
}
