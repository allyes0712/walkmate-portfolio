package com.example.chatagent.feature.memory.application

import com.example.chatagent.feature.memory.domain.AtomicClaimSnapshot
import com.example.chatagent.feature.memory.domain.MemoryTopicAssignmentSnapshot
import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryClaimRelationEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAliasEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.domain.toSnapshot

/** Frozen graph data for rendering both sides with the same view as the current graph. */
data class GraphRebuildSnapshot(
    val claims: List<AtomicClaimSnapshot>,
    val assignments: List<MemoryTopicAssignmentSnapshot>,
    val aliases: List<MemoryTopicAliasEntity>,
    val relations: List<MemoryClaimRelationEntity>
) {
    val summary: String get() = "L1 ${assignments.map { it.l1Key }.distinct().size}개 · " +
        "L2 ${assignments.map { it.l1Key to it.l2Key }.distinct().size}개 · " +
        "연결 ${assignments.size}개 · 관계 ${relations.size}개"

    fun changesFrom(before: GraphRebuildSnapshot): String {
        val edges = assignments.mapTo(mutableSetOf()) {
            listOf(it.claimId, it.l1Key, it.l1Label, it.l2Key, it.l2Label).joinToString("|")
        }
        val oldEdges = before.assignments.mapTo(mutableSetOf()) {
            listOf(it.claimId, it.l1Key, it.l1Label, it.l2Key, it.l2Label).joinToString("|")
        }
        val aliasKeys = aliases.filter { it.aliasKey != it.canonicalKey }.mapTo(mutableSetOf()) {
            listOf(it.l1Key, it.aliasKey, it.canonicalKey, it.canonicalLabel).joinToString("|")
        }
        val oldAliases = before.aliases.filter { it.aliasKey != it.canonicalKey }.mapTo(mutableSetOf()) {
            listOf(it.l1Key, it.aliasKey, it.canonicalKey, it.canonicalLabel).joinToString("|")
        }
        val relationKeys = relations.mapTo(mutableSetOf()) {
            listOf(it.l1Key, it.l2Key, it.sourceClaimId, it.targetClaimId, it.relationType).joinToString("|")
        }
        val oldRelations = before.relations.mapTo(mutableSetOf()) {
            listOf(it.l1Key, it.l2Key, it.sourceClaimId, it.targetClaimId, it.relationType).joinToString("|")
        }
        return "연결 추가 ${(edges - oldEdges).size} · 제거 ${(oldEdges - edges).size} / " +
            "별칭 추가 ${(aliasKeys - oldAliases).size} · 제거 ${(oldAliases - aliasKeys).size} / " +
            "관계 추가 ${(relationKeys - oldRelations).size} · 제거 ${(oldRelations - relationKeys).size}"
    }

    companion object {
        fun from(claims: List<AtomicClaimEntity>, assignments: List<MemoryTopicAssignmentEntity>,
                 aliases: List<MemoryTopicAliasEntity>, relations: List<MemoryClaimRelationEntity>) =
            GraphRebuildSnapshot(claims.map { it.toSnapshot() }, assignments.map { it.toSnapshot() },
                aliases.toList(), relations.toList())
    }
}
