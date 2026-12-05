package com.example.chatagent.feature.chat.prompt

import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.capability.ai.prompt.PromptTurn
import com.example.chatagent.feature.chat.domain.ChatMessage

/** Adapts chat messages to the common model formatter without exposing chat UI types to memory. */
object PromptTemplateHelper {
    internal const val MAX_ESTIMATED_INPUT_TOKENS = ModelPromptFormatter.MAX_ESTIMATED_INPUT_TOKENS
    internal fun estimatedTokenCount(text: String) = ModelPromptFormatter.estimatedTokenCount(text)
    fun formatPrompt(
        currentPrompt: String,
        history: List<ChatMessage> = emptyList(),
        historyContext: String? = null,
        systemPrompt: String = ChatPromptPolicy.SYSTEM_PROMPT,
        maxHistoryTurns: Int = 4,
        enableContextualFollowUp: Boolean = true,
        modelName: String? = null,
        excludedHistoryMessageIds: Set<String> = emptySet()
    ): String = ModelPromptFormatter.formatPrompt(
        currentPrompt, history.map { PromptTurn(it.id, it.text, it.isUser) }, historyContext,
        systemPrompt, maxHistoryTurns, enableContextualFollowUp, modelName, excludedHistoryMessageIds)
}
