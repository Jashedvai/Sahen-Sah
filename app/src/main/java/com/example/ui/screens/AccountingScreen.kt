package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.core.performance.LocalPerformanceConfig
import com.example.data.entity.BranchEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.MedicinePeriodStats
import com.example.domain.PartyDueSummary
import com.example.domain.PartyLedgerCalculator
import com.example.domain.SummaryPeriod
import com.example.domain.TransactionTypes
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuSegmentedControl
import com.example.ui.components.NeuTextField
import com.example.ui.components.RecordPaymentDialog
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.TransactionSummaryDialog
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.TabularBodyStyle
import com.example.ui.viewmodel.AccountingActionFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PaymentsHistoryComputed(
    val periodStats: MedicinePeriodStats = MedicinePeriodStats(0L, 0L, 0L, 0, 0),
    val filteredTx: List<FinancialTransactionEntity> = emptyList()
)

@Composable
fun AccountingScreen(
    session: AuthenticatedSession,
    branches: List<BranchEntity>,
    accounts: List<FinancialAccountEntity>,
    transactions: List<FinancialTransactionEntity>,
    partySummaries: List<PartyDueSummary>,
    feedback: AccountingActionFeedback,
    onOpenTransactionEntry: () -> Unit,
    onOpenCustomerDetail: (String) -> Unit = {},
    onCollectPartyPayment: (
        partyName: String,
        partyPhone: String,
        collectedPaisa: Long,
        notes: String,
        paymentDateMillis: Long,
        allowOverpayment: Boolean
    ) -> Unit,
    onReverseTransaction: (String, String) -> Unit,
    onClearFeedback: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val perfConfig = LocalPerformanceConfig.current
    var selectedPeriod by remember { mutableStateOf(SummaryPeriod.MONTHLY) }
    var reverseTarget by remember { mutableStateOf<FinancialTransactionEntity?>(null) }
    var paymentTarget by remember { mutableStateOf<PartyDueSummary?>(null) }
    var showSummaryReport by remember { mutableStateOf(false) }
    var visibleLimit by remember(selectedPeriod, perfConfig.listPageSize) {
        mutableIntStateOf(perfConfig.listPageSize)
    }

    val openDueParties = remember(partySummaries) {
        partySummaries.filter { it.totalDuePaisa > 0L }
    }

    val computed by produceState(
        initialValue = PaymentsHistoryComputed(),
        transactions,
        selectedPeriod
    ) {
        value = withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            val startMillis = when (selectedPeriod) {
                SummaryPeriod.DAILY -> Formatters.startOfTodayMillis()
                SummaryPeriod.WEEKLY -> Formatters.daysAgoMillis(6)
                SummaryPeriod.MONTHLY -> Formatters.daysAgoMillis(29)
                SummaryPeriod.YEARLY -> Formatters.daysAgoMillis(364)
            }
            val stats = PartyLedgerCalculator.computePeriodStats(transactions, startMillis, now)
            val active = PartyLedgerCalculator.activeTransactions(transactions)
                .filter { it.transactionDate >= startMillis }
            PaymentsHistoryComputed(periodStats = stats, filteredTx = active)
        }
    }

    val periodStats = computed.periodStats
    val filteredTx = computed.filteredTx
    val visibleTx = remember(filteredTx, visibleLimit) {
        if (filteredTx.size <= visibleLimit) filteredTx else filteredTx.take(visibleLimit)
    }

    val canManage = session.hasPermission(AppPermission.MANAGE_ACCOUNTING)
    val canApprove = session.hasPermission(AppPermission.APPROVE_SENSITIVE)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("accounting_screen"),
        contentPadding = PaddingValues(density.screenPadding),
        verticalArrangement = Arrangement.spacedBy(density.sectionGap)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Payments and history",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Horinadighi Branch · Collect dues and review history",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                if (canManage && branches.isNotEmpty() && accounts.isNotEmpty()) {
                    NeuButton(
                        onClick = onOpenTransactionEntry,
                        primary = true,
                        modifier = Modifier.testTag("add_transaction_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add medicine due", modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add due", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (feedback.message != null) {
            item {
                LedgerCard(padding = 12.dp, highlightBorder = !feedback.isError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = feedback.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (feedback.isError) palette.danger else palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearFeedback) { Text("Dismiss") }
                    }
                }
            }
        }

        // Open Dues Section
        item {
            Text(
                text = "Open dues (${openDueParties.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        if (openDueParties.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Payments,
                    title = "No outstanding dues",
                    subtitle = "All recorded parties are settled or no medicine entries exist yet."
                )
            }
        } else {
            items(openDueParties, key = { "open_${it.partyKey}" }, contentType = { "open_due_party" }) { party ->
                LedgerCard(
                    padding = 12.dp,
                    onClick = { onOpenCustomerDetail(party.partyKey) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = party.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.primaryText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (party.phone.isNotBlank()) {
                                    "${party.phone} · Cost ${Formatters.currency(party.totalCostPaisa)}"
                                } else {
                                    "No phone on file · Cost ${Formatters.currency(party.totalCostPaisa)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                            Text(
                                text = "Paid ${Formatters.currency(party.totalPaidPaisa)} · Due ${Formatters.currency(party.totalDuePaisa)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.accent
                            )
                        }
                        if (canManage) {
                            Spacer(modifier = Modifier.width(8.dp))
                            NeuButton(
                                onClick = { paymentTarget = party },
                                primary = true,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("record_payment_${party.displayName}")
                            ) {
                                Text("Record payment", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Period Filter & Summary
        item {
            NeuSegmentedControl(
                options = SummaryPeriod.entries,
                selected = selectedPeriod,
                labelOf = { it.label },
                onSelect = { selectedPeriod = it }
            )
        }

        item {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedPeriod.label} register summary",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.primaryText
                    )
                    StatusTag(
                        text = "${Formatters.count(periodStats.medicineEntryCount)} entries",
                        tone = StatusTone.Neutral
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                KeyValueRow("Medicine cost", Formatters.currency(periodStats.totalCostPaisa))
                KeyValueRow("Collected payments", Formatters.currency(periodStats.totalPaidPaisa), highlight = true)
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), thickness = 1.dp, color = palette.hairline)
                KeyValueRow("Remaining due from period", Formatters.currency(periodStats.remainingDuePaisa))
                Spacer(modifier = Modifier.height(12.dp))
                NeuButton(
                    onClick = { showSummaryReport = true },
                    primary = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("accounting_summary_report_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = "All transactions summary report",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("View all-transactions summary report", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Chronological Activity & Payment History
        item {
            Text(
                text = "Activity and payment history (${filteredTx.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        if (filteredTx.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Calculate,
                    title = "No records in ${selectedPeriod.label.lowercase()} range",
                    subtitle = "Medicine entries and collected payment receipts will appear here."
                )
            }
        } else {
            items(visibleTx, key = { it.id }, contentType = { "ledger_tx" }) { tx ->
                val isPaymentReceipt = tx.transactionType == TransactionTypes.CASH_INFLOW
                val paidNow = (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = tx.partyName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.primaryText
                                )
                                StatusTag(
                                    text = if (isPaymentReceipt) "Payment" else if (tx.outstandingPaisa > 0L) "Due" else "Paid",
                                    tone = when {
                                        isPaymentReceipt -> StatusTone.Success
                                        tx.outstandingPaisa > 0L -> StatusTone.Warning
                                        else -> StatusTone.Success
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${tx.referenceNo} · ${Formatters.date(tx.transactionDate)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                            if (!isPaymentReceipt) {
                                Text(
                                    text = "Paid ${Formatters.currency(paidNow)} · Due ${Formatters.currency(tx.outstandingPaisa)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (tx.outstandingPaisa > 0L) palette.accent else palette.secondaryText
                                )
                            }
                            if (tx.notes.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = tx.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.mutedText
                                )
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
                            if (canApprove) {
                                Spacer(modifier = Modifier.height(4.dp))
                                TextButton(onClick = { reverseTarget = tx }) {
                                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Reverse", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Reverse")
                                }
                            }
                        }
                    }
                }
            }
            if (filteredTx.size > visibleTx.size) {
                item(contentType = "load_more") {
                    NeuButton(
                        onClick = { visibleLimit += perfConfig.listPageSize },
                        primary = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Show more (${filteredTx.size - visibleTx.size} remaining)",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        item { CopyrightFooter() }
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

    if (reverseTarget != null) {
        ReverseTransactionDialog(
            tx = reverseTarget!!,
            onDismiss = { reverseTarget = null },
            onConfirm = { reason ->
                onReverseTransaction(reverseTarget!!.id, reason)
                reverseTarget = null
            }
        )
    }

    if (showSummaryReport) {
        TransactionSummaryDialog(
            transactions = transactions,
            onDismiss = { showSummaryReport = false }
        )
    }
}

@Composable
private fun ReverseTransactionDialog(
    tx: FinancialTransactionEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val palette = LocalNeuPalette.current
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = { Text("Reverse ${tx.referenceNo}", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Creates an offsetting reversal entry for ${Formatters.currency(tx.amountPaisa)} in the audit log.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
                NeuTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = "Reversal reason",
                    placeholder = "Duplicate entry"
                )
            }
        },
        confirmButton = {
            NeuButton(
                onClick = { onConfirm(reason) },
                enabled = reason.trim().length >= 4,
                destructive = true
            ) {
                Text("Confirm reversal", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
