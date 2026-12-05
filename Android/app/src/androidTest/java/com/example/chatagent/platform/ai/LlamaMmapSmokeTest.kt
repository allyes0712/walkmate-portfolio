package com.example.chatagent.platform.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.chat.prompt.PromptTemplateHelper
import com.example.chatagent.platform.ai.model.ModelStorageManager
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Explicit opt-in smoke test; uses the selected GGUF without writing chat/history data. */
@RunWith(AndroidJUnit4::class)
class LlamaMmapSmokeTest {
    @Test fun loadsAndGeneratesFirstToken() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue("Pass -e llamaMmapSmoke true", args.getString("llamaMmapSmoke") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = checkNotNull(ModelStorageManager.getConversationModelFile(context))
        val engine = LlamaEngineManager.getInstance(context)

        engine.loadModelAwait(model).getOrThrow()
        val result = CompletableDeferred<Result<String>>()
        val prompt = PromptTemplateHelper.formatPrompt(
            currentPrompt = "Reply with exactly one word: OK",
            enableContextualFollowUp = false,
            modelName = model.absolutePath
        )
        engine.predict(
            prompt,
            onToken = { token ->
                if (!result.isCompleted && token.isNotEmpty()) {
                    result.complete(Result.success(token))
                    engine.stopPrediction()
                }
            },
            onDone = { text, _, _ ->
                if (!result.isCompleted) result.complete(Result.success(text))
            },
            onError = { message ->
                if (!result.isCompleted) result.complete(Result.failure(IllegalStateException(message)))
            }
        )
        assertTrue(withTimeout(90_000) { result.await().getOrThrow() }.isNotEmpty())
        withTimeout(90_000) { engine.releaseLoadedModelAwait() }
    }
}
