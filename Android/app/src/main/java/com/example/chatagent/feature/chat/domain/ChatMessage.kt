package com.example.chatagent.feature.chat.domain

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class InferenceMetrics(
    val ttftMs: Long = 0L,              // Time To First Token (ms)
    val tokensPerSec: Float = 0f,        // 추론 속도 (tok/s)
    val totalTokens: Int = 0,            // 생성된 토큰 수
    val durationMs: Long = 0L,           // 총 소요 시간 (ms)
    val ramUsageMb: Long = 0L,           // 프로세스 PSS 메모리 (MB)
    val temperatureCelsius: Float = 0f,  // 기기/배터리 온도 (°C)
    val e2eDurationMs: Long? = null,     // 사용자 입력부터 최종 답변까지
    val nativeMetrics: com.example.chatagent.platform.ai.runtime.NativeInferenceMetrics? = null,
    val isStreaming: Boolean = false     // 실시간 생성 진행 여부
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: String = SimpleDateFormat("HH:mm", Locale.KOREA).format(Date()),
    val metrics: InferenceMetrics? = null,
    /** Structured attachment; never inferred from assistant prose or current selection. */
    val routeHistoryId: String? = null,
    val recommendation: com.example.chatagent.feature.chat.recommendation.RecommendationSnapshot? = null,
    /** A failed extraction is not a new topic or a new recommendation result. */
    val preservesRecommendationContext: Boolean = false,
    /** UI state for pending card selection; never inferred from character dialogue. */
    val isHistorySelectionPrompt: Boolean = false,
    val photoUri: String? = null
)
