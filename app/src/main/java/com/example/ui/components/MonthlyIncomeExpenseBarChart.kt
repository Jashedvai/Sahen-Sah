package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.domain.MonthlyIncomeExpensePoint
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.TabularBodyStyle

@Composable
fun MonthlyIncomeExpenseBarChartCard(
    points: List<MonthlyIncomeExpensePoint>,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val incomeColor = palette.accent
    val expenseColor = palette.secondaryText.copy(alpha = 0.55f)
    val gridColor = palette.hairline

    val totalIncome = remember(points) { points.sumOf { it.incomePaisa } }
    val totalExpense = remember(points) { points.sumOf { it.expensePaisa } }
    val hasAnyData = remember(points) { points.any { it.incomePaisa > 0L || it.expensePaisa > 0L } }

    var selectedIndex by remember(points) {
        mutableIntStateOf((points.lastIndex).coerceAtLeast(0))
    }
    val safeSelectedIndex = selectedIndex.coerceIn(0, (points.lastIndex).coerceAtLeast(0))
    val activePoint = points.getOrNull(safeSelectedIndex)

    LedgerCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_monthly_bar_chart_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Monthly income vs expenses",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Last ${Formatters.count(points.size.coerceAtLeast(1))} months in Horinadighi Branch",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusTag(text = "${Formatters.count(points.size.coerceAtLeast(1))} months", tone = StatusTone.Neutral)
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(incomeColor, RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Income (${Formatters.currency(totalIncome)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(expenseColor, RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Expenses (${Formatters.currency(totalExpense)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (points.isEmpty() || !hasAnyData) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                    .padding(16.dp)
                    .testTag("monthly_bar_empty_state")
            ) {
                Text(
                    text = "No income or expense activity recorded in this 6-month window.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
            return@LedgerCard
        }

        val maxVal = remember(points) {
            points.maxOf { maxOf(it.incomePaisa, it.expensePaisa) }.coerceAtLeast(100L)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                .padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .semantics {
                        contentDescription = "Monthly grouped bar chart comparing income and expenses"
                    }
                    .testTag("monthly_bar_chart_canvas")
            ) {
                val topPad = 8.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val usableHeight = (size.height - topPad - bottomPad).coerceAtLeast(1f)
                val baselineY = size.height - bottomPad
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                val gridStroke = 1.dp.toPx()

                for (i in 0..3) {
                    val y = topPad + (usableHeight / 3f) * i
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = gridStroke,
                        pathEffect = dashEffect
                    )
                }

                val groupCount = points.size.coerceAtLeast(1)
                val groupWidth = size.width / groupCount.toFloat()
                val barGap = 4.dp.toPx()
                val maxBarWidth = 14.dp.toPx()
                val barWidth = ((groupWidth * 0.62f - barGap) / 2f).coerceIn(4.dp.toPx(), maxBarWidth)
                val minVisibleHeight = 4.dp.toPx()
                val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                points.forEachIndexed { idx, pt ->
                    val isSelected = idx == safeSelectedIndex
                    val alphaMultiplier = if (isSelected) 1f else 0.72f
                    val groupCenterX = (idx + 0.5f) * groupWidth
                    val leftBarX = groupCenterX - barGap / 2f - barWidth
                    val rightBarX = groupCenterX + barGap / 2f

                    if (pt.incomePaisa > 0L) {
                        val h = ((pt.incomePaisa.toFloat() / maxVal.toFloat()) * usableHeight)
                            .coerceAtLeast(minVisibleHeight)
                            .coerceAtMost(usableHeight)
                        drawRoundRect(
                            color = incomeColor.copy(alpha = alphaMultiplier),
                            topLeft = Offset(leftBarX, baselineY - h),
                            size = Size(barWidth, h),
                            cornerRadius = radius
                        )
                    }

                    if (pt.expensePaisa > 0L) {
                        val h = ((pt.expensePaisa.toFloat() / maxVal.toFloat()) * usableHeight)
                            .coerceAtLeast(minVisibleHeight)
                            .coerceAtMost(usableHeight)
                        drawRoundRect(
                            color = expenseColor.copy(alpha = if (isSelected) 0.75f else 0.45f),
                            topLeft = Offset(rightBarX, baselineY - h),
                            size = Size(barWidth, h),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            points.forEachIndexed { idx, pt ->
                val isSelected = idx == safeSelectedIndex
                val chipShape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(chipShape)
                        .background(
                            color = if (isSelected) palette.accentSoft else palette.secondarySurface,
                            shape = chipShape
                        )
                        .then(
                            if (isSelected) {
                                Modifier.border(1.dp, palette.accent.copy(alpha = 0.5f), chipShape)
                            } else {
                                Modifier
                            }
                        )
                        .clickable { selectedIndex = idx }
                        .testTag("monthly_bar_month_${pt.yearMonth}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = pt.shortLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                        ),
                        color = if (isSelected) palette.accent else palette.secondaryText,
                        maxLines = 1
                    )
                }
            }
        }

        if (activePoint != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                    .padding(12.dp)
                    .testTag("monthly_bar_selected_summary")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activePoint.fullLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.primaryText,
                            modifier = Modifier.testTag("monthly_bar_selected_month_label")
                        )
                        Text(
                            text = "Net ${Formatters.signedCurrencyDelta(activePoint.netPaisa)}",
                            style = TabularBodyStyle,
                            color = if (activePoint.netPaisa >= 0L) palette.accent else palette.danger
                        )
                    }
                    KeyValueRow("Income collected", Formatters.currency(activePoint.incomePaisa), highlight = true)
                    KeyValueRow("Recorded expenses", Formatters.currency(activePoint.expensePaisa))
                }
            }
        }
    }
}
