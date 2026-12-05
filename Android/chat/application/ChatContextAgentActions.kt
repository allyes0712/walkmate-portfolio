package com.example.chatagent.feature.chat.application

import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.feature.chat.agent.ContextAction
import com.example.chatagent.feature.chat.agent.ContextAgentPlan
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.context.ContextUpdateResult
import com.example.chatagent.feature.chat.context.HistoryContextLink
import com.example.chatagent.feature.chat.retrieval.query.QueryDialogueTurn
import com.example.chatagent.feature.chat.retrieval.query.QueryExtractionTrace
import com.example.chatagent.feature.memory.retrieval.GraphMemoryRetriever
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import org.json.JSONArray
import org.json.JSONObject

/** Decisions select existing services; no direct writes to profiles or History source records. */
internal suspend fun ChatSession.prepareContextAgent(text: String, dialogue: List<QueryDialogueTurn>, messageId: String): ContextAgentPlan {
    if (contextAgentConversationId != currentConversationId) {
        contextAgentConversationId = currentConversationId
        contextAgentProfile = null
        contextAgentPlans.clear()
        contextAgentEnqueued.clear()
    }
    // Re-resolve kept IDs against the current graph: deleted/superseded memories cannot survive in the cache.
    contextAgentProfile?.let { previous ->
        val now = dependencies.epochMillis()
        val current = GraphMemoryRetriever.candidates(aiMemoryRepository, historyRepository.getAllRecords(), now)
            .map { ProfilePostProcessor.evaluate(it, now) }
        contextAgentProfile = previous.keep(current)
    }
    val history = (if (uiState.value.historyEnabled) historyRepository.getAllRecords() else emptyList()).filter { it.id in conversationContext.activeHistoryIds }.take(3)
    val state = JSONObject().put("history_enabled", uiState.value.historyEnabled)
        .put("history", JSONArray(history.map { JSONObject().put("id",it.id).put("date",it.timestamp)
            .put("location",it.locationAddress.take(100)).put("note",it.note.take(120)) }))
        .put("profile",contextAgentProfile?.context.orEmpty().take(1100))
    val body = PromptRepository.render("retrieval/context_agent",mapOf("USER_MESSAGE" to text,
        "CONTEXT" to state.toString(),"DIALOGUE" to dialogue.takeLast(6).joinToString("\n") {
            "${if(it.isUser) "user" else "assistant"}: ${it.text.take(250)}"
        }))
    val traces = mutableListOf<QueryExtractionTrace>()
    var plan: ContextAgentPlan? = null
    for (attempt in 0..1) {
        val trace = queryInterpretationCoordinator.contextDecision(body + if(attempt == 0) "" else
            "\n이전 출력이 규약에 맞지 않습니다. update=extract의 evidence는 현재 사용자 원문이어야 합니다.")
        plan = ContextAgentPlan.parse(trace.rawResult,text)
        traces += trace.copy(parsed=plan != null)
        if(plan != null) break
    }
    contextAgentTrace = traces
    updateState { it.copy(memoryInspector=it.memoryInspector.copy(lastQueryTrace=traces,
        lastQueryStatus=if(plan == null) "CONTEXT_AGENT_INVALID" else "CONTEXT_AGENT_READY")) }
    val decision = plan ?: throw QueryInterpretationFailure()
    contextAgentPlans[messageId] = decision
    while(contextAgentPlans.size > 20) {
        val oldest = contextAgentPlans.keys.first()
        contextAgentPlans.remove(oldest)
        contextAgentEnqueued.remove(oldest)
    }
    if (decision.history == ContextAction.SEARCH) manuallySelectedHistoryId = null
    if(decision.history == ContextAction.CLEAR) {
        conversationContext = ConversationContext()
        manuallySelectedHistoryId = null
        pendingCandidateSelection = null
        aiMemoryRepository.deletePendingHistorySelection(currentConversationId)
        aiMemoryRepository.updateConversationActiveHistory(currentConversationId,null)
        updateState { it.copy(selectedHistoryId=null,showExtendedCandidateCards=false) }
    }
    contextAgentProfile = when(decision.profile) {
        ContextAction.KEEP -> contextAgentProfile
        ContextAction.CLEAR -> ProfileContextResult(null,"Context Agent · 해제")
        ContextAction.SEARCH -> retrieveProfileContext(
            (dialogue.takeLast(2).map { it.text } + text).joinToString("\n"), emptySet())
    }
    // Queue only the original source message. Existing extraction/relation/conflict logic owns permanent updates.
    if(decision.extractMemory) enqueueTurnMemory(currentConversationId,messageId,
        (if (decision.history == ContextAction.SEARCH) null else conversationContext.activeHistoryIds.singleOrNull()),"user_message")
    return decision
}

internal fun ChatSession.contextAgentHistoryUpdate(plan: ContextAgentPlan?): ContextUpdateResult? {
    if(plan == null || plan.history == ContextAction.SEARCH) return null
    val context = if(plan.history == ContextAction.CLEAR) ConversationContext() else conversationContext
    return ContextUpdateResult(context, context.activeHistoryIds.map { HistoryContextLink(it,"active",1f) } +
        context.candidateHistoryIds.map { HistoryContextLink(it,"candidate",0.8f) })
}

internal suspend fun ChatSession.enqueueTurnMemory(conversationId: String, sourceMessageId: String,
    historyId: String?, triggerReason: String) {
    val plan = contextAgentPlans[sourceMessageId]
    if(plan != null) {
        if(!plan.extractMemory) return
        if(sourceMessageId in contextAgentEnqueued) {
            if(historyId != null) aiMemoryRepository.attachPendingExtractionHistory(sourceMessageId,historyId)
            return
        }
    }
    aiMemoryRepository.enqueuePendingExtraction(conversationId,sourceMessageId,historyId,triggerReason)
    if(plan != null) contextAgentEnqueued += sourceMessageId
}
