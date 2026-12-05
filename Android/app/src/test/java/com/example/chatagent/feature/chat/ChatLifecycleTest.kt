package com.example.chatagent.feature.chat

import com.example.chatagent.platform.ai.runtime.*
import com.example.chatagent.feature.chat.generation.ChatGenerationCoordinator
import com.example.chatagent.feature.chat.generation.InferenceTelemetry
import com.example.chatagent.feature.chat.application.TurnLifetime
import com.example.chatagent.feature.chat.application.loadModel

import com.example.chatagent.capability.ai.application.AiTaskGate

import com.example.chatagent.feature.chat.model.ModelSwitchCoordinator
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

internal class FakeEngine : InferenceEngine {
    override val status = MutableStateFlow<EngineStatus>(EngineStatus.Ready("chat"))
    var stops = 0
    var loads = mutableListOf<String>()
    var token: ((String) -> Unit)? = null
    var done: ((String, Int, Long) -> Unit)? = null
    var fail: ((String) -> Unit)? = null
    var jsonCalls = 0
    override fun predictJson(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) {
        jsonCalls++
        predict(prompt, onToken, onDone, onError)
    }
    val prompts = mutableListOf<String>()
    override fun loadModel(file: File, onLoaded: (Boolean) -> Unit) { loads.add(file.name); onLoaded(true) }
    override suspend fun loadModelAwait(file: File): Result<Unit> {
        loads.add(file.name); status.value = EngineStatus.Ready(file.name)
        return Result.success(Unit)
    }
    override suspend fun releaseLoadedModelAwait() { status.value = EngineStatus.Unloaded }
    override fun isModelLoaded(file: File) = (status.value as? EngineStatus.Ready)?.modelName == file.name
    override fun predict(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) {
        prompts.add(prompt)
        token = onToken; done = onDone; fail = onError
    }
    override fun stopPrediction() { stops++ }
}

internal class FakeEmbedding : EmbeddingEngine {
    var unloaded = false
    var failLoad = false
    var embeddingFor: (String) -> FloatArray = { floatArrayOf(1f) }
    override suspend fun loadModel(file: File, contextLength: Int): Result<Unit> =
        if (failLoad) Result.failure(IllegalStateException("load failed")) else Result.success(Unit)
    override suspend fun embed(text: String) = Result.success(embeddingFor(text))
    override suspend fun unload() { yield(); unloaded = true }
    override fun isLoaded(file: File?) = !unloaded
}

internal object FakeTelemetry : InferenceTelemetry {
    override fun epochMillis() = 100L
    override fun elapsedMillis() = 100L
    override fun ramMb() = 0L
    override fun temperatureCelsius() = 0f
}

@OptIn(ExperimentalCoroutinesApi::class)
class ChatLifecycleTest {
    @Test fun cancelledGenerationIgnoresLateTokensAndCompletion() = runTest {
        val engine = FakeEngine()
        val generator = ChatGenerationCoordinator(FakeTelemetry, engine)
        val outputs = mutableListOf<String>()
        val job = launch {
            generator.generateAwait("prompt", onUpdate = { text, _ -> outputs.add(text) },
                onDone = { text, _ -> outputs.add(text) }, onError = { text, _ -> outputs.add(text) })
        }
        runCurrent()
        engine.token!!("first")
        job.cancelAndJoin()
        engine.token!!("late")
        engine.done!!("late completion", 2, 100)
        assertEquals(listOf("first"), outputs)
        assertEquals(1, engine.stops)
    }

    @Test fun emptyNativeCompletionIsReportedAsFailure() = runTest {
        val engine = FakeEngine()
        val generator = ChatGenerationCoordinator(FakeTelemetry, engine)
        val outputs = mutableListOf<String>()
        val job = launch {
            generator.generateAwait("prompt", onUpdate = { _, _ -> },
                onDone = { text, _ -> outputs.add("done:$text") },
                onError = { text, _ -> outputs.add("error:$text") })
        }
        runCurrent()
        engine.done!!("", 0, 100)
        job.join()

        assertEquals(1, outputs.size)
        assertTrue(outputs.single().startsWith("error:"))
        assertTrue(outputs.single().contains("컨텍스트 한도"))
    }

    @Test fun cancelledEmbeddingRestoresConversationBeforeGateIsReleased() = runTest {
        val engine = FakeEngine()
        val embedding = FakeEmbedding()
        val gate = AiTaskGate()
        val switch = ModelSwitchCoordinator(engine, embedding)
        val order = mutableListOf<String>()
        val job = launch { gate.run { switch.withEmbeddingModel(File("chat"), File("embed")) { awaitCancellation() } } }
        runCurrent()
        val next = launch { gate.run { assertTrue(embedding.unloaded); assertEquals(listOf("chat"), engine.loads); order.add("next") } }
        runCurrent()
        assertTrue(order.isEmpty())
        job.cancelAndJoin()
        next.join()
        assertEquals(listOf("next"), order)
    }

    @Test fun modelLoadFailureRestoresConversation() = runTest {
        val engine = FakeEngine()
        val embedding = FakeEmbedding().apply { failLoad = true }
        val result = runCatching { ModelSwitchCoordinator(engine, embedding).withEmbeddingModel(File("chat"), File("embed")) { error("must not run") } }
        assertTrue(result.isFailure)
        assertTrue(embedding.unloaded)
        assertEquals(listOf("chat"), engine.loads)
    }

    @Test fun cancellationInvalidatesOldTurnBeforeNextTurnStarts() = runTest {
        val turns = TurnLifetime()
        turns.launch(backgroundScope) { awaitCancellation() }
        val old = turns.current
        turns.cancel()
        assertFalse(turns.isCurrent(old))
        turns.launch(backgroundScope) { }
        assertFalse(turns.isCurrent(old))
    }
}
