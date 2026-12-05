package com.example.chatagent.feature.chat.context

import com.example.chatagent.feature.chat.domain.ChatMessage

/** One embedding query containing recent dialogue followed by the current utterance. */
object MemorySearchQueryBuilder {
    const val EMBEDDING_CONTEXT_LENGTH = 2_048
    private const val HISTORY_MESSAGES = 4
    private const val HISTORY_MESSAGE_CHARS = 200
    private const val CURRENT_MESSAGE_CHARS = 800

    fun build(current: String, messages: List<ChatMessage>, currentUserMessageId: String? = null,
              assistantMessageId: String? = null): String {
        if (current.isBlank()) return ""
        // The UI already contains this turn's user message and assistant progress placeholder.
        val currentIndex = messages.indexOfFirst { it.id == currentUserMessageId }
        val preceding = if (currentIndex >= 0) messages.take(currentIndex) else messages
        val recent = preceding.filter {
            it.id != assistantMessageId && it.text.isNotBlank() &&
                it.metrics?.isStreaming != true && !it.isHistorySelectionPrompt
        }.dropWhile { !it.isUser }.takeLast(HISTORY_MESSAGES)
        return buildString {
            recent.forEach { message ->
                append(if (message.isUser) "사용자: " else "AI: ")
                appendLine(compact(message.text, HISTORY_MESSAGE_CHARS))
            }
            append("사용자(현재): ")
            append(compact(current, CURRENT_MESSAGE_CHARS))
        }
    }

    private fun compact(text: String, limit: Int): String {
        val normalized = text.trim().replace(Regex("\\s+"), " ")
        if (normalized.length <= limit) return normalized
        val half = (limit - 3) / 2
        return normalized.take(half) + " … " + normalized.takeLast(limit - half - 3)
    }
}
