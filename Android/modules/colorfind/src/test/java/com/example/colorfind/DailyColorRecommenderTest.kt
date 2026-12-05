package com.example.colorfind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class DailyColorRecommenderTest {
    private class MemoryStore : ColorRecommendationStore {
        var saved: SavedColorRecommendation? = null
        override fun read() = saved
        override fun write(recommendation: SavedColorRecommendation) { saved = recommendation }
    }

    @Test fun recommendationIsStableForOneDayAndChangesOnNextDay() {
        val store = MemoryStore()
        val colors = listOf(ColorFindColor("red", "#ff0000"), ColorFindColor("blue", "#0000ff"))
        var index = 0
        val recommender = DailyColorRecommender(colors, store) { _ -> index++ % colors.size }
        val day = LocalDate.of(2026, 9, 15)
        assertNull(recommender.current(day))
        assertEquals(colors[0], recommender.recommend(day))
        assertEquals(colors[0], recommender.recommend(day))
        assertNull(recommender.current(day.plusDays(1)))
        assertEquals(colors[1], recommender.recommend(day.plusDays(1)))
    }

    @Test fun unsaturatedPaletteColorsAreNeverRecommended() {
        val gray = ColorFindColor("gray", "#999999")
        val red = ColorFindColor("red", "#ff0000")
        val recommender = DailyColorRecommender(listOf(gray, red), MemoryStore()) { 0 }
        assertEquals(red, recommender.recommend(LocalDate.of(2026, 9, 15)))
        assertThrows(IllegalArgumentException::class.java) {
            DailyColorRecommender(listOf(gray), MemoryStore())
        }
    }
}
