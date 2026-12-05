package com.example.chatagent.feature.chat
import com.example.chatagent.feature.chat.data.ConversationRepository

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.feature.memory.data.AiMemoryRepository
import com.example.chatagent.platform.database.conversation.AiMemoryDatabase
import com.example.chatagent.feature.memory.extraction.AtomicClaimExtractionProcessor
import com.example.chatagent.platform.ai.model.ModelStorageManager
import com.example.chatagent.platform.ai.runtime.LlamaEngineManager
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 설치된 Gemma/Qwen GGUF가 있는 실제 기기에서만 실행되는 smoke test. */
@RunWith(AndroidJUnit4::class)
class AiMemoryModelInstrumentedTest {

    @Test(timeout = 10 * 60 * 1_000L)
    fun a2_extractsMoodChangeWithoutMediaFeedbackAndRestoresConversationModel() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        configureTestModels(context)

        val suffix = UUID.randomUUID().toString()
        val conversationId = "model-test-conversation-$suffix"
        val messageId = "model-test-message-$suffix"
        val repository = AiMemoryRepository.getInstance(context)
            val conversations = ConversationRepository(repository.database)
        val processor = AtomicClaimExtractionProcessor.getInstance(context) { text, histories, assistant ->
            com.example.chatagent.feature.chat.context.EntityContextResolver.update(
                text, emptyList(), histories, previousAssistantText = assistant).linked
        }
        cleanupRowsMatching(context, "model-switch-%")
        cleanupRowsMatching(context, "model-test-%")
        assumeTrue(repository.getPendingExtractions(1).isEmpty())
        try {
            conversations.ensureConversation(conversationId)
            conversations.saveMessage(
                id = messageId,
                conversationId = conversationId,
                role = "user",
                text = "좀 답답해서 나왔는데 걷고 나니까 괜찮아졌어."
            )
            repository.enqueuePendingExtraction(
                conversationId = conversationId,
                sourceMessageId = messageId,
                historyId = null,
                triggerReason = "instrumented_a2"
            )

            val report = withTimeout(9 * 60 * 1_000L) {
                processor.processPendingBatch(maxItems = 1)
            }
            val claims = repository.getRecentAtomicClaims(100).filter { it.sourceMessageId == messageId }

            assertTrue(report.attempted == 1 && report.succeeded == 1)
            assertFalse(claims.any { it.historyFields.contains("MEDIA") })
            val actualMemories = claims.joinToString { "${it.topic}: ${it.expression}" }
            assertTrue("missing explicit before state; actual=[$actualMemories]", claims.any { "답답" in it.expression })
            assertTrue("missing explicit after state; actual=[$actualMemories]", claims.any { "괜찮" in it.expression })
        } finally {
            withContext(Dispatchers.IO) {
                val db = AiMemoryDatabase.getInstance(context).openHelper.writableDatabase
                db.execSQL("DELETE FROM atomic_claims WHERE sourceMessageId = ?", arrayOf(messageId))
                db.execSQL("DELETE FROM pending_extractions WHERE sourceMessageId = ?", arrayOf(messageId))
                db.execSQL("DELETE FROM chat_messages WHERE id = ?", arrayOf(messageId))
                db.execSQL("DELETE FROM conversations WHERE id = ?", arrayOf(conversationId))
            }
        }
    }

    @Test(timeout = 35 * 60 * 1_000L)
    fun m1_switchesGemmaAndQwenTenTimesWithoutNativeCrash() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val conversationModel = configureTestModels(context).first

        val repository = AiMemoryRepository.getInstance(context)
            val conversations = ConversationRepository(repository.database)
        val processor = AtomicClaimExtractionProcessor.getInstance(context) { text, histories, assistant ->
            com.example.chatagent.feature.chat.context.EntityContextResolver.update(
                text, emptyList(), histories, previousAssistantText = assistant).linked
        }
        val engine = LlamaEngineManager.getInstance(context)
        val prefix = "model-switch-${UUID.randomUUID()}"
        cleanupRowsMatching(context, "model-switch-%")
        assumeTrue(repository.getPendingExtractions(1).isEmpty())

        try {
            repeat(10) { index ->
                val conversationId = "$prefix-conversation-$index"
                val messageId = "$prefix-message-$index"
                conversations.ensureConversation(conversationId)
                conversations.saveMessage(
                    id = messageId,
                    conversationId = conversationId,
                    role = "user",
                    text = "What is 2 plus 3?"
                )
                repository.enqueuePendingExtraction(
                    conversationId = conversationId,
                    sourceMessageId = messageId,
                    historyId = null,
                    triggerReason = "instrumented_m1_${index + 1}"
                )

                val report = withTimeout(3 * 60 * 1_000L) {
                    processor.processPendingBatch(maxItems = 1)
                }
                val claims = repository.getRecentAtomicClaims(100)
                    .filter { it.sourceMessageId == messageId }
                Log.i(TAG, "M1 ${index + 1}/10: ${report.message}")

                assertTrue("cycle ${index + 1}: ${report.message}", report.attempted == 1)
                assertTrue("cycle ${index + 1}: ${report.message}", report.succeeded == 1)
                assertTrue("cycle ${index + 1}: Gemma was not restored", engine.isModelLoaded(conversationModel!!))
                assertTrue("cycle ${index + 1}: non-memory claim was stored", claims.isEmpty())
            }
        } finally {
            cleanupTestRows(context, prefix)
        }
    }

    private suspend fun cleanupTestRows(context: android.content.Context, prefix: String) {
        withContext(Dispatchers.IO) {
            val db = AiMemoryDatabase.getInstance(context).openHelper.writableDatabase
            val messagePattern = "$prefix-message-%"
            val conversationPattern = "$prefix-conversation-%"
            db.execSQL("DELETE FROM atomic_claims WHERE sourceMessageId LIKE ?", arrayOf(messagePattern))
            db.execSQL("DELETE FROM pending_extractions WHERE sourceMessageId LIKE ?", arrayOf(messagePattern))
            db.execSQL("DELETE FROM chat_messages WHERE id LIKE ?", arrayOf(messagePattern))
            db.execSQL("DELETE FROM conversations WHERE id LIKE ?", arrayOf(conversationPattern))
        }
    }

    private suspend fun cleanupRowsMatching(context: android.content.Context, prefixPattern: String) {
        withContext(Dispatchers.IO) {
            val db = AiMemoryDatabase.getInstance(context).openHelper.writableDatabase
            val messagePattern = "$prefixPattern-message-%"
            val conversationPattern = "$prefixPattern-conversation-%"
            db.execSQL("DELETE FROM atomic_claims WHERE sourceMessageId LIKE ?", arrayOf(messagePattern))
            db.execSQL("DELETE FROM pending_extractions WHERE sourceMessageId LIKE ?", arrayOf(messagePattern))
            db.execSQL("DELETE FROM chat_messages WHERE id LIKE ?", arrayOf(messagePattern))
            db.execSQL("DELETE FROM conversations WHERE id LIKE ?", arrayOf(conversationPattern))
        }
    }

    private fun configureTestModels(context: android.content.Context): Pair<java.io.File, java.io.File> {
        val models = ModelStorageManager.getAvailableModels(context)
        val conversation = models.firstOrNull { it.name.contains("gemma", ignoreCase = true) }
        val extraction = models.firstOrNull { it.name.contains("qwen", ignoreCase = true) }
        assumeTrue("Gemma test model is missing", conversation != null)
        assumeTrue("Qwen test model is missing", extraction != null)
        ModelStorageManager.setConversationModelFile(context, conversation!!)
        ModelStorageManager.setExtractionModelFile(context, extraction!!)
        return conversation to extraction
    }

    companion object {
        private const val TAG = "AiMemoryModelTest"
    }
}
