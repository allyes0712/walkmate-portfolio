package com.example.chatagent.feature.chat.retrieval.query

import org.json.JSONObject

data class QueryDialogueTurn(val isUser: Boolean, val text: String)

data class QueryToolAction(val query: ExtractedSearchQuery, val clearContext: Boolean)

/** Allowlisted tool boundary. The existing request executor implements these operations. */
object QueryToolAgent {
    private val tools = mapOf(
        "continue_conversation" to "conversation", "search_history" to "retrieve",
        "history_exists" to "exists", "aggregate_history" to "aggregate",
        "summarize_history" to "summarize", "recommend" to "recommend"
    )

    fun parse(raw: String, text: String, recentDialogue: List<QueryDialogueTurn> = emptyList()): QueryToolAction? = runCatching {
        val json = ToolCallNormalizer.normalize(raw)?.json ?: return null
        val type = tools[json.getString("tool")] ?: return null
        val context = json.getString("context")
        if (context !in setOf("keep", "clear", "auto")) return null
        val args = json.getJSONObject("arguments")
        // The chosen tool owns the request type; arguments cannot redirect dispatch.
        val request = args.optJSONObject("request") ?: JSONObject()
        request.put("type", type).put("evidence", text)
        args.put("request", request)
        val parsed = if (type == "recommend") RecommendationExtractor.parse(args.toString(), text)
            else QueryExtractor.parse(args.toString())?.let { QueryExtractor.normalizeModelOutput(it, text) }
        var query = parsed ?: return null
        val outputFields = setOf("RECORD", "DATE", "TIME", "ACTIVITY", "LOCATION", "MEDIA", "WEATHER", "ROUTE", "MOOD", "DISTANCE", "DURATION")
        val operators = setOf("count", "sum", "average", "max", "min", "top_count")
        val aggregateFields = setOf("RECORD", "MEDIA", "LOCATION", "DISTANCE", "DURATION")
        if (query.request.outputs.any { it !in outputFields } ||
            query.request.aggregations.any { it.operator !in operators || it.field !in aggregateFields }) return null
        if (type != "aggregate" && query.request.aggregations.isNotEmpty()) return null
        if (type == "recommend" && query.recommend.domains.isEmpty()) return null
        // Validate against individual messages, never state labels or concatenated message boundaries.
        // A fresh topic cannot inherit conditions from the abandoned topic.
        val sources = listOf(text) + if (context == "clear") emptyList() else recentDialogue.map { it.text }
        fun align(evidence: String): String {
            if (evidence.isBlank() || sources.any { evidence in it }) return evidence
            val characters = evidence.filterNot(Char::isWhitespace)
            if (characters.isEmpty()) return evidence
            val pattern = Regex(characters.map { Regex.escape(it.toString()) }.joinToString("\\s*"))
            return sources.firstNotNullOfOrNull { pattern.find(it)?.value } ?: evidence
        }
        query = query.copy(
            dateEvidence = query.dateEvidence.map(::align),
            timeEvidence = query.timeEvidence.map(::align),
            conditions = query.conditions.map { condition ->
                val evidence = align(condition.evidence)
                condition.copy(evidence = evidence,
                    value = if (condition.value == condition.evidence) evidence else condition.value)
            }
        )
        fun supported(evidence: String) = evidence.isNotBlank() && sources.any { evidence in it }
        // Reject fabricated constraints instead of silently broadening a search.
        if (query.conditions.any { !supported(it.evidence) } ||
            (query.dateEvidence + query.timeEvidence).any { !supported(it) }) return null
        QueryToolAction(query, context == "clear")
    }.getOrNull()
}
