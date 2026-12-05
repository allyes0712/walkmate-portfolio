package com.example.chatagent.feature.chat.retrieval.condition

import com.example.chatagent.feature.chat.retrieval.HistorySearchText
import java.util.Locale

/** 추출된 조건을 같은 History 필드와 비교할 때만 순위 가중치용 단어 겹침을 확인한다. */
internal object FieldEvidenceOverlapMatcher {
    fun matches(field: String, evidence: String, text: HistorySearchText): Boolean {
        val target = when (field.uppercase(Locale.ROOT)) {
            "LOCATION" -> text.location
            "NOTE", "ROUTE", "MOOD" -> text.note
            "WEATHER" -> text.weather
            else -> null
        }?.lowercase(Locale.ROOT) ?: return false
        return NoteLexicalMatcher.tokens(evidence).any { token -> containsToken(target, token) }
    }

    private fun containsToken(target: String, token: String): Boolean {
        var index = target.indexOf(token)
        while (index >= 0) {
            val before = target.getOrNull(index - 1)
            val after = target.getOrNull(index + token.length)
            val start = before == null || !before.isLetterOrDigit()
            // 한글 어미/조사가 붙은 "야시장에"는 "야시장"과 겹친다.
            // 영문 "Odd"는 "Oddity"의 일부로 오인하지 않는다.
            val end = token.last().code.let { Character.UnicodeScript.of(it) } == Character.UnicodeScript.HANGUL ||
                after == null || !after.isLetterOrDigit() ||
                Character.UnicodeScript.of(after.code) != Character.UnicodeScript.of(token.last().code)
            if (start && end) return true
            index = target.indexOf(token, index + 1)
        }
        return false
    }
}
