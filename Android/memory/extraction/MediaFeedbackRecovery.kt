package com.example.chatagent.feature.memory.extraction

import com.example.chatagent.feature.memory.classification.MemoryProfileClassifier

/** Preserves directly stated song feedback when the extractor omits MEDIA or returns no memories. */
object MediaFeedbackRecovery {
    private val mediaSubject = Regex("노래|음악|(?<![가-힣])곡(?![가-힣])|트랙")
    private val evaluation = Regex("좋|싫|별로|최고|감동|신나|지겹|어울|느낌|멋|아름답")

    fun recover(sourceText: String, extracted: List<ExtractedAtomicClaim>): List<ExtractedAtomicClaim> {
        val text = sourceText.trim()
        if (!isDirectFeedback(text)) return extracted
        val annotated = extracted.map { claim ->
            if ("MEDIA" in claim.historyFields ||
                !mediaSubject.containsMatchIn("${claim.expression} ${claim.reason}")) claim
            else claim.copy(historyFields = (claim.historyFields + "MEDIA").distinct(),
                fieldValues = claim.fieldValues + ("MEDIA" to fieldValue(text)))
        }
        if (annotated.any { "MEDIA" in it.historyFields }) return annotated
        val sentiment = if (Regex("싫|별로|지겹").containsMatchIn(text)) "negative" else "positive"
        return annotated + ExtractedAtomicClaim(
            expression = text.take(300),
            reason = text.take(300),
            topic = "음악 평가",
            historyFields = listOf("MEDIA"),
            sentiment = sentiment,
            historyId = null,
            profileType = MemoryProfileClassifier.explicitPreferenceType(text, text) ?: "none",
            fieldValues = mapOf("MEDIA" to fieldValue(text))
        )
    }

    fun isDirectFeedback(text: String): Boolean = text.isNotBlank() &&
        !text.trim().endsWith('?') && !text.trim().endsWith('？') &&
        mediaSubject.containsMatchIn(text) && evaluation.containsMatchIn(text)

    private fun fieldValue(text: String): String = when {
        Regex("싫|별로|지겹").containsMatchIn(text) -> "부정적 평가"
        Regex("좋|최고|감동|신나|어울|멋|아름답").containsMatchIn(text) -> "긍정적 평가"
        else -> "음악에 대한 느낌"
    }
}
