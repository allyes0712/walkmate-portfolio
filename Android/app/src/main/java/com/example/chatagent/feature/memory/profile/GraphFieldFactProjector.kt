package com.example.chatagent.feature.memory.profile

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.domain.FieldRecordRouting
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import org.json.JSONArray

/** The graph owns facts; statement rows only supply field values and entity evidence. */
object GraphFieldFactProjector {
    fun project(
        claims: List<AtomicClaimEntity>,
        assignments: List<MemoryTopicAssignmentEntity>,
        relations: List<MemoryClaimRelationEntity>,
        details: List<ConversationFieldRecordSnapshot>,
        messageTimes: Map<String, Long> = emptyMap()
    ): List<ConversationFieldRecordSnapshot> {
        val assigned = assignments.mapTo(hashSetOf()) { it.claimId }
        val equivalents = relations.filter { it.relationType == "EQUIVALENT" }
        val parent = claims.associate { it.id to it.id }.toMutableMap()
        fun root(id: String): String {
            val p = parent[id] ?: return id
            if (p == id) return id
            return root(p).also { parent[id] = it }
        }
        equivalents.forEach { edge ->
            if (edge.sourceClaimId in parent && edge.targetClaimId in parent) {
                parent[root(edge.targetClaimId)] = root(edge.sourceClaimId)
            }
        }
        val supersededRoots = relations.filter { it.relationType == "SUPERSEDES" }
            .mapTo(hashSetOf()) { root(it.targetClaimId) }
        val unresolvedConflicts = relations.filter { it.relationType == "CONTRADICTS" }
            .filter { root(it.sourceClaimId) !in supersededRoots &&
                root(it.targetClaimId) !in supersededRoots }
            .flatMapTo(hashSetOf()) { listOf(root(it.sourceClaimId), root(it.targetClaimId)) }
        val active = claims.filter { it.id in assigned }
            .groupBy { root(it.id) }
            .filterKeys { it !in supersededRoots && it !in unresolvedConflicts }.values
        val detailsByFact = details.groupBy { Triple(it.sourceMessageId, it.expression, it.field) }
        return active.flatMap { group ->
            val claim = group.maxWithOrNull(compareBy<AtomicClaimEntity> { it.createdAt }.thenBy { it.id })
                ?: return@flatMap emptyList()
            val fields = group.flatMap { member ->
                runCatching { JSONArray(member.historyFields) }.getOrNull()
                    ?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty()
            }.filter { it in FieldRecordRouting.supportedFields }.distinct()
            fields.flatMap { field ->
                val matched = group.flatMap { member ->
                    detailsByFact[Triple(member.sourceMessageId, member.expression, field)].orEmpty()
                }.sortedByDescending { it.sourceMessageCreatedAt }
                if (matched.isEmpty()) listOf(ConversationFieldRecordSnapshot(
                    claim.id, field, claim.sourceMessageId,
                    messageTimes[claim.sourceMessageId] ?: claim.createdAt,
                    group.firstNotNullOfOrNull { it.historyId },
                    null, null, claim.expression, claim.topic, claim.reason, claim.topic,
                    claim.sentiment, claim.createdAt
                )) else matched.map { detail ->
                    detail.copy(id = claim.id, expression = claim.expression,
                        historyId = detail.historyId ?: group.firstNotNullOfOrNull { it.historyId })
                }
            }
        }.distinctBy { Triple(it.id, it.field, it.historyId) }
            .sortedWith(compareByDescending<ConversationFieldRecordSnapshot> { it.sourceMessageCreatedAt }
                .thenBy { it.id }.thenBy { it.field })
    }
}
