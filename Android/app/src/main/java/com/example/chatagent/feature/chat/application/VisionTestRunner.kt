package com.example.chatagent.feature.chat.application

import com.example.chatagent.platform.ai.runtime.InferenceEngine
import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class VisionTestResult(val text: String, val tokenCount: Int, val durationMillis: Long)

fun interface VisionTestRunner {
    suspend fun run(model: File, projector: File, image: File, prompt: PhotoChatPrompt, original: File?, onToken: (String) -> Unit): VisionTestResult
}

/** 사진 턴의 launchTurn이 복구까지 공유 엔진 잠금을 소유한다. 여기서 재획득하면 추론 전에 교착된다. */
class EngineVisionTestRunner(private val engine: InferenceEngine) : VisionTestRunner {
    override suspend fun run(model: File, projector: File, image: File, prompt: PhotoChatPrompt, original: File?, onToken: (String) -> Unit): VisionTestResult {
        return try {
            engine.loadVisionModelAwait(model, projector).getOrThrow()
            // 경험 공유 문장이 사진 관찰을 덮지 않도록, 같은 모델에서 시각 근거를 먼저 확보한다.
            val observations = if (prompt.question == DEFAULT_PHOTO_QUESTION) "" else {
                val observation = PhotoChatPrompt(
                    question = "관찰할 때 참고할 사용자 말: ${prompt.question}\n" +
                        "대화 답변을 쓰기 전에 사진을 관찰해. 언급한 부분이나 글자가 있으면 자세히 보고, " +
                        "그렇지 않으면 대상의 색, 무늬, 모양 등 직접 보이는 특징 두 가지를 한 문장으로 기록해.",
                    history = prompt.history
                ).format(model)
                predict(image, observation) {}.text.trim()
            }
            predict(image.takeIf { observations.isBlank() }, prompt.format(model, observations), onToken)
        } finally {
            withContext(NonCancellable) {
                engine.releaseLoadedModelAwait()
                original?.takeIf { it.isFile }?.let { engine.loadModelAwait(it).getOrThrow() }
            }
        }
    }

    private suspend fun predict(image: File?, prompt: String, onToken: (String) -> Unit): VisionTestResult =
        suspendCancellableCoroutine { continuation ->
            val token: (String) -> Unit = { if (continuation.isActive) onToken(it) }
            val done: (String, Int, Long) -> Unit = { text, count, duration ->
                if (continuation.isActive) continuation.resume(VisionTestResult(text, count, duration))
            }
            val error: (String) -> Unit = {
                if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it))
            }
            // 관찰이 끝난 사진을 다시 인코딩하지 않고, 확인된 특징과 발화를 함께 읽어 답한다.
            if (image == null) engine.predict(prompt, token, done, error)
            else engine.predictWithImage(prompt, image.absolutePath, token, done, error)
            continuation.invokeOnCancellation { engine.stopPrediction() }
        }
}
