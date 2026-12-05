package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot

/** Keep only statements explicitly attached to the selected route's History records. */
object LinkedRouteFeedbackSelector {
    fun select(records: List<ConversationFieldRecordSnapshot>, historyIds: List<String>,
               checkedAt: Long, limit: Int = 6): List<ConversationFieldRecordSnapshot> {
        val selectedIds = historyIds.toSet()
        if (selectedIds.isEmpty() || limit <= 0) return emptyList()
        return records.asSequence()
            .filter { it.field in setOf("LOCATION", "ROUTE", "WALK") && it.historyId in selectedIds }
            .filter { it.sourceMessageCreatedAt <= checkedAt && it.expression.isNotBlank() }
            .sortedByDescending { it.sourceMessageCreatedAt }
            .groupBy { it.id }.values.take(limit).flatten()
    }
}
