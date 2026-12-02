package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.core.performance.LocalPerformanceConfig
import com.example.domain.StandardBangladeshPaymentAdapter
import com.example.domain.TrendPoint
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TabularBodyStyle
import com.example.ui.theme.TabularHeroMetricStyle
import com.example.ui.theme.TabularMetricStyle

@Composable
fun LedgerCard(
    modifier: Modifier = Modifier,
    padding: Dp? = null,
    highlightBorder: Boolean = false,
    flat: Boolean = false,
    cornerRadius: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val resolvedPadding = padding ?: density.cardPadding
    val border = if (highlightBorder) palette.accent else null
    val shape = RoundedCornerShape(cornerRadius)
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed && !reducedMotion) 0.99f else 1f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 100),
        label = "cardPressScale"
    )

    val surfaceModifier = if (flat) {
        Modifier
            .appleInsetSurface(
                cornerRadius = cornerRadius.coerceAtMost(12.dp),
                surfaceColor = palette.secondarySurface,
                focusColor = border
            )
    } else {
        Modifier
            .appleCard(
                cornerRadius = cornerRadius,
                surfaceColor = palette.primarySurface,
                borderColor = border
            )
            .clip(shape)
    }

    val clickModifier = if (onClick != null) {
        Modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .then(surfaceModifier)
            .then(clickModifier)
            .padding(resolvedPadding),
        content = content
    )
}

@Composable
fun MetricCard(
    label: String,
    value: String,
    comparisonText: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accentValue: Boolean = false,
    heroSize: Boolean = false,
    sparklinePoints: List<Long> = emptyList(),
    onClick: (() -> Unit)? = null,
    testTag: String? = null
) {
    val palette = LocalNeuPalette.current
    LedgerCard(
        modifier = modifier.then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        padding = 16.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(
                        color = if (accentValue) palette.accentSoft else palette.secondarySurface,
                        shape = RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (accentValue) palette.accent else palette.secondaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = value,
            style = if (heroSize) TabularHeroMetricStyle else TabularMetricStyle,
            color = if (accentValue) palette.accent else palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (sparklinePoints.size >= 2) {
            Spacer(modifier = Modifier.height(8.dp))
            MiniSparkline(
                values = sparklinePoints,
                lineColor = if (accentValue) palette.accent else palette.secondaryText,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = comparisonText,
            style = MaterialTheme.typography.bodySmall,
            color = palette.mutedText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MiniSparkline(
    values: List<Long>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Spacer(
        modifier = modifier.drawWithCache {
            if (values.size < 2) {
                onDrawBehind { }
            } else {
                val minVal = values.minOrNull() ?: 0L
                val maxVal = values.maxOrNull() ?: 1L
                val range = (maxVal - minVal).coerceAtLeast(1L).toFloat()
                val stepX = size.width / (values.size - 1).toFloat()
                val padPx = 4.dp.toPx()
                val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                val path = Path()
                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val normalized = (v - minVal).toFloat() / range
                    val y = size.height - (normalized * usableH) - padPx
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                val tint = lineColor.copy(alpha = 0.85f)
                onDrawBehind {
                    drawPath(path = path, color = tint, style = stroke)
                }
            }
        }
    )
}

@Composable
fun NeuTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    errorText: String? = null,
    enabled: Boolean = true
) {
    val palette = LocalNeuPalette.current
    var isFocused by remember { mutableStateOf(false) }

    val focusBorder = when {
        errorText != null -> palette.danger
        isFocused -> palette.accent
        else -> null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (errorText != null) palette.danger else palette.secondaryText
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .appleInsetSurface(
                    cornerRadius = 12.dp,
                    surfaceColor = palette.secondarySurface,
                    focusColor = focusBorder
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = label.ifBlank { placeholder },
                        tint = if (isFocused) palette.accent else palette.secondaryText,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        enabled = enabled,
                        singleLine = singleLine,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.primaryText),
                        cursorBrush = SolidColor(palette.accent),
                        visualTransformation = visualTransformation,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { isFocused = it.isFocused }
                    )
                }
                if (trailingContent != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    trailingContent()
                }
            }
        }
        if (errorText != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = palette.danger
            )
        }
    }
}

@Composable
fun NeuButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    destructive: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalNeuPalette.current
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reducedMotion) 0.98f else 1f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 90),
        label = "buttonPressScale"
    )

    val containerColor = when {
        !enabled -> palette.secondarySurface
        destructive -> palette.danger
        primary -> palette.accent
        else -> palette.primarySurface
    }
    val contentColor = when {
        !enabled -> palette.mutedText
        destructive -> Color.White
        primary -> Color.White
        else -> palette.accent
    }
    val borderColor = when {
        !enabled -> palette.hairline
        primary || destructive -> Color.Transparent
        else -> palette.hairline
    }

    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (isPressed && enabled) 0.9f else 1f
            }
            .clip(shape)
            .background(containerColor, shape)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(width = 1.dp, color = borderColor, shape = shape)
                } else {
                    Modifier
                }
            )
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

@Composable
fun NeuSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String = "Toggle switch"
) {
    val palette = LocalNeuPalette.current
    val reducedMotion = rememberReducedMotion()
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.accent else palette.hairline.copy(alpha = if (palette.isDark) 0.85f else 0.8f),
        animationSpec = tween(if (reducedMotion) 0 else 160),
        label = "switchTrackColor"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = tween(if (reducedMotion) 0 else 160),
        label = "switchThumbOffset"
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClickLabel = contentDescription,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(trackColor)
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
fun <T> NeuSegmentedControl(
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val trackShape = RoundedCornerShape(12.dp)
    val thumbShape = RoundedCornerShape(8.dp)
    val thumbColor = if (palette.isDark) Color(0xFF3A3A3C) else Color.White

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(trackShape)
            .background(palette.secondarySurface, trackShape)
            .border(1.dp, palette.hairline.copy(alpha = 0.6f), trackShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val itemModifier = if (isSelected) {
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(thumbShape)
                    .background(thumbColor, thumbShape)
                    .border(1.dp, palette.hairline.copy(alpha = 0.5f), thumbShape)
            } else {
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 40.dp)
                    .clip(thumbShape)
            }
            Box(
                modifier = itemModifier.clickable { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = labelOf(option),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (isSelected) palette.primaryText else palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
}

@Composable
fun StatusTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: StatusTone = StatusTone.Neutral
) {
    val palette = LocalNeuPalette.current
    val (bg, fg, border) = when (tone) {
        StatusTone.Accent -> Triple(
            palette.accentSoft,
            palette.accent,
            palette.accent.copy(alpha = 0.3f)
        )
        StatusTone.Success -> Triple(
            palette.success.copy(alpha = 0.14f),
            palette.success,
            palette.success.copy(alpha = 0.3f)
        )
        StatusTone.Warning -> Triple(
            palette.warning.copy(alpha = 0.14f),
            palette.warning,
            palette.warning.copy(alpha = 0.3f)
        )
        StatusTone.Error -> Triple(
            palette.danger.copy(alpha = 0.14f),
            palette.danger,
            palette.danger.copy(alpha = 0.3f)
        )
        StatusTone.Neutral -> Triple(
            palette.secondarySurface,
            palette.secondaryText,
            palette.hairline
        )
    }

    Box(
        modifier = modifier
            .background(bg, RoundedCornerShape(8.dp))
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1
        )
    }
}

enum class StatusTone { Neutral, Accent, Success, Warning, Error }

@Composable
fun KeycapBadge(label: String, modifier: Modifier = Modifier) {
    val palette = LocalNeuPalette.current
    Box(
        modifier = modifier
            .background(palette.primarySurface, RoundedCornerShape(4.dp))
            .border(1.dp, palette.hairline, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            fontFamily = MonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            color = palette.secondaryText
        )
    }
}

@Composable
fun FilterSquareChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val shape = RoundedCornerShape(8.dp)
    val bg = if (selected) palette.accentSoft else palette.secondarySurface
    val border = if (selected) palette.accent.copy(alpha = 0.6f) else palette.hairline.copy(alpha = 0.6f)

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(shape)
            .background(bg, shape)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.accent else palette.secondaryText,
            maxLines = 1
        )
    }
}

@Composable
fun IncompleteDataBanner(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .appleInsetSurface(
                cornerRadius = 12.dp,
                surfaceColor = palette.warning.copy(alpha = 0.10f),
                focusColor = palette.warning.copy(alpha = 0.45f)
            )
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = title,
                tint = palette.warning,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    LedgerCard(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(palette.secondarySurface, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = palette.secondaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
        }
    }
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    val palette = LocalNeuPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.secondaryText,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = TabularBodyStyle.copy(
                fontWeight = if (highlight) FontWeight.Medium else FontWeight.Normal
            ),
            color = if (highlight) palette.accent else palette.primaryText
        )
    }
}

@Composable
fun AppleSettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    footer: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalNeuPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = palette.secondaryText,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .appleCard(cornerRadius = 16.dp)
                .clip(RoundedCornerShape(16.dp)),
            content = content
        )
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                style = MaterialTheme.typography.bodySmall,
                color = palette.mutedText,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
fun AppleSettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    showChevron: Boolean = false,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val palette = LocalNeuPalette.current
    val resolvedIconTint = iconTint ?: palette.accent
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(resolvedIconTint.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = resolvedIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            }
            if (trailing != null) {
                trailing()
            }
            if (showChevron) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = palette.mutedText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = if (icon != null) 60.dp else 16.dp),
                thickness = 1.dp,
                color = palette.hairline.copy(alpha = 0.6f)
            )
        }
    }
}

/**
 * Spotlight trend chart:
 * Flat neutral grid, single System Blue accent line with flat subtle tint, and neutral comparison line.
 */
@Composable
fun SpotlightTrendChart(
    points: List<TrendPoint>,
    primaryLabel: String,
    secondaryLabel: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val perfConfig = LocalPerformanceConfig.current
    val primaryColor = palette.accent
    val secondaryColor = palette.secondaryText.copy(alpha = 0.65f)
    val gridColor = palette.hairline
    val areaFill = primaryColor.copy(alpha = 0.08f)

    val displayPoints = remember(points, perfConfig.chartSampleLimit) {
        val limit = perfConfig.chartSampleLimit.coerceAtLeast(2)
        if (points.size <= limit) points else points.takeLast(limit)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(primaryColor, RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(primaryLabel, style = MaterialTheme.typography.bodySmall, color = palette.primaryText)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(secondaryColor, RoundedCornerShape(4.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(secondaryLabel, style = MaterialTheme.typography.bodySmall, color = palette.secondaryText)
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        if (displayPoints.isEmpty()) {
            Text(
                text = "No entries recorded in the last 7 days.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondaryText
            )
            return@Column
        }

        val reducedMotion = rememberReducedMotion()
        var revealed by remember { mutableStateOf(false) }
        LaunchedEffect(displayPoints) { revealed = true }
        val progress by animateFloatAsState(
            targetValue = if (revealed || reducedMotion) 1f else 0f,
            animationSpec = tween(durationMillis = if (reducedMotion) 0 else 400),
            label = "chartReveal"
        )

        val maxVal = remember(displayPoints) {
            displayPoints.maxOf { maxOf(it.primaryPaisa, it.secondaryPaisa) }.coerceAtLeast(100L)
        }
        val peakIndex = remember(displayPoints) {
            displayPoints.indices.maxByOrNull { displayPoints[it].primaryPaisa } ?: 0
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .drawWithCache {
                        val leftPad = 8.dp.toPx()
                        val rightPad = 8.dp.toPx()
                        val topPad = 12.dp.toPx()
                        val bottomPad = 12.dp.toPx()
                        val w = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                        val h = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                        val gridStroke = 1.dp.toPx()
                        val secondaryStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        val primaryStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        val peakOuterR = 6.dp.toPx()
                        val peakInnerR = 4.dp.toPx()
                        val dotR = 3.dp.toPx()
                        val stepX = if (displayPoints.size > 1) w / (displayPoints.size - 1) else w
                        val primaryPath = Path()
                        val secondaryPath = Path()
                        val fillPath = Path()

                        onDrawBehind {
                            for (i in 0..3) {
                                val y = topPad + (h / 3f) * i
                                drawLine(
                                    color = gridColor,
                                    start = Offset(leftPad, y),
                                    end = Offset(size.width - rightPad, y),
                                    strokeWidth = gridStroke,
                                    pathEffect = dashEffect
                                )
                            }

                            val pCoords = ArrayList<Offset>(displayPoints.size)
                            val sCoords = ArrayList<Offset>(displayPoints.size)
                            displayPoints.forEachIndexed { idx, pt ->
                                val x = leftPad + idx * stepX
                                val pRatio = (pt.primaryPaisa.toFloat() / maxVal.toFloat()) * progress
                                val sRatio = (pt.secondaryPaisa.toFloat() / maxVal.toFloat()) * progress
                                pCoords.add(Offset(x, topPad + h - (pRatio * h)))
                                sCoords.add(Offset(x, topPad + h - (sRatio * h)))
                            }

                            fillSmoothPath(secondaryPath, sCoords)
                            fillSmoothPath(primaryPath, pCoords)

                            if (pCoords.size >= 2) {
                                fillPath.reset()
                                fillPath.addPath(primaryPath)
                                fillPath.lineTo(pCoords.last().x, topPad + h)
                                fillPath.lineTo(pCoords.first().x, topPad + h)
                                fillPath.close()
                                drawPath(path = fillPath, color = areaFill)
                            }

                            drawPath(path = secondaryPath, color = secondaryColor, style = secondaryStroke)
                            drawPath(path = primaryPath, color = primaryColor, style = primaryStroke)

                            pCoords.forEachIndexed { idx, center ->
                                if (idx == peakIndex) {
                                    drawCircle(color = palette.primarySurface, radius = peakOuterR, center = center)
                                    drawCircle(color = primaryColor, radius = peakInnerR, center = center)
                                } else {
                                    drawCircle(color = primaryColor, radius = dotR, center = center)
                                }
                            }
                        }
                    }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            displayPoints.forEachIndexed { idx, pt ->
                Text(
                    text = pt.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (idx == peakIndex) palette.accent else palette.mutedText
                )
            }
        }
    }
}

private fun fillSmoothPath(target: Path, coords: List<Offset>) {
    target.reset()
    if (coords.isEmpty()) return
    target.moveTo(coords[0].x, coords[0].y)
    for (i in 0 until coords.size - 1) {
        val p0 = coords[i]
        val p1 = coords[i + 1]
        val midX = (p0.x + p1.x) / 2f
        target.cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
    }
}

@Composable
fun NeumorphicTrackBarChart(
    items: List<Pair<String, Long>>,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    if (items.isEmpty()) {
        Text(
            text = "No entries recorded.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondaryText
        )
        return
    }
    val maxVal = items.maxOf { it.second }.coerceAtLeast(1L)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Bottom
    ) {
        items.forEach { (label, valuePaisa) ->
            val ratio = (valuePaisa.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val isPeak = valuePaisa == maxVal && valuePaisa > 0L
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .width(12.dp)
                        .height(112.dp)
                        .appleInsetSurface(cornerRadius = 4.dp, surfaceColor = palette.secondarySurface)
                        .padding(4.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    val fillColor = if (isPeak) palette.accent else palette.secondaryText.copy(alpha = 0.65f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((104f * ratio).dp.coerceAtLeast(4.dp))
                            .background(fillColor, RoundedCornerShape(4.dp))
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isPeak) palette.accent else palette.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun SingleHighlightBarChart(
    items: List<Pair<String, Long>>,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val accent = palette.accent
    val neutralBar = palette.secondaryText.copy(alpha = 0.65f)
    val trackBg = palette.secondarySurface
    if (items.isEmpty()) {
        Text(
            text = "No values recorded yet.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondaryText
        )
        return
    }
    val maxVal = items.maxOf { it.second }.coerceAtLeast(1L)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { (label, valuePaisa) ->
            val ratio = (valuePaisa.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val isPeak = valuePaisa == maxVal && valuePaisa > 0L
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.primaryText
                    )
                    Text(
                        text = Formatters.currency(valuePaisa),
                        style = TabularBodyStyle,
                        color = if (isPeak) accent else palette.secondaryText
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .appleInsetSurface(cornerRadius = 4.dp, surfaceColor = trackBg)
                        .padding(4.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRoundRect(
                            color = if (isPeak) accent else neutralBar,
                            size = Size(width = size.width * ratio, height = size.height),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QrMatrixCanvas(
    payload: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val matrix = remember(payload) { StandardBangladeshPaymentAdapter.buildQrMatrix(payload) }
    val darkModule = palette.primaryText

    Box(
        modifier = modifier
            .appleCard(
                cornerRadius = 12.dp,
                surfaceColor = palette.secondarySurface
            )
            .padding(12.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val n = matrix.size
            val cell = size.minDimension / n.toFloat()
            for (r in 0 until n) {
                for (c in 0 until n) {
                    if (matrix[r][c]) {
                        drawRect(
                            color = darkModule,
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell, cell)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge, color = palette.primaryText)
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondaryText
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(12.dp),
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(containerColor = palette.danger, contentColor = Color.White)
                } else {
                    ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White)
                }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.hairline)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ReauthDialog(
    title: String,
    description: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var passcode by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
                NeuTextField(
                    value = passcode,
                    onValueChange = { passcode = it },
                    label = "Current passcode",
                    placeholder = "6-digit passcode",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.testTag("reauth_passcode_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(passcode) },
                enabled = passcode.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White),
                modifier = Modifier.testTag("reauth_confirm_button")
            ) {
                Text("Authorize")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun CopyrightFooter(modifier: Modifier = Modifier) {
    val palette = LocalNeuPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = "Branch notice",
                tint = palette.mutedText,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "J.H. Medicine · Horinadighi",
                style = MaterialTheme.typography.bodySmall,
                color = palette.mutedText
            )
        }
        Text(
            text = "Copyright © 2026 Jashed",
            style = MaterialTheme.typography.bodySmall,
            color = palette.mutedText
        )
    }
}
