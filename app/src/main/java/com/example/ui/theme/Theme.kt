package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.performance.LocalPerformanceConfig
import com.example.core.performance.PerformanceConfig

@Immutable
data class NeuPalette(
    val isDark: Boolean,
    val mainBackground: Color,
    val primarySurface: Color,
    val secondarySurface: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val lightShadow: Color,
    val darkShadow: Color,
    val hairline: Color,
    val accent: Color,
    val accentSoft: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color
)

@Immutable
data class AppSpacingDensity(
    val compact: Boolean = false,
    val screenPadding: Dp = if (compact) 12.dp else 16.dp,
    val cardPadding: Dp = if (compact) 12.dp else 16.dp,
    val sectionGap: Dp = if (compact) 12.dp else 16.dp,
    val itemGap: Dp = if (compact) 8.dp else 12.dp
)

private fun buildLightPalette(accentOption: AppAccentOption) = NeuPalette(
    isDark = false,
    mainBackground = LightMainBg,
    primarySurface = LightPrimarySurface,
    secondarySurface = LightSecondarySurface,
    primaryText = LightPrimaryText,
    secondaryText = LightSecondaryText,
    mutedText = LightMutedText,
    lightShadow = LightNeuHighlight,
    darkShadow = LightNeuShadow,
    hairline = LightHairline,
    accent = accentOption.lightColor,
    accentSoft = accentOption.lightSoft,
    success = LightSuccess,
    warning = LightWarning,
    danger = LightDanger,
    info = accentOption.lightColor
)

private fun buildDarkPalette(accentOption: AppAccentOption) = NeuPalette(
    isDark = true,
    mainBackground = DarkMainBg,
    primarySurface = DarkPrimarySurface,
    secondarySurface = DarkSecondarySurface,
    primaryText = DarkPrimaryText,
    secondaryText = DarkSecondaryText,
    mutedText = DarkMutedText,
    lightShadow = DarkNeuHighlight,
    darkShadow = DarkNeuShadow,
    hairline = DarkHairline,
    accent = accentOption.darkColor,
    accentSoft = accentOption.darkSoft,
    success = DarkSuccess,
    warning = DarkWarning,
    danger = DarkDanger,
    info = accentOption.darkColor
)

val LocalNeuPalette = staticCompositionLocalOf { buildLightPalette(AppAccentOption.BLUE) }
val LocalAppPalette = LocalNeuPalette
val LocalAppDensity = staticCompositionLocalOf { AppSpacingDensity(compact = false) }
val LocalAppLanguage = staticCompositionLocalOf { "en" }

// 4dp-grid aligned concentric rounded shapes (outer 16dp -> inset 12dp -> chip 8dp -> keycap 4dp)
val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun SahenSahTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    accentKey: String = "blue",
    compactDensity: Boolean = false,
    language: String = "en",
    performanceConfig: PerformanceConfig = LocalPerformanceConfig.current,
    content: @Composable () -> Unit
) {
    val accentOption = AppAccentOption.fromKey(accentKey)
    val palette = if (darkTheme) buildDarkPalette(accentOption) else buildLightPalette(accentOption)
    val density = AppSpacingDensity(compact = compactDensity)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.secondaryText,
            onSecondary = palette.mainBackground,
            secondaryContainer = palette.secondarySurface,
            onSecondaryContainer = palette.primaryText,
            tertiary = palette.accent,
            onTertiary = Color.White,
            background = palette.mainBackground,
            onBackground = palette.primaryText,
            surface = palette.primarySurface,
            onSurface = palette.primaryText,
            surfaceVariant = palette.secondarySurface,
            onSurfaceVariant = palette.secondaryText,
            surfaceContainerLowest = palette.mainBackground,
            surfaceContainerLow = palette.primarySurface,
            surfaceContainer = palette.secondarySurface,
            surfaceContainerHigh = palette.hairline,
            outline = palette.hairline,
            outlineVariant = palette.hairline,
            error = palette.danger,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.accentSoft,
            onPrimaryContainer = palette.accent,
            secondary = palette.secondaryText,
            onSecondary = Color.White,
            secondaryContainer = palette.secondarySurface,
            onSecondaryContainer = palette.primaryText,
            tertiary = palette.accent,
            onTertiary = Color.White,
            background = palette.mainBackground,
            onBackground = palette.primaryText,
            surface = palette.primarySurface,
            onSurface = palette.primaryText,
            surfaceVariant = palette.secondarySurface,
            onSurfaceVariant = palette.secondaryText,
            surfaceContainerLowest = palette.primarySurface,
            surfaceContainerLow = palette.mainBackground,
            surfaceContainer = palette.secondarySurface,
            surfaceContainerHigh = palette.hairline,
            outline = palette.hairline,
            outlineVariant = palette.hairline,
            error = palette.danger,
            onError = Color.White
        )
    }

    CompositionLocalProvider(
        LocalNeuPalette provides palette,
        LocalAppDensity provides density,
        LocalAppLanguage provides language,
        LocalPerformanceConfig provides performanceConfig
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
