package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.feature.memory.extraction.MemoryProcessingReport
import kotlinx.coroutines.CancellationException

/** Reclassifies every existing label, leaving failed/conflicting rows untouched. */
object MemoryProfileReclassification {
    suspend fun run(
        claims: List<AtomicClaimEntity>,
        modelPath: String,
        predict: suspend (String) -> String,
        update: suspend (AtomicClaimEntity, String) -> Boolean,
        onProgress: (Int, Int, String) -> Unit,
        claimTime: suspend (AtomicClaimEntity) -> Long? = { null }
    ): MemoryProcessingReport {
        var succeeded = 0
        var changed = 0
        var failed = 0
        var lastError: String? = null
        val counts = mutableMapOf("current" to 0, "preference" to 0, "none" to 0)
        claims.forEachIndexed { index, claim ->
            onProgress(index, claims.size, claim.id)
            var finalValue = claim.profileType
            try {
                val value = MemoryProfileClassifier.explicitType(claim.expression, claim.reason) ?: run {
                    val spokenAt = claimTime(claim) ?: claim.createdAt
                    MemoryProfileClassifier.parse(predict(MemoryProfileClassifier.buildPrompt(claim, modelPath, spokenAt)))
                }
                check(update(claim, value)) { "재분류 중 원본 memory가 변경되었거나 삭제되었습니다." }
                if (claim.profileType != value) changed++
                finalValue = value
                succeeded++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed++
                lastError = error.message?.take(200)
            }
            counts[finalValue] = counts.getOrDefault(finalValue, 0) + 1
        }
        val message = buildString {
            append("profile_type ${claims.size}건 재분류: 성공 ${succeeded}건 · 변경 ${changed}건 · 실패 ${failed}건")
            append("\ncurrent ${counts["current"]} · preference ${counts["preference"]} · none ${counts["none"]}")
            if (failed > 0) append("\n실패 항목은 기존 값을 유지했습니다. 마지막 오류: ${lastError ?: "알 수 없는 오류"}")
        }
        return MemoryProcessingReport(claims.size, succeeded, failed, message)
    }
}
