package com.example.chatagent.feature.walking.domain

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.example.colorfind.ColorFindColor
import com.example.colorfind.DailyColorRecommender
import com.example.colorfind.SharedPreferencesColorRecommendationStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DailyFindColor(val name: String, val hex: String) {
    val composeColor: Color get() = Color(android.graphics.Color.parseColor(hex))
}

/** A recommendation stays fixed for the local calendar day, including across app restarts. */
object DailyColorFind {
    private val palette = listOf(
        DailyFindColor("산호색", "#F05A69"),
        DailyFindColor("주황색", "#F08032"),
        DailyFindColor("노란색", "#E5B51D"),
        DailyFindColor("연두색", "#84B92D"),
        DailyFindColor("초록색", "#21A77A"),
        DailyFindColor("청록색", "#14A9B5"),
        DailyFindColor("파란색", "#397FE7"),
        DailyFindColor("보라색", "#8956CF"),
        DailyFindColor("분홍색", "#E95BA9")
    )
    private val current = MutableStateFlow<DailyFindColor?>(null)
    val color = current.asStateFlow()

    fun nameForHex(hex: String): String? = palette.firstOrNull { it.hex == hex }?.name

    private fun recommender(context: Context) = DailyColorRecommender(
        palette.map { ColorFindColor(it.name, it.hex) },
        SharedPreferencesColorRecommendationStore(context, "daily_color_find")
    )

    /** Returns today's saved color, choosing and saving one on first use each day. */
    fun refresh(context: Context): DailyFindColor {
        val selectedHex = recommender(context).recommend().hex
        val chosen = palette.first { it.hex.equals(selectedHex, ignoreCase = true) }
        current.value = chosen
        return chosen
    }

    fun recommend(context: Context): DailyFindColor = refresh(context)
}
