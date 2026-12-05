package com.example.chatagent.feature.chat

import com.example.chatagent.feature.chat.recommendation.MusicObservation
import com.example.chatagent.feature.chat.recommendation.RecommendationContext
import com.example.chatagent.feature.chat.recommendation.WalkRecommendationFormatter
import com.example.chatagent.feature.chat.recommendation.WalkRecommendationPlanner
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.feature.memory.domain.ConversationFieldRecordSnapshot
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.*
import org.junit.Test

class WalkRecommendationTest {
    private val now = 1_790_000_000_000L
    private fun walk(id: String, latitude: Double = 37.5, temperature: Float = 22f) = HistoryItem(
        id = id, timestamp = now - 86_400_000, isWalkRecord = true,
        locationAddress = "테스트 산책길", temperature = temperature, weather = "맑음",
        routePoints = List(80) { LatLng(latitude + it * 0.0001, 127.0) },
        walkDistanceMeters = 900f, walkDurationSeconds = 900
    )

    private fun feedback(id: String, field: String, historyId: String, expression: String,
                         sentiment: String) = ConversationFieldRecordSnapshot(
        id, field, "message-$id", now - 1, historyId, null, null,
        expression, expression, expression, field, sentiment, now - 1
    )

    @Test fun onlyRecordedWalkRoutesCanBeRecommended() {
        val invalid = listOf(walk("photo").copy(isWalkRecord = false),
            walk("empty").copy(routePoints = emptyList()), walk("future").copy(timestamp = now + 1))
        assertNull(WalkRecommendationPlanner.recommend(invalid, emptyList(), RecommendationContext(now)))
    }

    @Test fun overlappingRoutesIncludeReverseDirectionButNotSameAddressFarAway() {
        val a = walk("a")
        val b = walk("b").copy(routePoints = a.routePoints.reversed())
        assertTrue(WalkRecommendationPlanner.sameRoute(a, b))
        assertFalse(WalkRecommendationPlanner.sameRoute(a, walk("far", 38.0)))
        val r = WalkRecommendationPlanner.recommend(listOf(a, b, walk("far", 38.0)), emptyList(), RecommendationContext(now))!!
        assertEquals(setOf("a", "b"), r.relatedHistoryIds.toSet())
    }

    @Test fun routeComparisonIncludesTheEndOfLongRoutes() {
        val a = walk("a")
        val b = a.copy(id = "b", routePoints = a.routePoints.mapIndexed { i, p ->
            if (i < 40) p else LatLng(38.0 + i * 0.0001, 127.0)
        })
        assertFalse(WalkRecommendationPlanner.sameRoute(a, b))
    }

    @Test fun nearbyRouteWinsOverFrequentDistantRoute() {
        val records = (1..10).map { walk("far$it", 38.0) } + walk("near")
        val r = WalkRecommendationPlanner.recommend(records, emptyList(), RecommendationContext(now, 37.5, 127.0))!!
        assertEquals("near", r.history.id)
    }

    @Test fun currentWeatherSelectsMatchingHistoricalRoute() {
        val r = WalkRecommendationPlanner.recommend(listOf(walk("hot", 37.6, 30f), walk("cool", 37.5, 18f)),
            emptyList(), RecommendationContext(now, weather = "맑음", temperature = 19f))!!
        assertEquals("cool", r.history.id)
    }

    @Test fun linkedRouteFeedbackChangesCandidateRanking() {
        val result = WalkRecommendationPlanner.recommend(
            listOf(walk("a"), walk("b", 37.7)), emptyList(), RecommendationContext(now),
            fieldRecords = listOf(feedback("liked", "WALK", "b", "이 길이 좋았다", "positive"),
                feedback("disliked", "ROUTE", "a", "이 길은 별로였다", "negative"))
        )
        assertEquals("b", result?.history?.id)
    }

    @Test fun identifiedSongFeedbackChangesSongRanking() {
        val songs = WalkRecommendationPlanner.recommendSongs(
            listOf(walk("a")),
            listOf(MusicObservation("a", "first", "첫 곡", "가수", 2),
                MusicObservation("a", "odd", "Odd", "가수", 2)),
            RecommendationContext(now),
            fieldRecords = listOf(feedback("liked", "MEDIA", "a", "Odd가 좋았다", "positive"))
        )
        assertEquals("Odd", songs.first().title)
    }

    @Test fun missingCurrentWeatherDoesNotReuseHistoricalTemperature() {
        val context = RecommendationContext(now)
        val r = WalkRecommendationPlanner.recommend(listOf(walk("a", temperature = 31f)), emptyList(), context)
        val text = WalkRecommendationFormatter.format(r, context)
        assertTrue(text.contains("현재 날씨를 확인하지 못해"))
        assertFalse(text.contains("31.0°C"))
        assertTrue(text.contains("현재 위치를 확인하지 못해"))
    }

    @Test fun songsUseObservedCountsAndExcludeOrphansAndDuplicates() {
        val music = listOf(
            MusicObservation("a", "s1", "첫 곡", "가수", 5),
            MusicObservation("a", "s2", "첫 곡", "가수", 2),
            MusicObservation("deleted", "s3", "없는 곡", "가수", 99),
            MusicObservation("a", "s4", "두번째 곡", "가수", 1))
        val r = WalkRecommendationPlanner.recommend(listOf(walk("a")), music, RecommendationContext(now))!!
        assertEquals(listOf("첫 곡", "두번째 곡"), r.songs.map { it.title })
        assertEquals("이 경로 묶음에서 5회 관측", r.songs.first().reason)
    }

    @Test fun weatherMoodSimilarityBreaksSongFrequencyTie() {
        val music = listOf(
            MusicObservation("warm", "tender", "부드러운 곡", "가수", 5, mapOf("Tender music" to 0.1)),
            MusicObservation("cold", "exciting", "신나는 곡", "가수", 5, mapOf("Exciting music" to 0.1)))
        val r = WalkRecommendationPlanner.recommend(listOf(walk("warm", temperature = 25f), walk("cold", temperature = 5f)),
            music, RecommendationContext(now, weather = "맑음", temperature = 26f))!!
        assertEquals("부드러운 곡", r.songs.first().title)
    }
}
