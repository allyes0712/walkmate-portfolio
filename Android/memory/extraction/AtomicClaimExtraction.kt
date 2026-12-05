package com.example.chatagent.feature.memory.extraction

import com.example.chatagent.feature.memory.classification.MemoryProfileClassifier
import com.example.chatagent.feature.chat.data.db.ChatMessageEntity
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import com.example.chatagent.platform.ai.model.ModelChatTemplate
import org.json.JSONArray
import org.json.JSONObject

data class ExtractedAtomicClaim(
    val expression: String,
    val reason: String,
    val topic: String,
    val historyFields: List<String>,
    val sentiment: String?,
    val historyId: String?,
    val mediaId: String? = null,
    val profileType: String = "none",
    val fieldValues: Map<String, String> = emptyMap()
)

data class AtomicClaimExtractionResult(
    val claims: List<ExtractedAtomicClaim>
)

object QwenAtomicClaimExtractor {
    private val allowedHistoryFields = setOf(
        "TIME",
        "LOCATION",
        "MEDIA",
        "PHOTO",
        "WALK",
        "ROUTE",
        "WEATHER",
        "VISUAL_THEME",
        "COLOR_FIND"
    )
    private val allowedSentiments = setOf("positive", "neutral", "negative")
    private val allowedProfileTypes = setOf("current", "preference", "none")

    fun buildPrompt(
        sourceMessage: ChatMessageEntity,
        historyContext: String = "연결된 History 없음",
        modelName: String? = null
    ): String {
        val extractionPrompt = PromptRepository.render(
            "memory/memory_extraction", mapOf(
                "USER_MESSAGE" to clean(sourceMessage.text, 600),
                "HISTORY_CONTEXT" to clean(historyContext, 1_800)
            )
        ).trimIndent()

        val userPrompt = if (ModelChatTemplate.detect(modelName) == ModelChatTemplate.QWEN_CHATML) {
            "$extractionPrompt\n/no_think"
        } else extractionPrompt
        return ModelPromptFormatter.formatPrompt(
            currentPrompt = userPrompt,
            systemPrompt = PromptRepository.text("memory/memory_system"),
            enableContextualFollowUp = false,
            modelName = modelName
        )
    }

    fun parse(rawText: String, fallbackHistoryId: String?): AtomicClaimExtractionResult {
        val json = extractJsonObject(rawText)
        val obj = JSONObject(json)
        val claimsArray = obj.optJSONArray("memories") ?: JSONArray()
        val claims = buildList {
            for (i in 0 until claimsArray.length()) {
                val claimObj = claimsArray.optJSONObject(i) ?: continue
                val expression = claimObj.optString("expression").trim()
                val reason = claimObj.optString("reason").trim()
                val topic = claimObj.optString("topic").trim()
                if (expression.isBlank() || reason.isBlank() || topic.isBlank()) continue
                val historyFields = claimObj.optStringList("historyFields")
                    .filter { it in allowedHistoryFields }
                    .distinct()
                val sentiment = claimObj.optNullableString("sentiment")?.takeIf { it in allowedSentiments }
                val profileType = claimObj.optNullableString("profile_type")
                    ?.takeIf { it in allowedProfileTypes } ?: "none"
                val rawFieldValues = claimObj.optJSONObject("fieldValues")
                val fieldValues = historyFields.mapNotNull { field ->
                    rawFieldValues?.optNullableString(field)?.take(80)?.let { field to it }
                }.toMap()
                add(
                    ExtractedAtomicClaim(
                        expression = expression.take(300),
                        reason = reason.take(300),
                        topic = topic.take(120),
                        historyFields = historyFields,
                        sentiment = sentiment ?: "neutral",
                        // Routing은 lexical context가 확정한 pending 값을 신뢰한다.
                        // 모델 출력의 임의 ID를 허용하면 다른 Episode에 잘못 연결될 수 있다.
                        historyId = fallbackHistoryId,
                        mediaId = null,
                        profileType = MemoryProfileClassifier.explicitType(expression, reason) ?: profileType,
                        fieldValues = fieldValues
                    )
                )
            }
        }
        return AtomicClaimExtractionResult(claims = claims)
    }

    private fun extractJsonObject(rawText: String): String {
        val withoutFence = rawText
            .replace(Regex("```json\\s*", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = withoutFence.indexOf('{')
        val end = withoutFence.lastIndexOf('}')
        require(start >= 0 && end > start) { "JSON object not found" }
        return withoutFence.substring(start, end + 1)
    }

    private fun JSONObject.optNullableString(name: String): String? {
        if (!has(name) || isNull(name)) return null
        val value = optString(name).trim()
        return value.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    private fun JSONObject.optStringList(name: String): List<String> {
        val array = optJSONArray(name) ?: return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                array.optString(index).trim().takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }

    private fun clean(value: String, maxLength: Int): String = value
        .replace("<|", "＜|")
        .replace(Regex("[\\r\\n]+"), " ")
        .trim()
        .take(maxLength)
}
