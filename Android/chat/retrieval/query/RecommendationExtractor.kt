package com.example.chatagent.feature.chat.retrieval.query

import java.util.Locale
import org.json.JSONObject

/** Parses the recommendation branch's domains, follow-up intent and shared condition fields. */
object RecommendationExtractor {
    private val actions = setOf("NEW", "ALTERNATIVE", "CLOSER", "SHORTER", "REFINE", "FEEDBACK")
    private val sentiments = setOf("POSITIVE", "NEGATIVE", "NEUTRAL", "MIXED", "NONE")

    fun parse(raw: String, userMessage: String): ExtractedSearchQuery? = runCatching {
        val details = QueryExtractor.parse(raw) ?: return null
        val clean = raw.replace("```json", "", ignoreCase = true).replace("```", "").trim()
        val start = clean.indexOf('{')
        val end = clean.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = JSONObject(clean.substring(start, end + 1)
            .replace(Regex(",\\s*([}\\]])")) { it.groupValues[1] })
        val recommendation = json.optJSONObject("recommend") ?: json
        val domainArray = recommendation.optJSONArray("domains") ?: return null
        val domains = (0 until domainArray.length()).mapNotNull { index ->
            (domainArray.opt(index) as? String)?.trim()?.uppercase(Locale.ROOT)?.let { value ->
                when (value) {
                    "MEDIA", "MUSIC" -> "MUSIC"
                    "ROUTE", "OUTFIT", "OTHER" -> value
                    else -> null
                }
            }
        }.distinct()
        val action = recommendation.optString("action", "NEW").uppercase(Locale.ROOT)
            .takeIf { it in actions } ?: return null
        val sentiment = recommendation.optString("sentiment", "NONE").uppercase(Locale.ROOT)
            .takeIf { it in sentiments } ?: return null
        val evidence = recommendation.optString("evidence").trim()
            .takeIf { it.isNotEmpty() && userMessage.contains(it) } ?: userMessage
        QueryExtractor.normalizeModelOutput(details.copy(
            request = QueryRequest(type = "recommend", evidence = userMessage),
            recommend = QueryRecommendation(domains, evidence, action, sentiment)
        ), userMessage)
    }.getOrNull()
}
