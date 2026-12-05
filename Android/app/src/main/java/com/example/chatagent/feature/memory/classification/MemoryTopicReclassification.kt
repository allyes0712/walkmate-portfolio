package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.data.db.MemoryTopicAssignmentEntity
import com.example.chatagent.feature.memory.extraction.MemoryProcessingReport
import kotlinx.coroutines.CancellationException

/** Rebuilds saved topic edges without extracting or editing atomic memories. */
object MemoryTopicReclassification {
    suspend fun run(
        claims: List<AtomicClaimEntity>,
        modelPath: String,
        predict: suspend (String) -> String,
        existing: suspend () -> List<MemoryTopicAssignmentEntity>,
        replace: suspend (String, List<MemoryTopicPair>) -> Unit,
        onProgress: (Int, Int, String) -> Unit
    ): MemoryProcessingReport {
        var succeeded = 0
        var failed = 0
        var lastError: String? = null
        claims.forEachIndexed { index, claim ->
            onProgress(index, claims.size, claim.id)
            try {
                val known = existing().filterNot { it.claimId == claim.id }
                val pairs = MemoryTopicClassifier.classify(claim, known, modelPath, predict)
                replace(claim.id, pairs)
                succeeded++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed++
                lastError = error.message?.take(200)
            }
        }
        val message = buildString {
            append("Topic ${claims.size}건 재분류: 성공 ${succeeded}건 · 실패 ${failed}건")
            if (failed > 0) append("\n실패 항목은 기존 연결을 유지했습니다. 마지막 오류: ${lastError ?: "알 수 없는 오류"}")
        }
        return MemoryProcessingReport(claims.size, succeeded, failed, message,
            classified = succeeded, classificationFailed = failed)
    }
}
