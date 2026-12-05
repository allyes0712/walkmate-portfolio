package com.example.chatagent.designsystem.theme

import android.os.Build
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

internal val AppLightColorScheme = lightColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    primaryContainer = PrimaryContainer,
    onPrimaryContainer = PrimaryStrong,
    secondary = Secondary,
    onSecondary = OnSecondary,
    secondaryContainer = SecondaryContainer,
    onSecondaryContainer = SecondaryStrong,
    tertiary = Success,
    onTertiary = Color.White,
    tertiaryContainer = SuccessContainer,
    onTertiaryContainer = SuccessStrong,
    inversePrimary = PrimarySoft,
    inverseSurface = DarkSurfaceHighest,
    inverseOnSurface = Color.White,
    background = AppBackground,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = TextSecondary,
    surfaceTint = Color.Transparent,
    surfaceBright = Color.White,
    surfaceDim = SurfaceDim,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = CardSurface,
    surfaceContainerHigh = SurfaceHigh,
    surfaceContainerHighest = SurfaceStrong,
    scrim = Color.Black,
    outline = Border,
    outlineVariant = BorderStrong,
    error = Error,
    onError = OnPrimary,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorStrong
)

internal val AppDarkColorScheme = darkColorScheme(
    primary = PrimarySoft,
    onPrimary = OnPrimarySoft,
    primaryContainer = PrimaryStrong,
    onPrimaryContainer = PrimaryContainer,
    secondary = SecondarySoft,
    onSecondary = OnSecondary,
    secondaryContainer = SecondaryStrong,
    onSecondaryContainer = SecondaryContainer,
    tertiary = SuccessSoft,
    onTertiary = SuccessStrong,
    tertiaryContainer = SuccessStrong,
    onTertiaryContainer = SuccessContainer,
    inversePrimary = Primary,
    inverseSurface = SurfaceStrong,
    inverseOnSurface = TextPrimary,
    background = DarkBackground,
    onBackground = Color.White,
    surface = DarkBackground,
    onSurface = Color.White,
    surfaceVariant = DarkSurfaceHighest,
    onSurfaceVariant = DarkTextSecondary,
    surfaceTint = Color.Transparent,
    surfaceBright = DarkSurfaceBright,
    surfaceDim = DarkBackground,
    surfaceContainerLowest = DarkSurfaceLowest,
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurface,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkSurfaceHighest,
    scrim = Color.Black,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = PrimarySoft,
    onError = OnPrimarySoft,
    errorContainer = ErrorStrong,
    onErrorContainer = Color.White
)

@Composable
fun PlannerTheme(
    darkTheme: Boolean? = null,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current.applicationContext
    AppThemePreference.initialize(context)
    val themeMode by AppThemePreference.selected.collectAsState()
    val resolvedDark = darkTheme ?: themeMode.isDark(isSystemInDarkTheme())
    AppAccentTheme.initialize(context)
    val accentSelection by AppAccentTheme.selected.collectAsState()
    val accentPalette = remember(accentSelection) { accentPalette(accentSelection) }
    val themedLightColors = remember(accentPalette) { AppLightColorScheme.withAccent(accentPalette, dark = false) }
    val themedDarkColors = remember(accentPalette) { AppDarkColorScheme.withAccent(accentPalette, dark = true) }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (resolvedDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        resolvedDark -> themedDarkColors
        else -> themedLightColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            var owner = view.context
            while (owner is ContextWrapper && owner !is Activity) owner = owner.baseContext
            (owner as? Activity)?.window?.let { window ->
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !resolvedDark
                controller.isAppearanceLightNavigationBars = !resolvedDark
            }
        }
    }

    AppFonts.initialize(context)
    val fontId by AppFonts.selected.collectAsState()
    val textSize by AppFonts.textSize.collectAsState()
    val typography = remember(context, fontId) { appTypography(AppFonts.family(context)) }
    val systemDensity = LocalDensity.current
    val appDensity = remember(systemDensity, textSize) {
        Density(
            density = systemDensity.density,
            fontScale = systemDensity.fontScale * textSize.multiplier
        )
    }

    CompositionLocalProvider(LocalDensity provides appDensity) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}

internal fun androidx.compose.material3.ColorScheme.withAccent(
    palette: AppAccentPalette,
    dark: Boolean
) = copy(
    primary = if (dark) palette.soft else palette.primary,
    onPrimary = if (dark) palette.onSoft else palette.onPrimary,
    primaryContainer = if (dark) palette.strong else palette.container,
    onPrimaryContainer = if (dark) Color.White else palette.strong,
    secondary = if (dark) palette.soft else palette.strong,
    onSecondary = if (dark) palette.onSoft else palette.onStrong,
    secondaryContainer = if (dark) palette.strong else palette.container,
    onSecondaryContainer = if (dark) Color.White else palette.strong,
    tertiary = if (dark) palette.soft else palette.primary,
    onTertiary = if (dark) palette.onSoft else palette.onPrimary,
    tertiaryContainer = if (dark) palette.strong else palette.container,
    onTertiaryContainer = if (dark) Color.White else palette.strong,
    inversePrimary = if (dark) palette.primary else palette.soft
)
