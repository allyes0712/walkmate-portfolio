package com.example.chatagent.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Material 3 typography aligned with docs/Design.md; Android font scaling remains enabled. */
fun appTypography(fontFamily: FontFamily): Typography = Typography(
    displayLarge = textStyle(fontFamily, FontWeight.Black, 28.8f, 36f, -0.3f),
    displayMedium = textStyle(fontFamily, FontWeight.Black, 25.2f, 32.4f, -0.2f),
    displaySmall = textStyle(fontFamily, FontWeight.Bold, 21.6f, 28.8f, -0.1f),
    headlineLarge = textStyle(fontFamily, FontWeight.Bold, 25.2f, 32.4f, -0.2f),
    headlineMedium = textStyle(fontFamily, FontWeight.Bold, 23.4f, 30.6f, -0.1f),
    headlineSmall = textStyle(fontFamily, FontWeight.SemiBold, 21.6f, 28.8f, -0.1f),
    titleLarge = textStyle(fontFamily, FontWeight.Bold, 18f, 25.2f),
    titleMedium = textStyle(fontFamily, FontWeight.SemiBold, 16.2f, 21.6f),
    titleSmall = textStyle(fontFamily, FontWeight.SemiBold, 14.4f, 19.8f),
    bodyLarge = textStyle(fontFamily, FontWeight.Normal, 14.4f, 21.6f),
    bodyMedium = textStyle(fontFamily, FontWeight.Normal, 12.6f, 18f),
    bodySmall = textStyle(fontFamily, FontWeight.Normal, 12f, 18f, 0.1f),
    labelLarge = textStyle(fontFamily, FontWeight.Medium, 12.6f, 18f),
    labelMedium = textStyle(fontFamily, FontWeight.Medium, 12f, 16f, 0.1f),
    labelSmall = textStyle(fontFamily, FontWeight.Medium, 12f, 16f, 0.1f)
)

private fun textStyle(
    family: FontFamily,
    weight: FontWeight,
    sizeSp: Float,
    lineHeightSp: Float,
    letterSpacingSp: Float? = null
): TextStyle {
    val style = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = sizeSp.sp,
        lineHeight = lineHeightSp.sp
    )
    return if (letterSpacingSp == null) style else style.copy(letterSpacing = letterSpacingSp.sp)
}
