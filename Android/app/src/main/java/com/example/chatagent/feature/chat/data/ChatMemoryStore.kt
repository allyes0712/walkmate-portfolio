package com.example.chatagent.feature.chat.data

import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.feature.memory.data.MemoryStore
import com.example.chatagent.feature.memory.data.RepositoryMemoryStore

/** Chat's integration port combines conversation storage with the memory API it consumes. */
interface ChatMemoryStore : ConversationStore, MemoryStore

class RepositoryChatMemoryStore(
    repository: AiMemoryRepository,
    private val conversations: ConversationRepository = ConversationRepository(repository.database)
) : ChatMemoryStore,
    ConversationStore by conversations,
    MemoryStore by RepositoryMemoryStore(repository) {
    override suspend fun getMessages(conversationId: String) = conversations.getMessages(conversationId)
}
