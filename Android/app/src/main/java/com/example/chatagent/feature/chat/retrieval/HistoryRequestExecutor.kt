package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.chat.retrieval.query.QueryAggregation
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.query.QueryRequest
import com.example.chatagent.feature.history.domain.HistoryItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class HistoryRequestType {
    RETRIEVE,
    EXISTS,
    AGGREGATE,
    SUMMARIZE,
    RECOMMEND,
    CONVERSATION;

    companion object {
        fun from(value: String): HistoryRequestType = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        } ?: RETRIEVE
    }
}

data class HistoryRequestExecution(
    val type: HistoryRequestType,
    /** retrieve/conversation에서 context routing 또는 카드 선택에 사용할 상위 ID. */
    val routedHistoryIds: List<String> = emptyList(),
    /** Top-K로 자르기 전 request가 대상으로 삼은 전체 History ID. */
    val matchedHistoryIds: List<String> = emptyList(),
    /** exists/aggregate는 생성 모델을 호출하지 않고 이 답을 사용한다. */
    val directAnswer: String? = null,
    /** summarize가 생성 모델에 전달할 제한된 사실 context. */
    val promptContext: String? = null,
    val debug: String = ""
)

/** 검색 결과를 사용자 요청 형태에 맞게 실행한다. */
object HistoryRequestExecutor {
    private const val ROUTING_TOP_K = 3
    private const val SEMANTIC_MATCH_MIN_SCORE = 0.35f
    private const val SUMMARY_CONTEXT_LIMIT = 20

    fun execute(
        request: QueryRequest,
        scopedRecords: List<HistoryItem>,
        rankedCandidates: List<ScoredHistoryCandidate>,
        conditions: List<QueryCondition>,
        semanticSearchRequested: Boolean,
        temporalScopeApplied: Boolean,
        activeHistoryIds: List<String> = emptyList(),
        messages: CharacterMessages = CharacterMessages.DEFAULT
    ): HistoryRequestExecution {
        val type = HistoryRequestType.from(request.type)
        val recordsById = scopedRecords.associateBy(HistoryItem::id)
        val ranked = rankedCandidates.filter { it.historyId in recordsById }
        val strictConditionIds = if (conditions.isEmpty()) emptyList() else {
            ranked.filter(ScoredHistoryCandidate::matchesAllConditions)
                .map(ScoredHistoryCandidate::historyId)
        }
        // Room에서 condition을 직접 확인한 기록이 하나도 없다면 현재 결과는
        // semantic fallback이다. 이때 matchesAllConditions는 cosine 임계값을 다시
        // 적용한 보조 판정일 뿐이므로 카드 진입의 hard filter로 쓰지 않는다.
        // 그렇지 않으면 combinedScore 1위가 탈락하고 낮은 순위의 threshold 통과
        // 기록들만 카드에 표시될 수 있다. EXISTS/AGGREGATE의 strict membership과
        // 실제 SQL 근거가 있는 조회 경로는 아래 기존 정책을 그대로 유지한다.
        val semanticFallbackRouting = conditions.isNotEmpty() && ranked.isNotEmpty() &&
            ranked.none { it.sqlMatchedEvidence.isNotEmpty() }
        val matchedIds = when {
            conditions.isNotEmpty() -> strictConditionIds
            semanticSearchRequested -> ranked.filter { it.combinedScore >= SEMANTIC_MATCH_MIN_SCORE }
                .map(ScoredHistoryCandidate::historyId)
            else -> scopedRecords.sortedByDescending(HistoryItem::timestamp).map(HistoryItem::id)
        }.distinct()
        val matchedRecords = matchedIds.mapNotNull(recordsById::get)

        return when (type) {
            HistoryRequestType.RECOMMEND -> HistoryRequestExecution(type, debug = "type=RECOMMEND domain_dispatch=true")
            HistoryRequestType.RETRIEVE,
            HistoryRequestType.CONVERSATION -> {
                // A ranked candidate is itself a search result, even when the extractor did
                // not emit a structured condition or request the semantic-note mode.
                val noNewSearchClue = conditions.isEmpty() && !semanticSearchRequested &&
                    !temporalScopeApplied && ranked.isEmpty()
                val routed = if (noNewSearchClue) {
                    activeHistoryIds.filter { it in recordsById }.take(1)
                } else {
                    val rankedIds = if (conditions.isEmpty() || semanticFallbackRouting) {
                        ranked.map(ScoredHistoryCandidate::historyId)
                    } else {
                        // SQL/absolute cosine threshold를 넘긴 기록이 없더라도 의미 순위는
                        // 유효할 수 있다. 조회/대화에서는 상위 후보를 카드로 보여 주되,
                        // 존재 여부와 집계에는 이 완화 경로를 사용하지 않는다.
                        strictConditionIds.ifEmpty {
                            ranked.map(ScoredHistoryCandidate::historyId)
                        }
                    }
                    val orderedIds = (rankedIds.ifEmpty { matchedIds }).distinct()
                    // 기존 기록이 이번 검색의 최상위 결과일 때만 context를 유지한다.
                    // 하위 후보에 포함된 것만으로 유지하면 새 질의의 1순위 결과와
                    // 카드가 모두 가려진다.
                    // 날짜/시간/최근성 요청은 현재 active episode보다 이번 temporal
                    // 범위를 우선해야 한다. temporal 단서가 없는 후속 검색에만 유지한다.
                    val retainedActiveId = activeHistoryIds
                        .takeUnless { temporalScopeApplied }
                        ?.firstOrNull { it == orderedIds.firstOrNull() }
                    retainedActiveId?.let(::listOf) ?: orderedIds.take(ROUTING_TOP_K)
                }
                HistoryRequestExecution(
                    type = type,
                    routedHistoryIds = routed,
                    matchedHistoryIds = matchedIds,
                    debug = "type=$type scoped=${scopedRecords.size} matched=${matchedIds.size} " +
                        "routed=${routed.size} retained_active=${routed.size == 1 && routed.firstOrNull() in activeHistoryIds} " +
                        "semantic_fallback=$semanticFallbackRouting " +
                        "relaxed=${conditions.isNotEmpty() && routed.isNotEmpty() &&
                            (semanticFallbackRouting || strictConditionIds.isEmpty())}"
                )
            }

            HistoryRequestType.EXISTS -> HistoryRequestExecution(
                type = type,
                matchedHistoryIds = matchedIds,
                directAnswer = if (matchedRecords.isEmpty()) {
                    messages.history.noMatchingRecords
                } else {
                    messages.history.matchingRecords(matchedRecords.size)
                },
                debug = "type=$type scoped=${scopedRecords.size} matched=${matchedIds.size} cards=0"
            )

            HistoryRequestType.AGGREGATE -> HistoryRequestExecution(
                type = type,
                matchedHistoryIds = matchedIds,
                directAnswer = aggregate(request.aggregations, matchedRecords, messages),
                debug = "type=$type scoped=${scopedRecords.size} matched=${matchedIds.size} aggregations=${request.aggregations.size} cards=0"
            )

            HistoryRequestType.SUMMARIZE -> HistoryRequestExecution(
                type = type,
                matchedHistoryIds = matchedIds,
                promptContext = buildSummaryContext(matchedRecords),
                debug = "type=$type scoped=${scopedRecords.size} matched=${matchedIds.size} context=${matchedRecords.take(SUMMARY_CONTEXT_LIMIT).size} cards=0"
            )
        }
    }

    private fun aggregate(
        aggregations: List<QueryAggregation>,
        records: List<HistoryItem>,
        messages: CharacterMessages
    ): String {
        if (records.isEmpty()) return messages.history.cannotCalculate
        val effective = aggregations.ifEmpty { listOf(QueryAggregation("count", "RECORD")) }
        return effective.mapNotNull { aggregation ->
            when (aggregation.operator.lowercase()) {
                "top_count" -> topCount(aggregation.field, records, aggregation.limit ?: 1, messages)
                "count" -> count(aggregation.field, records, messages)
                "sum", "average", "max", "min" -> numeric(aggregation.operator, aggregation.field, records, messages)
                else -> null
            }
        }.ifEmpty { listOf(messages.history.unsupportedCalculation) }.joinToString("\n")
    }

    private fun topCount(field: String, records: List<HistoryItem>, limit: Int, messages: CharacterMessages): String? {
        val safeLimit = limit.coerceIn(1, 10)
        val counts = when (field.uppercase()) {
            "MEDIA" -> records.flatMap { record ->
                if (record.playlist.isNotEmpty()) {
                    record.playlist.map { media ->
                        val label = listOf(media.artist, media.title).filter(String::isNotBlank).joinToString(" - ")
                        label to media.playCount.coerceAtLeast(1)
                    }
                } else {
                    val label = listOf(record.mediaArtist, record.mediaTitle).filter(String::isNotBlank).joinToString(" - ")
                    if (label.isBlank()) emptyList() else listOf(label to 1)
                }
            }
            "LOCATION" -> records.mapNotNull { it.locationAddress.trim().takeIf(String::isNotEmpty)?.let { value -> value to 1 } }
            else -> return null
        }.groupBy({ normalizeKey(it.first) }, { it })
            .mapValues { (_, values) -> values.first().first to values.sumOf { it.second } }
            .values
            .sortedByDescending { it.second }
            .take(safeLimit)
        if (counts.isEmpty()) return messages.history.noAggregateInformation(fieldLabel(field))
        return counts.joinToString(prefix = messages.history.frequencyHeading(fieldLabel(field)), separator = ", ") { (label, count) -> "$label ${count}회" }
    }

    private fun count(field: String, records: List<HistoryItem>, messages: CharacterMessages): String = when (field.uppercase()) {
        "RECORD" -> messages.history.recordCount(records.size)
        "MEDIA" -> messages.history.musicCount(records.sumOf { record -> record.playlist.sumOf { it.playCount.coerceAtLeast(1) }.takeIf { it > 0 } ?: if (record.mediaTitle.isNotBlank()) 1 else 0 })
        "LOCATION" -> messages.history.locationCount(records.map { it.locationAddress.trim() }.filter(String::isNotEmpty).distinct().size)
        else -> messages.history.matchingRecordCount(records.size)
    }

    private fun numeric(operator: String, field: String, records: List<HistoryItem>, messages: CharacterMessages): String? {
        val values = when (field.uppercase()) {
            "DISTANCE" -> records.map { it.walkDistanceMeters.toDouble() }
            "DURATION" -> records.map { it.walkDurationSeconds.toDouble() }
            else -> return null
        }
        if (values.isEmpty()) return null
        val value = when (operator.lowercase()) {
            "sum" -> values.sum()
            "average" -> values.average()
            "max" -> values.maxOrNull() ?: return null
            "min" -> values.minOrNull() ?: return null
            else -> return null
        }
        val formatted = if (field.equals("DISTANCE", true)) {
            String.format(Locale.US, "%.2fkm", value / 1000.0)
        } else {
            String.format(Locale.US, "%.1f분", value / 60.0)
        }
        return messages.history.numericResult(operatorLabel(operator), fieldLabel(field), formatted)
    }

    private fun buildSummaryContext(records: List<HistoryItem>): String = buildString {
        appendLine("[SUMMARY SEARCH RESULTS]")
        appendLine("matched_count=${records.size}")
        records.sortedByDescending(HistoryItem::timestamp).take(SUMMARY_CONTEXT_LIMIT).forEach { record ->
            append("- id=${record.id}, time=${DATE_FORMAT.get()!!.format(Date(record.timestamp))}")
            record.locationAddress.takeIf(String::isNotBlank)?.let { append(", location=$it") }
            if (record.isWalkRecord) append(", walk=${"%.2f".format(Locale.US, record.walkDistanceMeters / 1000f)}km/${record.walkDurationSeconds / 60}min")
            record.weatherSummary.takeIf(String::isNotBlank)?.let { append(", weather=$it") }
            HistorySearchTextBuilder.build(record).media?.let { append(", media=$it") }
            record.note.takeIf(String::isNotBlank)?.let { append(", note=$it") }
            appendLine()
        }
        appendLine("위 기록만 요약하고, 기록에 없는 사실은 추가하지 마세요.")
    }.trim()

    private fun normalizeKey(value: String): String = value.lowercase(Locale.KOREA).trim()
    private fun fieldLabel(field: String): String = when (field.uppercase()) {
        "MEDIA" -> "음악"
        "LOCATION" -> "장소"
        "DISTANCE" -> "거리"
        "DURATION" -> "시간"
        else -> "기록"
    }
    private fun operatorLabel(operator: String): String = when (operator.lowercase()) {
        "sum" -> "총"
        "average" -> "평균"
        "max" -> "최대"
        "min" -> "최소"
        else -> operator
    }

    private val DATE_FORMAT = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.KOREA)
    }
}
