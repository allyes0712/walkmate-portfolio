package com.example.chatagent.feature.chat.retrieval.condition

import com.example.chatagent.feature.history.domain.HistoryItem
import java.util.Locale

/** 추출된 MEDIA 표현과 기록의 곡명/아티스트/앨범 구성 단어가 겹치는지 확인한다. */
internal object MediaEvidenceOverlapMatcher {
    private val nameToken = Regex("[\\p{L}\\p{N}]+")

    fun matches(evidence: String, record: HistoryItem): Boolean {
        val names = record.playlist.flatMap { listOf(it.title, it.artist, it.album) } +
            listOf(record.mediaTitle, record.mediaArtist)
        return names.any { name ->
            containsCompleteName(evidence, name) ||
                nameToken.findAll(name).any { token -> containsCompleteName(evidence, token.value) }
        }
    }

    internal fun containsCompleteName(evidence: String, name: String): Boolean {
        val needle = name.trim().lowercase(Locale.ROOT)
        if (needle.length < 3) return false
        val text = evidence.lowercase(Locale.ROOT)
        var index = text.indexOf(needle)
        while (index >= 0) {
            val before = text.getOrNull(index - 1)
            val after = text.getOrNull(index + needle.length)
            if (boundary(before, needle.first()) && boundary(after, needle.last())) return true
            index = text.indexOf(needle, index + 1)
        }
        return false
    }

    private fun boundary(neighbor: Char?, edge: Char): Boolean =
        neighbor == null || !neighbor.isLetterOrDigit() ||
            Character.UnicodeScript.of(neighbor.code) != Character.UnicodeScript.of(edge.code)
}
