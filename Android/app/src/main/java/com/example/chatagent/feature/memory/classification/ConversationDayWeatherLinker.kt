package com.example.chatagent.feature.memory.classification

import com.example.chatagent.feature.history.domain.HistoryItem
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** Resolves a same-day weather snapshot when the claim has no explicit History link. */
internal object ConversationDayWeatherLinker {
    private const val MAX_OBSERVATION_AGE_MS = 6 * 60 * 60 * 1_000L

    fun resolve(
        messageAt: Long,
        histories: List<HistoryItem>,
        zone: ZoneId = ZoneId.systemDefault(),
        linkedHistoryId: String? = null
    ): HistoryItem? {
        if (linkedHistoryId != null) return histories.firstOrNull { it.id == linkedHistoryId }
            ?.takeIf(::hasWeather)
        val day = Instant.ofEpochMilli(messageAt).atZone(zone).toLocalDate()
        val candidates = histories.filter { history ->
            history.timestamp <= messageAt &&
                messageAt - history.timestamp <= MAX_OBSERVATION_AGE_MS &&
                Instant.ofEpochMilli(history.timestamp).atZone(zone).toLocalDate() == day &&
                hasWeather(history)
        }.sortedWith(compareBy<HistoryItem> { abs(messageAt - it.timestamp) }.thenBy { it.id })
        return candidates.firstOrNull()?.takeUnless { candidates.size > 1 &&
            candidates[0].timestamp == candidates[1].timestamp &&
            candidates[0].weatherSummary != candidates[1].weatherSummary
        }
    }

    private fun hasWeather(history: HistoryItem): Boolean =
        history.weather?.isNotBlank() == true || history.temperature?.isFinite() == true ||
            history.humidity?.isFinite() == true
}
