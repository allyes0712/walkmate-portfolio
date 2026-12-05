package com.example.chatagent.feature.chat.retrieval.query

import com.example.chatagent.capability.ai.prompt.PromptRepository
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalEvidence
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalScope
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import org.json.JSONArray
import org.json.JSONObject

data class QueryTarget(
    val field: String,
    val evidence: String
)

data class QueryCondition(
    val field: String,
    val value: String,
    val evidence: String,
    val referenceOnly: Boolean = false
)

data class QueryAggregation(
    val operator: String,
    val field: String,
    val limit: Int? = null
)

data class QueryRequest(
    val type: String = "retrieve",
    val evidence: String = "",
    val outputs: List<String> = emptyList(),
    val aggregations: List<QueryAggregation> = emptyList()
)

data class QueryRecommendation(
    val domains: List<String> = emptyList(),
    val evidence: String = "",
    val action: String = "NEW",
    val sentiment: String = "NONE"
)

data class ExtractedSearchQuery(
    /** 요청 유형별 실행 분기에 사용한다. 추천 분야는 recommend에 별도로 보존한다. */
    val request: QueryRequest = QueryRequest(),
    /** 이전 target/intent 프롬프트 출력과의 호환을 위해 유지한다. */
    val target: QueryTarget? = null,
    val conditions: List<QueryCondition> = emptyList(),
    val dateEvidence: List<String> = emptyList(),
    val dateScope: TemporalScope? = null,
    val timeEvidence: List<String> = emptyList(),
    val timeScope: TemporalScope? = null,
    val intent: String? = null,
    val recommend: QueryRecommendation = QueryRecommendation()
)

/** Parses extracted conditions and answer fields, including older combined outputs. */
object QueryExtractor {
    val PROMPT get() = PromptRepository.text("retrieval/query_extractor")

    /**
     * Extractor가 JSON 계약을 따르지 않고 일반 대화로 직접 응답한 경우에는
     * History 검색 실패로 확장하지 않고 단서 없는 conversation으로 복구한다.
     * JSON 시도 자체가 잘못된 출력은 null로 유지하여 모델 재시도를 요청한다.
     */
    fun parseModelOutput(raw: String, userMessage: String): ExtractedSearchQuery? {
        parse(raw)?.let { parsed ->
            return normalizeModelOutput(parsed, userMessage)
        }
        if (plainConversationResponse(raw) == null) return null
        return ExtractedSearchQuery(
            request = QueryRequest(type = "conversation", evidence = userMessage)
        )
    }

    fun normalizeModelOutput(parsed: ExtractedSearchQuery, userMessage: String): ExtractedSearchQuery? {
        val query = normalizeImplicitOutputReference(
            normalizeEventDateEvidence(normalizeExplicitTotalRequest(parsed, userMessage), userMessage),
            userMessage
        )
        // The coordinator fills request.evidence with the original utterance. That is not
        // extracted detail, so it must not make an all-empty lookup appear successful.
        val hasSearchDetail = query.request.outputs.isNotEmpty() || query.conditions.isNotEmpty() ||
            query.dateEvidence.isNotEmpty() || query.timeEvidence.isNotEmpty() || query.target != null
        if (query.request.type == "retrieve" && !hasSearchDetail) return null
        if (query.request.type == "aggregate" && query.request.aggregations.isEmpty()) return null
        return query
    }

    /** 모델이 outputs를 생략하고 "날씨" 같은 답의 필드명만 조건으로 낸 경우를 복구한다. */
    private fun normalizeImplicitOutputReference(
        query: ExtractedSearchQuery,
        userMessage: String
    ): ExtractedSearchQuery {
        if (query.request.type != "retrieve" || query.request.outputs.isNotEmpty() || '?' !in userMessage) {
            return query
        }
        val outputReferences = query.conditions.filter { condition ->
            condition.isGenericOutputReference() &&
                userMessage.contains(condition.evidence.ifBlank { condition.value }, ignoreCase = true)
        }
        if (outputReferences.isEmpty()) return query
        return query.copy(
            request = query.request.copy(outputs = outputReferences.map { it.field.uppercase() }.distinct()),
            conditions = query.conditions.filterNot { it in outputReferences }
        )
    }

    /** 명시적인 총합 요청만 보정한다. 날짜/활동 등 모델이 뽑은 검색 조건은 그대로 둔다. */
    private fun normalizeExplicitTotalRequest(
        query: ExtractedSearchQuery,
        userMessage: String
    ): ExtractedSearchQuery {
        val request = query.request
        if (request.type !in setOf("retrieve", "aggregate")) return query
        val hasTotalCue = Regex("총\\s*(?:산책\\s*)?(?:거리|시간)|(?:거리|시간)\\s*(?:의\\s*)?(?:합계|누적)")
            .containsMatchIn(userMessage)
        if (!hasTotalCue) return query

        val distanceRequested = "거리" in userMessage
        val durationRequested = Regex(
            "거리\\s*(?:와|과|및|하고|,|/)\\s*시간|총\\s*(?:산책\\s*)?시간|(?:산책|걸은|소요|운동)\\s*시간"
        ).containsMatchIn(userMessage)
        val fields = buildList {
            if (distanceRequested) add("DISTANCE")
            if (durationRequested) add("DURATION")
        }
        if (fields.isEmpty()) return query
        return query.copy(
            request = request.copy(
                type = "aggregate",
                outputs = fields,
                aggregations = fields.map { QueryAggregation("sum", it) }
            )
        )
    }

    /** An event described as "...날" is a search clue, not a calendar constraint. */
    private fun normalizeEventDateEvidence(query: ExtractedSearchQuery, userMessage: String): ExtractedSearchQuery {
        val requestedOutput = query.request.type == "conversation" && query.request.outputs.isNotEmpty()
        val request = if (requestedOutput) query.request.copy(type = "retrieve") else query.request
        val eventDates = query.dateEvidence.filter { evidence ->
            evidence.isNotBlank() && userMessage.contains(evidence, ignoreCase = true) &&
                evidence.length >= 4 && Regex("날|때").containsMatchIn(evidence) &&
                MinimalTemporalExtractor.extract(evidence).dateEvidence.isEmpty() &&
                evidence.trim() !in setOf("그날", "그때", "이날", "저날", "어느 날", "언젠가")
        }
        if (eventDates.isEmpty()) return query.copy(request = request)
        val notes = query.conditions.filter { it.field.equals("NOTE", ignoreCase = true) }
        val additions = eventDates.filter { event ->
            val compact = event.replace(Regex("\\s+"), "")
            notes.none { note ->
                val noteText = note.evidence.ifBlank { note.value }.replace(Regex("\\s+"), "")
                noteText.length >= 2 && compact.contains(noteText, ignoreCase = true)
            }
        }.map { QueryCondition("NOTE", it, it) }
        val remainingDates = query.dateEvidence - eventDates.toSet()
        return query.copy(
            request = request,
            dateEvidence = remainingDates,
            dateScope = query.dateScope.takeIf { remainingDates.isNotEmpty() },
            conditions = (query.conditions + additions).distinctBy { "${it.field}:${it.value}" }
        )
    }

    /** Some local runtimes do not enforce grammar. Recover only missing final containers,
     * never strings, field values or intent; reject mismatched/interior syntax. */
    private fun parseJsonObject(text: String, allowClosingRepair: Boolean): JSONObject? {
        runCatching { JSONObject(text) }.getOrNull()?.let { return it }
        if (!allowClosingRepair) return null
        val stack = mutableListOf<Char>()
        var quoted = false
        var escaped = false
        for (char in text) {
            if (quoted) {
                if (escaped) escaped = false
                else if (char == '\\') escaped = true
                else if (char == '"') quoted = false
            } else when (char) {
                '"' -> quoted = true
                '{' -> stack.add('}')
                '[' -> stack.add(']')
                '}', ']' -> {
                    if (stack.lastOrNull() != char) return null
                    stack.removeAt(stack.lastIndex)
                }
            }
        }
        if (quoted || stack.size !in 1..2 || text.trimEnd().lastOrNull() !in listOf('}', ']')) return null
        return runCatching { JSONObject(text + stack.asReversed().joinToString("")) }.getOrNull()
    }

    fun plainConversationResponse(raw: String): String? {
        val looksLikeJsonAttempt = raw.contains('{') || raw.contains("\"request\"")
        if (raw.isBlank() || looksLikeJsonAttempt) return null
        return raw
            .replace(MODEL_CONTROL_TOKEN, "")
            .trim()
            .takeIf(String::isNotEmpty)
    }

    fun parse(raw: String): ExtractedSearchQuery? = runCatching {
        val clean = raw.replace("```json", "", ignoreCase = true)
            .replace("```", "").trim()
        val start = clean.indexOf('{')
        val end = clean.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        // 로컬 소형 모델이 객체/배열의 마지막 원소 뒤에 쉼표를 붙이는 경우가 있다.
        // 의미 필드는 그대로 두고 JSON 문법상 허용되지 않는 trailing comma만 제거한다.
        val jsonText = clean.substring(start, end + 1)
            .replace(Regex(",\\s*([}\\]])")) { match -> match.groupValues[1] }
        val json = parseJsonObject(jsonText, clean.substring(end + 1).replace(MODEL_CONTROL_TOKEN, "").isBlank()) ?: return null
        val requestJson = json.optJSONObject("request")
        val recommendationJson = json.optJSONObject("recommend") ?: requestJson?.optJSONObject("recommend")
        fun scalarEvidence(value: Any?): String? = when (value) {
            null, JSONObject.NULL -> ""
            is String -> value.trim()
            is JSONArray -> {
                val parts = (0 until value.length()).map { value.opt(it) }
                if (parts.any { it !is String }) null
                else parts.filterIsInstance<String>().map(String::trim).filter(String::isNotEmpty).joinToString(" ")
            }
            else -> null
        }
        val requestEvidence = scalarEvidence(requestJson?.opt("evidence")) ?: return null
        val recommendationEvidence = scalarEvidence(recommendationJson?.opt("evidence")) ?: return null
        val recommendationDomains = recommendationJson?.optJSONArray("domains")?.let { array ->
            (0 until array.length()).mapNotNull { i ->
                (array.opt(i) as? String)?.trim()?.uppercase(java.util.Locale.ROOT)?.takeIf { it.isNotBlank() }
            }.distinct()
        }.orEmpty()
        val outputs = (requestJson?.optJSONArray("outputs") ?: json.optJSONArray("outputs"))?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    array.optString(i).trim().takeIf { it.isNotBlank() }?.uppercase()?.let(::add)
                }
            }
        }.orEmpty()
        val aggregations = (requestJson?.optJSONArray("aggregations") ?: json.optJSONArray("aggregations"))?.let { array ->
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val operator = item.optString("operator").trim()
                    val field = item.optString("field").trim()
                    if (operator.isBlank() || field.isBlank()) continue
                    add(
                        QueryAggregation(
                            operator = operator.lowercase(),
                            field = field.uppercase(),
                            limit = item.optInt("limit", Int.MIN_VALUE)
                                .takeUnless { it == Int.MIN_VALUE }
                        )
                    )
                }
            }
        }.orEmpty()
        val request = QueryRequest(
            type = requestJson?.optString("type")?.trim()?.lowercase()
                ?.takeIf { it.isNotBlank() } ?: "retrieve",
            evidence = requestEvidence,
            outputs = outputs.distinct(),
            aggregations = aggregations.distinct()
        )
        val targetValue = json.optString("target").trim().takeIf { it.isNotBlank() && it != "null" }
            ?: json.optJSONObject("target")?.optString("field")?.trim()
        val targetEvidence = json.optJSONObject("target")?.optString("evidence")?.trim().orEmpty()
        val target = targetValue?.let { QueryTarget(it.uppercase(), targetEvidence) }

        fun evidence(field: String): List<String> {
            // 소형 모델이 request 객체의 닫는 괄호를 한 단계 늦게 출력해 date/activity
            // 등을 request 안에 중첩하는 경우에도 이미 추출된 evidence를 복구한다.
            val fieldJson = json.optJSONObject(field) ?: requestJson?.optJSONObject(field) ?: recommendationJson?.optJSONObject(field)
            val value = fieldJson?.opt("evidence") ?: return emptyList()
            return when (value) {
                is org.json.JSONArray -> buildList {
                    for (i in 0 until value.length()) {
                        value.optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                is String -> listOfNotNull(value.trim().takeIf { it.isNotBlank() })
                else -> emptyList()
            }
        }
        fun scope(field: String): TemporalScope? = (json.optJSONObject(field) ?: requestJson?.optJSONObject(field) ?: recommendationJson?.optJSONObject(field))
            ?.optString("scope")
            ?.trim()
            ?.uppercase()
            ?.let { runCatching { TemporalScope.valueOf(it) }.getOrNull() }

        val fieldMapping = listOf(
            "activity" to "ACTIVITY",
            "location" to "LOCATION",
            "media" to "MEDIA",
            "weather" to "WEATHER",
            // Older extractor outputs remain readable; new prompts use activity for all events.
            "note" to "NOTE",
            "route" to "ROUTE",
            "mood" to "MOOD"
        )
        val outputFields = (request.outputs + listOfNotNull(target?.field))
            .map(String::uppercase)
            .toSet()
        val conditions = fieldMapping.flatMap { (jsonField, canonicalField) ->
            evidence(jsonField).map { value ->
                QueryCondition(canonicalField, value, value)
            }
        }.map { condition ->
            // The model has one activity field. Route walk clues through the structured
            // walk projection and other event clues through History's note search.
            if (condition.field == "ACTIVITY" && !condition.isWalkEvidence()) {
                condition.copy(field = "NOTE")
            } else condition
        }.filterNot { condition ->
            // 답으로 요구한 필드명 자체(예: outputs=WEATHER일 때 "날씨가")는
            // 이미 주어진 값이 아니므로 AND 검색 조건으로 사용하지 않는다.
            condition.field in outputFields && condition.isGenericOutputReference()
        }
        ExtractedSearchQuery(
            recommend = QueryRecommendation(
                domains = recommendationDomains,
                evidence = recommendationEvidence,
                action = recommendationJson?.optString("action", "NEW")?.uppercase(java.util.Locale.ROOT) ?: "NEW",
                sentiment = recommendationJson?.optString("sentiment", "NONE")?.uppercase(java.util.Locale.ROOT) ?: "NONE"
            ),
            request = request,
            target = target,
            conditions = conditions.distinctBy { "${it.field}:${it.value}" },
            dateEvidence = evidence("date"),
            dateScope = scope("date"),
            timeEvidence = evidence("time"),
            timeScope = scope("time"),
            intent = json.optString("intent").takeIf { it.isNotBlank() && it != "null" }
        )
    }.getOrNull()

    /**
     * 모델이 만든 시간 단서는 원문에 실제로 존재하는 연속 문자열만 검색 규칙에 사용한다.
     * QExtractor prompt의 evidence 계약을 코드 경계에서도 검증해 환각된 날짜/시간 필터를 막는다.
     */
    fun validatedTemporalEvidence(
        query: ExtractedSearchQuery,
        originalText: String
    ): TemporalEvidence {
        fun validEvidence(values: List<String>): List<String> = values
            .asSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && originalText.contains(it, ignoreCase = true) }
            .distinct()
            .toList()

        val semanticConditionEvidence = query.conditions
            .asSequence()
            .filter { it.field.uppercase() in setOf("NOTE", "ROUTE", "MOOD") }
            .map { it.evidence.ifBlank { it.value }.trim() }
            .filter(String::isNotEmpty)
            .toSet()
        val validatedDateEvidence = validEvidence(query.dateEvidence).filterNot { evidence ->
            // QExtractor가 `고양이 보러 간날` 같은 사건 표현을 DATE와 NOTE에
            // 중복 출력해도 Temporal ML에 보내지 않는다. 실제 `어제/지난주` 등은
            // 호출부의 MinimalTemporalExtractor가 원문에서 별도로 보존한다.
            evidence in semanticConditionEvidence
        }
        // 소형 모델이 `가장 최근`을 request.evidence에만 넣는 경우가 있다. 원문에
        // 명시된 최상급 최근성 표현만 복구해 Temporal ML/recency 경로로 보낸다.
        val recoveredLatestEvidence = if (validatedDateEvidence.isEmpty()) {
            latestSingleEvidence(originalText)?.let(::listOf).orEmpty()
        } else emptyList()

        val finalDateEvidence = (validatedDateEvidence + recoveredLatestEvidence).distinct()
        val finalTimeEvidence = validEvidence(query.timeEvidence)
        return TemporalEvidence(
            dateEvidence = finalDateEvidence,
            timeEvidence = finalTimeEvidence,
            dateScope = if (finalDateEvidence.isNotEmpty()) {
                query.dateScope ?: recoveredLatestEvidence.takeIf { it.isNotEmpty() }
                    ?.let { TemporalScope.POINT }
            } else null,
            timeScope = query.timeScope.takeIf { finalTimeEvidence.isNotEmpty() }
        )
    }

    fun isLatestSingleEvidence(text: String): Boolean = latestSingleEvidence(text) != null

    private fun latestSingleEvidence(text: String): String? = LATEST_SINGLE_PATTERN.find(text)?.value

    private fun QueryCondition.isWalkEvidence(): Boolean {
        val text = evidence.ifBlank { value }
        return text.contains("산책", ignoreCase = true) ||
            text.contains("걷", ignoreCase = true) ||
            text.contains("걸었", ignoreCase = true) ||
            text.contains("걸은", ignoreCase = true)
    }

    private fun QueryCondition.isGenericOutputReference(): Boolean {
        val normalized = evidence.ifBlank { value }.trim().replace(" ", "")
        val particle = "(?:이|가|은|는|을|를|도)?"
        val fieldNouns = when (field.uppercase()) {
            "WEATHER" -> "(?:날씨|기온|온도|습도)"
            "MEDIA" -> "(?:노래|음악|곡|가수|아티스트)"
            "LOCATION" -> "(?:장소|위치|어디)"
            "ROUTE" -> "(?:경로|길|코스)"
            "MOOD" -> "(?:기분|감정)"
            "ACTIVITY" -> "(?:활동|산책)"
            else -> return false
        }
        return Regex("^$fieldNouns$particle[?？]?$").matches(normalized)
    }

    private val MODEL_CONTROL_TOKEN = Regex(
        "</?(?:start_of_turn|end_of_turn)>|<(?:bos|eos)>",
        RegexOption.IGNORE_CASE
    )
    private val LATEST_SINGLE_PATTERN = Regex("가장\\s*최근|제일\\s*최근|최신")
}
