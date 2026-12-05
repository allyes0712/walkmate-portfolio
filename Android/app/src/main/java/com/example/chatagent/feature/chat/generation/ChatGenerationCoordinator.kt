package com.example.chatagent.feature.chat.generation

import com.example.chatagent.platform.ai.runtime.InferenceEngine
import com.example.chatagent.feature.chat.domain.InferenceMetrics

/** Native streaming과 생성 성능 측정을 ChatViewModel에서 분리한다. */
class ChatGenerationCoordinator(
    private val telemetry: InferenceTelemetry,
    private val engine: InferenceEngine
) {
    fun generate(
        prompt: String,
        pipelineStartTimeMs: Long? = null,
        onUpdate: (String, InferenceMetrics) -> Unit,
        onDone: (String, InferenceMetrics) -> Unit,
        onError: (String, InferenceMetrics?) -> Unit
    ) {
        val startedAt = telemetry.epochMillis()
        val pipelineStart = pipelineStartTimeMs
        var firstTokenAt: Long? = null
        var tokenCount = 0
        var accumulated = ""
        var lastMetricsAt = 0L
        var ram = telemetry.ramMb()
        var temperature = telemetry.temperatureCelsius()

        engine.predict(
            prompt = prompt,
            onToken = { token ->
                val now = telemetry.epochMillis()
                if (firstTokenAt == null) firstTokenAt = now
                tokenCount++
                accumulated += token
                if (now - lastMetricsAt > 350) {
                    lastMetricsAt = now
                    ram = telemetry.ramMb()
                    temperature = telemetry.temperatureCelsius()
                }
                val afterFirst = (now - (firstTokenAt ?: now)).coerceAtLeast(1L)
                onUpdate(
                    accumulated,
                    InferenceMetrics(
                        ttftMs = (firstTokenAt ?: now) - startedAt,
                        tokensPerSec = tokenCount * 1000f / afterFirst,
                        totalTokens = tokenCount,
                        durationMs = now - startedAt,
                        ramUsageMb = ram,
                        temperatureCelsius = temperature,
                        e2eDurationMs = pipelineStart?.let { telemetry.elapsedMillis() - it },
                        isStreaming = true
                    )
                )
            },
            onDone = { fullText, reportedTokens, reportedDuration ->
                val now = telemetry.epochMillis()
                val finalTokens = if (reportedTokens > 0) reportedTokens else tokenCount
                val duration = if (reportedDuration > 0) reportedDuration else now - startedAt
                if (finalTokens == 0 && accumulated.isBlank() && fullText.isBlank()) {
                    onError(
                        "모델이 빈 응답으로 종료되었습니다. 입력 문맥이 모델의 컨텍스트 한도를 넘었을 수 있습니다.",
                        null
                    )
                    return@predict
                }
                val native = engine.lastNativeMetrics
                val metrics = InferenceMetrics(
                    nativeMetrics = native,
                    ttftMs = firstTokenAt?.let { it - startedAt } ?: 0L,
                    tokensPerSec = native?.decodeTokensPerSecond?.toFloat()
                        ?: if (duration > 0) finalTokens * 1000f / duration else 0f,
                    totalTokens = finalTokens,
                    durationMs = duration,
                    ramUsageMb = telemetry.ramMb(),
                    temperatureCelsius = telemetry.temperatureCelsius(),
                    e2eDurationMs = pipelineStart?.let { telemetry.elapsedMillis() - it },
                    isStreaming = false
                )
                onDone(if (accumulated.isNotBlank()) accumulated else fullText, metrics)
            },
            onError = { error ->
                val elapsed = telemetry.epochMillis() - startedAt
                val native = engine.lastNativeMetrics
                val metrics = if (tokenCount > 0 || native != null) InferenceMetrics(
                    nativeMetrics = native,
                    ttftMs = firstTokenAt?.let { it - startedAt } ?: 0L,
                    tokensPerSec = native?.decodeTokensPerSecond?.toFloat()
                        ?: if (elapsed > 0) tokenCount * 1000f / elapsed else 0f,
                    totalTokens = native?.outputTokens ?: tokenCount,
                    durationMs = elapsed,
                    ramUsageMb = telemetry.ramMb(),
                    temperatureCelsius = telemetry.temperatureCelsius(),
                    e2eDurationMs = pipelineStart?.let { telemetry.elapsedMillis() - it },
                    isStreaming = false
                ) else null
                onError(error, metrics)
            }
        )
    }

    private sealed interface Completion {
        data class Done(val text: String, val metrics: InferenceMetrics) : Completion
        data class Failed(val error: String, val metrics: InferenceMetrics?) : Completion
    }

    suspend fun generateAwait(
        prompt: String,
        pipelineStartTimeMs: Long? = null,
        onUpdate: (String, InferenceMetrics) -> Unit,
        onDone: suspend (String, InferenceMetrics) -> Unit,
        onError: suspend (String, InferenceMetrics?) -> Unit
    ) {
        val completion = kotlinx.coroutines.suspendCancellableCoroutine<Completion> { continuation ->
            generate(prompt, pipelineStartTimeMs,
                onUpdate = { text, metrics -> if (continuation.isActive) onUpdate(text, metrics) },
                onDone = { text, metrics -> if (continuation.isActive)
                    continuation.resumeWith(Result.success(Completion.Done(text, metrics))) },
                onError = { error, metrics -> if (continuation.isActive)
                    continuation.resumeWith(Result.success(Completion.Failed(error, metrics))) })
            // 모델을 공유하므로 이 예측을 시작한 코루틴의 취소만 네이티브 엔진에 전달한다.
            continuation.invokeOnCancellation { engine.stopPrediction() }
        }
        // Persistence and completion transitions now execute in the owning coroutine.
        when (completion) {
            is Completion.Done -> onDone(completion.text, completion.metrics)
            is Completion.Failed -> onError(completion.error, completion.metrics)
        }
    }
}
