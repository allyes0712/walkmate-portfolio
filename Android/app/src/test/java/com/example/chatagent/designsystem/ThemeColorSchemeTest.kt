package com.example.chatagent.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.example.chatagent.designsystem.theme.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorSchemeTest {
    @Test fun surfaceLevelsAreNeutralAndDarkModeStaysDark() {
        for (scheme in listOf(AppLightColorScheme, AppDarkColorScheme)) {
            listOf(scheme.background, scheme.surface, scheme.surfaceVariant,
                scheme.surfaceContainerLowest, scheme.surfaceContainerLow,
                scheme.surfaceContainerHigh, scheme.surfaceContainerHighest,
                scheme.surfaceBright, scheme.surfaceDim).forEach {
                assertEquals(it.red, it.green, 0.0001f)
                assertEquals(it.green, it.blue, 0.0001f)
            }
        }
        assertTrue(AppDarkColorScheme.background.red < 0.15f)
    }

    @Test fun accentSelectionCreatesACompleteTonalPalette() {
        val green = accentPalette(AppAccentSelection(AppAccentColor.GREEN, 1f))
        val coral = accentPalette(AppAccentSelection(AppAccentColor.CORAL, 1f))

        assertNotEquals(green.primary, coral.primary)
        assertTrue(green.strong.luminance() < green.primary.luminance())
        assertTrue(green.primary.luminance() < green.soft.luminance())
        assertTrue(green.soft.luminance() < green.container.luminance())
    }

    @Test fun saturationControlChangesUiPaletteButNotMapPalette() {
        val muted = accentPalette(AppAccentSelection(AppAccentColor.BLUE, 0.45f))
        val vivid = accentPalette(AppAccentSelection(AppAccentColor.BLUE, 1.35f))

        assertTrue(chroma(vivid.primary) > chroma(muted.primary))
        assertEquals(Color(0xFFF4F5F3), MapBackground)
        assertEquals(Color(0xFFDDE6DD), MapPark)
    }

    @Test fun grayPaletteUsesRequestedNeutralColorsAndIgnoresSaturation() {
        val muted = accentPalette(AppAccentSelection(AppAccentColor.MONOCHROME, 0.45f))
        val vivid = accentPalette(AppAccentSelection(AppAccentColor.MONOCHROME, 1.35f))

        assertEquals(muted, vivid)
        assertEquals(Color(0xFFBEC3C0), muted.primary)
        assertEquals(Color(0xFF616866), muted.strong)
        assertEquals(Color(0xFFF3F5F3), muted.container)
        assertEquals(AppAccentColor.MONOCHROME, AppAccentColor.fromStorageId("monochrome"))
    }

    @Test fun saturationInterpolatesContinuouslyAroundDefaultPastel() {
        for (accent in AppAccentColor.entries.filterNot { it == AppAccentColor.MONOCHROME }) {
            val low = accentPalette(AppAccentSelection(accent, 0.45f))
            val normal = accentPalette(AppAccentSelection(accent, 1f))
            val high = accentPalette(AppAccentSelection(accent, 1.35f))
            assertTrue(low.primary.luminance() > normal.primary.luminance())
            assertTrue(normal.primary.luminance() > high.primary.luminance())
            assertTrue(chroma(low.primary) < chroma(normal.primary))
            assertTrue(chroma(normal.primary) < chroma(high.primary))
            val left = accentPalette(AppAccentSelection(accent, 0.999f)).primary
            val right = accentPalette(AppAccentSelection(accent, 1.001f)).primary
            assertTrue(kotlin.math.abs(left.red - right.red) < 0.01f)
            assertTrue(kotlin.math.abs(left.green - right.green) < 0.01f)
            assertTrue(kotlin.math.abs(left.blue - right.blue) < 0.01f)
        }
    }

    @Test fun mapFootprintsUseOneHundredTwentyPercentOfCurrentMainColorSaturation() {
        listOf(BrandCoral, BrandYellow, BrandBlue, BrandGreen, BrandGray).forEach { primary ->
            val footprint = mapFootprintColor(primary, AppAccentSelection(AppAccentColor.MONOCHROME))
            assertEquals(hslLightness(primary), hslLightness(footprint), 0.005f)
            assertEquals((hslSaturation(primary) * 1.2f).coerceAtMost(1f),
                hslSaturation(footprint), 0.01f)
            assertEquals(primary.alpha, footprint.alpha, 0.0001f)
        }
        assertEquals(Color.White, mapFootprintColor(Color.White, AppAccentSelection(AppAccentColor.MONOCHROME)))
    }

    @Test fun mapFootprintsFollowSaturationSettingAtOneHundredTwentyPercent() {
        for (accent in AppAccentColor.entries.filterNot { it == AppAccentColor.MONOCHROME }) {
            for (setting in listOf(0.45f, 0.8f, 1f, 1.1f)) {
                val selection = AppAccentSelection(accent, setting)
                val current = accentPalette(selection)
                val boosted = accentPalette(selection.copy(saturation = setting * 1.2f))
                assertEquals(boosted.primary.toArgb(), mapFootprintColor(current.primary, selection).toArgb())
                assertEquals(boosted.soft.toArgb(), mapFootprintColor(current.soft, selection).toArgb())
            }
            val maximum = AppAccentSelection(accent, 1.35f)
            val current = accentPalette(maximum)
            assertNotEquals(current.primary, mapFootprintColor(current.primary, maximum))
        }
    }

    @Test fun accentTextRemainsReadableAcrossSaturationRange() {
        AppAccentColor.entries.forEach { accent ->
            listOf(0.45f, 1f, 1.35f).forEach { saturation ->
                val palette = accentPalette(AppAccentSelection(accent, saturation))
                listOf(palette.primary to palette.onPrimary, palette.strong to palette.onStrong,
                    palette.soft to palette.onSoft, palette.container to TextPrimary).forEach { (bg, fg) ->
                    val contrast = (maxOf(bg.luminance(), fg.luminance()) + 0.05f) /
                        (minOf(bg.luminance(), fg.luminance()) + 0.05f)
                    assertTrue("${accent.label} text contrast: $contrast", contrast >= 4.5f)
                }
                val iconContrast = (palette.container.luminance() + 0.05f) /
                    (palette.strong.luminance() + 0.05f)
                assertTrue("${accent.label} icon contrast: $iconContrast", iconContrast >= 3f)
                for (dark in listOf(false, true)) {
                    val base = if (dark) AppDarkColorScheme else AppLightColorScheme
                    val scheme = base.withAccent(palette, dark)
                    assertEquals(if (dark) palette.soft else palette.primary, scheme.primary)
                    assertEquals(if (dark) palette.soft else palette.strong, scheme.secondary)
                    assertEquals(if (dark) palette.soft else palette.primary, scheme.tertiary)
                    assertEquals(scheme.primaryContainer, scheme.secondaryContainer)
                    assertEquals(scheme.primaryContainer, scheme.tertiaryContainer)
                    assertEquals(base.error, scheme.error)
                    assertEquals(base.surfaceContainer, scheme.surfaceContainer)
                }
            }
        }
    }

    @Test fun previousAccentPreferencesResolveToNewPalette() {
        assertEquals(AppAccentColor.GREEN, AppAccentColor.fromStorageId("sage"))
        assertEquals(AppAccentColor.GREEN, AppAccentColor.fromStorageId("teal"))
        assertEquals(AppAccentColor.CORAL, AppAccentColor.fromStorageId("rose"))
        assertEquals(AppAccentColor.CORAL, AppAccentColor.fromStorageId("violet"))
        assertEquals(AppAccentColor.YELLOW, AppAccentColor.fromStorageId("amber"))
        assertEquals(AppAccentColor.MONOCHROME, AppAccentColor.fromStorageId(null))
    }

    @Test fun darkSurfaceAndErrorTextHaveReadableContrast() {
        val scheme = AppDarkColorScheme
        listOf(scheme.background to scheme.onBackground, scheme.surface to scheme.onSurface,
            scheme.surfaceContainer to scheme.onSurface, scheme.surfaceVariant to scheme.onSurfaceVariant,
            scheme.error to scheme.onError, scheme.errorContainer to scheme.onErrorContainer).forEach { (bg, fg) ->
            val contrast = (maxOf(bg.luminance(), fg.luminance()) + 0.05f) /
                (minOf(bg.luminance(), fg.luminance()) + 0.05f)
            assertTrue("Dark theme contrast: $contrast", contrast >= 4.5f)
        }
        assertTrue(scheme.surfaceContainer.luminance() > scheme.background.luminance())
    }

    private fun chroma(color: Color): Float =
        maxOf(color.red, color.green, color.blue) - minOf(color.red, color.green, color.blue)

    private fun hslLightness(color: Color): Float =
        (maxOf(color.red, color.green, color.blue) + minOf(color.red, color.green, color.blue)) / 2f

    private fun hslSaturation(color: Color): Float {
        val lightness = hslLightness(color)
        return if (chroma(color) < 0.0001f) 0f
        else chroma(color) / (1f - kotlin.math.abs(2f * lightness - 1f))
    }
}
