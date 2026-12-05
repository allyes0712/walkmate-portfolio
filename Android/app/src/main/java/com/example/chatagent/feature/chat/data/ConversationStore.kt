package com.example.chatagent.feature.chat.data

import com.example.chatagent.feature.chat.context.HistoryContextLink

import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.chat.data.db.ConversationEntity

import com.example.chatagent.feature.chat.data.db.MessageContextLinkEntity

import com.example.chatagent.feature.chat.data.db.PendingHistorySelectionEntity
import java.util.UUID

/** Conversation persistence and selection state; no memory processing commands. */
interface ConversationStore {
    suspend fun saveRecommendationEvent(messageId: String, payload: String) {}
    suspend fun getRecommendationEvents(messageIds: List<String>): Map<String, String> = emptyMap()

    suspend fun ensureConversation(conversationId: String,
        activeHistoryId: String? = null): Unit
    suspend fun deleteAllConversationsAndQueue(): Unit
    suspend fun savePendingHistorySelection(conversationId: String,
        sourceMessageId: String,
        assistantMessageId: String,
        userText: String,
        candidateHistoryIds: List<String>): Unit
    suspend fun getPendingHistorySelection(conversationId: String): PendingHistorySelectionEntity?
    suspend fun deletePendingHistorySelection(conversationId: String): Unit
    suspend fun saveMessage(id: String = UUID.randomUUID().toString(),
        conversationId: String,
        role: String,
        text: String,
        photoUri: String? = null): String
    suspend fun saveContextLinks(messageId: String,
        links: List<HistoryContextLink>): Unit
    suspend fun getRecommendationRouteLinks(messageIds: List<String>): List<MessageContextLinkEntity> = emptyList()
    suspend fun updateConversationActiveHistory(conversationId: String,
        activeHistoryId: String?): Unit
    suspend fun getMessages(conversationId: String): List<ChatMessageEntity>
    suspend fun getLatestConversationWithMessages(): ConversationEntity?
}
