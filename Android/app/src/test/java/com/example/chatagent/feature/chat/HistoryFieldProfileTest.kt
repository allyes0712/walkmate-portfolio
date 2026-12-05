package com.example.chatagent.feature.chat

import com.example.chatagent.capability.music.CapturedMedia
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.profile.HistoryFieldProfile
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.RecommendationDomain
import com.example.chatagent.feature.chat.recommendation.RecommendationProfileSelector
import com.example.chatagent.feature.chat.recommendation.RecommendationResponseData
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryFieldProfileTest {
    private fun fact(id: String, field: String, historyId: String?, sentiment: String?,
                     expression: String = "기록한 사실", at: Long = 10L) = ConversationFieldRecordSnapshot(
        id, field, "message-$id", at, historyId, null, null, expression,
        expression, expression, field, sentiment, at, hasHistoryData = historyId != null
    )

    @Test fun profileAlwaysHasFieldBucketsAndKeepsObservedProvenance() {
        val weather = fact("weather", "WEATHER", "walk-1", "positive", "19도에 시원했다")
        val profile = RecommendationProfileSelector.select(setOf(RecommendationDomain.OUTFIT), emptyList(), 20L,
            listOf(weather, weather, fact("future", "MEDIA", "walk-2", "positive", at = 30L)))
        assertEquals(HistoryFieldProfile.fields, profile.historyFields.keys.toList())
        assertEquals(listOf(weather), profile.historyFields.getValue("WEATHER"))
        assertEquals(emptyList<ConversationFieldRecordSnapshot>(), profile.historyFields.getValue("MEDIA"))

        val json = JSONObject(RecommendationResponseData.build("옷 추천", setOf(RecommendationDomain.OUTFIT),
            RecommendationContext(20L), null, emptyList(), emptyList(), profile, emptyList(), emptyList(), "NEW",
            listOf(HistoryItem(id = "walk-1", weather = "맑음", temperature = 19.4f, humidity = 52f))))
        val factJson = json.getJSONObject("profile").getJSONObject("history_fields")
            .getJSONArray("WEATHER").getJSONObject(0)
        assertEquals("19도에 시원했다", factJson.getString("expression"))
        assertEquals(true, factJson.getBoolean("has_history_data"))
        assertEquals("맑음", factJson.getJSONObject("linked_target").getString("condition"))
        assertEquals(19.4, factJson.getJSONObject("linked_target").getDouble("temperature_c"), 0.001)
    }

    @Test fun mediaProfileUsesNamedSongInsteadOfWholeHistoryPlaylist() {
        val fact = fact("odd", "MEDIA", "walk-1", "positive", "Odd를 들으니 좋았다")
        val profile = RecommendationProfileSelector.select(setOf(RecommendationDomain.MUSIC), emptyList(), 20L,
            listOf(fact))
        val json = JSONObject(RecommendationResponseData.build("노래 추천", setOf(RecommendationDomain.MUSIC),
            RecommendationContext(20L), null, emptyList(), emptyList(), profile, emptyList(), emptyList(), "NEW",
            listOf(HistoryItem(id = "walk-1", playlist = listOf(
                CapturedMedia(title = "Odd", artist = "가수 A"),
                CapturedMedia(title = "Other", artist = "가수 B")
            )))))
        val target = json.getJSONObject("profile").getJSONObject("history_fields")
            .getJSONArray("MEDIA").getJSONObject(0).getJSONObject("linked_target")
        assertEquals("Odd", target.getString("title"))
        assertEquals("가수 A", target.getString("artist"))
        assertEquals(false, json.toString().contains("Other"))
    }

    @Test fun rankingUsesOnlyIdentifiedCandidateFeedbackOnce() {
        val records = listOf(
            fact("good", "WALK", "walk-1", "positive"),
            fact("good", "ROUTE", "walk-1", "positive"),
            fact("bad", "ROUTE", "walk-2", "negative"),
            fact("unlinked", "ROUTE", null, "negative"),
            fact("future", "ROUTE", "walk-1", "negative", at = 30L)
        )
        assertEquals(1.0, HistoryFieldProfile.routeScore(records, setOf("walk-1"), 20L), 0.0)
        assertEquals(-1.0, HistoryFieldProfile.routeScore(records, setOf("walk-2"), 20L), 0.0)
        assertEquals(0.0, HistoryFieldProfile.routeScore(records, setOf("walk-3"), 20L), 0.0)
    }

    @Test fun songFeedbackRequiresTitleAndLinkedHistory() {
        val records = listOf(
            fact("odd", "MEDIA", "walk-1", "positive", "Odd 듣기 좋았다"),
            fact("other", "MEDIA", "walk-1", "negative", "다른 곡은 별로였다"),
            fact("unlinked", "MEDIA", null, "negative", "Odd 별로였다")
        )
        assertEquals(1.0, HistoryFieldProfile.songScore(records, "Odd", setOf("walk-1"), 20L), 0.0)
        assertEquals(0.0, HistoryFieldProfile.songScore(records, "Odd", setOf("walk-2"), 20L), 0.0)
    }
}
