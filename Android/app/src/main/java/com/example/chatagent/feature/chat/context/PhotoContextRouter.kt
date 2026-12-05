package com.example.chatagent.feature.chat.context

import com.example.chatagent.feature.chat.domain.ChatMessage

/** 명시적으로 고른 사진을 우선하고, 이후에는 사진이 필요한 발화에만 원본을 전달한다. */
internal object PhotoContextRouter {
    private val leavePhoto = Regex("사진\\s*(?:은|는|얘기|이야기)?\\s*(?:말고|그만|됐|됐어)|(?:다른|딴)\\s*(?:얘기|이야기|주제)|그\\s*얘기\\s*말고")
    private val photoReference = Regex("(?:이|그|저|아까|방금|이전|마지막|첨부한|올린)\\s*사진|사진\\s*(?:속|안|에서|다시|봐|보면|보여|설명|분석)")
    private val visualDetail = Regex("왼쪽|오른쪽|가운데|구석|무늬|생김새|털색|눈동자|배경|표정|어떤\\s*색|무슨\\s*색|색깔|뭐라고\\s*(?:써|적)|(?:^|\\s)(?:얘|쟤|이건|저건|이거|저거)(?:[는가도랑를]|\\s|[?？!]|$)")
    private val newTopic = Regex("추천|날씨|일정|기록\\s*(?:찾|보여|검색|요약)|(?:노래|음악)\\s*(?:틀|재생)|(?:뭐|무엇)\\s*먹")
    private val priorPhoto = Regex("(?:아까|방금|이전|마지막|올린|첨부한)\\s*(?:그\\s*)?사진|그\\s*사진")
    private val conversationalWords = setOf("오늘", "어제", "지금", "정말", "너무", "혹시", "어떤", "그냥", "다시", "알려줘", "있어", "보고", "우리")

    fun resolve(text: String, picked: String?, active: String?, messages: List<ChatMessage>): String? {
        if (picked != null) return picked
        val query = text.trim()
        if (leavePhoto.containsMatchIn(query)) return null
        if (active == null) {
            // 다른 주제 뒤에는 명시적으로 이전 사진을 가리킬 때만 가장 최근 첨부로 돌아간다.
            return if (priorPhoto.containsMatchIn(query))
                messages.lastOrNull { it.isUser && it.photoUri != null }?.photoUri else null
        }
        if (query.isEmpty() || photoReference.containsMatchIn(query)) return active
        if (newTopic.containsMatchIn(query)) return null
        if (visualDetail.containsMatchIn(query)) return active
        // 짧은 "고양이는?" 같은 생략형은 같은 사진에서 실제로 언급한 대상을 대조한다.
        val terms = LightweightContextUpdater.tokenize(query).filterNot(conversationalWords::contains)
        val evidence = messages.asReversed().asSequence().filter { it.photoUri == active }
            .take(6).flatMap { LightweightContextUpdater.tokenize(it.text).asSequence() }.toSet()
        return active.takeIf { terms.any(evidence::contains) }
    }
}
