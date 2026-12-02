package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.domain.DashboardDateRangePreset
import com.example.domain.DashboardTransactionFilter
import com.example.domain.DashboardTransactionFilterCriteria
import com.example.domain.FilteredDashboardTransactions
import com.example.ui.theme.LocalNeuPalette

@Composable
fun DashboardTransactionFilterCard(
    criteria: DashboardTransactionFilterCriteria,
    filteredResult: FilteredDashboardTransactions,
    onCriteriaChange: (DashboardTransactionFilterCriteria) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val focusManager = LocalFocusManager.current
    var showCustomRangeDialog by remember { mutableStateOf(false) }

    val customRangeLabel = remember(criteria.datePreset, criteria.customStartMillis, criteria.customEndMillis) {
        if (criteria.datePreset == DashboardDateRangePreset.CUSTOM && criteria.customStartMillis != null) {
            val start = criteria.customStartMillis
            val end = criteria.customEndMillis ?: start
            val startLabel = Formatters.shortDay(minOf(start, end))
            val endLabel = Formatters.shortDay(maxOf(start, end))
            if (startLabel == endLabel) startLabel else "$startLabel – $endLabel"
        } else {
            DashboardDateRangePreset.CUSTOM.label
        }
    }

    LedgerCard(
        padding = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("dashboard_filter_card")
    ) {
        NeuTextField(
            value = criteria.searchQuery,
            onValueChange = { next ->
                onCriteriaChange(criteria.copy(searchQuery = next))
            },
            label = "",
            placeholder = "Search party, note, or reference",
            leadingIcon = Icons.Outlined.Search,
            trailingContent = if (criteria.searchQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { onCriteriaChange(criteria.copy(searchQuery = "")) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("dashboard_tx_search_clear")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            modifier = Modifier.testTag("dashboard_tx_search_input")
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Date range",
            style = MaterialTheme.typography.labelMedium,
            color = palette.secondaryText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .testTag("dashboard_date_range_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DashboardDateRangePreset.entries.forEach { preset ->
                val isSelected = criteria.datePreset == preset
                val label = if (preset == DashboardDateRangePreset.CUSTOM) customRangeLabel else preset.label
                FilterSquareChip(
                    label = label,
                    selected = isSelected,
                    onClick = {
                        if (preset == DashboardDateRangePreset.CUSTOM) {
                            showCustomRangeDialog = true
                        } else {
                            onCriteriaChange(criteria.copy(datePreset = preset))
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("dashboard_date_chip_${preset.name}")
                )
            }
        }

        if (filteredResult.availableCategories.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Category",
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondaryText
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("dashboard_category_row"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterSquareChip(
                    label = "All",
                    selected = criteria.selectedCategory == null,
                    onClick = { onCriteriaChange(criteria.copy(selectedCategory = null)) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("dashboard_category_chip_all")
                )
                filteredResult.availableCategories.forEach { category ->
                    val isSelected = criteria.selectedCategory?.equals(category, ignoreCase = true) == true
                    val slug = DashboardTransactionFilter.categorySlug(category)
                    FilterSquareChip(
                        label = category,
                        selected = isSelected,
                        onClick = {
                            val nextCategory = if (isSelected) null else category
                            onCriteriaChange(criteria.copy(selectedCategory = nextCategory))
                        },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("dashboard_category_chip_$slug")
                    )
                }
            }
        }

        if (criteria.hasActiveFilter) {
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("dashboard_filtered_summary_banner")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Matched ${Formatters.count(filteredResult.matchingTransactions.size)} of ${Formatters.count(filteredResult.totalActiveCount)} entries",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("dashboard_filtered_summary_text")
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Cost ${Formatters.currency(filteredResult.filteredStats.totalCostPaisa)} · Paid ${Formatters.currency(filteredResult.filteredStats.totalPaidPaisa)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onCriteriaChange(DashboardTransactionFilterCriteria()) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("dashboard_reset_filters_chip"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent
                        )
                    }
                }
            }
        }
    }

    if (showCustomRangeDialog) {
        DashboardDateRangePickerDialog(
            initialStartMillis = criteria.customStartMillis,
            initialEndMillis = criteria.customEndMillis,
            onDismiss = { showCustomRangeDialog = false },
            onApplyRange = { startMillis, endMillis ->
                onCriteriaChange(
                    criteria.copy(
                        datePreset = DashboardDateRangePreset.CUSTOM,
                        customStartMillis = startMillis,
                        customEndMillis = endMillis
                    )
                )
                showCustomRangeDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardDateRangePickerDialog(
    initialStartMillis: Long?,
    initialEndMillis: Long?,
    onDismiss: () -> Unit,
    onApplyRange: (startMillis: Long, endMillis: Long) -> Unit
) {
    val palette = LocalNeuPalette.current
    val rangeState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStartMillis?.let { dhakaMillisToUtcPickerMillis(it) },
        initialSelectedEndDateMillis = initialEndMillis?.let { dhakaMillisToUtcPickerMillis(it) }
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        colors = DatePickerDefaults.colors(containerColor = palette.primarySurface),
        modifier = Modifier.testTag("dashboard_date_range_dialog"),
        confirmButton = {
            TextButton(
                onClick = {
                    val utcStart = rangeState.selectedStartDateMillis ?: return@TextButton
                    val utcEnd = rangeState.selectedEndDateMillis ?: utcStart
                    val dhakaStart = Formatters.startOfDayMillis(utcPickerMillisToDhakaNoon(utcStart))
                    val dhakaEnd = Formatters.endOfDayMillis(utcPickerMillisToDhakaNoon(utcEnd))
                    onApplyRange(dhakaStart, dhakaEnd)
                },
                enabled = rangeState.selectedStartDateMillis != null,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("dashboard_date_range_apply")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("dashboard_date_range_cancel")
            ) {
                Text("Cancel")
            }
        }
    ) {
        DateRangePicker(
            state = rangeState,
            title = {
                Row(
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DateRange,
                        contentDescription = "Select date range",
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Filter by date range",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.primaryText
                    )
                }
            },
            headline = {
                val startText = rangeState.selectedStartDateMillis?.let {
                    Formatters.date(utcPickerMillisToDhakaNoon(it))
                } ?: "Start date"
                val endText = rangeState.selectedEndDateMillis?.let {
                    Formatters.date(utcPickerMillisToDhakaNoon(it))
                } ?: "End date"
                Text(
                    text = "$startText – $endText",
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.secondaryText,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            },
            showModeToggle = true,
            colors = DatePickerDefaults.colors(
                containerColor = palette.primarySurface,
                selectedDayContainerColor = palette.accent,
                todayDateBorderColor = palette.accent,
                dayInSelectionRangeContainerColor = palette.accentSoft,
                dayInSelectionRangeContentColor = palette.primaryText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
        )
    }
}
