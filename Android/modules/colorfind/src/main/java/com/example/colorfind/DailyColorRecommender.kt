package com.example.colorfind

import android.content.Context
import java.time.LocalDate
import kotlin.random.Random

data class SavedColorRecommendation(val date: String, val hex: String)

/** Host apps can substitute a database or other persistence implementation. */
interface ColorRecommendationStore {
    fun read(): SavedColorRecommendation?
    fun write(recommendation: SavedColorRecommendation)
}

/** Small default store for Android apps; use a unique name for each feature instance. */
class SharedPreferencesColorRecommendationStore(
    context: Context,
    preferencesName: String = "daily_color_find"
) : ColorRecommendationStore {
    private val preferences = context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override fun read(): SavedColorRecommendation? {
        val date = preferences.getString("date", null) ?: return null
        val hex = preferences.getString("hex", null) ?: return null
        return SavedColorRecommendation(date, hex)
    }

    override fun write(recommendation: SavedColorRecommendation) {
        preferences.edit().putString("date", recommendation.date)
            .putString("hex", recommendation.hex).apply()
    }
}

/** Chooses one palette color at random and keeps it fixed for the given local day. */
class DailyColorRecommender(
    palette: List<ColorFindColor>,
    private val store: ColorRecommendationStore,
    minimumPaletteSaturation: Float = 0.16f,
    private val chooseIndex: (Int) -> Int = { Random.nextInt(it) }
) {
    private val colors = palette.filter { it.saturation() >= minimumPaletteSaturation }

    init {
        require(minimumPaletteSaturation in 0f..1f)
        require(colors.isNotEmpty()) { "The recommendation palette needs a saturated color" }
        require(colors.map { it.hex.lowercase() }.distinct().size == colors.size) {
            "Palette hex colors must be unique"
        }
    }

    fun current(date: LocalDate = LocalDate.now()): ColorFindColor? {
        val saved = store.read() ?: return null
        if (saved.date != date.toString()) return null
        return colors.firstOrNull { it.hex.equals(saved.hex, ignoreCase = true) }
    }

    fun recommend(date: LocalDate = LocalDate.now()): ColorFindColor {
        current(date)?.let { return it }
        val index = chooseIndex(colors.size)
        require(index in colors.indices) { "Chooser returned an invalid palette index: $index" }
        return colors[index].also { store.write(SavedColorRecommendation(date.toString(), it.hex)) }
    }
}

private fun ColorFindColor.saturation(): Float {
    val channels = (1..5 step 2).map { hex.substring(it, it + 2).toInt(16) }
    val highest = channels.max()
    val lowest = channels.min()
    return if (highest == 0) 0f else (highest - lowest).toFloat() / highest
}
