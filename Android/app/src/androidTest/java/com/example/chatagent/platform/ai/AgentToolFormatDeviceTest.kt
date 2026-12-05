package com.example.chatagent.platform.ai

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.feature.chat.agent.AgentLoopPromptBuilder
import com.example.chatagent.feature.chat.agent.AgentObservation
import com.example.chatagent.feature.chat.agent.ToolAgentLoop
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class AgentToolFormatDeviceTest {
    @Test fun phoneSearchUsesStructuredDateInsteadOfQueryString() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("agentFormat") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = File(context.getExternalFilesDir("models"), "google_gemma-4-E2B-it-Q4_K_M.gguf")
        val engine = LlamaEngineManager.getInstance(context)
        try {
            withTimeout(120_000) {
                engine.loadModelAwait(model).getOrThrow()
                val text = "사흘전에 걸었던 길 찾아줘"
                val body = checkNotNull(AgentLoopPromptBuilder.build(text,emptyList(),"active=[]","[]"))
                val prompt = ModelPromptFormatter.formatPrompt(body,systemPrompt="도구 결과를 관찰하고 다음 행동을 JSON 하나로 결정하세요.",
                    enableContextualFollowUp=false,modelName=model.name)
                val raw = suspendCancellableCoroutine<String> { continuation ->
                    engine.predictToolCall(prompt, {}, { output, _, _ ->
                        Log.i("AgentFormatTest","search=$output")
                        if (continuation.isActive) continuation.resume(output)
                    }, { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) })
                    continuation.invokeOnCancellation { engine.stopPrediction() }
                }
                val parsed = com.example.chatagent.feature.chat.retrieval.query.QueryToolAgent.parse(raw,text)
                assertNotNull(raw,parsed)
                assertEquals(raw,"retrieve",parsed!!.query.request.type)
                assertTrue(raw,parsed.query.dateEvidence.isNotEmpty())
                assertFalse(raw,JSONObject(raw).getJSONObject("arguments").has("query"))
            }
        } finally { engine.releaseLoadedModelAwait() }
    }

    @Test fun phoneRequestProducesExecutableCallAndObservesResult() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("agentFormat") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = File(context.getExternalFilesDir("models"), "google_gemma-4-E2B-it-Q4_K_M.gguf")
        assertTrue(model.isFile)
        val engine = LlamaEngineManager.getInstance(context)
        var executions = 0
        try {
            withTimeout(120_000) {
                engine.loadModelAwait(model).getOrThrow()
                val result = ToolAgentLoop().run("곧 산책 나갈건데 길좀 추천해줘", emptyList(), decide = { transcript ->
                    val body = checkNotNull(AgentLoopPromptBuilder.build("곧 산책 나갈건데 길좀 추천해줘", emptyList(), "active=[]", transcript))
                    val prompt = ModelPromptFormatter.formatPrompt(body, systemPrompt="도구 결과를 관찰하고 다음 행동을 JSON 하나로 결정하세요.",
                        enableContextualFollowUp=false, modelName=model.name)
                    suspendCancellableCoroutine { continuation ->
                        engine.predictToolCall(prompt, {}, { raw, _, _ ->
                            Log.i("AgentFormatTest", "decision=$raw")
                            if (continuation.isActive) continuation.resume(raw)
                        }, { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) })
                        continuation.invokeOnCancellation { engine.stopPrediction() }
                    }
                }, execute = { call, _ ->
                    executions++
                    assertEquals("recommend",call.name)
                    assertEquals(listOf("ROUTE"),call.action.query.recommend.domains)
                    // No production DB writes or fabricated real recommendation: verify the observation handshake.
                    AgentObservation(JSONObject().put("status","needs_clarification").put("message","현재 위치 기준으로 추천해도 될지 물어보세요."))
                })
                Log.i("AgentFormatTest", "status=${result.status} executions=$executions text=${result.text}")
                assertEquals(1,executions)
                assertEquals("ask_user",result.status)
            }
        } finally { engine.releaseLoadedModelAwait() }
    }
}
