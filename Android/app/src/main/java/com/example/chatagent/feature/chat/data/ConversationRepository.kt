package com.example.chatagent.feature.chat.data

import android.content.Context
import androidx.room.withTransaction

import com.example.chatagent.feature.chat.context.HistoryContextLink

import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.chat.data.db.ConversationEntity

import com.example.chatagent.feature.chat.data.db.MessageContextLinkEntity

import com.example.chatagent.feature.chat.data.db.PendingHistorySelectionEntity

import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

import com.example.chatagent.feature.chat.data.db.*

class ConversationRepository internal constructor(private val database: com.example.chatagent.platform.database.AppDatabase) : ConversationStore {
    private val dao = database.aiMemoryDao()

    override suspend fun ensureConversation(
        conversationId: String,
        activeHistoryId: String?
    ) = withContext(Dispatchers.IO) {
        dao.insertConversation(
            ConversationEntity(
                conversationId,
                System.currentTimeMillis(),
                null,
                activeHistoryId
            )
        )
    }

    override suspend fun deleteAllConversationsAndQueue() = withContext(Dispatchers.IO) {
        // 메시지와 연결/큐만 비운다. 이미 저장된 atomic memory와 episode summary는 보존한다.
        database.withTransaction {
            dao.deleteAllContextLinks()
            dao.deleteAllPendingExtractions()
            dao.deleteAllPendingHistorySelections()
            dao.deleteAllMessages()
            dao.deleteAllConversations()
        }
    }

    override suspend fun savePendingHistorySelection(
        conversationId: String,
        sourceMessageId: String,
        assistantMessageId: String,
        userText: String,
        candidateHistoryIds: List<String>
    ) = withContext(Dispatchers.IO) {
        dao.insertPendingHistorySelection(
            PendingHistorySelectionEntity(
                conversationId,
                sourceMessageId,
                assistantMessageId,
                userText,
                candidateHistoryIds.joinToString(","),
                System.currentTimeMillis()
            )
        )
    }

    override suspend fun getPendingHistorySelection(conversationId: String): PendingHistorySelectionEntity? =
        withContext(Dispatchers.IO) { dao.getPendingHistorySelection(conversationId) }

    override suspend fun deletePendingHistorySelection(conversationId: String) = withContext(Dispatchers.IO) {
        dao.deletePendingHistorySelection(conversationId)
    }

    override suspend fun saveMessage(
        id: String,
        conversationId: String,
        role: String,
        text: String,
        photoUri: String?
    ): String = withContext(Dispatchers.IO) {
        database.withTransaction {
            val previous = dao.getMessage(id)
            val message = ChatMessageEntity(
                id,
                conversationId,
                role,
                text,
                previous?.createdAt ?: System.currentTimeMillis()
            )
            // Repeated calls for the same turn must not replace a message and cascade its links.
            message.photoUri = photoUri ?: previous?.photoUri
            dao.upsertMessage(message)
        }
        id
    }

    override suspend fun saveContextLinks(
        messageId: String,
        links: List<HistoryContextLink>
    ) = withContext(Dispatchers.IO) {
        if (links.isEmpty()) return@withContext
        val createdAt = System.currentTimeMillis()
        dao.insertContextLinks(
            links.map { link ->
                MessageContextLinkEntity(
                    UUID.randomUUID().toString(),
                    messageId,
                    link.historyId,
                    link.linkType,
                    link.confidence,
                    createdAt
                )
            }
        )
    }

    override suspend fun saveRecommendationEvent(messageId: String, payload: String) = withContext(Dispatchers.IO) {
        dao.saveRecommendationEvent(com.example.chatagent.feature.chat.data.db.RecommendationEventEntity(messageId, payload))
    }

    override suspend fun getRecommendationEvents(messageIds: List<String>) = withContext(Dispatchers.IO) {
        messageIds.chunked(500).flatMap { dao.getRecommendationEvents(it) }.associate { it.messageId to it.payload }
    }

    override suspend fun getRecommendationRouteLinks(messageIds: List<String>) = withContext(Dispatchers.IO) {
        messageIds.chunked(500).flatMap { dao.getRecommendationRouteLinks(it) }
    }

    override suspend fun updateConversationActiveHistory(
        conversationId: String,
        activeHistoryId: String?
    ) = withContext(Dispatchers.IO) {
        dao.updateConversationActiveHistory(conversationId, activeHistoryId)
    }

    override suspend fun getMessages(conversationId: String): List<ChatMessageEntity> = withContext(Dispatchers.IO) {
        dao.getMessages(conversationId)
    }

    override suspend fun getLatestConversationWithMessages() = withContext(Dispatchers.IO) {
        dao.getLatestConversationWithMessages()
    }

}
