package com.example.chatagent.feature.chat

import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.example.chatagent.feature.memory.data.db.ProfileEntryEntity
import com.example.chatagent.feature.chat.recommendation.RecommendationProfile
import com.example.chatagent.feature.chat.recommendation.RecommendationService
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.RecommendationDomain
import com.example.chatagent.feature.chat.recommendation.WeatherPerceptionSelector
import com.example.chatagent.feature.history.domain.HistoryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherPerceptionSelectorTest {
    private fun record(id: String, expression: String, historyId: String? = null) =
        ConversationFieldRecordSnapshot(id, "WEATHER", "message-$id", 100L, historyId,
            null, null, expression, "", expression, "날씨", "negative", 110L)

    @Test fun connectsColdFeelingToStatedOrLinkedTemperature() {
        val context = RecommendationContext(200L, temperature = 12f)
        val histories = listOf(HistoryItem(id = "walk", timestamp = 50L, temperature = 10.7f))
        val observations = WeatherPerceptionSelector.select(listOf(
            record("stated", "10.7도인데 추웠다"),
            record("linked", "그날 춥다고 느꼈다", "walk")
        ), histories, context, setOf(RecommendationDomain.OUTFIT))
        assertEquals(2, observations.size)
        assertEquals(10.7f, observations[0].temperatureC)
        assertTrue(observations.any { it.temperatureSource == "user_statement" })
        assertTrue(observations.any { it.temperatureSource == "linked_history" })
    }

    @Test fun ignoresUnrelatedMusicAndTemperaturesFarFromCurrent() {
        val records = listOf(record("cold", "10.7도인데 추웠다"))
        assertTrue(WeatherPerceptionSelector.select(records, emptyList(),
            RecommendationContext(200L, temperature = 25f), setOf(RecommendationDomain.OUTFIT)).isEmpty())
        assertTrue(WeatherPerceptionSelector.select(records, emptyList(),
            RecommendationContext(200L, temperature = 11f), setOf(RecommendationDomain.MUSIC)).isEmpty())
    }

    @Test fun retainsOlderWeatherFieldEvidence() {
        val legacy = record("legacy", "당시 날씨에 대한 평가").copy(fieldValue = "6도, 추위")
        val found = WeatherPerceptionSelector.select(listOf(legacy), emptyList(),
            RecommendationContext(200L, temperature = 7f), setOf(RecommendationDomain.OUTFIT))
        assertEquals("cold", found.single().feeling)
    }

    @Test fun recommendsRelativeToTheOutfitAndReusesAComfortableAlternative() {
        val domains = setOf(RecommendationDomain.OUTFIT)
        val context = RecommendationContext(200L, temperature = 6.7f)
        // 실제 저장 형태를 사용해 별도의 '추위' 키워드 없이 두 착용 경험을 검증한다.
        val records = listOf(
            record("cold", "흐리고 6도인 날 얇은 맨투맨 한 장만 입고 걸었는데 추웠다."),
            record("comfortable", "5도일 때 패딩을 입고 산책하는 것이 좋았다.")
                .copy(sourceEvidence = "지난번 5도일 때 패딩을 입고 산책했는데 딱 좋았어."),
            record("negative", "6도에 외투를 입고 걸었는데 춥지 않았다."),
            record("other", "6도에 산책 시간이 딱 좋았다."),
            record("warm", "26도에 반팔을 입으니 딱 좋았다.")
        )
        val experiences = WeatherPerceptionSelector.select(records, emptyList(), context, domains)
        assertEquals(listOf("cold", "comfortable"), experiences.map { it.feeling })
        // 기온 필터뿐 아니라 기존의 프로필 꼬리말이 다시 나타나는 회귀도 검증한다.
        val warmPreference = ProfileEntryEntity("warm", "weather", "날씨", "", "", "preference",
            "옷차림", "맑고 26도인 날 반팔이 편하다", "active", "[]", 100L, 100L)
        val advice = RecommendationService.build(domains, emptyList(), emptyList(), context,
            profile = RecommendationProfile(preferences = listOf(warmPreference)), outfitExperiences = experiences).text
        assertTrue(!WeatherPerceptionSelector.matchesOutfitTemperature("맑고 26도인 날 반팔이 편하다", context.temperature))
        assertTrue(WeatherPerceptionSelector.matchesOutfitTemperature("5도에 패딩이 편했다", context.temperature))
        assertTrue("26도" !in advice && "반팔" !in advice)
        for (term in listOf("6도", "5도", "맨투맨보다 따뜻하게 패딩을 입고")) {
            assertTrue(advice.contains(term))
        }
    }
}
