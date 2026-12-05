package com.example.chatagent.feature.chat.retrieval.query

import java.util.Locale
import org.json.JSONObject

data class ClassifiedRequest(
    val type: String,
    val recommend: QueryRecommendation = QueryRecommendation(),
    val correctedFrom: String? = null
)

/** Parses the first-stage request type; older combined JSON remains readable. */
object RequestClassifier {
    private val types = setOf("retrieve", "exists", "aggregate", "summarize", "recommend", "conversation")
    private val domains = setOf("ROUTE", "MUSIC", "OUTFIT", "OTHER")
    private val actions = setOf("NEW", "ALTERNATIVE", "CLOSER", "SHORTER", "REFINE", "FEEDBACK")
    private val sentiments = setOf("POSITIVE", "NEGATIVE", "NEUTRAL", "MIXED", "NONE")

    fun parse(raw: String, userMessage: String): ClassifiedRequest? = runCatching {
        val clean = raw.replace("```json", "", ignoreCase = true).replace("```", "").trim()
        val start = clean.indexOf('{')
        val end = clean.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = JSONObject(clean.substring(start, end + 1)
            .replace(Regex(",\\s*([}\\]])")) { it.groupValues[1] })
        val type = (json.optJSONObject("request")?.optString("type") ?: json.optString("type"))
            .trim().lowercase(Locale.ROOT)
        if (type !in types) return null
        if (type == "conversation" && isRetrospectiveStateQuestion(userMessage)) {
            return ClassifiedRequest("retrieve", correctedFrom = type)
        }
        if (type != "recommend") return ClassifiedRequest(type)
        val recommendation = json.optJSONObject("recommend") ?: return ClassifiedRequest(type)
        val selectedDomains = recommendation.optJSONArray("domains")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                (array.opt(index) as? String)?.uppercase(Locale.ROOT)?.takeIf { it in domains }
            }.distinct()
        }.orEmpty()
        val action = recommendation.optString("action", "NEW").uppercase(Locale.ROOT)
            .takeIf { it in actions } ?: "NEW"
        val sentiment = recommendation.optString("sentiment", "NONE").uppercase(Locale.ROOT)
            .takeIf { it in sentiments } ?: "NONE"
        val evidence = recommendation.optString("evidence").trim()
            .takeIf { it.isNotEmpty() && it in userMessage } ?: userMessage
        ClassifiedRequest(type, QueryRecommendation(selectedDomains, evidence, action, sentiment))
    }.getOrNull()

    /** 과거 사건에 묶인 상태를 다시 묻는 질문은 대화 공유가 아니라 기록 조회다. */
    private fun isRetrospectiveStateQuestion(message: String): Boolean {
        val eventReference = Regex("(?:한|했던|갔던|들었던|걸었던|먹었던|봤던|만났던)\\s*(?:날|때)|그날|그때")
        val stateQuestion = Regex("어땠(?:지|더라|어|나요|습니까)")
        return '?' in message && eventReference.containsMatchIn(message) && stateQuestion.containsMatchIn(message)
    }
}
