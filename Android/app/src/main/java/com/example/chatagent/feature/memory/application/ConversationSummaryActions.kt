package com.example.chatagent.feature.memory.application

import com.example.chatagent.capability.ai.prompt.sanitizeLlmText
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class ConversationSummaryReport(
    val attempted: Int,
    val succeeded: Int,
    val failed: Int
) {
    val message: String get() = "대화 요약 ${attempted}건: 성공 ${succeeded}건, 실패 ${failed}건"
}

internal suspend fun MemoryRuntime.processPendingConversationSummaries(
    limit: Int = MemoryRuntime.AUTOMATIC_BATCH_SIZE,
    sourceMessageId: String? = null
): ConversationSummaryReport {
    val pending = if (sourceMessageId == null) {
        aiMemoryRepository.getPendingConversationSummaries(limit.coerceIn(1, 20))
    } else {
        listOfNotNull(aiMemoryRepository.getPendingConversationSummary(sourceMessageId))
    }
    if (pending.isEmpty()) return ConversationSummaryReport(0, 0, 0)
    val model = models.getConversationModelFile()
        ?: return ConversationSummaryReport(pending.size, 0, pending.size)
    engineManager.loadModelAwait(model).getOrThrow()

    var succeeded = 0
    var failed = 0
    pending.forEach { task ->
        if (!aiMemoryRepository.markExtractionProcessing(task.id)) return@forEach
        try {
            val historyId = task.historyId ?: error("요약을 저장할 History가 없습니다.")
            val record = historyRecords().firstOrNull { it.id == historyId }
                ?: error("요약 대상 History를 찾을 수 없습니다.")
            val messages = ConversationSummaryBoundary.messages(task, aiMemoryRepository.getMessages(task.conversationId))
            val transcript = messages
                .filter { it.role == "user" || it.role == "assistant" }
                .joinToString("\n") { message ->
                    val role = if (message.role == "user") "사용자" else "AI"
                    "$role: ${message.text.replace('\n', ' ').take(800)}"
                }
            require(transcript.isNotBlank()) { "요약할 대화가 없습니다." }
            val historyContext = buildString {
                append("대상 기록 시각: ").append(java.util.Date(record.timestamp)).append('\n')
                record.locationAddress.takeIf(String::isNotBlank)?.let { append("장소: ").append(it).append('\n') }
                record.note.takeIf(String::isNotBlank)?.let { append("기존 메모: ").append(it.take(500)).append('\n') }
            }.trim()
            val prompt = ModelPromptFormatter.formatPrompt(
                currentPrompt = PromptRepository.text("note/conversation_summary") +
                    "\n\n[대상 기록]\n$historyContext\n\n[대화]\n$transcript",
                enableContextualFollowUp = false,
                modelName = model.absolutePath
            )
            val summary = sanitizeLlmText(predictMemoryText(prompt))
            require(summary.isNotBlank()) { "대화 요약 결과가 비어 있습니다." }
            withContext(NonCancellable) {
                aiMemoryRepository.completeConversationSummary(task.id, historyId, summary,
                    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.KOREA).format(java.util.Date(epochMillis())))
            }
            succeeded++
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            withContext(NonCancellable) {
                aiMemoryRepository.requeueExtraction(task.id, "요약 처리가 취소되어 다시 대기 중")
            }
            throw cancelled
        } catch (error: Throwable) {
            aiMemoryRepository.markExtractionFailed(task.id, error.message ?: "대화 요약 실패")
            failed++
        }
    }
    return ConversationSummaryReport(pending.size, succeeded, failed)
}

private suspend fun MemoryRuntime.predictMemoryText(prompt: String): String =
    suspendCancellableCoroutine { continuation ->
        val buffer = StringBuilder()
        engineManager.predict(
            prompt = prompt,
            onToken = { buffer.append(it) },
            onDone = { text, _, _ ->
                if (continuation.isActive) continuation.resume(buffer.toString().ifBlank { text })
            },
            onError = { error ->
                if (continuation.isActive) continuation.resumeWithException(IllegalStateException(error))
            }
        )
        continuation.invokeOnCancellation { engineManager.stopPrediction() }
    }
