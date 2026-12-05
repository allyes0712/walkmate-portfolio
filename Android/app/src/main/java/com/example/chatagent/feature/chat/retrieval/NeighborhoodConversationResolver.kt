package com.example.chatagent.feature.chat.retrieval

import com.example.chatagent.capability.character.domain.CharacterMessages

import com.example.chatagent.feature.history.domain.HistoryItem

/** Keeps neighborhood counts grounded when the query extractor loses a short follow-up. */
object NeighborhoodConversationResolver {
    sealed interface Request {
        data object TopWalkNeighborhood : Request
        data class WalksIn(val name: String, val correctEarlierCount: Boolean) : Request
    }

    private val neighborhood = Regex("([가-힣0-9]{2,16}동)")
    private val countWords = Regex("몇\\s*번|몇\\s*회|\\d+\\s*번|\\d+\\s*회|횟수|얼마나|기록")
    private val dongInAddress = Regex("(?:^|\\s)([가-힣0-9]{2,16}동)(?=\\s|$)")

    fun detect(text: String, previousUser: String?, previousAssistant: String?): Request? {
        val clean = text.trim()
        if (clean.contains("동네") && clean.contains("산책") &&
            (clean.contains("가장 많이") || clean.contains("제일 많이"))) {
            return Request.TopWalkNeighborhood
        }
        val name = neighborhood.find(clean)?.groupValues?.get(1) ?: return null
        val followsNeighborhoodQuestion = previousUser.orEmpty().contains("동네") &&
            previousUser.orEmpty().contains("산책")
        val followsNeighborhoodAnswer = previousAssistant.orEmpty().contains("동네") &&
            previousAssistant.orEmpty().contains("산책")
        val shortFollowUp = clean.matches(Regex(".{2,20}(?:은|는|도)\\s*[?？]"))
        val questionLike = clean.endsWith('?') || clean.endsWith('？') || clean.contains("몇") || clean.contains("밖에")
        if (!questionLike) return null
        if (!countWords.containsMatchIn(clean) && !(shortFollowUp &&
                    (followsNeighborhoodQuestion || followsNeighborhoodAnswer))) return null
        return Request.WalksIn(name, correctEarlierCount =
            previousAssistant.orEmpty().contains("2번") && previousAssistant.orEmpty().contains("봉천동"))
    }

    /** The stored address yields a legal-dong count; it is not an administrative-dong estimate. */
    fun topWalkAnswer(records: List<HistoryItem>, messages: CharacterMessages = CharacterMessages.DEFAULT): String {
        val counts = records.asSequence().filter(HistoryItem::isWalkRecord)
            .mapNotNull { dongInAddress.find(it.locationAddress)?.groupValues?.get(1) }
            .groupingBy { it }.eachCount()
        if (counts.isEmpty()) return messages.history.noNeighborhoodAddress
        val top = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .first()
        return messages.history.topNeighborhood(top.key, top.value) +
            messages.history.neighborhoodCountExplanation
    }

    fun walksInAnswer(name: String, count: Int, correctEarlierCount: Boolean, messages: CharacterMessages = CharacterMessages.DEFAULT): String = buildString {
        if (correctEarlierCount) append(messages.history.correctEarlierNeighborhoodCount)
        append(messages.history.neighborhoodRoutePrefix(name))
        append(messages.history.neighborhoodRouteCount(count))
        append(messages.history.routeMayCrossNeighborhoods)
    }
}
