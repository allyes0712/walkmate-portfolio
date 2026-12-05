package com.example.chatagent.feature.memory.retrieval

import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import org.json.JSONArray

/** L2-first is an evaluation baseline; conditional hierarchy is the normal retrieval policy. */
enum class MemorySearchMode { FLAT, L2_INDEX, CONDITIONAL_HIERARCHY }

data class MemoryTopicPath(val l1: String, val l2: String, val key: String) {
    val text: String get() = "$l1 / $l2"
}

object HierarchySearchPolicy {
    const val LOW_CONFIDENCE = 0.5
    const val CLOSE_MARGIN = 0.03
    const val HIERARCHY_WEIGHT = 0.15

    fun trigger(scores: List<Double>): String? {
        val sorted = scores.filter(Double::isFinite).sortedDescending()
        if (sorted.isEmpty()) return null
        if (sorted.first() < LOW_CONFIDENCE) return "최고 유사도 < $LOW_CONFIDENCE"
        if (sorted.size > 1 && sorted[0] - sorted[1] <= CLOSE_MARGIN + 1e-9)
            return "상위 점수 차이 ≤ $CLOSE_MARGIN"
        return null
    }

    fun paths(entries: List<ProfileEntryEntity>, assignments: List<MemoryTopicAssignmentEntity>): Map<String, List<MemoryTopicPath>> {
        val byClaim = assignments.filter { it.l2Label.isNotBlank() }.groupBy { it.claimId }
        return entries.associate { entry ->
            val ids = runCatching { JSONArray(entry.sourceClaimIds).let { array ->
                (0 until array.length()).map { array.getString(it) }
            } }.getOrDefault(emptyList())
            entry.id to ids.flatMap { byClaim[it].orEmpty() }.map {
                MemoryTopicPath(it.l1Label, it.l2Label, "${it.l1Key}/${it.l2Key}")
            }.distinctBy { it.key }
        }
    }
}
