package com.example.chatagent.feature.memory.extraction

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ContextEntityType

/** Reuses extracted fields and app-resolved identity; does not classify language again. */
object RouteUtteranceResolver {
    val fields = setOf("LOCATION", "WALK", "ROUTE")

    fun isRouteRelated(claim: ExtractedAtomicClaim): Boolean = claim.historyFields.any { it in fields }

    fun forHistory(historyId: String, evidence: String, confidence: Float = 1f) = ContextEntityRef(
        ContextEntityType.ROUTE, "history:$historyId", "연결된 경로", historyId, confidence, evidence
    )

    fun forClaim(claim: ExtractedAtomicClaim, fallbackHistoryId: String?,
                 messageLinks: List<ContextEntityRef>): ContextEntityRef? {
        if (!isRouteRelated(claim)) return null
        val matchingKeys = MemoryEntityLinker.forClaim(claim, messageLinks).map { it.type to it.key }.toSet()
        // Entity labels can be shared by multiple visits; retain all IDs when checking ambiguity.
        val linkedIds = messageLinks.filter { (it.type to it.key) in matchingKeys }
            .filter { it.type == ContextEntityType.ROUTE || it.type == ContextEntityType.LOCATION }
            .mapNotNull { it.historyId }.distinct()
        // An ambiguous subject stays unresolved rather than choosing the first candidate.
        if (linkedIds.size > 1) return null
        val historyId = linkedIds.singleOrNull() ?: claim.historyId ?: fallbackHistoryId ?: return null
        return forHistory(historyId, claim.reason, 0.8f)
    }
}
