package com.example.chatagent.feature.memory.application

import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.memory.data.db.PendingExtractionEntity

/** Existing durable queue keys encode the final user turn; no schema migration is needed. */
internal object ConversationSummaryBoundary {
    fun messages(task: PendingExtractionEntity, messages: List<ChatMessageEntity>): List<ChatMessageEntity> {
        if (task.sourceMessageId == "summary:${task.conversationId}") {
            // Legacy keys did not encode an endpoint. Preserve their enqueue-time boundary.
            return messages.takeWhile { it.createdAt <= task.createdAt }
        }
        val prefix = "summary:${task.conversationId}:${task.historyId}:"
        require(task.sourceMessageId.startsWith(prefix)) { "요약 대상 메시지 범위를 확인할 수 없습니다." }
        val lastUserId = task.sourceMessageId.removePrefix(prefix)
        val index = messages.indexOfFirst { it.id == lastUserId && it.role == "user" }
        require(index >= 0) { "요약 대상 원문이 삭제되었습니다." }
        val nextTurn = (index + 1 until messages.size).firstOrNull { messages[it].role == "user" } ?: messages.size
        return messages.take(nextTurn)
    }
}
