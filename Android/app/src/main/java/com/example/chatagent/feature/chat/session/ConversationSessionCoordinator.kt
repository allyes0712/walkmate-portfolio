package com.example.chatagent.feature.chat.session

import com.example.chatagent.feature.chat.context.ConversationContext
import java.util.UUID

/** 현재 대화 ID와 active/candidate History context의 lifecycle을 관리한다. */
class ConversationSessionCoordinator {
    var conversationId: String = UUID.randomUUID().toString()
        private set
    var context: ConversationContext = ConversationContext()
        private set

    fun restore(id: String, restoredContext: ConversationContext) {
        conversationId = id
        context = restoredContext
    }

    fun updateContext(updated: ConversationContext) {
        context = updated
    }

    fun startNew(initialContext: ConversationContext = ConversationContext()): String {
        conversationId = UUID.randomUUID().toString()
        context = initialContext
        return conversationId
    }

    fun reset() = startNew()
}
