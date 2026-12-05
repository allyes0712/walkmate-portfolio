package com.example.chatagent.feature.chat

import com.example.chatagent.platform.ai.runtime.*

import com.example.chatagent.capability.ai.application.AiTaskGate
import com.example.chatagent.feature.chat.application.PhotoChatPrompt
import com.example.chatagent.feature.chat.application.DEFAULT_PHOTO_QUESTION
import com.example.chatagent.feature.chat.application.EngineVisionTestRunner

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class VisionTestRunnerTest {
    @get:Rule val files = TemporaryFolder()
    @Test fun cancellationStopsGenerationAndRestoresModelBeforeReleasingGate() = runTest {
        val engine = FakeEngine()
        val gate = AiTaskGate()
        val original = files.newFile()
        val runner = EngineVisionTestRunner(engine)
        val job = launch { gate.run { runner.run(original, original, original, PhotoChatPrompt(DEFAULT_PHOTO_QUESTION), original) {} } }
        runCurrent()
        assertTrue(gate.isBusy)
        job.cancelAndJoin()
        assertEquals(listOf("vision", "predict", "stop", "release", "restore"), engine.events)
        assertFalse(gate.isBusy)
    }
    @Test fun nativeCompletionDeliversStreamAndRestoresModel() = runTest {
        val engine = FakeEngine().apply { complete = true }
        val gate = AiTaskGate()
        val original = files.newFile()
        val tokens = mutableListOf<String>()
        val result = withTimeout(1_000) {
            gate.run { EngineVisionTestRunner(engine).run(original, original, original, PhotoChatPrompt(DEFAULT_PHOTO_QUESTION), original) { tokens += it } }
        }
        assertEquals(listOf("hello"), tokens)
        assertEquals("hello", result.text)
        assertEquals(listOf("vision", "predict", "release", "restore"), engine.events)
        assertFalse(gate.isBusy)
    }
    @Test fun mixedTurnPassesObservationToReplyAndStreamsOnlyReply() = runTest {
        val engine = FakeEngine().apply { complete = true }
        val file = files.newFile()
        val tokens = mutableListOf<String>()
        val question = "길에서 만났어!"
        EngineVisionTestRunner(engine).run(file, file, file, PhotoChatPrompt(question), file) { tokens += it }
        assertEquals(listOf("vision", "predict", "reply", "release", "restore"), engine.events)
        assertTrue(engine.prompts.first().contains(question))
        assertTrue(engine.prompts.first().contains("<__media__>"))
        assertFalse(engine.prompts.last().contains("<__media__>"))
        assertTrue(engine.prompts.last().contains("사진에서 확인한 특징: hello"))
        assertTrue(engine.prompts.last().contains(question))
        assertEquals(listOf("hello"), tokens)
    }

    private class FakeEngine : InferenceEngine {
        val prompts = mutableListOf<String>()
        val events = mutableListOf<String>()
        var complete = false
        override val status = MutableStateFlow<EngineStatus>(EngineStatus.Unloaded)
        override fun loadModel(file: File, onLoaded: (Boolean) -> Unit) { onLoaded(true) }
        override suspend fun loadModelAwait(file: File): Result<Unit> { events += "restore"; return Result.success(Unit) }
        override suspend fun loadVisionModelAwait(file: File, projector: File): Result<Unit> { events += "vision"; return Result.success(Unit) }
        override suspend fun releaseLoadedModelAwait() { events += "release" }
        override fun isModelLoaded(file: File) = true
        override fun predict(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) {
            events += "reply"
            prompts += prompt
            if (complete) { onToken("hello"); onDone("hello", 1, 10) }
        }
        override fun predictWithImage(prompt: String, imagePath: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) {
            prompts += prompt
            events += "predict"
            if (complete) { onToken("hello"); onDone("hello", 1, 10) }
        }
        override fun stopPrediction() { events += "stop" }
    }
}
