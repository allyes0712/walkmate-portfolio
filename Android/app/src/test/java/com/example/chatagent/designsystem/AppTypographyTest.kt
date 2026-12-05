package com.example.chatagent.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnitType
import com.example.chatagent.designsystem.theme.appTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTypographyTest {
    @Test fun everyRoleUsesSharedFontAndScalableTextUnits() {
        val family = FontFamily.Monospace
        styles(appTypography(family)).forEach { style ->
            assertEquals(family, style.fontFamily)
            assertEquals(TextUnitType.Sp, style.fontSize.type)
            assertEquals(TextUnitType.Sp, style.lineHeight.type)
            assertTrue(style.fontSize.value > 0f)
            assertTrue(style.lineHeight.value >= style.fontSize.value)
        }
    }

    @Test fun changingFamilyPreservesTextMetrics() {
        val original = styles(appTypography(FontFamily.Default))
        val changed = styles(appTypography(FontFamily.Serif))
        original.zip(changed).forEach { (before, after) ->
            assertEquals(before.copy(fontFamily = FontFamily.Serif), after)
        }
    }

    private fun styles(typography: Typography) = with(typography) {
        listOf(displayLarge, displayMedium, displaySmall,
            headlineLarge, headlineMedium, headlineSmall,
            titleLarge, titleMedium, titleSmall,
            bodyLarge, bodyMedium, bodySmall,
            labelLarge, labelMedium, labelSmall)
    }
}
