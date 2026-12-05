package com.example.chatagent.feature.chat.application

import com.example.chatagent.feature.chat.domain.ChatMessage
import com.example.chatagent.feature.chat.generation.ChatGenerationCoordinator
import com.example.chatagent.feature.chat.context.ConversationContext
import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.feature.chat.model.ModelSwitchCoordinator
import com.example.chatagent.feature.chat.prompt.ConversationPromptCoordinator
import com.example.chatagent.feature.chat.retrieval.HistorySearchCoordinator
import com.example.chatagent.feature.chat.retrieval.query.QueryInterpretationCoordinator
import com.example.chatagent.feature.chat.session.ConversationSessionCoordinator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Activity-owned state. Focused action files implement the session's operations. */
class ChatSession(
    internal val dependencies: ChatDependencies,
    scope: CoroutineScope
) {
    private val sessionJob = SupervisorJob(scope.coroutineContext[Job])
    internal val sessionScope = CoroutineScope(scope.coroutineContext + sessionJob)

    internal data class PendingCandidateSelection(
        val sourceMessageId: String,
        val assistantMessageId: String,
        val userText: String,
        val conversationId: String,
        val performanceId: Long? = null,
        val pipelineStartMs: Long? = null,
        val requestedOutputs: List<String> = emptyList(),
        val responseRequestType: com.example.chatagent.feature.chat.retrieval.HistoryRequestType =
            com.example.chatagent.feature.chat.retrieval.HistoryRequestType.RETRIEVE
    )

    internal var contextAgentConversationId: String? = null
    internal var contextAgentProfile: ProfileContextResult? = null
    internal val contextAgentPlans = linkedMapOf<String, com.example.chatagent.feature.chat.agent.ContextAgentPlan>()
    internal val contextAgentEnqueued = mutableSetOf<String>()
    internal var contextAgentTrace = emptyList<com.example.chatagent.feature.chat.retrieval.query.QueryExtractionTrace>()

    internal val performance = com.example.chatagent.capability.ai.performance.PipelinePerformance.shared
    internal val engineManager = com.example.chatagent.capability.ai.performance.PerformanceInferenceEngine(dependencies.engine, "chat")
    internal val embeddingEngineManager = dependencies.embedding
    internal val historyRepository = dependencies.history
    internal val historySearchCoordinator = HistorySearchCoordinator(historyRepository)
    internal val modelSwitchCoordinator = ModelSwitchCoordinator(engineManager, embeddingEngineManager)
    internal val queryInterpretationCoordinator = QueryInterpretationCoordinator(dependencies.models, engineManager, modelSwitchCoordinator,
        onStage = { name -> performance.phase(performance.active("chat"), name) },
        computationDispatcher = dependencies.computationDispatcher)
    internal val aiMemoryRepository = dependencies.memory
    internal val atomicClaimProcessor = dependencies.processor
    val memoryRuntime = dependencies.memoryRuntime ?: com.example.chatagent.feature.memory.application.MemoryRuntime(
        dependencies.memory, dependencies.history::getAllRecords, dependencies.models, dependencies.engine,
        dependencies.processor, dependencies.gate, scope, dependencies.epochMillis)
    internal val conversationPromptCoordinator = ConversationPromptCoordinator()
    internal val generationCoordinator = ChatGenerationCoordinator(dependencies.telemetry, engineManager)
    internal val conversationSession = ConversationSessionCoordinator()
    internal var currentConversationId: String
        get() = conversationSession.conversationId
        set(value) { conversationSession.restore(value, conversationContext) }
    internal var conversationContext: ConversationContext
        get() = conversationSession.context
        set(value) { conversationSession.updateContext(value) }
    internal var pendingCandidateSelection: PendingCandidateSelection? = null
    /** Explicit user selection wins over automatic conversation-topic changes. */
    internal var manuallySelectedHistoryId: String? = null
    internal var idleMemoryJob: Job? = null

    internal companion object {
        const val MEMORY_IDLE_DELAY_MS = 3 * 60_000L
        const val AUTOMATIC_BATCH_SIZE = 20
        const val OPTIONAL_CANDIDATE_MIN = 2
        const val OPTIONAL_CANDIDATE_MAX = 3
        const val SEMANTIC_ROUTING_TOP_K = 5
        // Low-similarity brute-force results are not useful routing evidence.
        // The legacy SQL path remains authoritative whenever it has a match.
        const val SEMANTIC_ROUTING_MIN_SCORE = 0.35f
    }

    private val _uiState = MutableStateFlow(ChatState(messages = listOf(
        ChatMessage(text = dependencies.characterMessages().conversation.greeting, isUser = false)
    )))
    val uiState: StateFlow<ChatState> = _uiState.asStateFlow()
    internal fun updateState(transform: (ChatState) -> ChatState) { _uiState.update(transform) }

    internal val models get() = dependencies.models
    internal val turns = TurnLifetime()

    init {
        // 엔진 상태 구독
        sessionScope.launch {
            engineManager.status.collect { engineStatus ->
                _uiState.update { current ->
                    current.copy(
                        status = engineStatus,
                        isGenerating = current.isGenerating
                    )
                }
            }
        }

        sessionScope.launch {
            memoryRuntime.uiState.collect { memory ->
                _uiState.update { it.copy(isMemoryProcessing = memory.isMemoryProcessing) }
            }
        }

        restoreLatestConversationOrCreate()

        sessionScope.launch {
            historyRepository.records.collect { records ->
                _uiState.update { state ->
                    state.copy(
                        historyRecordCount = records.size,
                        historyRecords = records,
                        selectedHistoryId = state.selectedHistoryId?.takeIf { selectedId ->
                            records.any { it.id == selectedId }
                        }
                    )
                }
            }
        }

        // 사용 가능한 로컬 모델 탐색 및 자동 로드
        scanAndAutoLoadModel(dependencies.modelPath)
        refreshMemoryInspector()
    }

    internal fun currentTimeString(): String {
        return SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(dependencies.epochMillis()))
    }

    internal fun ChatMessageEntity.toChatMessageOrNull(): ChatMessage? {
        val isUser = when (role) {
            "user" -> true
            "assistant" -> false
            else -> return null
        }
        return ChatMessage(
            id = id,
            text = text,
            isUser = isUser,
            photoUri = photoUri,
            timestamp = SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(createdAt))
        )
    }

    val visionTests get() = dependencies.visionTests

    fun close() {
        performance.finish(performance.active("chat"), "세션 종료", 0)
        turns.cancel()
        idleMemoryJob?.cancel()
        sessionJob.cancel()
    }
}
