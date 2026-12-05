package com.example.chatagent.platform.ai.runtime

import org.junit.Assert.*
import org.junit.Test

class NativeInferenceMetricsTest {
    private fun completion(vararg values: Pair<String, Any>): Map<String, Any> = mapOf("native_metrics" to mapOf(
        "prompt_eval_ms" to 100.5, "prompt_eval_tokens" to 201,
        "decode_ms" to 250.0, "decode_tokens" to 10,
        "input_tokens" to 220, "cached_tokens" to 19, "output_tokens" to 11,
        "total_ms" to 400.0, "ttft_ms" to 130.0,
        "sampling_ms" to 2.0, "sampling_tokens" to 11,
        "model_load_ms" to 3000.0, "graph_reuses" to 9,
        "prompt_prepare_ms" to 20.0, "interrupted" to false
    ).plus(values))

    @Test fun parsesIndependentComputeAndWallMetrics() {
        val metrics = NativeInferenceMetrics.fromCompletion(completion())!!
        assertEquals(2000.0, metrics.prefillTokensPerSecond!!, 0.001)
        assertEquals(40.0, metrics.decodeTokensPerSecond!!, 0.001)
        assertEquals(27.5, metrics.outputTokensPerSecond!!, 0.001)
        assertEquals(19, metrics.cachedTokens)
        assertEquals(11, metrics.outputTokens)
        assertEquals(130.0, metrics.ttftMs!!, 0.0)
    }
    @Test fun absentNativeResultDoesNotFabricateCounters() {
        assertNull(NativeInferenceMetrics.fromCompletion(emptyMap()))
        assertNull(NativeInferenceMetrics.fromCompletion(mapOf("native_metrics" to emptyMap<String, Any>())))
    }
    @Test fun zeroPrefillAndDecodeDoNotDivideByZeroOrInventSpeed() {
        val metrics = NativeInferenceMetrics.fromCompletion(completion(
            "prompt_eval_ms" to 0.0, "prompt_eval_tokens" to 0,
            "decode_ms" to 0.0, "decode_tokens" to 0, "ttft_ms" to -1.0))!!
        assertNull(metrics.prefillTokensPerSecond)
        assertNull(metrics.decodeTokensPerSecond)
        assertNull(metrics.ttftMs)
    }
    @Test fun invalidRequiredCountersAreRejected() {
        assertNull(NativeInferenceMetrics.fromCompletion(completion("decode_ms" to Double.NaN)))
        assertNull(NativeInferenceMetrics.fromCompletion(completion("prompt_eval_tokens" to 3.5)))
        assertNull(NativeInferenceMetrics.fromCompletion(completion("output_tokens" to -1)))
    }
}
