package com.example.chatagent.platform.ai.runtime

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.ai.model.AndroidAiModelStore
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.feature.chat.application.gemmaVisionGgufModel
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 격리 앱에 chelsea.png와 모델을 준비하고 photoBenchmark=true로 실행한다. 시간은 ms 단위다. */
@RunWith(AndroidJUnit4::class)
class PhotoContextBenchmark {
    @Test fun comparePhotoAndSavedDescription() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("photoBenchmark") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".refactor"))
        val store = AndroidAiModelStore(context)
        val model = requireNotNull(gemmaVisionGgufModel(store.getAvailableModels()))
        val projector = requireNotNull(store.getProjectorFile())
        val photo = File(context.getExternalFilesDir(null), "chelsea.png")
        check(photo.isFile)
        val engine = LlamaEngineManager.getInstance(context)
        val questions = listOf("고양이 눈은 무슨 색이야?", "이마에는 어떤 무늬가 있어?", "코는 어떤 색으로 보여?")
        suspend fun measure(label: String, instruction: String, usePhoto: Boolean, description: String = ""): String {
            // 직전 실험의 KV 캐시가 다음 방식에 이득을 주지 않도록 모델을 초기화하고 공통 로드는 별도 측정한다.
            engine.releaseLoadedModelAwait()
            val loadStart = SystemClock.elapsedRealtime()
            engine.loadVisionModelAwait(model, projector).getOrThrow()
            val loaded = SystemClock.elapsedRealtime()
            val prompt = ModelPromptFormatter.formatPrompt(
                currentPrompt = (if (usePhoto) "<__media__>" else description) + "\n" + instruction,
                systemPrompt = "제공된 시각 정보만 근거로 한국어로 답해. 알 수 없는 정보는 모른다고 해.",
                modelName = model.name, enableContextualFollowUp = false
            )
            val start = SystemClock.elapsedRealtime()
            val first = AtomicLong(-1)
            val result = withTimeout(180_000) {
                suspendCancellableCoroutine<Pair<String, Int>> { cont ->
                    val token: (String) -> Unit = { if (it.isNotBlank()) first.compareAndSet(-1, SystemClock.elapsedRealtime() - start) }
                    val done: (String, Int, Long) -> Unit = { answer, count, _ -> if (cont.isActive) cont.resume(answer to count) }
                    val error: (String) -> Unit = { if (cont.isActive) cont.resumeWithException(IllegalStateException(it)) }
                    if (usePhoto) engine.predictWithImage(prompt, photo.absolutePath, token, done, error)
                    else engine.predict(prompt, token, done, error)
                    cont.invokeOnCancellation { engine.stopPrediction() }
                }
            }
            val elapsed = SystemClock.elapsedRealtime() - start
            assertTrue(result.first.isNotBlank())
            Log.i("PhotoContextBench", "RESULT $label load=${loaded-loadStart} first=${first.get()} total=$elapsed tokens=${result.second} text=${result.first.replace('\n', ' ')}")
            return result.first
        }
        try {
            val description = measure("caption", "이 사진을 다시 보지 않고도 나중에 다양한 질문에 답할 수 있게 보이는 정보를 최대한 자세히 기록해. 대상, 부분별 색과 무늬, 자세, 위치, 배경, 조명, 글자를 살펴보고 확인되는 세부만 6~8문장으로 써.", true)
            repeat(2) { round ->
                for ((index, q) in questions.withIndex()) {
                    // 같은 질문의 두 방식 순서를 다음 반복에서 뒤집어 순서·발열 편향을 줄인다.
                    val firstPhoto = (round + index) % 2 == 0
                    for (photoInput in listOf(firstPhoto, !firstPhoto)) {
                        val mode = if (photoInput) "image" else "text"
                        measure("${round+1}.${index+1}.$mode", "$q 한 문장으로 짧게 답해.", photoInput, description)
                    }
                }
            }
        } finally {
            engine.releaseLoadedModelAwait()
        }
    }
}
