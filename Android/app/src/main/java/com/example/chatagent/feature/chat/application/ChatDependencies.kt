package com.example.chatagent.feature.chat.application

import com.example.chatagent.capability.ai.application.AiTaskGate

import com.example.chatagent.platform.ai.runtime.EmbeddingEngine
import com.example.chatagent.platform.ai.runtime.InferenceEngine

/** Created at the app boundary; shared native engines must share one task gate. */
class ChatDependencies(
    val engine: InferenceEngine,
    val embedding: EmbeddingEngine,
    val history: com.example.chatagent.feature.chat.retrieval.ChatHistoryStore,
    val memory: com.example.chatagent.feature.chat.data.ChatMemoryStore,
    val processor: com.example.chatagent.feature.memory.extraction.MemoryBatchProcessor,
    val gate: AiTaskGate,
    val models: com.example.chatagent.capability.ai.model.AiModelStore,
    val telemetry: com.example.chatagent.feature.chat.generation.InferenceTelemetry,
    val currentLocation: suspend () -> String? = { null },
    val elapsedMillis: () -> Long,
    val epochMillis: () -> Long = System::currentTimeMillis,
    /** Optional local model path supplied by the host app. No import or picker is involved. */
    val modelPath: String? = null,
    val preparePhoto: suspend (String) -> java.io.File = { error("사진 입력을 사용할 수 없습니다.") },
    val visionTests: VisionTestRunner? = null,
    val recommendationContext: suspend () -> com.example.chatagent.feature.chat.recommendation.RecommendationContext = {
        com.example.chatagent.feature.chat.recommendation.RecommendationContext(epochMillis())
    },
    val recommendationMusic: suspend (List<String>) -> List<com.example.chatagent.feature.chat.recommendation.MusicObservation> = { emptyList() },
    /** Read at generation time so character changes also affect an existing chat session. */
    val characterStylePrompt: () -> String = { "" },
    val characterMessages: () -> com.example.chatagent.capability.character.domain.CharacterMessages = {
        com.example.chatagent.capability.character.domain.CharacterMessages.DEFAULT
    },
    val memoryRuntime: com.example.chatagent.feature.memory.application.MemoryRuntime? = null,
    val computationDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default
)
