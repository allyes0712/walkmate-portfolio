package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.memory.data.db.AtomicClaimEntity
import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.capability.ai.prompt.ModelPromptFormatter
import java.security.MessageDigest
import java.time.Instant
import org.json.JSONObject

object MemoryProfileClassifier {
    const val TEMPLATE = "memory/memory_profile_classification"
    val types = setOf("current", "preference", "none")
    private val explicitPreference = Regex("좋아하는\\s+[^,.;]{1,40}|좋아한다|좋아해(?:요)?|선호한다|선호해(?:요)?|싫어한다|싫어해(?:요)?|싫다|싫어(?:요)?|싫음|좋아하지\\s*않는다|안\\s*좋아해(?:요)?")
    private val currentCue = Regex("요즘|최근|현재|지금|계속|여전히")
    private val ongoingState = Regex("고\\s*있(?:다|어|네|음)?|중이다|힘들다|피곤하다|바쁘다|안\\s*좋다|좋지\\s*않다")
    private val prolongedState = Regex("오래가(?:고)?\\s*있|계속\\s*되고\\s*있")

    /** Strongly stated likes/dislikes are profile evidence even when an event shares the claim. */
    fun explicitPreferenceType(expression: String, reason: String): String? =
        if (explicitPreference.containsMatchIn(expression) || explicitPreference.containsMatchIn(reason)) "preference" else null

    /** A clear ongoing condition is current at the time the user said it. */
    fun explicitCurrentType(expression: String, reason: String): String? {
        val evidence = "$expression $reason"
        if (prolongedState.containsMatchIn(evidence)) return "current"
        return if (currentCue.containsMatchIn(evidence) && ongoingState.containsMatchIn(expression)) "current" else null
    }

    fun explicitType(expression: String, reason: String): String? =
        explicitPreferenceType(expression, reason) ?: explicitCurrentType(expression, reason)

    fun promptRevision(): String = MessageDigest.getInstance("SHA-256")
        .digest(PromptRepository.text(TEMPLATE).toByteArray(Charsets.UTF_8))
        .take(6).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun buildPrompt(claim: AtomicClaimEntity, modelPath: String, sourceMessageAt: Long? = null): String {
        val input = JSONObject().put("expression", claim.expression).put("reason", claim.reason)
            .put("source_message_at", sourceMessageAt?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL)
        return ModelPromptFormatter.formatPrompt(
            currentPrompt = PromptRepository.render(TEMPLATE, mapOf("MEMORY_JSON" to input.toString())),
            systemPrompt = "사용자의 기존 기억을 current, preference, none으로 분류합니다. JSON 객체만 반환하세요.",
            enableContextualFollowUp = false,
            modelName = modelPath
        )
    }

    fun parse(raw: String): String {
        val text = raw.replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        require(start >= 0 && end > start) { "profile_type JSON 응답이 없습니다." }
        val result = JSONObject(text.substring(start, end + 1))
        require(result.length() == 1 && result.has("profile_type")) { "profile_type 응답 형식이 올바르지 않습니다." }
        val value = result.get("profile_type")
        require(value is String && value in types) { "profile_type은 current, preference, none 중 하나여야 합니다." }
        return value
    }
}
