package com.example.chatagent.platform.ai.runtime

/** Request-scoped llama.cpp counters. Compute timings differ from JNI/application wall time. */
data class NativeInferenceMetrics(
    val promptEvalMs: Double,
    val promptEvalTokens: Int,
    val decodeMs: Double,
    val decodeTokens: Int,
    val inputTokens: Int,
    val cachedTokens: Int,
    val outputTokens: Int,
    val totalMs: Double,
    val promptPrepareMs: Double? = null,
    val ttftMs: Double? = null,
    val samplingMs: Double? = null,
    val samplingTokens: Int? = null,
    /** Model lifetime load time, not a per-request load span. */
    val modelLoadMs: Double? = null,
    val graphReuses: Int? = null,
    val interrupted: Boolean = false,
    val bridgePredictedTokens: Int? = null,
    val stoppedEos: Boolean = false,
    val stoppedWord: Boolean = false,
    val stoppedLimit: Boolean = false,
    val contextFull: Boolean = false,
    val truncated: Boolean = false
) {
    val prefillTokensPerSecond: Double? get() = speed(promptEvalTokens, promptEvalMs)
    val decodeTokensPerSecond: Double? get() = speed(decodeTokens, decodeMs)
    val outputTokensPerSecond: Double? get() = speed(outputTokens, totalMs)

    companion object {
        private fun speed(tokens: Int, millis: Double): Double? =
            if (tokens > 0 && millis > 0) tokens * 1000.0 / millis else null

        fun fromCompletion(result: Map<String, Any>): NativeInferenceMetrics? {
            val data = result["native_metrics"] as? Map<*, *> ?: return null
            fun ms(key: String): Double? = (data[key] as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= 0 }
            fun count(key: String): Int? {
                val number = (data[key] as? Number)?.toDouble() ?: return null
                return number.takeIf { it.isFinite() && it >= 0 && it <= Int.MAX_VALUE && it % 1.0 == 0.0 }?.toInt()
            }
            return NativeInferenceMetrics(
                promptEvalMs = ms("prompt_eval_ms") ?: return null,
                promptEvalTokens = count("prompt_eval_tokens") ?: return null,
                decodeMs = ms("decode_ms") ?: return null,
                decodeTokens = count("decode_tokens") ?: return null,
                inputTokens = count("input_tokens") ?: return null,
                cachedTokens = count("cached_tokens") ?: return null,
                outputTokens = count("output_tokens") ?: return null,
                totalMs = ms("total_ms") ?: return null,
                promptPrepareMs = ms("prompt_prepare_ms"), ttftMs = ms("ttft_ms"),
                samplingMs = ms("sampling_ms"), samplingTokens = count("sampling_tokens"),
                modelLoadMs = ms("model_load_ms"), graphReuses = count("graph_reuses"),
                interrupted = data["interrupted"] as? Boolean ?: false,
                bridgePredictedTokens = count("bridge_predicted_tokens"),
                stoppedEos = data["stopped_eos"] as? Boolean ?: false,
                stoppedWord = data["stopped_word"] as? Boolean ?: false,
                stoppedLimit = data["stopped_limit"] as? Boolean ?: false,
                contextFull = data["context_full"] as? Boolean ?: false,
                truncated = data["truncated"] as? Boolean ?: false
            )
        }
    }
}
