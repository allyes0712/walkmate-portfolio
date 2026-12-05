package com.example.chatagent.feature.chat.recommendation

import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.profile.HistoryFieldProfile
import com.example.chatagent.feature.memory.profile.ProfilePostProcessor
import java.util.Locale

data class RecommendationProfile(
    val current: List<ProfileEntryEntity> = emptyList(),
    val preferences: List<ProfileEntryEntity> = emptyList(),
    val historyFields: Map<String, List<ConversationFieldRecordSnapshot>> = HistoryFieldProfile.group(emptyList(), Long.MAX_VALUE)
)

/** Keep every active current fact; scope preferences to the requested recommendation domains. */
object RecommendationProfileSelector {
    private val routeTopics = setOf("route", "activity", "location", "walk", "산책", "걷기", "경로", "장소", "활동")
    private val musicTopics = setOf("media", "music", "song", "음악", "노래", "가수", "아티스트")
    private val outfitTopics = setOf("outfit", "clothing", "fashion", "weather", "옷", "의상", "패션", "날씨", "기온")

    fun select(domains: Set<RecommendationDomain>, entries: List<ProfileEntryEntity>, now: Long,
               fieldRecords: List<ConversationFieldRecordSnapshot> = emptyList()): RecommendationProfile {
        val active = ProfilePostProcessor.activeEntries(entries, now)
        val current = active.asSequence().filter { it.type == "current" }
            .sortedByDescending { it.latestSourceMessageAt ?: Long.MIN_VALUE }
            .distinctBy { normalize(it.statement) }.toList()
        val related = buildSet {
            if (RecommendationDomain.ROUTE in domains) addAll(routeTopics)
            if (RecommendationDomain.MUSIC in domains) addAll(musicTopics)
            if (RecommendationDomain.OUTFIT in domains) addAll(outfitTopics)
        }
        val preferences = active.asSequence().filter { it.type == "preference" }
            .filter { entry ->
                val labels = listOf(entry.l1Key, entry.l1Label, entry.l2Key, entry.l2Label)
                labels.any { normalize(it) in related } ||
                    (RecommendationDomain.OUTFIT in domains && listOf(entry.l2Key, entry.l2Label, entry.statement)
                        .any { value -> listOf("추위를많이타", "더위를많이타", "추위", "더위", "체감온도")
                            .any { cue -> normalize(value).contains(cue) } })
            }
            .sortedByDescending { it.latestSourceMessageAt ?: Long.MIN_VALUE }
            .distinctBy { normalize(it.statement) }.toList()
        return RecommendationProfile(current, preferences,
            HistoryFieldProfile.group(fieldRecords.filter { it.hasHistoryData }, now))
    }

    private fun normalize(value: String) = value.lowercase(Locale.KOREA).replace(Regex("[\\s_]+"), "")
}
