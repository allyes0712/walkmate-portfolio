package com.example.chatagent.feature.chat.performance

import com.example.chatagent.capability.ai.performance.PerformanceInferenceEngine
import com.example.chatagent.capability.ai.performance.PipelinePerformance

import com.example.chatagent.feature.chat.FakeEngine
import org.junit.Assert.*
import org.junit.Test

class PerformanceInferenceEngineTest {
    @Test fun nativeTokenCountsReplaceLiveEstimatesAndJsonPathIsPreserved() {
        var now = 0L
        val recorder = PipelinePerformance { now }
        val id = recorder.begin("graph", "test")
        recorder.phase(id, "extraction")
        val native = FakeEngine()
        val counters = com.example.chatagent.platform.ai.runtime.NativeInferenceMetrics(
            promptEvalMs = 50.0, promptEvalTokens = 100, decodeMs = 150.0, decodeTokens = 9,
            inputTokens = 120, cachedTokens = 20, outputTokens = 10, totalMs = 250.0)
        val delegate = object : com.example.chatagent.platform.ai.runtime.InferenceEngine by native {
            override val lastNativeMetrics get() = counters
        }
        val engine = PerformanceInferenceEngine(delegate, "graph", recorder)
        var result = ""
        engine.predictJson("prompt", {}, { text, _, _ -> result = text }, { fail(it) })
        now = 100
        native.token!!.invoke("a")
        assertEquals(100L, recorder.runs.value.single().stages.single { it.inference }.firstTokenMs)
        assertFalse(recorder.runs.value.single().stages.single { it.inference }.exactTokens)
        now = 200
        native.token!!.invoke("b")
        now = 300
        native.done!!.invoke("ab", 10, 999)
        val span = recorder.runs.value.single().stages.single { it.inference }
        assertEquals(10, span.tokens)
        assertTrue(span.exactTokens)
        assertEquals(counters, span.nativeMetrics)
        assertEquals(300L, span.endMs)
        assertEquals(1, native.jsonCalls)
        assertEquals("ab", result)
    }
    @Test fun errorClosesExistingSpanAndKeepsEstimatedTokens() {
        var now = 0L
        val recorder = PipelinePerformance { now }
        recorder.begin("chat", "test")
        val native = FakeEngine()
        val engine = PerformanceInferenceEngine(native, "chat", recorder)
        var error = ""
        engine.predict("prompt", {}, { _, _, _ -> fail("unexpected done") }, { error = it })
        now = 5
        native.token!!.invoke("a")
        now = 10
        native.fail!!.invoke("failed")
        val span = recorder.runs.value.single().stages.single()
        assertEquals(10L, span.endMs)
        assertEquals(1, span.tokens)
        assertFalse(span.exactTokens)
        assertEquals("failed", error)
    }
}
