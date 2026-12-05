package com.example.chatagent.capability.ai.performance

import com.example.chatagent.platform.ai.runtime.InferenceEngine

/** Counts native reported tokens when available, otherwise marks streamed callback counts as estimates. */
class PerformanceInferenceEngine(
    private val delegate: InferenceEngine, private val channel: String,
    private val performance: PipelinePerformance = PipelinePerformance.shared
) : InferenceEngine by delegate {
    override fun predict(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        measured(false, prompt, onToken, onDone, onError)
    override fun predictJson(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        measured(true, prompt, onToken, onDone, onError)
    override fun predictToolCall(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        measured(true, prompt, onToken, onDone, onError, toolCall = true)
    override fun predictContextPlan(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        measured(true, prompt, onToken, onDone, onError, contextPlan = true)
    private fun measured(json: Boolean, prompt: String, onToken: (String) -> Unit,
        onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit, toolCall: Boolean = false, contextPlan: Boolean = false) {
        val id = performance.active(channel)
        val name = performance.runs.value.firstOrNull { it.id == id }?.stages?.lastOrNull { !it.inference }?.name ?: "LLM"
        val start = performance.now()
        val spanId = spans.incrementAndGet()
        var lastUpdate = start
        var first: Long? = null
        var count = 0
        performance.inference(id, PerformanceStage("$name · LLM", start, inference = true, spanId = spanId))
        val token: (String) -> Unit = {
            val now = performance.now()
            if (first == null) first = now
            count++
            if (count == 1 || now - lastUpdate >= 350) {
                lastUpdate = now
                performance.inference(id, PerformanceStage("$name · LLM", start, inference = true,
                    spanId = spanId, tokens = count, firstTokenMs = first, exactTokens = false))
            }
            onToken(it)
        }
        val done: (String, Int, Long) -> Unit = { text, tokens, duration ->
            val native = delegate.lastNativeMetrics
            performance.inference(id, PerformanceStage("$name · LLM", start, performance.now(), inference = true, spanId = spanId,
                tokens = native?.outputTokens ?: if (tokens > 0) tokens else count, firstTokenMs = first,
                exactTokens = native != null, nativeMetrics = native))
            onDone(text, tokens, duration)
        }
        val error: (String) -> Unit = {
            val native = delegate.lastNativeMetrics
            performance.inference(id, PerformanceStage("$name · LLM 오류", start, performance.now(), inference = true, spanId = spanId,
                tokens = native?.outputTokens ?: count, firstTokenMs = first,
                exactTokens = native != null, nativeMetrics = native))
            onError(it)
        }
        if (contextPlan) delegate.predictContextPlan(prompt, token, done, error)
        else if (toolCall) delegate.predictToolCall(prompt, token, done, error)
        else if (json) delegate.predictJson(prompt, token, done, error) else delegate.predict(prompt, token, done, error)
    }
    private companion object { val spans = java.util.concurrent.atomic.AtomicLong() }
}
