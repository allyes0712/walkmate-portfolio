package com.example.chatagent.designsystem.theme

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

enum class AppAccentColor(
    val storageId: String,
    val label: String,
    val seed: Color,
    val strong: Color,
    val container: Color,
    val vivid: Color,
    val vividStrong: Color,
    val vividContainer: Color
) {
    CORAL("coral", "코랄", BrandCoral, CoralStrong, CoralContainer, Color(0xFFE85A5A), Color(0xFF8E3030), Color(0xFFFFEAEA)),
    YELLOW("yellow", "옐로", BrandYellow, YellowStrong, YellowContainer, Color(0xFFE5AA12), Color(0xFF705000), Color(0xFFFFF4D6)),
    BLUE("blue", "블루", BrandBlue, BlueStrong, BlueContainer, Color(0xFF239DCA), Color(0xFF14516A), Color(0xFFE5F5FC)),
    // The vivid end is slightly lighter than the old green so dark button text stays readable.
    GREEN("green", "그린", BrandGreen, GreenStrong, GreenContainer, Color(0xFF659A54), Color(0xFF274A1B), Color(0xFFEBF5E5)),
    MONOCHROME("monochrome", "회색", BrandGray, GrayStrong, GrayContainer, BrandGray, GrayStrong, GrayContainer);

    companion object {
        fun fromStorageId(id: String?): AppAccentColor = when (id) {
            "sage", "teal" -> GREEN
            "rose", "violet" -> CORAL
            "amber" -> YELLOW
            else -> entries.firstOrNull { it.storageId == id } ?: MONOCHROME
        }
    }
}

data class AppAccentSelection(
    val color: AppAccentColor = AppAccentColor.MONOCHROME,
    val saturation: Float = 1f
)

data class AppAccentPalette(
    val primary: Color,
    val strong: Color,
    val container: Color,
    val soft: Color,
    val onSoft: Color,
    val onPrimary: Color,
    val onStrong: Color
)

object AppAccentTheme {
    private const val PreferencesName = "appearance"
    private const val ColorKey = "accent_color"
    private const val SaturationKey = "accent_saturation"
    private val selection = MutableStateFlow(AppAccentSelection())
    val selected = selection.asStateFlow()
    private var initialized = false

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        val preferences = context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
        selection.value = AppAccentSelection(
            color = AppAccentColor.fromStorageId(preferences.getString(ColorKey, null)),
            saturation = preferences.getFloat(SaturationKey, 1f).coerceIn(0.45f, 1.35f)
        )
        initialized = true
    }

    @Synchronized
    fun selectColor(context: Context, color: AppAccentColor) {
        initialize(context)
        context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit().putString(ColorKey, color.storageId).apply()
        selection.value = selection.value.copy(color = color)
    }

    @Synchronized
    fun selectSaturation(context: Context, saturation: Float) {
        initialize(context)
        val resolved = saturation.coerceIn(0.45f, 1.35f)
        context.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit().putFloat(SaturationKey, resolved).apply()
        selection.value = selection.value.copy(saturation = resolved)
    }
}

internal fun accentPalette(selection: AppAccentSelection): AppAccentPalette {
    val accent = selection.color
    val low = ((1f - selection.saturation) / 0.55f).coerceIn(0f, 1f)
    val high = ((selection.saturation - 1f) / 0.35f).coerceIn(0f, 1f)
    val primary = if (accent == AppAccentColor.MONOCHROME) accent.seed
        else lerp(lerp(accent.seed, Color.White, 0.42f * low), accent.vivid, high)
    val strong = if (accent == AppAccentColor.MONOCHROME) accent.strong
        else lerp(lerp(accent.strong, GrayStrong, 0.2f * low), accent.vividStrong, high)
    val container = if (accent == AppAccentColor.MONOCHROME) accent.container
        else lerp(lerp(accent.container, Color.White, 0.45f * low), accent.vividContainer, high)
    val soft = lerp(primary, Color.White, 0.38f)
    return AppAccentPalette(
        primary = primary,
        strong = strong,
        container = container,
        soft = soft,
        onSoft = TextPrimary,
        onPrimary = TextPrimary,
        onStrong = bestContentColor(strong, TextPrimary)
    )
}

private fun bestContentColor(background: Color, darkContent: Color): Color {
    val whiteContrast = contrastRatio(Color.White, background)
    val darkContrast = contrastRatio(darkContent, background)
    return if (whiteContrast >= darkContrast) Color.White else darkContent
}

private fun contrastRatio(first: Color, second: Color): Float {
    val lighter = max(first.luminance(), second.luminance())
    val darker = min(first.luminance(), second.luminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}
