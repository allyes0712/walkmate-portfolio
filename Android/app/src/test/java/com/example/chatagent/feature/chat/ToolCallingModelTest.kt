package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.model.ModelSwitchCoordinator
import com.example.chatagent.feature.chat.retrieval.query.QueryInterpretationCoordinator
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ToolCallingModelTest {
    @Test fun agentUsesDedicatedModelAndRestoresConversation() = runTest {
        verifyModel(toolAgent = true, dedicated = true, extractor = true, expected = "tool.gguf")
    }
    @Test fun legacyClassifierKeepsItsOwnModel() = runTest {
        verifyModel(toolAgent = false, dedicated = true, extractor = true, expected = "query.gguf")
    }
    @Test fun unsetToolModelFallsBackToExtractor() = runTest {
        verifyModel(toolAgent = true, dedicated = false, extractor = true, expected = "query.gguf")
    }
    @Test fun noAuxiliaryModelUsesConversationWithoutSwitching() = runTest {
        verifyModel(toolAgent = true, dedicated = false, extractor = false, expected = null)
    }

    private suspend fun TestScope.verifyModel(toolAgent: Boolean, dedicated: Boolean, extractor: Boolean, expected: String?) {
        val engine = FakeEngine()
        val models = FakeModels().apply {
            conversationFile = File("chat.gguf")
            queryExtractorFile = if (extractor) File("query.gguf") else null
            toolCallingFile = if (dedicated) File("tool.gguf") else null
        }
        val coordinator = QueryInterpretationCoordinator(models, engine, ModelSwitchCoordinator(engine, FakeEmbedding()))
        val result = async { coordinator.extract("안녕", true, false, toolAgent = toolAgent) }
        runCurrent()
        assertEquals(expected?.let(::listOf).orEmpty(), engine.loads)
        engine.done!!(if (toolAgent) """{"tool":"continue_conversation","context":"keep","arguments":{}}"""
            else """{"type":"conversation"}""", 1, 1)
        runCurrent()
        if (!toolAgent) {
            engine.done!!("{}", 1, 1)
            runCurrent()
        }
        assertEquals("conversation", result.await().query?.request?.type)
        assertEquals(expected?.let { listOf(it, "chat.gguf") }.orEmpty(), engine.loads)
    }
}
