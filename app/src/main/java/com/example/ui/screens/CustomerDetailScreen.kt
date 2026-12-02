package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.format.Formatters
import com.example.data.entity.BranchEntity
import com.example.data.entity.CustomerEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PartyDueStatus
import com.example.domain.PartyDueSummary
import com.example.domain.TransactionTypes
import com.example.ui.components.ContactInitialsAvatar
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuTextField
import com.example.ui.components.RecordPaymentDialog
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.appleInsetSurface
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.TabularBodyStyle
import com.example.ui.viewmodel.AccountingActionFeedback

@Composable
fun CustomerDetailScreen(
    partyKey: String,
    session: AuthenticatedSession,
    branches: List<BranchEntity>,
    customers: List<CustomerEntity>,
    partySummaries: List<PartyDueSummary>,
    feedback: AccountingActionFeedback,
    contactsRepository: PhoneContactsRepository,
    onAddMedicineEntryForCustomer: (String) -> Unit,
    onCollectPartyPayment: (
        partyName: String,
        partyPhone: String,
        collectedPaisa: Long,
        notes: String,
        paymentDateMillis: Long,
        allowOverpayment: Boolean,
        customerId: String?
    ) -> Unit,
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
    ) -> Unit,
    onSyncCustomer: (CustomerEntity) -> Unit,
    onArchiveCustomer: (String) -> Unit,
    onPermanentlyDeleteCustomer: (
        customerId: String?,
        partyName: String,
        partyPhone: String,
        deleteTransactions: Boolean
    ) -> Unit,
    onReverseTransaction: (String, String) -> Unit,
    onOpenReminders: () -> Unit,
    onClearFeedback: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val canManageCustomers = session.hasPermission(AppPermission.MANAGE_CUSTOMERS)
    val canManageAccounting = session.hasPermission(AppPermission.MANAGE_ACCOUNTING)
    val canApprove = session.hasPermission(AppPermission.APPROVE_SENSITIVE)
    val canSendReminders = session.hasPermission(AppPermission.SEND_REMINDERS)

    val party = remember(partySummaries, partyKey) {
        partySummaries.firstOrNull { it.partyKey == partyKey }
    }

    var showPaymentDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var reverseTarget by remember { mutableStateOf<FinancialTransactionEntity?>(null) }

    if (party == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(density.screenPadding)
                .testTag("customer_detail_empty"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EmptyStateCard(
                icon = Icons.Outlined.PersonOutline,
                title = "Customer record unavailable",
                subtitle = "This party record may have been archived or deleted."
            )
            NeuButton(onClick = onBack, primary = false) {
                Text("Back to parties", style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }

    val customer = party.customer
    val statusTone = when (party.status) {
        PartyDueStatus.UNPAID -> StatusTone.Error
        PartyDueStatus.PARTIAL -> StatusTone.Warning
        PartyDueStatus.PAID -> StatusTone.Success
        PartyDueStatus.NO_ENTRIES -> StatusTone.Neutral
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customer_detail_screen"),
        contentPadding = PaddingValues(density.screenPadding),
        verticalArrangement = Arrangement.spacedBy(density.sectionGap)
    ) {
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

        // Customer Identity Card
        item {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ContactInitialsAvatar(name = party.displayName, size = 56.dp)
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = party.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                color = palette.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            StatusTag(text = party.status.label, tone = statusTone)
                        }
                        if (party.phone.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Phone,
                                    contentDescription = null,
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = buildString {
                                        append(party.phone)
                                        if (customer != null && customer.phoneType.isNotBlank()) {
                                            append(" · ${customer.phoneType}")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                            }
                        } else {
                            Text(
                                text = "No phone number on file",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedText
                            )
                        }
                        if (!customer?.email.isNullOrBlank()) {
                            Text(
                                text = customer?.email.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedText
                            )
                        }
                        if (!customer?.notes.isNullOrBlank()) {
                            Text(
                                text = customer?.notes.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                        }
                    }
                }
            }
        }

        // Balance Summary Card
        item {
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Account balance",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(12.dp))
                KeyValueRow("Total actual medicine cost", Formatters.currency(party.totalCostPaisa))
                KeyValueRow("Total paid", Formatters.currency(party.totalPaidPaisa))
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = palette.hairline)
                KeyValueRow(
                    label = "Remaining due",
                    value = Formatters.currency(party.totalDuePaisa),
                    highlight = party.totalDuePaisa > 0L
                )
                if (party.lastActivityAt > 0L) {
                    Spacer(modifier = Modifier.height(4.dp))
                    KeyValueRow("Last activity", Formatters.date(party.lastActivityAt))
                }
            }
        }

        // Primary Customer Actions (Add Cost / Record Payment / Edit / Sync / Archive / Delete)
        if (canManageAccounting || canManageCustomers || canSendReminders) {
            item {
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canManageAccounting) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NeuButton(
                                    onClick = { onAddMedicineEntryForCustomer(party.partyKey) },
                                    primary = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("detail_add_medicine_button")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add cost / payment", style = MaterialTheme.typography.labelLarge)
                                }
                                if (party.totalDuePaisa > 0L) {
                                    NeuButton(
                                        onClick = { showPaymentDialog = true },
                                        primary = false,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("detail_record_payment_button")
                                    ) {
                                        Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Record payment", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (canManageCustomers && customer != null) {
                                    TextButton(onClick = { showEditDialog = true }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit")
                                    }
                                    if (customer.sourceContactId != null && contactsRepository.hasReadContactsPermission()) {
                                        TextButton(onClick = { onSyncCustomer(customer) }) {
                                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Sync")
                                        }
                                    }
                                }
                                if (canSendReminders && party.hasValidPhone && party.totalDuePaisa > 0L) {
                                    TextButton(onClick = onOpenReminders) {
                                        Icon(Icons.Outlined.NotificationsNone, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Remind")
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (canManageCustomers && customer != null) {
                                    TextButton(onClick = { showArchiveConfirm = true }) {
                                        Text("Archive")
                                    }
                                }
                                if (canManageCustomers && canApprove) {
                                    TextButton(
                                        onClick = { showDeleteConfirm = true },
                                        modifier = Modifier.testTag("detail_delete_permanent_button")
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "Delete permanently",
                                            tint = palette.danger,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Delete", color = palette.danger)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Complete Transaction History
        item {
            Text(
                text = "Transaction history (${party.allTransactions.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        if (party.allTransactions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    title = "No transactions yet",
                    subtitle = "Tap Add cost / payment to record medicine given or money received for this party."
                )
            }
        } else {
            items(party.allTransactions, key = { it.id }, contentType = { "detail_tx" }) { tx ->
                val isPaymentReceipt = tx.transactionType == TransactionTypes.CASH_INFLOW
                val paidOnEntry = (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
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
                                    contentDescription = null,
                                    tint = if (isPaymentReceipt) palette.success else palette.secondaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (isPaymentReceipt) "Payment received" else "Medicine cost",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.primaryText
                                    )
                                    StatusTag(
                                        text = when {
                                            isPaymentReceipt -> "Receipt"
                                            tx.outstandingPaisa > 0L -> "Due ${Formatters.currency(tx.outstandingPaisa)}"
                                            else -> "Paid"
                                        },
                                        tone = when {
                                            isPaymentReceipt -> StatusTone.Success
                                            tx.outstandingPaisa > 0L -> StatusTone.Warning
                                            else -> StatusTone.Success
                                        }
                                    )
                                }
                                Text(
                                    text = "${tx.referenceNo} · ${Formatters.date(tx.transactionDate)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryText
                                )
                                if (!isPaymentReceipt) {
                                    Text(
                                        text = "Paid against entry: ${Formatters.currency(paidOnEntry)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.secondaryText
                                    )
                                }
                                if (tx.notes.isNotBlank()) {
                                    Text(
                                        text = tx.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.mutedText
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
        }

        item { CopyrightFooter() }
    }

    if (showPaymentDialog) {
        RecordPaymentDialog(
            party = party,
            onDismiss = { showPaymentDialog = false },
            onConfirmPayment = { collectedPaisa, notes, dateMillis, allowOverpay ->
                onCollectPartyPayment(
                    party.displayName,
                    party.phone,
                    collectedPaisa,
                    notes,
                    dateMillis,
                    allowOverpay,
                    customer?.id
                )
                showPaymentDialog = false
            }
        )
    }

    if (showEditDialog && customer != null && branches.isNotEmpty()) {
        CustomerEditorDialog(
            branchId = branches.first().id,
            existingCustomers = customers,
            editingCustomer = customer,
            importedDraft = null,
            onDismiss = { showEditDialog = false },
            onSubmit = { cid, bId, name, phone, phoneType, email, srcId, srcLookup, notes, overwriteDuplicate ->
                onSaveCustomer(cid, bId, name, phone, phoneType, email, srcId, srcLookup, notes, overwriteDuplicate)
                showEditDialog = false
            }
        )
    }

    if (showArchiveConfirm && customer != null) {
        AlertDialog(
            onDismissRequest = { showArchiveConfirm = false },
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Archive ${customer.name}", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
            text = {
                Text(
                    "Removes this party from the active saved contacts list while keeping past medicine entries and payment history intact.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                NeuButton(
                    onClick = {
                        showArchiveConfirm = false
                        onArchiveCustomer(customer.id)
                    },
                    destructive = true
                ) {
                    Text("Archive", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm) {
        var deleteAssociatedRecords by remember(partyKey) { mutableStateOf(true) }
        val txCount = party.allTransactions.size
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = "Permanently delete ${party.displayName}",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.primaryText
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (party.status == PartyDueStatus.PAID) {
                            "This account is settled (Paid). You can permanently remove the customer profile and all $txCount associated records from this device."
                        } else {
                            "This party has $txCount recorded entries (remaining due ${Formatters.currency(party.totalDuePaisa)}). Permanent deletion cannot be undone."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondaryText
                    )
                    if (txCount > 0 && customer != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .appleInsetSurface(cornerRadius = 12.dp)
                                .clickable { deleteAssociatedRecords = !deleteAssociatedRecords }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = deleteAssociatedRecords,
                                onCheckedChange = { deleteAssociatedRecords = it }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Also delete all $txCount associated medicine and payment records",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.primaryText
                            )
                        }
                    } else if (txCount > 0) {
                        Text(
                            text = "All $txCount associated medicine and payment records will be permanently removed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.danger
                        )
                    }
                }
            },
            confirmButton = {
                NeuButton(
                    onClick = {
                        showDeleteConfirm = false
                        onPermanentlyDeleteCustomer(
                            customer?.id,
                            party.displayName,
                            party.phone,
                            if (customer == null) true else deleteAssociatedRecords
                        )
                    },
                    destructive = true,
                    modifier = Modifier.testTag("confirm_permanent_delete_customer")
                ) {
                    Text("Delete permanently", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (reverseTarget != null) {
        val target = reverseTarget!!
        var reason by remember(target.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reverseTarget = null },
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Reverse ${target.referenceNo}", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Creates an offsetting reversal entry for ${Formatters.currency(target.amountPaisa)} in the audit log.",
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
                    onClick = {
                        onReverseTransaction(target.id, reason)
                        reverseTarget = null
                    },
                    enabled = reason.trim().length >= 4,
                    destructive = true
                ) {
                    Text("Confirm reversal", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { reverseTarget = null }) { Text("Cancel") }
            }
        )
    }
}
