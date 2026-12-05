package com.example.chatagent.feature.chat.model

import com.example.chatagent.platform.ai.runtime.EmbeddingEngine
import com.example.chatagent.platform.ai.runtime.EngineStatus
import com.example.chatagent.platform.ai.runtime.InferenceEngine
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Called under AiTaskGate. Restoration completes even when the owner is cancelled. */
class ModelSwitchCoordinator(
    private val conversationEngine: InferenceEngine,
    private val embeddingEngine: EmbeddingEngine
) {
    suspend fun <T> withEmbeddingModel(
        conversationModel: File?,
        embeddingModel: File,
        contextLength: Int = 512,
        block: suspend () -> T
    ): T {
        var releasedConversation = false
        try {
            if (conversationModel != null && conversationEngine.status.value is EngineStatus.Ready) {
                conversationEngine.releaseLoadedModelAwait()
                releasedConversation = true
            }
            embeddingEngine.loadModel(embeddingModel, contextLength).getOrThrow()
            return block()
        } finally {
            withContext(NonCancellable) {
                try {
                    embeddingEngine.unload()
                } finally {
                    if (releasedConversation && conversationModel != null) {
                        conversationEngine.loadModelAwait(conversationModel).getOrThrow()
                    }
                }
            }
        }
    }

    suspend fun <T> withQueryExtractorModel(
        conversationModel: File?,
        extractorModel: File,
        block: suspend () -> T
    ): T {
        val shouldSwitch = conversationModel != null &&
            conversationModel.absolutePath != extractorModel.absolutePath &&
            conversationEngine.status.value is EngineStatus.Ready
        try {
            if (shouldSwitch) {
                conversationEngine.releaseLoadedModelAwait()
                conversationEngine.loadModelAwait(extractorModel).getOrThrow()
            }
            return block()
        } finally {
            withContext(NonCancellable) {
                if (shouldSwitch) {
                    conversationEngine.releaseLoadedModelAwait()
                    conversationEngine.loadModelAwait(conversationModel).getOrThrow()
                }
            }
        }
    }
}
