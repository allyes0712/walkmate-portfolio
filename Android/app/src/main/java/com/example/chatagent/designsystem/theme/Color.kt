package com.example.chatagent.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// Base
val AppBackground = Color.White
val Surface = Color(0xFFFFFFFF)
val CardSurface = Color.White
val SurfaceVariant = Color(0xFFF3F3F3)
val SurfaceStrong = Color(0xFFE7E7E7)

// Neutral surfaces keep white UI panels free of Material's default purple tint.
val SurfaceLow = Color(0xFFFAFAFA)
val SurfaceHigh = Color(0xFFEDEDED)
val SurfaceDim = Color(0xFFDADADA)
val DarkBackground = Color(0xFF191919)
val DarkSurfaceLowest = Color(0xFF111111)
val DarkSurfaceLow = Color(0xFF1E1E1E)
val DarkSurface = Color(0xFF232323)
val DarkSurfaceHigh = Color(0xFF292929)
val DarkSurfaceHighest = Color(0xFF333333)
val DarkSurfaceBright = Color(0xFF3A3A3A)
val DarkTextSecondary = Color(0xFFC6C6C6)
val DarkOutline = Color(0xFF929292)
val DarkOutlineVariant = Color(0xFF474747)

// Border
val Border = Color(0xFFD8DDD7)
val BorderStrong = Color(0xFFC2C9C1)

// Text
val TextPrimary = Color(0xFF202420)
val TextSecondary = Color(0xFF687068)
val TextTertiary = Color(0xFF929A92)

// Muted pastel accents and their readable dark tones.
val BrandCoral = Color(0xFFEFA6A6)
val BrandYellow = Color(0xFFF0CF83)
val BrandBlue = Color(0xFF9CCBE5)
val BrandGreen = Color(0xFFACD0A3)
val BrandGray = Color(0xFFBEC3C0)
val CoralStrong = Color(0xFFB85560)
val YellowStrong = Color(0xFF8F691A)
val BlueStrong = Color(0xFF326F9C)
val GreenStrong = Color(0xFF4F7E4D)
val GrayStrong = Color(0xFF616866)
val CoralContainer = Color(0xFFFFF1F2)
val YellowContainer = Color(0xFFFFF8E8)
val BlueContainer = Color(0xFFEFF7FC)
val GreenContainer = Color(0xFFF0F8EF)
val GrayContainer = Color(0xFFF3F5F3)

val Primary = BrandCoral
val PrimaryStrong = CoralStrong
val PrimaryContainer = CoralContainer
val OnPrimary = TextPrimary
val PrimarySoft = Color(0xFFF5C7C7)
val OnPrimarySoft = TextPrimary

val Secondary = BrandBlue
val SecondaryStrong = BlueStrong
val SecondaryContainer = BlueContainer
val SecondarySoft = Color(0xFFC5E1F0)
val OnSecondary = Color(0xFF071F29)

// Semantic
val Success = BrandGreen
val SuccessStrong = GreenStrong
val SuccessSoft = Color(0xFFB7DCA7)
val SuccessContainer = GreenContainer

val Warning = BrandYellow
val WarningStrong = YellowStrong
val WarningContainer = YellowContainer

val Error = BrandCoral
val ErrorStrong = PrimaryStrong
val ErrorContainer = PrimaryContainer

// Map
val MapBackground = Color(0xFFF4F5F3)
val MapBackgroundArgb: Int = 0xFFF4F5F3.toInt()
val MapRoad = Color(0xFFFFFFFF)
val MapRoadCasing = Color(0xFFD6DAD5)
val MapBuilding = Color(0xFFE7EAE7)
val MapBuildingBorder = Color(0xFFD5D9D5)
val MapPark = Color(0xFFDDE6DD)

// History
val HistoryPoint = Primary
val HistoryPointStrong = PrimaryStrong
val HistoryPointInactive = Color(0xFFAEB7AE)

// Location
val CurrentLocation = BrandBlue

// Overlay
val Scrim = Color(0x66000000)

// Semantic bridges mapping to the unified color tokens
object StatusColors {
    val Success: Color @Composable get() = MaterialTheme.colorScheme.tertiary
    val SuccessDark: Color @Composable get() = MaterialTheme.colorScheme.onTertiaryContainer
    val SuccessContainer: Color @Composable get() = MaterialTheme.colorScheme.tertiaryContainer
    val SuccessBorder: Color @Composable get() = MaterialTheme.colorScheme.outline
    val ProgressTrack: Color @Composable get() = MaterialTheme.colorScheme.primaryContainer

    val Warning = com.example.chatagent.designsystem.theme.Warning
    val WarningDark = WarningStrong
    val WarningAmber = com.example.chatagent.designsystem.theme.Warning
    val WarningContainer = com.example.chatagent.designsystem.theme.WarningContainer
    val WarningBorder = Border

    val Error = com.example.chatagent.designsystem.theme.Error
    val ErrorLight = com.example.chatagent.designsystem.theme.Error
    val ErrorContainer = com.example.chatagent.designsystem.theme.ErrorContainer
}

object MapVisualColors {
    val WaterArgb: Int = 0xFFBEDEEF.toInt()
    val RoadSurface = MapRoad
    val RoadCasing = MapRoadCasing
    val RoadShadow = Scrim
    val BackgroundPaper = MapBackground
    val BackgroundPaperArgb: Int = MapBackgroundArgb
    val VectorBackground = MapBackground
    val BuildingCoolGray = MapBuilding
    val BuildingParkGreen = MapPark
    val BuildingModernGray = MapBuilding
    val BuildingNeutralGray = MapBuilding
    val BuildingDefault = MapBuilding
    val BuildingBorder = MapBuildingBorder
    val VectorRoadCasing = MapRoadCasing
}

object UiCommonColors {
    val TimelineTrack = Border
    val MarkerDarkText = TextPrimary
    val ScrimOverlay = Scrim
    val DefaultHistoryPoint = HistoryPoint
}

/** Resolve footprints at 120% of the saved saturation setting. */
fun mapFootprintColor(primary: Color): Color = mapFootprintColor(primary, AppAccentTheme.selected.value)

internal fun mapFootprintColor(primary: Color, selection: AppAccentSelection): Color {
    if (selection.color == AppAccentColor.MONOCHROME) return primary.withHslSaturationMultiplier(1.2f)
    val current = accentPalette(selection)
    val requestedSaturation = selection.saturation * 1.2f
    val boosted = accentPalette(selection.copy(saturation = requestedSaturation.coerceAtMost(1.35f)))
    val overflow = (requestedSaturation / 1.35f).coerceAtLeast(1f)
    val boostedPrimary = boosted.primary.withHslSaturationMultiplier(overflow)
    return when (primary.toArgb()) {
        current.primary.toArgb() -> boostedPrimary
        current.soft.toArgb() -> lerp(boostedPrimary, Color.White, 0.38f)
        else -> primary.withHslSaturationMultiplier(1.2f)
    }
}

private fun Color.withHslSaturationMultiplier(multiplier: Float): Color {
    val maximum = max(red, max(green, blue))
    val minimum = min(red, min(green, blue))
    val delta = maximum - minimum
    if (delta < 0.0001f) return this
    val lightness = (maximum + minimum) / 2f
    val saturation = delta / (1f - abs(2f * lightness - 1f))
    val hue = when (maximum) {
        red -> ((green - blue) / delta) % 6f
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    }.let { if (it < 0f) it + 6f else it }
    val chroma = (1f - abs(2f * lightness - 1f)) * (saturation * multiplier).coerceAtMost(1f)
    val x = chroma * (1f - abs(hue % 2f - 1f))
    val (redPart, greenPart, bluePart) = when (hue.toInt()) {
        0 -> Triple(chroma, x, 0f)
        1 -> Triple(x, chroma, 0f)
        2 -> Triple(0f, chroma, x)
        3 -> Triple(0f, x, chroma)
        4 -> Triple(x, 0f, chroma)
        else -> Triple(chroma, 0f, x)
    }
    val offset = lightness - chroma / 2f
    return Color(redPart + offset, greenPart + offset, bluePart + offset, alpha)
}
