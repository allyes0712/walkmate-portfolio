package com.example.chatagent.feature.memory.extraction

import com.example.chatagent.feature.memory.domain.ContextEntityRef
import com.example.chatagent.feature.memory.domain.ContextEntityType

/** A context object is attached only to a claim that mentions it or its field. */
object MemoryEntityLinker {
    fun forClaim(claim: ExtractedAtomicClaim, messageLinks: List<ContextEntityRef>): List<ContextEntityRef> {
        val evidence = "${claim.expression} ${claim.reason}"
        return messageLinks.filter { ref ->
            (ref.label.length >= 2 && ref.label in evidence) || ref.type.name in claim.historyFields ||
                (ref.type == ContextEntityType.ROUTE && ref.historyId != null && "WALK" in claim.historyFields)
        }.filter { ref ->
            val sameType = messageLinks.count { it.type == ref.type }
            sameType == 1 || ref.label in evidence
        }.distinctBy { it.type to it.key }
    }
}
