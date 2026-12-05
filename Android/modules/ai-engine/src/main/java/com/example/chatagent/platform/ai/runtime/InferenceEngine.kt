package com.example.chatagent.platform.ai.runtime

import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Inference boundary; callers can substitute another runtime implementation. */
interface InferenceEngine {
    /** Available before onDone; null when this runtime does not provide native counters. */
    val lastNativeMetrics: NativeInferenceMetrics? get() = null
    val status: StateFlow<EngineStatus>
    fun loadModel(file: File, onLoaded: (Boolean) -> Unit = {})
    suspend fun loadModelAwait(file: File): Result<Unit>
    suspend fun loadVisionModelAwait(file: File, projector: File): Result<Unit> =
        Result.failure(UnsupportedOperationException("이 추론 엔진은 이미지 모델을 지원하지 않습니다."))
    suspend fun releaseLoadedModelAwait()
    fun isModelLoaded(file: File): Boolean
    fun predict(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit)
    /** Structured extraction; runtimes with grammar support constrain output to a JSON object. */
    fun predictJson(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        predict(prompt, onToken, onDone, onError)
    /** Bounded agent decision, separate from general-purpose structured extraction. */
    fun predictToolCall(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        predictJson(prompt, onToken, onDone, onError)
    fun predictContextPlan(prompt: String, onToken: (String) -> Unit, onDone: (String, Int, Long) -> Unit, onError: (String) -> Unit) =
        predictJson(prompt, onToken, onDone, onError)
    /** imagePath is an absolute local file path; the native adapter converts it to a readable URI. */
    fun predictWithImage(
        prompt: String,
        imagePath: String,
        onToken: (String) -> Unit,
        onDone: (String, Int, Long) -> Unit,
        onError: (String) -> Unit
    ) { onError("이 추론 엔진은 이미지 입력을 지원하지 않습니다.") }
    fun stopPrediction()
}

interface EmbeddingEngine {
    val modelIdentity: String get() = javaClass.name
    suspend fun loadModel(file: File, contextLength: Int = 512): Result<Unit>
    suspend fun embed(text: String): Result<FloatArray>
    suspend fun embedQuery(text: String): Result<FloatArray> = embed(text)
    suspend fun embedDocument(text: String): Result<FloatArray> = embed(text)
    suspend fun unload()
    fun isLoaded(file: File? = null): Boolean
}
