package com.example.chatagent.feature.chat.retrieval.condition

import com.example.chatagent.feature.chat.retrieval.query.QueryCondition

internal data class LocationSearchScope(
    val historyIds: Set<String>,
    val applied: Boolean,
    val sqlOnly: Boolean
)

/** LOCATION is boolean membership, never a cosine threshold or a sum of alias hits. */
internal object LocationConditionScope {
    fun resolve(
        candidateIds: Collection<String>,
        conditions: List<QueryCondition>,
        sqlMatches: Map<QueryCondition, Set<String>>,
        semanticSearchRequested: Boolean
    ): LocationSearchScope {
        val locations = conditions.filter { it.field.equals("LOCATION", ignoreCase = true) }
        if (locations.isEmpty()) return LocationSearchScope(candidateIds.toSet(), applied = false, sqlOnly = false)

        // Structured-only requests can use the complete SQL intersection without loading an
        // embedding model. NOTE/ROUTE/MOOD (or semantic date evidence) keep semantic ranking,
        // but only inside the verified location scope. A zero-location result must stay empty.
        val sqlOnly = !semanticSearchRequested && conditions.all {
            HistoryConditionMatcher.policyFor(it.field) == HistoryConditionMatchPolicy.SQL_ONLY
        }
        val required = if (sqlOnly) conditions else locations
        val matchedIds = candidateIds.filterTo(linkedSetOf()) { id ->
            required.all { condition -> id in sqlMatches[condition].orEmpty() }
        }
        return LocationSearchScope(matchedIds, applied = true, sqlOnly = sqlOnly)
    }
}
