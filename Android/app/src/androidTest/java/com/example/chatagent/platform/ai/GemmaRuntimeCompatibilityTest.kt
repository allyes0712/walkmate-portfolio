package com.example.chatagent.platform.ai

import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Before
import org.junit.Assume.assumeTrue
import org.nehuatl.llamacpp.LlamaAndroid

/** Opt-in device test: requires the named GGUF files in the app's models directory. */
class GemmaRuntimeCompatibilityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val modelDir = context.getExternalFilesDir("models")!!
    private val trained = File(modelDir,
        "gemma-4-E2B-it-korean-request-temporal-v3-epoch3-GGUF-Q4_K_M.gguf")

    @Before
    fun requireOptIn() {
        assumeTrue("Enable with -e runtimeCompatibility true",
            InstrumentationRegistry.getArguments().getString("runtimeCompatibility") == "true")
    }

    @Test
    fun trainedModelLoadsAndSwitchesBackToBase() = runBlocking {
        val engine = LlamaEngineManager.getInstance(context)
        val base = File(modelDir, "google_gemma-4-E2B-it-Q4_K_M.gguf")
        assertTrue("Missing trained GGUF: $trained", trained.isFile)
        assertTrue("Missing base GGUF: $base", base.isFile)
        try {
            withTimeout(120_000) {
                engine.loadModelAwait(trained).getOrThrow()
                assertTrue(engine.isModelLoaded(trained))
                engine.loadModelAwait(base).getOrThrow()
                assertTrue(engine.isModelLoaded(base))
                engine.loadModelAwait(trained).getOrThrow()
                assertTrue(engine.isModelLoaded(trained))
            }
        } finally {
            engine.releaseLoadedModelAwait()
        }
    }

    @Test
    fun trainedModelGeneratesBoundedJson() {
        assertTrue("Missing trained GGUF: $trained", trained.isFile)
        val llama = LlamaAndroid(context.contentResolver)
        val uri = Uri.fromFile(trained)
        val fd = context.contentResolver.openFileDescriptor(uri, "r")!!.detachFd()
        val output = StringBuilder()
        val result = llama.startEngine(mapOf(
            "model" to uri.toString(), "model_fd" to fd, "n_ctx" to 2048,
            "n_batch" to 512, "n_threads" to 4, "n_gpu_layers" to 0,
            "embedding" to false, "use_mmap" to true, "use_mlock" to false,
            "vocab_only" to false, "lora" to "", "lora_scaled" to 1.0,
            "rope_freq_base" to 0.0, "rope_freq_scale" to 0.0
        )) { output.append(it) }
        val id = (checkNotNull(result) { "Native initialization failed" }["contextId"] as Number).toInt()
        try {
            val completion = llama.launchCompletion(id, mapOf(
                "prompt" to "<|turn>user\nJSON으로 {\"ok\":true}만 출력하세요.<turn|>\n<|turn>model\n",
                "grammar" to "root ::= \"{\\\"ok\\\":true}\"",
                "temperature" to 0.0, "n_predict" to 24, "emit_partial_completion" to true
            ))
            checkNotNull(completion) { "Native completion failed" }
            Log.i("RuntimeCompatibility", "trained JSON output=$output result=$completion")
            assertEquals("{\"ok\":true}", output.toString().trim())
        } finally {
            llama.releaseContext(id)
        }
    }

    @Test
    fun invalidGgufReturnsFailureAndAllowsRecovery() = runBlocking {
        val broken = File(context.cacheDir, "runtime-truncated.gguf")
        val engine = LlamaEngineManager.getInstance(context)
        broken.writeBytes(byteArrayOf(71, 71, 85, 70))
        try {
            withTimeout(120_000) {
                assertTrue(engine.loadModelAwait(broken).isFailure)
                engine.loadModelAwait(trained).getOrThrow()
                assertTrue(engine.isModelLoaded(trained))
            }
        } finally {
            engine.releaseLoadedModelAwait()
            broken.delete()
        }
    }
}
