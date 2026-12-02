package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.performance.LocalPerformanceConfig
import com.example.ui.theme.LocalNeuPalette

@Composable
fun rememberReducedMotion(): Boolean {
    return !LocalPerformanceConfig.current.enableAnimations
}

/**
 * Crisp flat card surface with zero shadows or glows, relying on neutral contrast and 1.dp hairline border.
 */
fun Modifier.appleCard(
    cornerRadius: Dp = 16.dp,
    @Suppress("UNUSED_PARAMETER") elevation: Dp = 0.dp,
    surfaceColor: Color? = null,
    borderColor: Color? = null
): Modifier = composed {
    val palette = LocalNeuPalette.current
    val fill = surfaceColor ?: palette.primarySurface
    val border = borderColor ?: palette.hairline.copy(alpha = if (palette.isDark) 0.75f else 0.65f)
    val shape = RoundedCornerShape(cornerRadius)

    this
        .background(fill, shape)
        .border(width = 1.dp, color = border, shape = shape)
}

/**
 * Grouped inset container for inputs, segmented tracks, and secondary rows.
 */
fun Modifier.appleInsetSurface(
    cornerRadius: Dp = 12.dp,
    surfaceColor: Color? = null,
    focusColor: Color? = null,
    shape: Shape? = null
): Modifier = composed {
    val palette = LocalNeuPalette.current
    val fill = surfaceColor ?: palette.secondarySurface
    val resolvedShape = shape ?: RoundedCornerShape(cornerRadius)
    val borderColor = focusColor ?: palette.hairline.copy(alpha = if (palette.isDark) 0.55f else 0.6f)

    this
        .clip(resolvedShape)
        .background(fill, resolvedShape)
        .border(width = 1.dp, color = borderColor, shape = resolvedShape)
}

fun Modifier.neuRaised(
    cornerRadius: Dp = 16.dp,
    elevation: Dp = 0.dp,
    surfaceColor: Color? = null,
    borderColor: Color? = null
): Modifier = appleCard(
    cornerRadius = cornerRadius,
    elevation = elevation,
    surfaceColor = surfaceColor,
    borderColor = borderColor
)

fun Modifier.neuInset(
    cornerRadius: Dp = 12.dp,
    surfaceColor: Color? = null,
    focusColor: Color? = null,
    shape: Shape? = null
): Modifier = appleInsetSurface(
    cornerRadius = cornerRadius,
    surfaceColor = surfaceColor,
    focusColor = focusColor,
    shape = shape
)

/**
 * Lightweight translucent Apple-inspired liquid-glass capsule/bar surface.
 * Uses crisp neutral transparency and 1.dp specular hairline without heavy RenderEffect blur,
 * preserving smooth performance on 2GB RAM Android devices.
 */
fun Modifier.appleGlassSurface(
    cornerRadius: Dp = 24.dp,
    surfaceAlpha: Float? = null,
    borderAlpha: Float? = null
): Modifier = composed {
    val palette = LocalNeuPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val fillAlpha = surfaceAlpha ?: if (palette.isDark) 0.90f else 0.92f
    val strokeAlpha = borderAlpha ?: if (palette.isDark) 0.85f else 0.78f
    val fillColor = palette.primarySurface.copy(alpha = fillAlpha)
    val borderColor = if (palette.isDark) {
        palette.hairline.copy(alpha = strokeAlpha)
    } else {
        palette.hairline.copy(alpha = strokeAlpha)
    }

    this
        .clip(shape)
        .background(fillColor, shape)
        .border(width = 1.dp, color = borderColor, shape = shape)
}
