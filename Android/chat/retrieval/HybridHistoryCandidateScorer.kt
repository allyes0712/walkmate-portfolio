package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.feature.chat.retrieval.condition.HistoryConditionMatcher
import com.example.chatagent.feature.chat.retrieval.condition.FieldEvidenceOverlapMatcher
import com.example.chatagent.feature.chat.retrieval.condition.MediaEvidenceOverlapMatcher
import com.example.chatagent.feature.chat.retrieval.embedding.CosineSimilarity
import com.example.chatagent.feature.chat.retrieval.embedding.StoredHistoryEmbedding
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.chat.retrieval.query.ExtractedSearchQuery
import com.example.chatagent.feature.chat.retrieval.query.QueryCondition
import com.example.chatagent.feature.chat.retrieval.temporal.RecencyHint
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalScoring
import com.example.chatagent.feature.history.domain.HistoryItem

data class ScoredHistoryCandidate(
    val historyId: String,
    val timestamp: Long,
    val semanticQuery: String,
    val combinedScore: Float,
    val wholeScore: Float?,
    val lexicalScore: Float,
    val fieldScores: Map<String, Float>,
    /** 각 QExtractor condition evidence와 대응 History field 사이 cosine. */
    val conditionScores: Map<String, Float> = emptyMap(),
    /** Room LIKE/JOIN에서 직접 확인된 condition evidence. */
    val sqlMatchedEvidence: List<String> = emptyList(),
    /** 필드별 strict 정책에 따라 모든 검색 condition이 충족됐는지 여부. */
    val matchesAllConditions: Boolean = false,
    /** semantic-note mode의 핵심 note cosine score. */
    val targetScore: Float?,
    /** QExtractor가 명시한 검색 field 중 가장 높은 cosine score. */
    val fieldBonusScore: Float,
    val semanticNoteMode: Boolean,
    val temporalScore: Float,
    val matchedEvidence: List<String>,
    val matchedFields: List<String>,
    /** 추출된 MEDIA 표현과 기록의 곡명/아티스트/앨범 단어가 겹치는지 여부. */
    val mediaNameOverlap: Boolean = false,
    /** MEDIA condition cosine에 단어 겹침 가중치를 반영한 ranking 점수. */
    val mediaRankingScore: Float? = null,
    /** 추출 조건과 같은 필드의 단어가 겹쳐 ranking에서 2배 적용된 condition 점수. */
    val boostedConditionScores: Map<String, Float> = emptyMap()
)

/** SQL 후보를 의미·문자열 근거와 함께 최종 ranking하는 brute-force scorer. */
class HybridHistoryCandidateScorer(
    private val model: TextEmbeddingModel
) {
    suspend fun score(
        queryText: String,
        extracted: ExtractedSearchQuery,
        semanticEvidence: List<String> = emptyList(),
        semanticSearchRequested: Boolean = false,
        records: List<HistoryItem>,
        storedEmbeddings: List<StoredHistoryEmbedding>,
        sqlConditionMatches: Map<QueryCondition, Set<String>> = emptyMap(),
        temporal: TemporalQuery = TemporalQuery(),
        now: Long = System.currentTimeMillis(),
        topK: Int = 5
    ): List<ScoredHistoryCandidate> {
        if (queryText.isBlank() || records.isEmpty()) return emptyList()
        // LLM이 별도 검색어를 재작성하지 않는다. 의미 검색은 항상 사용자 원문을
        // 사용하고, lexical 근거는 검증 가능한 field condition에서 결정적으로 만든다.
        val semanticQuery = queryText
        val queryVector = model.embedQuery(semanticQuery)
        val lexicalTerms = (extracted.conditions.map { it.evidence.ifBlank { it.value } } + semanticEvidence)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
        val bonusFields = extracted.conditions
            .asSequence()
            .map { it.field.uppercase() }
            .filter { it in EMBEDDING_FIELDS }
            .toSet()
        val conditionVectors = extracted.conditions
            .filter { it.field.uppercase() in CONDITION_EMBEDDING_FIELD }
            .associateWith { condition ->
                model.embedQuery(condition.evidence.ifBlank { condition.value })
            }
        val embeddingsById = storedEmbeddings.filter { it.modelKey == model.cacheKey }.associateBy { it.historyId }
        // SQL 매칭이 일부 기록에 있더라도 나머지 후보의 MEDIA 단어 교집합을 계산한다.
        // 이 가중치는 조회 후보 순위에만 쓰이고 집계/존재 확인의 strict SQL 조건은 그대로다.
        val mediaConditions = extracted.conditions.filter { it.field.equals("MEDIA", ignoreCase = true) }
        val mediaKeys = mediaConditions.map(::conditionKey)
        val mediaOverlapById = records.associate { record ->
            record.id to mediaConditions.filter { condition ->
                MediaEvidenceOverlapMatcher.matches(condition.evidence.ifBlank { condition.value }, record)
            }
        }
        val mediaFieldPriority = mediaKeys.isNotEmpty() &&
            (records.any { embeddingsById[it.id]?.mediaEmbedding != null } ||
                mediaOverlapById.values.any { it.isNotEmpty() })
        val ranked = records.map { record ->
            val stored = embeddingsById[record.id]
            val text = HistorySearchTextBuilder.build(record)
            val fieldEmbeddings = if (stored == null) emptyList() else listOfNotNull(
                stored.locationEmbedding?.let { "LOCATION" to it },
                stored.noteEmbedding?.let { "NOTE" to it },
                stored.weatherEmbedding?.let { "WEATHER" to it },
                stored.mediaEmbedding?.let { "MEDIA" to it }
            )
            val wholeScore = stored?.wholeEmbedding?.let {
                CosineSimilarity.score(queryVector, it).coerceIn(0f, 1f)
            }
            val fieldScores = fieldEmbeddings.associate { (field, embedding) ->
                field to CosineSimilarity.score(queryVector, embedding).coerceIn(0f, 1f)
            }
            val embeddingsByField = fieldEmbeddings.toMap()
            val conditionScores = conditionVectors.mapNotNull { (condition, vector) ->
                val targetField = CONDITION_EMBEDDING_FIELD[condition.field.uppercase()] ?: return@mapNotNull null
                val targetVector = embeddingsByField[targetField] ?: return@mapNotNull null
                conditionKey(condition) to CosineSimilarity.score(vector, targetVector).coerceIn(0f, 1f)
            }.toMap()
            val sqlMatchedEvidence = extracted.conditions.filter { condition ->
                record.id in sqlConditionMatches[condition].orEmpty()
            }.map { it.evidence.ifBlank { it.value } }
            val matchesAllConditions = extracted.conditions.isNotEmpty() && extracted.conditions.all { condition ->
                val sqlMatches = sqlConditionMatches[condition].orEmpty()
                val sqlMatched = record.id in sqlMatches
                val semanticScore = conditionScores[conditionKey(condition)]

                // cosine은 모든 필드의 ranking/debug 점수로 계속 계산한다. 다만 집계와
                // 존재 확인에 쓰이는 strict membership은 필드별 정책으로 분리한다.
                // LOCATION/WEATHER/ACTIVITY/MEDIA는 SQL 결과만 허용하고,
                // NOTE/ROUTE/MOOD만 SQL 미일치 시 semantic score로 보완한다.
                HistoryConditionMatcher.matches(
                    field = condition.field,
                    sqlMatched = sqlMatched,
                    sqlMatchAvailable = sqlMatches.isNotEmpty(),
                    semanticScore = semanticScore,
                    minimumSemanticScore = MIN_CONDITION_SIMILARITY
                )
            }
            val fieldMax = fieldScores.values.maxOrNull() ?: 0f
            val noteCore = fieldScores["NOTE"] ?: 0f
            val fieldBonus = fieldScores
                .filterKeys { it in bonusFields }
                .values
                .maxOrNull() ?: 0f
            val lexical = lexicalScore(lexicalTerms, text)
            val boostedConditionScores = extracted.conditions.mapNotNull { condition ->
                val key = conditionKey(condition)
                val rawScore = conditionScores[key] ?: return@mapNotNull null
                if (FieldEvidenceOverlapMatcher.matches(
                        condition.field, condition.evidence.ifBlank { condition.value }, text
                    )) key to rawScore * 2f else null
            }.toMap()
            val conditionScore = conditionScores.map { (key, rawScore) ->
                boostedConditionScores[key] ?: rawScore
            }.averageOrZero()
            val mediaOverlaps = mediaOverlapById[record.id].orEmpty()
            val mediaConditionScore = mediaConditions.mapNotNull { condition ->
                val embeddingScore = conditionScores[conditionKey(condition)]
                // 인덱스가 없거나 cosine이 0이어도 확인된 교집합은 최소한의
                // 문자열 근거(0.5)를 갖는다. 그 외에는 MEDIA cosine을 그대로 2배 적용한다.
                val base = if (condition in mediaOverlaps) maxOf(embeddingScore ?: 0f, 0.5f)
                    else embeddingScore
                base?.times(if (condition in mediaOverlaps) 2f else 1f)
            }.takeIf { it.isNotEmpty() }?.averageOrZero()
            val recency = if (temporal.recencyHint == RecencyHint.NONE) 0f else
                TemporalScoring.recencyScore(record.timestamp, now, if (temporal.recencyHint == RecencyHint.VERY_RECENT) 30 * 60_000L else 6 * 60 * 60_000L)
            val semantic = if (mediaFieldPriority) {
                0.75f * (mediaConditionScore ?: 0f) + 0.15f * conditionScore +
                    0.05f * (wholeScore ?: 0f) + 0.05f * lexical
            } else if (semanticSearchRequested) {
                // 사건/의미 기반 날짜 표현은 note가 검색의 핵심이다. QExtractor가
                // 명시한 condition→field 유사도와 문자열 일치는 보조 신호로 사용한다.
                0.65f * noteCore + 0.20f * conditionScore + 0.05f * fieldBonus + 0.10f * lexical
            } else {
                // 원문 whole 의미와 condition→대응 field 의미를 함께 사용한다.
                // condition이 없을 때는 기존 baseline을 그대로 유지한다.
                if (extracted.conditions.isEmpty()) {
                    0.60f * (wholeScore ?: 0f) + 0.15f * fieldMax + 0.25f * lexical
                } else {
                    0.40f * (wholeScore ?: 0f) + 0.30f * conditionScore +
                        0.15f * fieldMax + 0.15f * lexical
                }
            }
            val combined = if (temporal.recencyHint == RecencyHint.NONE) semantic
                else 0.85f * semantic + 0.15f * recency
            val matched = (lexicalTerms.filter { term -> lexicalMatch(term, text.whole) } +
                mediaOverlaps.map { it.evidence.ifBlank { it.value } }).distinct()
            val matchedFields = (fieldTexts(text).filter { (_, value) ->
                lexicalTerms.any { term -> lexicalMatch(term, value) }
            }.keys + if (mediaOverlaps.isNotEmpty()) setOf("MEDIA") else emptySet()).distinct()
            ScoredHistoryCandidate(
                historyId = record.id,
                timestamp = record.timestamp,
                semanticQuery = semanticQuery,
                combinedScore = combined,
                wholeScore = wholeScore,
                lexicalScore = lexical,
                fieldScores = fieldScores,
                conditionScores = conditionScores,
                sqlMatchedEvidence = sqlMatchedEvidence,
                matchesAllConditions = matchesAllConditions,
                targetScore = noteCore.takeIf { semanticSearchRequested },
                fieldBonusScore = fieldBonus,
                semanticNoteMode = semanticSearchRequested,
                temporalScore = recency,
                matchedEvidence = matched,
                matchedFields = matchedFields,
                mediaNameOverlap = mediaOverlaps.isNotEmpty(),
                mediaRankingScore = mediaConditionScore,
                boostedConditionScores = boostedConditionScores
            )
        }
            // Embedding도 lexical 근거도 없는 0점 기록을 임의의 후보 카드로
            // 노출하지 않는다. 저장 embedding이 0개인 상태에서는 원본 순서가
            // 곧 ranking처럼 보이는 오류가 발생하므로 근거 있는 결과만 유지한다.
            .filter { candidate ->
                    (!mediaFieldPriority || mediaKeys.any { it in candidate.conditionScores } ||
                        mediaOverlapById[candidate.historyId].orEmpty().isNotEmpty()) &&
                    (candidate.combinedScore > 0f ||
                    candidate.matchedEvidence.isNotEmpty() ||
                    candidate.matchedFields.isNotEmpty() ||
                    candidate.sqlMatchedEvidence.isNotEmpty())
            }
            .sortedByDescending { it.combinedScore }

        // RECENT-only는 호출부에서 최신 5개로 제한되고, RECENT+semantic은 전체
        // 기록을 채점한 뒤 이 단계에서 상위 결과만 유지한다.
        if (temporal.recencyHint != RecencyHint.NONE) {
            return ranked.take(topK.coerceAtMost(5).coerceAtLeast(0))
        }

        // 임베딩 검색 결과는 상위 후보를 유지한다. ChatTurnCoordinator가
        // 상위 3개를 카드 선택으로 전환하므로, 여기서 top1을 자동 확정하면
        // 사용자가 후보를 확인할 기회를 잃는다.
        return ranked.take(topK.coerceAtLeast(0))
    }

    private fun lexicalScore(terms: List<String>, text: HistorySearchText): Float {
        if (terms.isEmpty()) return 0f
        return terms.count { term -> lexicalMatch(term, text.whole) }.toFloat() / terms.size
    }

    private fun lexicalMatch(value: String, fieldText: String): Boolean =
        value.isNotBlank() && fieldText.contains(value, ignoreCase = true)

    private fun fieldTexts(text: HistorySearchText): Map<String, String> = buildMap {
        text.location?.let { put("LOCATION", it) }
        text.note?.let { put("NOTE", it) }
        text.weather?.let { put("WEATHER", it) }
        text.media?.let { put("MEDIA", it) }
    }

    private companion object {
        val EMBEDDING_FIELDS = setOf("LOCATION", "NOTE", "WEATHER", "MEDIA")
        val CONDITION_EMBEDDING_FIELD = mapOf(
            "LOCATION" to "LOCATION",
            "NOTE" to "NOTE",
            "ROUTE" to "NOTE",
            "MOOD" to "NOTE",
            "WEATHER" to "WEATHER",
            "MEDIA" to "MEDIA"
        )
        const val MIN_CONDITION_SIMILARITY = 0.35f
    }

    private fun conditionKey(condition: QueryCondition): String =
        "${condition.field.uppercase()}:${condition.evidence.ifBlank { condition.value }}"

    private fun Collection<Float>.averageOrZero(): Float =
        if (isEmpty()) 0f else sum() / size

}
