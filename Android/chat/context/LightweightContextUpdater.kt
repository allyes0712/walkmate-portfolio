package com.example.chatagent.feature.chat.context

import com.example.chatagent.feature.chat.retrieval.temporal.DayPartLexicalResolver
import com.example.chatagent.feature.chat.retrieval.temporal.MinimalTemporalExtractor
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQuery
import com.example.chatagent.feature.chat.retrieval.temporal.TemporalQueryResolver
import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.Locale

object LightweightContextUpdater {
    private const val MAX_CANDIDATES = 5
    private const val MAX_KEYWORDS = 12
    private val weakTerms = setOf(
        "그날", "오늘", "어제", "최근", "노래", "음악", "산책", "기록", "좋았어", "좋았음",
        "괜찮", "별로", "다시", "그때", "뭐였", "들었던", "들었"
    )

    fun update(
        userMessage: String,
        histories: List<HistoryItem>,
        previous: ConversationContext = ConversationContext(),
        manualHistoryId: String? = null,
        structuredHistoryIds: List<String>? = null,
        /** 날짜/위치 hard SQL이 0건이면 조건을 버린 전체 History 재검색을 막는다. */
        blockUnscopedFallback: Boolean = false
    ): ContextUpdateResult {
        val keywords = tokenize(userMessage)
        val temporalKeywords = temporalKeywords(userMessage)
        val recentKeywords = (temporalKeywords + keywords + previous.recentKeywords)
            .distinct()
            .take(MAX_KEYWORDS)

        val structuredIds = structuredHistoryIds.orEmpty()
        val switchDecision = ContextSwitchDetector.detect(
            userMessage = userMessage,
            histories = histories,
            activeHistoryIds = previous.activeHistoryIds,
            structuredHistoryIds = structuredIds
        )

        if (switchDecision == ContextSwitchDetector.Decision.CLEAR) {
            return ContextUpdateResult(
                context = ConversationContext(
                    recentKeywords = recentKeywords,
                    focusStatus = HistoryFocusStatus.GLOBAL
                ),
                links = emptyList()
            )
        }

        // 명시적인 날짜/시간 또는 위치 SQL을 실행했지만 일치 기록이 없는 경우다.
        // 이전 active/manual 기록이나 이 클래스의 구형 lexical heuristic으로 돌아가면
        // 요청한 날짜와 무관한 기록이 후보가 되므로, 빈 검색 결과를 그대로 보존한다.
        if (blockUnscopedFallback && structuredIds.isEmpty()) {
            return ContextUpdateResult(
                context = ConversationContext(
                    recentKeywords = recentKeywords,
                    focusStatus = HistoryFocusStatus.GLOBAL
                ),
                links = emptyList()
            )
        }

        val structuredSearchFoundDifferentHistory = manualHistoryId != null &&
            structuredIds.any { it != manualHistoryId }

        // 현재 선택 기록은 단순 후속 발화나 구형 lexical 추정보다 우선한다. 다만 이번
        // 검색 pipeline이 다른 구체적인 History ID를 반환했다면 새 episode를 찾은 것으로
        // 보고 아래 structured 결과로 context를 갱신한다. selectedHistoryId에는 UI 수동
        // 선택뿐 아니라 이전 턴의 자동 확정도 저장되므로 무조건 우선하면 context가 잠긴다.
        if (
            manualHistoryId != null &&
            histories.any { it.id == manualHistoryId } &&
            !structuredSearchFoundDifferentHistory
        ) {
            return ContextUpdateResult(
                context = previous.copy(
                    activeHistoryIds = listOf(manualHistoryId),
                    candidateHistoryIds = emptyList(),
                    recentKeywords = recentKeywords,
                    focusStatus = HistoryFocusStatus.CONFIRMED
                ),
                links = listOf(
                    HistoryContextLink(
                        historyId = manualHistoryId,
                        linkType = "active",
                        confidence = 1f
                    )
                )
            )
        }

        if (previous.focusStatus == HistoryFocusStatus.CANDIDATE) {
            if (isFocusConfirmation(userMessage)) {
                val confirmedId = previous.candidateHistoryIds.firstOrNull()
                if (confirmedId != null) {
                    return ContextUpdateResult(
                        context = previous.copy(
                            activeHistoryIds = listOf(confirmedId),
                            candidateHistoryIds = emptyList(),
                            recentKeywords = recentKeywords,
                            focusStatus = HistoryFocusStatus.CONFIRMED
                        ),
                        links = listOf(HistoryContextLink(confirmedId, "active", 1f))
                    )
                }
            }
            if (isFocusEscape(userMessage)) {
                    return ContextUpdateResult(
                        context = ConversationContext(
                            recentKeywords = recentKeywords,
                        focusStatus = HistoryFocusStatus.GLOBAL
                    ),
                    links = emptyList()
                )
            }
            val narrowedId = narrowPreviousCandidates(userMessage, histories, previous.candidateHistoryIds)
            if (narrowedId != null) {
                return ContextUpdateResult(
                    context = previous.copy(
                        activeHistoryIds = listOf(narrowedId),
                        candidateHistoryIds = emptyList(),
                        recentKeywords = recentKeywords,
                        focusStatus = HistoryFocusStatus.CONFIRMED
                    ),
                    links = listOf(HistoryContextLink(narrowedId, "active", 1f))
                )
            }
        }

        if (structuredIds.isNotEmpty()) {
            val hasSingleMatch = structuredIds.size == 1
            return ContextUpdateResult(
                context = ConversationContext(
                    activeHistoryIds = if (hasSingleMatch) structuredIds else emptyList(),
                    candidateHistoryIds = if (hasSingleMatch) emptyList() else structuredIds,
                    recentKeywords = recentKeywords,
                    focusStatus = if (hasSingleMatch) HistoryFocusStatus.CONFIRMED else HistoryFocusStatus.CANDIDATE
                ),
                links = structuredIds.mapIndexed { index, id ->
                    HistoryContextLink(
                        historyId = id,
                        linkType = if (hasSingleMatch) "active" else "candidate",
                        confidence = if (index == 0) 1f else 0.8f - (index * 0.1f).coerceAtLeast(0f)
                    )
                }
            )
        }

        val temporalFilter = temporalFilter(userMessage)
        // 시간 범위에 맞는 기록이 하나라도 있으면 다른 날짜 기록은 후보에서 제외한다.
        val historyPool = if (temporalFilter != null) {
            val matching = histories.filter { temporalFilter.matches(it.timestamp) }
            if (matching.isNotEmpty()) matching else histories
        } else histories
        val scored = historyPool.mapNotNull { history ->
            val score = score(history, keywords, temporalFilter)
            if (score.total <= 0) null else history to score
        }.sortedWith(
            compareByDescending<Pair<HistoryItem, Score>> { it.second.total }
                .thenByDescending { it.first.timestamp }
        )

        val candidates = scored.take(MAX_CANDIDATES)
        val top = candidates.firstOrNull()
        val secondScore = candidates.getOrNull(1)?.second?.total ?: 0
        val activeHistoryId = top?.takeIf { (_, score) ->
            score.total >= 4 && (
                score.locationHit ||
                    (score.temporalHit && score.total >= secondScore + 2) ||
                    score.total >= secondScore + 2
                )
        }?.first?.id

        val candidateIds = candidates
            .map { it.first.id }
            .filterNot { it == activeHistoryId }

        val maxScore = (top?.second?.total ?: 1).coerceAtLeast(1)
        val links = buildList {
            if (activeHistoryId != null) {
                add(
                    HistoryContextLink(
                        historyId = activeHistoryId,
                        linkType = "active",
                        confidence = 1f
                    )
                )
            }
            candidates.forEach { (history, score) ->
                if (history.id != activeHistoryId) {
                    add(
                        HistoryContextLink(
                            historyId = history.id,
                            linkType = "candidate",
                            confidence = (score.total.toFloat() / maxScore).coerceIn(0.1f, 0.95f)
                        )
                    )
                }
            }
        }

        return ContextUpdateResult(
            context = ConversationContext(
                // 새 후보가 생긴 순간 이전 episode를 active로 남기면 모델이
                // 후보 중 하나를 이미 확정된 기록처럼 해석할 수 있다.
                // 명시적으로 좁혀지거나 확인되기 전까지는 active를 비운다.
                activeHistoryIds = activeHistoryId?.let { listOf(it) }
                    ?: if (candidateIds.isEmpty() && switchDecision == ContextSwitchDetector.Decision.KEEP_ACTIVE) {
                        previous.activeHistoryIds.filter { id -> histories.any { it.id == id } }
                    } else {
                        emptyList()
                    },
                candidateHistoryIds = candidateIds,
                recentKeywords = recentKeywords,
                focusStatus = if (activeHistoryId != null) {
                    HistoryFocusStatus.CONFIRMED
                } else if (candidateIds.isNotEmpty()) {
                    HistoryFocusStatus.CANDIDATE
                } else {
                    HistoryFocusStatus.GLOBAL
                }
            ),
            links = links
        )
    }

    fun tokenize(text: String): List<String> {
        return text.lowercase(Locale.KOREA)
            .split(Regex("[^가-힣a-z0-9]+"))
            .map { normalizeTerm(it.trim()) }
            .filter { it.length >= 2 && it !in weakTerms }
            .distinct()
    }

    private fun temporalKeywords(text: String): List<String> {
        val lower = text.lowercase(Locale.KOREA)
        return listOf("그저께", "어제", "오늘", "아침", "오전", "점심", "오후", "저녁", "밤")
            .filter { it in lower }
    }

    private fun normalizeTerm(term: String): String {
        val suffixes = listOf("에서", "에게", "으로", "와", "과", "을", "를", "이", "가", "은", "는", "에", "도", "의")
        return suffixes.firstOrNull { suffix ->
            term.endsWith(suffix) && term.length > suffix.length + 1
        }?.let { term.removeSuffix(it) } ?: term
    }

    private fun score(
        history: HistoryItem,
        keywords: List<String>,
        temporalFilter: TemporalFilter?
    ): Score {
        if (keywords.isEmpty() && temporalFilter == null) return Score()

        var total = 0
        var locationHit = false
        val location = history.locationAddress.normalized()
        val note = history.note.normalized()
        val media = listOf(
            history.mediaTitle,
            history.mediaArtist,
            history.mediaAppName,
            history.playlist.joinToString(" ") { "${it.title} ${it.artist} ${it.album} ${it.appName}" }
        ).joinToString(" ").normalized()
        val weather = history.weatherSummary.normalized()
        var temporalHit = false

        keywords.forEach { keyword ->
            if (keyword in location) {
                total += 4
                locationHit = true
            }
            if (keyword in media) total += 3
            if (keyword in note) total += 2
            if (keyword in weather) total += 1
        }

        if (temporalFilter?.matches(history.timestamp) == true) {
            total += 6
            temporalHit = true
        } else if (temporalFilter != null) {
            // 시간 표현이 명시된 질문에서는 다른 날짜의 기록을 강하게 제외한다.
            total -= 3
        }
        return Score(total.coerceAtLeast(0), locationHit, temporalHit)
    }

    private fun temporalFilter(text: String): TemporalFilter? {
        val evidence = MinimalTemporalExtractor.extract(text)
        val lexical = DayPartLexicalResolver.preprocess(evidence)
        val resolved = TemporalQueryResolver.resolve(emptyList(), lexical)
        val hasHardConstraint = resolved.hardStartTimestamp != null ||
            resolved.hardEndTimestamp != null ||
            resolved.hourRange != null ||
            resolved.clockStartMinuteOfDay != null ||
            resolved.recurringWeekdays.isNotEmpty()
        return resolved.takeIf { hasHardConstraint }?.let(::TemporalFilter)
    }

    private fun isFocusConfirmation(text: String): Boolean {
        val lower = text.lowercase(Locale.KOREA)
        return listOf("맞아", "맞아요", "맞습니다", "응", "네", "그래", "그거야", "그 기록").any { it in lower }
    }

    private fun narrowPreviousCandidates(
        text: String,
        histories: List<HistoryItem>,
        candidateIds: List<String>
    ): String? {
        val durationMinutes = Regex("(\\d{1,3})\\s*분").find(text)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (durationMinutes != null) {
            val durationMatches = histories.filter { history ->
                history.id in candidateIds && history.isWalkRecord &&
                    history.walkDurationSeconds / 60 == durationMinutes.toLong()
            }
            if (durationMatches.size == 1) return durationMatches.single().id
        }
        return null
    }

    private fun isFocusEscape(text: String): Boolean {
        val lower = text.lowercase(Locale.KOREA)
        return listOf("아니", "아니야", "다른 기록", "다른 거", "전체 기록", "모든 기록", "그 얘기 말고", "아무 기록").any { it in lower }
    }

    private fun String.normalized(): String = lowercase(Locale.KOREA)
        .replace(Regex("[\\r\\n]+"), " ")

    private data class Score(
        val total: Int = 0,
        val locationHit: Boolean = false,
        val temporalHit: Boolean = false
    )

    private data class TemporalFilter(val query: TemporalQuery) {
        fun matches(timestamp: Long): Boolean = query.matchesTimestamp(timestamp)
    }
}
