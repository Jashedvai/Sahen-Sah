package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Light Mode — Apple HIG Inspired System Palette
val LightMainBg = Color(0xFFF5F5F7)
val LightPrimarySurface = Color(0xFFFFFFFF)
val LightSecondarySurface = Color(0xFFEFEFF4)
val LightPrimaryText = Color(0xFF1D1D1F)
val LightSecondaryText = Color(0xFF6E6E73)
val LightMutedText = Color(0xFF86868B)
val LightNeuHighlight = Color(0xFFFFFFFF)
val LightNeuShadow = Color(0xFFD2D2D7)
val LightHairline = Color(0xFFD2D2D7)

val LightPrimaryAccent = Color(0xFF007AFF)
val LightAccentSoft = Color(0xFFE8F2FF)
val LightSuccess = Color(0xFF34C759)
val LightWarning = Color(0xFFFF9F0A)
val LightDanger = Color(0xFFFF3B30)
val LightInfo = Color(0xFF007AFF)

// Dark Mode — Apple HIG Inspired System Palette
val DarkMainBg = Color(0xFF000000)
val DarkPrimarySurface = Color(0xFF1C1C1E)
val DarkSecondarySurface = Color(0xFF2C2C2E)
val DarkPrimaryText = Color(0xFFF5F5F7)
val DarkSecondaryText = Color(0xFF98989D)
val DarkMutedText = Color(0xFF8E8E93)
val DarkNeuHighlight = Color(0xFF2C2C2E)
val DarkNeuShadow = Color(0xFF000000)
val DarkHairline = Color(0xFF38383A)

val DarkPrimaryAccent = Color(0xFF0A84FF)
val DarkAccentSoft = Color(0xFF14273D)
val DarkSuccess = Color(0xFF30D158)
val DarkWarning = Color(0xFFFFD60A)
val DarkDanger = Color(0xFFFF453A)
val DarkInfo = Color(0xFF0A84FF)

// Single System Blue Accent Option (no purple or competing accents)
enum class AppAccentOption(
    val key: String,
    val label: String,
    val lightColor: Color,
    val lightSoft: Color,
    val darkColor: Color,
    val darkSoft: Color
) {
    BLUE("blue", "System Blue", Color(0xFF007AFF), Color(0xFFE8F2FF), Color(0xFF0A84FF), Color(0xFF14273D));

    companion object {
        fun fromKey(@Suppress("UNUSED_PARAMETER") key: String): AppAccentOption = BLUE
    }
}
