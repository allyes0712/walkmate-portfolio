package com.example.chatagent.feature.chat.application

internal fun ChatSession.scheduleIdleMemoryProcessing() {
    // Memory extraction is user-triggered from Status. Conversation turns only enqueue data.
    cancelIdleMemoryProcessing()
}

/** 대화 활동 후 별도의 idle 작업은 예약하지 않는다. */
internal fun ChatSession.onConversationActivity() {
    // Manual Status updates do not need an idle timer reset.
}

internal fun ChatSession.cancelIdleMemoryProcessing() {
    idleMemoryJob?.cancel()
    idleMemoryJob = null
}

internal fun ChatSession.processMemoryAfterNoteCreated() {
    cancelIdleMemoryProcessing()
}

internal fun ChatSession.queueConversationSummaryOnExit() {
    val conversationId = currentConversationId
    val historyId = uiState.value.selectedHistoryId ?: conversationContext.activeHistoryIds.singleOrNull()
    if (historyId == null || uiState.value.messages.none { it.isUser }) return
    val lastMessageId = uiState.value.messages.lastOrNull { it.isUser }?.id ?: return
    memoryRuntime.queueConversationSummary(conversationId, historyId, lastMessageId)
}

/** Runs the same durable summary queue immediately while the user keeps the chat open. */
internal fun ChatSession.summarizeConversationToMemo() {
    val historyId = uiState.value.selectedHistoryId ?: conversationContext.activeHistoryIds.singleOrNull()
    if (historyId == null) {
        updateState { it.copy(notice = "요약을 저장할 History를 먼저 선택해주세요.") }
        return
    }
    if (uiState.value.messages.none { it.isUser }) {
        updateState { it.copy(notice = "먼저 선택한 기록에 대해 대화해주세요.") }
        return
    }
    if (uiState.value.isGenerating || uiState.value.isSavingMemo) return

    val conversationId = currentConversationId
    updateState { it.copy(isSavingMemo = true) }
    val lastMessageId = uiState.value.messages.lastOrNull { it.isUser }?.id ?: return
    memoryRuntime.summarizeConversation(conversationId, historyId, lastMessageId) { report ->
        updateState { state -> state.copy(
            isSavingMemo = false,
            notice = if (currentConversationId != conversationId) state.notice
                else if (report.succeeded > 0) "대화 요약을 History에 저장했습니다."
                else "대화 요약을 저장하지 못했습니다."
        ) }
    }
}
