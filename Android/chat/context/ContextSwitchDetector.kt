package com.example.chatagent.feature.chat.context

import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.Locale

/**
 * 확정된 History를 유지할지, 새 History 검색을 허용할지 결정하는 가벼운 1차 게이트.
 * 모델 호출 없이 매 입력마다 실행해 context switching과 일반 후속 발화를 구분한다.
 */
object ContextSwitchDetector {
    enum class Decision { KEEP_ACTIVE, REEVALUATE, CLEAR }

    fun detect(
        userMessage: String,
        histories: List<HistoryItem>,
        activeHistoryIds: List<String>,
        structuredHistoryIds: List<String> = emptyList()
    ): Decision {
        val lower = userMessage.lowercase(Locale.KOREA)
        if (ESCAPE_TERMS.any { it in lower }) return Decision.CLEAR
        if (activeHistoryIds.isEmpty()) return Decision.REEVALUATE

        // SQL이 현재 active와 다른 기록을 이미 찾았다면 새 context 탐색을 허용한다.
        if (structuredHistoryIds.any { it !in activeHistoryIds }) return Decision.REEVALUATE

        val active = histories.filter { it.id in activeHistoryIds }
        val other = histories.filter { it.id !in activeHistoryIds }
        val tokens = tokenize(userMessage)
        if (tokens.isEmpty()) return Decision.KEEP_ACTIVE

        // 장소/음악/메모처럼 기록에 실제로 존재하는 구체 단서가 다른 episode에만
        // 강하게 매칭되면 기존 active를 유지하지 않고 재검색한다.
        val activeScore = active.maxOfOrNull { score(it, tokens) } ?: 0
        val otherScore = other.maxOfOrNull { score(it, tokens) } ?: 0
        return if (otherScore >= 4 && otherScore >= activeScore + 2) {
            Decision.REEVALUATE
        } else {
            Decision.KEEP_ACTIVE
        }
    }

    private fun score(history: HistoryItem, tokens: List<String>): Int {
        val location = history.locationAddress.lowercase(Locale.KOREA)
        val note = history.note.lowercase(Locale.KOREA)
        val media = buildString {
            append(history.mediaTitle).append(' ')
            append(history.mediaArtist).append(' ')
            history.playlist.forEach { append(it.title).append(' ').append(it.artist).append(' ').append(it.album) }
        }.lowercase(Locale.KOREA)
        return tokens.sumOf { token ->
            when {
                token in location -> 4
                token in media -> 3
                token in note -> 2
                else -> 0
            }
        }
    }

    private fun tokenize(text: String): List<String> = text.lowercase(Locale.KOREA)
        .split(Regex("[^가-힣a-z0-9]+"))
        .map { it.trim() }
        .filter { it.length >= 2 && it !in WEAK_TERMS }
        .distinct()

    private val WEAK_TERMS = setOf(
        "그날", "그때", "기록", "노래", "음악", "산책", "어땠", "좋았어", "괜찮", "말이야"
    )
    private val ESCAPE_TERMS = setOf(
        "다른 기록", "다른 거", "전체 기록", "모든 기록", "그 얘기 말고", "아무 기록"
    )
}
