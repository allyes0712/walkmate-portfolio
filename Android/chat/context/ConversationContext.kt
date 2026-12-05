package com.example.chatagent.feature.chat.context

import com.example.chatagent.feature.memory.domain.ContextEntityRef

enum class HistoryFocusStatus {
    GLOBAL,
    CANDIDATE,
    CONFIRMED
}

data class ConversationContext(
    val activeHistoryIds: List<String> = emptyList(),
    val candidateHistoryIds: List<String> = emptyList(),
    val recentKeywords: List<String> = emptyList(),
    val focusStatus: HistoryFocusStatus = HistoryFocusStatus.GLOBAL,
    val activeEntities: List<ContextEntityRef> = emptyList()
)

data class HistoryContextLink(
    val historyId: String,
    val linkType: String,
    val confidence: Float
)

data class ContextUpdateResult(
    val context: ConversationContext,
    val links: List<HistoryContextLink>
)
