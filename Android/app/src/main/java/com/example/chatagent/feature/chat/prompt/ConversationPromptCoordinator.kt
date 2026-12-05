package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.feature.memory.retrieval.RelevantMemory
import com.example.chatagent.feature.chat.context.ConversationContext

import com.example.chatagent.feature.history.domain.HistoryItem

/** 최종 답변에 주입할 History/Memory context 조립을 담당한다. */
class ConversationPromptCoordinator {
    fun buildHistoryContext(
        enabled: Boolean,
        query: String,
        histories: List<HistoryItem>,
        conversationContext: ConversationContext,
        selectedHistoryId: String?,
        interpretationHint: String?,
        relevantMemory: RelevantMemory,
        currentLocation: String?,
        userConfirmedHistorySelection: Boolean = false,
        includeUnscopedHistory: Boolean = true,
        extractedFields: Set<String>? = null
    ): String? {
        if (!enabled) return null
        val promptContext = conversationContext.takeIf {
            it.activeHistoryIds.isNotEmpty() || it.candidateHistoryIds.isNotEmpty() ||
                it.recentKeywords.isNotEmpty()
        } ?: selectedHistoryId?.let { ConversationContext(activeHistoryIds = listOf(it)) }
        val scopedIds = (promptContext?.activeHistoryIds.orEmpty() + promptContext?.candidateHistoryIds.orEmpty()).distinct()
        val contextRecords = if (scopedIds.isNotEmpty()) histories.filter { it.id in scopedIds } else histories
        return HistoryPromptContextBuilder.build(
            records = contextRecords,
            query = query,
            conversationContext = promptContext,
            summaryRecords = histories,
            interpretationHint = interpretationHint,
            relevantClaims = relevantMemory.claims,
            relevantSummaries = relevantMemory.summaries,
            currentLocation = currentLocation,
            userConfirmedHistorySelection = userConfirmedHistorySelection,
            includeGlobalFallback = includeUnscopedHistory || scopedIds.isNotEmpty(),
            extractedFields = extractedFields
        )
    }
}
