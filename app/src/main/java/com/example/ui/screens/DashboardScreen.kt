package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FilterAltOff
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.contacts.SelectedContactDetails
import com.example.core.format.Formatters
import com.example.data.Note
import com.example.data.entity.BranchEntity
import com.example.data.entity.CustomerEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.DashboardTransactionFilter
import com.example.domain.DashboardTransactionFilterCriteria
import com.example.domain.MonthlyBreakdownCalculator
import com.example.domain.PartyDueStatus
import com.example.domain.PartyDueSummary
import com.example.domain.TransactionTypes
import com.example.ui.components.ContactInitialsAvatar
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.DashboardTransactionFilterCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.LedgerCard
import com.example.ui.components.MetricCard
import com.example.ui.components.MonthlyIncomeExpenseBarChartCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuSegmentedControl
import com.example.ui.components.QuickNoteEditorDialog
import com.example.ui.components.QuickNotesDashboardCard
import com.example.ui.components.RecordPaymentDialog
import com.example.ui.components.SpotlightTrendChart
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.TransactionSummaryDialog
import com.example.ui.components.appleCard
import com.example.ui.components.appleInsetSurface
import com.example.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.TabularBodyStyle
import com.example.ui.viewmodel.ContactPickerViewModel
import com.example.ui.viewmodel.DashboardUiState
import com.example.ui.viewmodel.QuickNoteEditorState

private enum class DashboardChartMode(val label: String) {
    MONTHLY_BAR("Monthly bars"),
    SEVEN_DAY_TREND("7-day trend")
}

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    session: AuthenticatedSession,
    onNavigateRoute: (String) -> Unit,
    onOpenCustomerDetail: (String) -> Unit = {},
    onCollectPartyPayment: (
        partyName: String,
        partyPhone: String,
        collectedPaisa: Long,
        notes: String,
        paymentDateMillis: Long,
        allowOverpayment: Boolean
    ) -> Unit,
    branches: List<BranchEntity> = emptyList(),
    customers: List<CustomerEntity> = emptyList(),
    contactPickerViewModel: ContactPickerViewModel? = null,
    customerFeedbackMessage: String? = null,
    customerFeedbackIsError: Boolean = false,
    onSaveCustomer: (
        customerId: String?,
        branchId: String,
        name: String,
        displayPhone: String,
        phoneType: String,
        email: String?,
        sourceContactId: String?,
        sourceLookupKey: String?,
        notes: String,
        updateDuplicateIfFound: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onClearCustomerFeedback: () -> Unit = {},
    notes: List<Note> = emptyList(),
    noteEditorState: QuickNoteEditorState? = null,
    notesFeedbackMessage: String? = null,
    onCreateNewNote: () -> Unit = {},
    onOpenNote: (Long) -> Unit = {},
    onNoteContentChanged: (String) -> Unit = {},
    onToggleNoteCompletion: (Long) -> Unit = {},
    onToggleEditorNoteCompletion: () -> Unit = {},
    onShareDashboardNote: (Note) -> Unit = {},
    onShareEditorNote: () -> Unit = {},
    onCopyEditorNote: () -> Unit = {},
    onRequestDeleteEditorNote: () -> Unit = {},
    onConfirmDeleteEditorNote: () -> Unit = {},
    onDismissDeleteEditorNote: () -> Unit = {},
    onFlushNoteBackground: () -> Unit = {},
    onCloseNoteEditor: () -> Unit = {},
    onDismissNotesFeedback: () -> Unit = {}
) {
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val canManageAccounting = session.hasPermission(AppPermission.MANAGE_ACCOUNTING)
    val canManageCustomers = session.hasPermission(AppPermission.MANAGE_CUSTOMERS)
    val canViewCustomers = session.hasPermission(AppPermission.VIEW_CUSTOMERS)
    var paymentTarget by remember { mutableStateOf<PartyDueSummary?>(null) }
    var showSummaryReport by remember { mutableStateOf(false) }
    var showPhonePicker by remember { mutableStateOf(false) }
    var showCustomerEditor by remember { mutableStateOf(false) }
    var importedDraft by remember { mutableStateOf<SelectedContactDetails?>(null) }
    var filterCriteria by remember { mutableStateOf(DashboardTransactionFilterCriteria()) }
    var chartMode by remember { mutableStateOf(DashboardChartMode.MONTHLY_BAR) }
    val overviewParties = remember(state.openDueParties, state.partySummaries) {
        (state.openDueParties + state.partySummaries.filter { it.totalDuePaisa <= 0L })
            .distinctBy { it.partyKey }
            .take(6)
    }

    val costSparkline = remember(state.medicineTrendPoints) {
        state.medicineTrendPoints.map { it.primaryPaisa }
    }
    val paidSparkline = remember(state.medicineTrendPoints) {
        state.medicineTrendPoints.map { it.secondaryPaisa }
    }
    val dueSparkline = remember(state.medicineTrendPoints) {
        state.medicineTrendPoints.map { (it.primaryPaisa - it.secondaryPaisa).coerceAtLeast(0L) }
    }
    val costComparisonText = remember(state.current7dMedicineStats.totalCostPaisa, state.previous7dCostPaisa) {
        if (state.previous7dCostPaisa > 0L) {
            "${Formatters.signedPercent(state.revenueDeltaPercent)} compared to prior 7 days"
        } else {
            "${Formatters.currency(state.current7dMedicineStats.totalCostPaisa)} in last 7 days"
        }
    }
    val displayTimestamp = remember(state.snapshotTimestamp) {
        state.snapshotTimestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
    }
    val monthlyPoints = remember(state.monthlyIncomeExpense, state.allTransactions, displayTimestamp) {
        state.monthlyIncomeExpense.ifEmpty {
            MonthlyBreakdownCalculator.buildMonthlyBreakdown(
                transactions = state.allTransactions,
                months = 6,
                anchorMillis = displayTimestamp
            )
        }
    }
    val filteredTransactions = remember(
        state.allTransactions,
        state.recentTransactions,
        filterCriteria,
        displayTimestamp
    ) {
        DashboardTransactionFilter.apply(
            allTransactions = state.allTransactions,
            fallbackRecentTransactions = state.recentTransactions,
            criteria = filterCriteria,
            referenceNowMillis = displayTimestamp
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("dashboard_screen"),
            contentPadding = PaddingValues(density.screenPadding),
            verticalArrangement = Arrangement.spacedBy(density.sectionGap)
        ) {
        // Real Page Title Header: J.H. Medicine · Horinadighi Branch
        item {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "J.H. Medicine",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Horinadighi Branch · Updated ${Formatters.date(displayTimestamp)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .appleCard(
                                cornerRadius = 12.dp,
                                surfaceColor = palette.secondarySurface
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onNavigateRoute(AppRoutes.SETTINGS) }
                            .testTag("dashboard_profile_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PersonOutline,
                            contentDescription = "Profile and settings",
                            tint = palette.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Quick Actions Strip (Equal cards, equal 12.dp padding, 4dp grid)
        item {
            val actions = remember(session.role.id, session.permissions) {
                buildList<Triple<String, ImageVector, String>> {
                    if (session.hasPermission(AppPermission.MANAGE_ACCOUNTING)) {
                        add(Triple("Add due", Icons.Outlined.AddCircleOutline, AppRoutes.TRANSACTION_ENTRY))
                    }
                    if (session.hasPermission(AppPermission.VIEW_CUSTOMERS)) {
                        add(Triple("Parties", Icons.Outlined.Contacts, AppRoutes.CUSTOMERS))
                    }
                    if (session.hasPermission(AppPermission.VIEW_ACCOUNTING)) {
                        add(Triple("Payments", Icons.Outlined.AccountBalance, AppRoutes.ACCOUNTING))
                    }
                    if (session.hasPermission(AppPermission.SEND_REMINDERS)) {
                        add(Triple("Reminders", Icons.Outlined.NotificationsNone, AppRoutes.REMINDERS))
                    }
                }
            }
            if (actions.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    actions.forEach { (label, icon, route) ->
                        val isPrimaryAction = route == AppRoutes.TRANSACTION_ENTRY
                        LedgerCard(
                            padding = 12.dp,
                            cornerRadius = 16.dp,
                            highlightBorder = isPrimaryAction,
                            onClick = { onNavigateRoute(route) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quick_action_$route")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(
                                            if (isPrimaryAction) palette.accentSoft else palette.secondarySurface,
                                            RoundedCornerShape(8.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = if (isPrimaryAction) palette.accent else palette.primaryText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // KPI Row 1 (Varied card widths: 1.3f vs 1f)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    label = "Outstanding due",
                    value = Formatters.currency(state.medicineStats.remainingDuePaisa),
                    comparisonText = "Compared to ${Formatters.currency(state.medicineStats.totalCostPaisa)} total cost",
                    icon = Icons.Outlined.AccountBalanceWallet,
                    accentValue = true,
                    heroSize = true,
                    sparklinePoints = dueSparkline,
                    modifier = Modifier.weight(1.3f),
                    testTag = "metric_outstanding_due"
                )
                MetricCard(
                    label = "Total paid",
                    value = Formatters.currency(state.medicineStats.totalPaidPaisa),
                    comparisonText = "Collected across ${Formatters.count(state.medicineStats.paymentReceiptCount)} receipts",
                    icon = Icons.Outlined.CheckCircleOutline,
                    sparklinePoints = paidSparkline,
                    modifier = Modifier.weight(1f),
                    testTag = "metric_total_paid"
                )
            }
        }

        // KPI Row 2 (Varied card widths: 1f vs 1.25f)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricCard(
                    label = "Total medicine cost",
                    value = Formatters.currency(state.medicineStats.totalCostPaisa),
                    comparisonText = costComparisonText,
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    sparklinePoints = costSparkline,
                    modifier = Modifier.weight(1f),
                    testTag = "metric_medicine_cost"
                )
                MetricCard(
                    label = "Parties with due",
                    value = Formatters.count(state.openDueParties.size),
                    comparisonText = "Compared to ${Formatters.count(state.partySummaries.size)} active parties",
                    icon = Icons.Outlined.PeopleOutline,
                    onClick = if (canViewCustomers) ({ onNavigateRoute(AppRoutes.CUSTOMERS) }) else null,
                    modifier = Modifier.weight(1.25f),
                    testTag = "metric_parties_due"
                )
            }
        }

        // Compact Quick Notes Card (personal auto-saving notepad, completely isolated from ledger)
        item {
            QuickNotesDashboardCard(
                notes = notes,
                feedbackMessage = notesFeedbackMessage,
                onCreateNewNote = onCreateNewNote,
                onOpenNote = onOpenNote,
                onToggleComplete = onToggleNoteCompletion,
                onShareNote = onShareDashboardNote,
                onDismissFeedback = onDismissNotesFeedback
            )
        }

        // Single Spotlight Chart (Monthly income vs expenses bar chart or 7-day due trend)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NeuSegmentedControl(
                    options = DashboardChartMode.entries,
                    selected = chartMode,
                    labelOf = { it.label },
                    onSelect = { chartMode = it },
                    modifier = Modifier.testTag("dashboard_chart_mode_toggle")
                )
                if (chartMode == DashboardChartMode.MONTHLY_BAR) {
                    MonthlyIncomeExpenseBarChartCard(points = monthlyPoints)
                } else {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "7-day medicine due vs collected",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.primaryText
                                )
                                Text(
                                    text = "Compared to prior 7 days in Horinadighi Branch",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                            }
                            StatusTag(text = "7 days", tone = StatusTone.Neutral)
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        SpotlightTrendChart(
                            points = state.medicineTrendPoints,
                            primaryLabel = "Medicine cost",
                            secondaryLabel = "Collected payments"
                        )
                    }
                }
            }
        }

        // Parties & Contact Import Section
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_parties_section"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Parties and contacts (${Formatters.count(state.partySummaries.size)})",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.primaryText
                        )
                        Text(
                            text = if (state.openDueParties.isNotEmpty()) {
                                "${Formatters.count(state.openDueParties.size)} with open dues"
                            } else {
                                "Import contacts, add parties, and manage balances"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    if (canViewCustomers) {
                        NeuButton(
                            onClick = { onNavigateRoute(AppRoutes.CUSTOMERS) },
                            primary = false,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("dashboard_open_customers")
                        ) {
                            Text("All parties", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                if (customerFeedbackMessage != null) {
                    LedgerCard(padding = 12.dp, highlightBorder = !customerFeedbackIsError) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = customerFeedbackMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (customerFeedbackIsError) palette.danger else palette.accent,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearCustomerFeedback) {
                                Text("Dismiss")
                            }
                        }
                    }
                }

                if (canManageCustomers) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeuButton(
                            onClick = {
                                if (contactPickerViewModel != null) {
                                    showPhonePicker = true
                                } else {
                                    importedDraft = null
                                    showCustomerEditor = true
                                }
                            },
                            primary = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("dashboard_import_contacts_button")
                        ) {
                            Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Import contacts", style = MaterialTheme.typography.labelLarge)
                        }
                        NeuButton(
                            onClick = {
                                importedDraft = null
                                showCustomerEditor = true
                            },
                            primary = false,
                            modifier = Modifier.testTag("dashboard_add_party_button")
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Add party", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        if (overviewParties.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.PeopleOutline,
                    title = "No parties recorded yet",
                    subtitle = if (canManageCustomers) {
                        "Import contacts from your phone or add a party to start tracking medicine dues."
                    } else {
                        "Recorded parties and balances will appear here."
                    }
                )
            }
        } else {
            items(overviewParties, key = { "dash_party_${it.partyKey}" }) { party ->
                val statusTone = when (party.status) {
                    PartyDueStatus.UNPAID -> StatusTone.Error
                    PartyDueStatus.PARTIAL -> StatusTone.Warning
                    PartyDueStatus.PAID -> StatusTone.Success
                    PartyDueStatus.NO_ENTRIES -> StatusTone.Neutral
                }
                LedgerCard(
                    padding = 12.dp,
                    onClick = { onOpenCustomerDetail(party.partyKey) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_party_card_${party.partyKey}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ContactInitialsAvatar(name = party.displayName, size = 40.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = party.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    StatusTag(text = party.status.label, tone = statusTone)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (party.phone.isNotBlank()) {
                                        "${party.phone} · Paid ${Formatters.currency(party.totalPaidPaisa)}"
                                    } else {
                                        "No phone on file · Paid ${Formatters.currency(party.totalPaidPaisa)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = Formatters.currency(party.totalDuePaisa),
                                style = TabularBodyStyle,
                                color = if (party.totalDuePaisa > 0L) palette.accent else palette.primaryText
                            )
                            if (canManageAccounting) {
                                Spacer(modifier = Modifier.height(4.dp))
                                if (party.totalDuePaisa > 0L) {
                                    NeuButton(
                                        onClick = { paymentTarget = party },
                                        primary = false,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Collect", style = MaterialTheme.typography.labelMedium)
                                    }
                                } else {
                                    NeuButton(
                                        onClick = { onNavigateRoute(AppRoutes.transactionEntryRoute(party.partyKey)) },
                                        primary = false,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    ) {
                                        Text("Add due", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Register Activity & Filter Interface
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (filteredTransactions.isFilteringActive) {
                        "Filtered register activity (${Formatters.count(filteredTransactions.matchingTransactions.size)})"
                    } else {
                        "Recent register activity"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText,
                    modifier = Modifier.weight(1f)
                )
                if (session.hasPermission(AppPermission.VIEW_ACCOUNTING)) {
                    NeuButton(
                        onClick = { onNavigateRoute(AppRoutes.ACCOUNTING) },
                        primary = false,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Payments", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (filteredTransactions.totalActiveCount > 0 || filterCriteria.hasActiveFilter) {
            item {
                DashboardTransactionFilterCard(
                    criteria = filterCriteria,
                    filteredResult = filteredTransactions,
                    onCriteriaChange = { filterCriteria = it }
                )
            }
        }

        if (filteredTransactions.displayedTransactions.isEmpty()) {
            item {
                if (filterCriteria.hasActiveFilter) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EmptyStateCard(
                            icon = Icons.Outlined.FilterAltOff,
                            title = "No matching transactions",
                            subtitle = "Try changing the search text, widening the date range, or choosing another category."
                        )
                        NeuButton(
                            onClick = { filterCriteria = DashboardTransactionFilterCriteria() },
                            primary = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_empty_reset_filters")
                        ) {
                            Text("Reset filters", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        title = "No register entries yet",
                        subtitle = "Tap Add due to record who received medicine, its cost, paid amount, and note."
                    )
                }
            }
        } else {
            items(filteredTransactions.displayedTransactions, key = { it.id }) { tx ->
                val isPaymentReceipt = tx.transactionType == TransactionTypes.CASH_INFLOW
                val initialPaid = (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                val categoryText = tx.category.trim().ifEmpty {
                    if (isPaymentReceipt) "Due collection" else "Medicine due"
                }
                LedgerCard(
                    padding = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dashboard_tx_item_${tx.referenceNo}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .appleInsetSurface(cornerRadius = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPaymentReceipt) Icons.Outlined.CheckCircleOutline else Icons.AutoMirrored.Outlined.ReceiptLong,
                                    contentDescription = if (isPaymentReceipt) "Payment receipt" else "Medicine entry",
                                    tint = if (isPaymentReceipt) palette.success else palette.secondaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tx.partyName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (isPaymentReceipt) {
                                        "$categoryText · ${Formatters.date(tx.transactionDate)}"
                                    } else {
                                        "$categoryText · Paid ${Formatters.currency(initialPaid)} · ${Formatters.date(tx.transactionDate)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                                if (tx.notes.isNotBlank() && !isPaymentReceipt) {
                                    Text(
                                        text = tx.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.mutedText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = if (isPaymentReceipt) {
                                    Formatters.signedCurrencyDelta(tx.amountPaisa)
                                } else {
                                    Formatters.currency(tx.amountPaisa)
                                },
                                style = TabularBodyStyle,
                                color = if (isPaymentReceipt) palette.success else palette.primaryText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            StatusTag(
                                text = if (isPaymentReceipt) {
                                    "Receipt"
                                } else if (tx.outstandingPaisa > 0L) {
                                    "Due ${Formatters.currency(tx.outstandingPaisa)}"
                                } else {
                                    "Paid"
                                },
                                tone = when {
                                    isPaymentReceipt -> StatusTone.Success
                                    tx.outstandingPaisa > 0L -> StatusTone.Warning
                                    else -> StatusTone.Success
                                }
                            )
                        }
                    }
                }
            }
        }

        item {
            NeuButton(
                onClick = { showSummaryReport = true },
                primary = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_summary_report_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = "Formatted summary report",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("View formatted summary report", style = MaterialTheme.typography.labelLarge)
            }
        }

        item { CopyrightFooter() }

        if (canManageAccounting) {
            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
        }

        if (canManageAccounting) {
            FloatingActionButton(
                onClick = { onNavigateRoute(AppRoutes.TRANSACTION_ENTRY) },
                containerColor = palette.accent,
                contentColor = Color.White,
                shape = RoundedCornerShape(16.dp),
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 2.dp,
                    pressedElevation = 4.dp
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(density.screenPadding)
                    .testTag("dashboard_add_entry_fab")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Log new entry"
                )
            }
        }
    }

    if (paymentTarget != null) {
        val target = paymentTarget!!
        RecordPaymentDialog(
            party = target,
            onDismiss = { paymentTarget = null },
            onConfirmPayment = { collectedPaisa, notes, dateMillis, allowOverpay ->
                onCollectPartyPayment(
                    target.displayName,
                    target.phone,
                    collectedPaisa,
                    notes,
                    dateMillis,
                    allowOverpay
                )
                paymentTarget = null
            }
        )
    }

    if (showSummaryReport) {
        TransactionSummaryDialog(
            transactions = state.allTransactions,
            onDismiss = { showSummaryReport = false }
        )
    }

    if (showPhonePicker && contactPickerViewModel != null) {
        ContactPickerDialog(
            viewModel = contactPickerViewModel,
            onContactSelected = { details ->
                showPhonePicker = false
                importedDraft = details
                showCustomerEditor = true
            },
            onManualFallback = {
                importedDraft = null
                showCustomerEditor = true
            },
            onDismiss = { showPhonePicker = false }
        )
    }

    if (showCustomerEditor) {
        CustomerEditorDialog(
            branchId = branches.firstOrNull()?.id ?: "br_main",
            existingCustomers = customers,
            editingCustomer = null,
            importedDraft = importedDraft,
            onDismiss = {
                showCustomerEditor = false
                importedDraft = null
            },
            onSubmit = { cid, bId, name, phone, phoneType, email, srcId, srcLookup, notesText, overwriteDuplicate ->
                onSaveCustomer(cid, bId, name, phone, phoneType, email, srcId, srcLookup, notesText, overwriteDuplicate)
                showCustomerEditor = false
                importedDraft = null
            }
        )
    }

    if (noteEditorState != null) {
        QuickNoteEditorDialog(
            editorState = noteEditorState,
            onContentChanged = onNoteContentChanged,
            onToggleCompletion = onToggleEditorNoteCompletion,
            onShare = onShareEditorNote,
            onCopy = onCopyEditorNote,
            onRequestDelete = onRequestDeleteEditorNote,
            onConfirmDelete = onConfirmDeleteEditorNote,
            onDismissDelete = onDismissDeleteEditorNote,
            onFlushBackground = onFlushNoteBackground,
            onClose = onCloseNoteEditor
        )
    }
}
