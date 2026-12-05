package com.example.chatagent.platform.ai.runtime

import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.nehuatl.llamacpp.LlamaAndroid

/** Executes real JNI/CPU inference with a small random model; does not benchmark model quality. */
class NativeInferenceMetricsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private fun fixture(): File = File(context.cacheDir, "native-metrics-fixture.gguf").also { file ->
        instrumentation.context.assets.open("native-metrics-fixture.gguf").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
    }

    @Test fun nativeCountersAreReturnedAndResetAcrossCachedCompletions() {
        val file = fixture()
        val llama = LlamaAndroid(context.contentResolver)
        val fd = context.contentResolver.openFileDescriptor(Uri.fromFile(file), "r")!!.detachFd()
        val output = StringBuilder()
        val loaded = llama.startEngine(mapOf(
            "model" to Uri.fromFile(file).toString(), "model_fd" to fd,
            "n_ctx" to 2048, "n_batch" to 512, "n_threads" to 2, "n_gpu_layers" to 0,
            "embedding" to false, "use_mmap" to true, "use_mlock" to false,
            "vocab_only" to false, "lora" to "", "lora_scaled" to 1.0,
            "rope_freq_base" to 0.0, "rope_freq_scale" to 0.0
        )) { output.append(it) }
        val id = (checkNotNull(loaded)["contextId"] as Number).toInt()
        try {
            val params = mapOf<String, Any>(
                "prompt" to "Return exactly this JSON object and nothing else: {\"ok\":true}",
                "grammar" to "root ::= \"{\\\"ok\\\":true}\"",
                "temperature" to 0.0, "n_predict" to 32, "emit_partial_completion" to true
            )
            fun complete(): NativeInferenceMetrics {
                output.clear()
                val result = checkNotNull(llama.launchCompletion(id, params))
                assertNull(result["native_error"])
                val metrics = checkNotNull(NativeInferenceMetrics.fromCompletion(result))
                Log.i("NativeMetricsTest", "output=$output metrics=$metrics")
                assertEquals("{\"ok\":true}", output.toString().trim())
                assertTrue(metrics.outputTokens > 0)
                assertTrue(metrics.decodeMs > 0)
                assertTrue(metrics.totalMs >= metrics.promptEvalMs)
                assertTrue(metrics.ttftMs != null && metrics.ttftMs!! >= 0)
                return metrics
            }
            val first = complete()
            assertTrue(first.promptEvalTokens > 0)
            assertTrue(first.promptEvalMs > 0)
            val second = complete()
            assertTrue("Repeated prompt should reuse its prefix", second.cachedTokens > 0)
            assertEquals("Counters must be per-request, not accumulated", first.outputTokens, second.outputTokens)
            assertEquals(first.inputTokens, second.inputTokens)
            assertTrue(second.promptEvalTokens < first.promptEvalTokens)
            val shortResult = checkNotNull(llama.launchCompletion(id, params + mapOf("n_predict" to 1)))
            val shortMetrics = checkNotNull(NativeInferenceMetrics.fromCompletion(shortResult))
            assertEquals("Request counters must reset even after longer generations", 1, shortMetrics.outputTokens)
            assertTrue(shortMetrics.decodeTokens < second.decodeTokens)
        } finally {
            llama.releaseContext(id)
            file.delete()
        }
    }

    @Test fun engineExposesNativeCountersBeforeCompletionCallback() = runBlocking {
        val file = fixture()
        val engine = LlamaEngineManager.getInstance(context)
        try {
            engine.loadModelAwait(file).getOrThrow()
            withTimeout(30_000) {
                suspendCancellableCoroutine<Unit> { continuation ->
                    // 무작위 가중치의 fixture는 EOS를 보장하지 않는다. 실제 토큰을 받으면 추론을 종료한다.
                    engine.predictJson("Return JSON: {\"ok\":true}", { engine.stopPrediction() }, { _, count, _ ->
                        continuation.resumeWith(runCatching {
                            val metrics = engine.lastNativeMetrics
                            assertNotNull(metrics)
                            assertEquals(metrics!!.outputTokens, count)
                            assertTrue(metrics.totalMs > 0)
                            Log.i("NativeMetricsTest", "engine metrics=$metrics")
                            Unit
                        })
                    }, { continuation.resumeWith(Result.failure(IllegalStateException(it))) })
                    continuation.invokeOnCancellation { engine.stopPrediction() }
                }
            }
        } finally {
            engine.releaseLoadedModelAwait()
            file.delete()
        }
    }

    @Test fun stoppingAQueuedPredictionLeavesTheNextNativePredictionUsable() = runBlocking {
        val file = fixture()
        val engine = LlamaEngineManager.getInstance(context)
        val rejected = CompletableDeferred<String>()
        try {
            withTimeout(30_000) {
                // loadModel은 엔진 잠금을 소유한 채 콜백을 호출하므로 첫 예측은 JNI 시작 전에 취소된다.
                engine.loadModel(file) { loaded ->
                    if (!loaded) {
                        rejected.completeExceptionally(IllegalStateException("fixture load failed"))
                        return@loadModel
                    }
                    engine.predictJson("queued", {}, { _, _, _ -> rejected.complete("unexpected completion") },
                        { rejected.complete(it) })
                    engine.stopPrediction()
                }
                assertEquals("추론이 취소되었습니다.", rejected.await())
                val tokens = CompletableDeferred<Int>()
                engine.predictJson("Return JSON: {\"ok\":true}", { engine.stopPrediction() }, { _, count, _ -> tokens.complete(count) },
                    { tokens.completeExceptionally(IllegalStateException(it)) })
                assertTrue(tokens.await() > 0)
            }
        } finally {
            // 대기 시간 초과 때에도 JNI가 끝나야 모델 해제용 잠금을 얻을 수 있다.
            engine.stopPrediction()
            engine.releaseLoadedModelAwait()
            file.delete()
        }
    }
}
