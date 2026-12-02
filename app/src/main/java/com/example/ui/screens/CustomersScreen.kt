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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.contacts.SelectedContactDetails
import com.example.core.format.Formatters
import com.example.core.performance.LocalPerformanceConfig
import com.example.data.entity.BranchEntity
import com.example.data.entity.CustomerEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PartyDueStatus
import com.example.domain.PartyDueSummary
import com.example.ui.components.ContactInitialsAvatar
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterSquareChip
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuTextField
import com.example.ui.components.RecordPaymentDialog
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.AccountingActionFeedback
import com.example.ui.viewmodel.ContactPickerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private enum class PartyFilter(val label: String) {
    ALL("All"),
    UNPAID("Unpaid"),
    PARTIAL("Partially paid"),
    PAID("Paid")
}

@Composable
fun CustomersScreen(
    session: AuthenticatedSession,
    branches: List<BranchEntity>,
    customers: List<CustomerEntity>,
    partySummaries: List<PartyDueSummary>,
    feedback: AccountingActionFeedback,
    contactsRepository: PhoneContactsRepository,
    contactPickerViewModel: ContactPickerViewModel,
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
    onCollectPartyPayment: (
        partyName: String,
        partyPhone: String,
        collectedPaisa: Long,
        notes: String,
        paymentDateMillis: Long,
        allowOverpayment: Boolean,
        customerId: String?
    ) -> Unit,
    onOpenCustomerDetail: (String) -> Unit = {},
    onOpenReminders: () -> Unit,
    onOpenNewEntry: () -> Unit = {},
    onClearFeedback: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val perfConfig = LocalPerformanceConfig.current
    val canManage = session.hasPermission(AppPermission.MANAGE_CUSTOMERS)
    val canManageAccounting = session.hasPermission(AppPermission.MANAGE_ACCOUNTING)
    val canSendReminders = session.hasPermission(AppPermission.SEND_REMINDERS)

    var activeFilter by remember { mutableStateOf(PartyFilter.ALL) }
    var searchInput by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var visibleLimit by remember(activeFilter, debouncedQuery, perfConfig.listPageSize) {
        mutableIntStateOf(perfConfig.listPageSize)
    }

    var showPhonePicker by remember { mutableStateOf(false) }
    var showCustomerEditor by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var importedDraft by remember { mutableStateOf<SelectedContactDetails?>(null) }
    var archiveTarget by remember { mutableStateOf<CustomerEntity?>(null) }
    var paymentTarget by remember { mutableStateOf<PartyDueSummary?>(null) }

    LaunchedEffect(searchInput, perfConfig.searchDebounceMs) {
        delay(perfConfig.searchDebounceMs)
        debouncedQuery = searchInput.trim()
    }

    val filteredParties by produceState(
        initialValue = emptyList(),
        partySummaries,
        activeFilter,
        debouncedQuery
    ) {
        value = withContext(Dispatchers.Default) {
            val q = debouncedQuery.lowercase()
            val normQ = PhoneNumberNormalizer.normalizedKeyOrEmpty(debouncedQuery)
            partySummaries.filter { party ->
                val filterOk = when (activeFilter) {
                    PartyFilter.ALL -> true
                    PartyFilter.UNPAID -> party.status == PartyDueStatus.UNPAID
                    PartyFilter.PARTIAL -> party.status == PartyDueStatus.PARTIAL
                    PartyFilter.PAID -> party.status == PartyDueStatus.PAID
                }
                val queryOk = q.isEmpty() ||
                    party.displayName.lowercase().contains(q) ||
                    party.phone.lowercase().contains(q) ||
                    (normQ.isNotEmpty() && PhoneNumberNormalizer.normalizedKeyOrEmpty(party.phone).contains(normQ))
                filterOk && queryOk
            }
        }
    }

    val visibleParties = remember(filteredParties, visibleLimit) {
        filteredParties.take(visibleLimit)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customers_screen"),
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
                        text = "Parties",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Horinadighi Branch · Balances and contacts",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                if (canManageAccounting) {
                    NeuButton(
                        onClick = onOpenNewEntry,
                        primary = false,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                        modifier = Modifier.testTag("customers_new_entry_button")
                    ) {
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

        if (canManage) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeuButton(
                        onClick = { showPhonePicker = true },
                        primary = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("import_phone_contacts_button")
                    ) {
                        Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Import contacts", style = MaterialTheme.typography.labelLarge)
                    }
                    NeuButton(
                        onClick = {
                            editingCustomer = null
                            importedDraft = null
                            showCustomerEditor = true
                        },
                        primary = false,
                        modifier = Modifier.testTag("add_customer_manual_button")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add party", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NeuTextField(
                    value = searchInput,
                    onValueChange = { searchInput = it },
                    label = "",
                    placeholder = "Search party or phone",
                    leadingIcon = Icons.Outlined.Search,
                    modifier = Modifier.testTag("customer_directory_search")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PartyFilter.entries) { filter ->
                        FilterSquareChip(
                            label = filter.label,
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter }
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Tracked parties (${filteredParties.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        if (filteredParties.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.PersonOutline,
                    title = if (debouncedQuery.isNotEmpty()) "No matching parties" else "No parties recorded yet",
                    subtitle = if (canManage) {
                        "Import a contact from your phone or add a party to start tracking medicine dues."
                    } else {
                        "Recorded parties and balances will appear here."
                    }
                )
            }
        } else {
            items(visibleParties, key = { it.partyKey }, contentType = { "party_card" }) { party ->
                val cus = party.customer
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
                        .testTag("party_card_${party.partyKey}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ContactInitialsAvatar(name = party.displayName)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = party.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.primaryText,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusTag(text = party.status.label, tone = statusTone)
                            }
                            if (party.phone.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Phone,
                                        contentDescription = null,
                                        tint = palette.secondaryText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = party.phone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.secondaryText
                                    )
                                }
                            } else {
                                Text(
                                    text = "No phone on file",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.mutedText
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            KeyValueRow("Total cost", Formatters.currency(party.totalCostPaisa))
                            KeyValueRow("Total paid", Formatters.currency(party.totalPaidPaisa))
                            KeyValueRow(
                                "Remaining due",
                                Formatters.currency(party.totalDuePaisa),
                                highlight = party.totalDuePaisa > 0L
                            )
                        }
                    }

                    if (canManageAccounting || canManage || canSendReminders) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (canManageAccounting && party.totalDuePaisa > 0L) {
                                NeuButton(
                                    onClick = { paymentTarget = party },
                                    primary = true,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Collect", style = MaterialTheme.typography.labelMedium)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            if (canManage && cus != null && cus.sourceContactId != null && contactsRepository.hasReadContactsPermission()) {
                                TextButton(onClick = { onSyncCustomer(cus) }) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Sync")
                                }
                            }
                            if (canSendReminders && party.hasValidPhone && party.totalDuePaisa > 0L) {
                                TextButton(onClick = onOpenReminders) {
                                    Icon(Icons.Outlined.NotificationsNone, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Remind")
                                }
                            }
                            if (canManage && cus != null) {
                                TextButton(
                                    onClick = {
                                        editingCustomer = cus
                                        importedDraft = null
                                        showCustomerEditor = true
                                    }
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Edit")
                                }
                                TextButton(onClick = { archiveTarget = cus }) {
                                    Text("Archive", color = palette.danger)
                                }
                            }
                            TextButton(onClick = { onOpenCustomerDetail(party.partyKey) }) {
                                Text("Details")
                            }
                        }
                    }
                }
            }

            if (filteredParties.size > visibleParties.size) {
                item(contentType = "load_more") {
                    NeuButton(
                        onClick = { visibleLimit += perfConfig.listPageSize },
                        primary = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Show more (${filteredParties.size - visibleParties.size} remaining)")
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
                    allowOverpay,
                    target.customer?.id
                )
                paymentTarget = null
            }
        )
    }

    if (showPhonePicker) {
        ContactPickerDialog(
            viewModel = contactPickerViewModel,
            onContactSelected = { details ->
                showPhonePicker = false
                editingCustomer = null
                importedDraft = details
                showCustomerEditor = true
            },
            onManualFallback = {
                editingCustomer = null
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
            editingCustomer = editingCustomer,
            importedDraft = importedDraft,
            onDismiss = {
                showCustomerEditor = false
                editingCustomer = null
                importedDraft = null
            },
            onSubmit = { cid, bId, name, phone, phoneType, email, srcId, srcLookup, notes, overwriteDuplicate ->
                onSaveCustomer(cid, bId, name, phone, phoneType, email, srcId, srcLookup, notes, overwriteDuplicate)
                showCustomerEditor = false
                editingCustomer = null
                importedDraft = null
            }
        )
    }

    if (archiveTarget != null) {
        val target = archiveTarget!!
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Archive ${target.name}", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
            text = {
                Text(
                    "Removes this party from the saved contact list while keeping all past medicine entries and payment history intact.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                NeuButton(
                    onClick = {
                        onArchiveCustomer(target.id)
                        archiveTarget = null
                    },
                    destructive = true
                ) {
                    Text("Archive", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { archiveTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun CustomerEditorDialog(
    branchId: String,
    existingCustomers: List<CustomerEntity>,
    editingCustomer: CustomerEntity?,
    importedDraft: SelectedContactDetails?,
    onDismiss: () -> Unit,
    onSubmit: (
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
    ) -> Unit
) {
    val palette = LocalNeuPalette.current
    val isManualNew = editingCustomer == null && importedDraft == null
    var name by remember(editingCustomer, importedDraft) {
        mutableStateOf(editingCustomer?.name ?: importedDraft?.displayName.orEmpty())
    }
    var phone by remember(editingCustomer, importedDraft) {
        mutableStateOf(editingCustomer?.displayPhone ?: importedDraft?.selectedPhone?.displayNumber.orEmpty())
    }
    var phoneTouched by remember(editingCustomer, importedDraft) { mutableStateOf(false) }
    var phoneType by remember(editingCustomer, importedDraft) {
        mutableStateOf(
            editingCustomer?.phoneType
                ?: importedDraft?.selectedPhone?.typeLabel
                ?: if (importedDraft != null) "Mobile" else "Manual"
        )
    }
    var email by remember(editingCustomer, importedDraft) {
        mutableStateOf(editingCustomer?.email ?: importedDraft?.email.orEmpty())
    }
    var notes by remember(editingCustomer) {
        mutableStateOf(editingCustomer?.notes.orEmpty())
    }

    val normalizedCheck = remember(phone) { PhoneNumberNormalizer.normalize(phone) }
    val matchingDuplicate = remember(existingCustomers, branchId, normalizedCheck, editingCustomer) {
        if (!normalizedCheck.isValid || normalizedCheck.normalizedKey.isEmpty()) null
        else existingCustomers.firstOrNull {
            it.branchId == branchId &&
                it.normalizedPhone == normalizedCheck.normalizedKey &&
                it.id != editingCustomer?.id
        }
    }
    var confirmUpdateDuplicate by remember(matchingDuplicate) { mutableStateOf(false) }

    val phoneRequiredMissing = isManualNew && phone.isBlank()
    val phoneError = when {
        phone.isNotBlank() && !normalizedCheck.isValid ->
            "Enter a valid phone number (01XXXXXXXXX or +8801XXXXXXXXX)."
        phoneRequiredMissing && (phoneTouched || name.isNotBlank()) ->
            "Phone number is required when adding a party manually."
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = when {
                    editingCustomer != null -> "Edit party"
                    importedDraft != null -> "Confirm imported contact"
                    else -> "Add party"
                },
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (importedDraft != null && importedDraft.selectedPhone == null) {
                    LedgerCard(flat = true, padding = 12.dp) {
                        Text(
                            text = "This phone contact has no saved number. Add one below if available.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.warning
                        )
                    }
                }
                NeuTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = "Party name",
                    placeholder = "Full name"
                )
                NeuTextField(
                    value = phone,
                    onValueChange = {
                        phone = it
                        phoneTouched = true
                    },
                    label = if (isManualNew) "Phone number" else "Phone number (optional)",
                    placeholder = "01XXXXXXXXX",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    errorText = phoneError
                )
                if (matchingDuplicate != null) {
                    LedgerCard(flat = true, padding = 12.dp, highlightBorder = true) {
                        Text(
                            text = "Duplicate phone detected: ${matchingDuplicate.name} (${matchingDuplicate.displayPhone}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.warning
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FilterSquareChip(
                            label = if (confirmUpdateDuplicate) "Will update existing" else "Update existing",
                            selected = confirmUpdateDuplicate,
                            onClick = { confirmUpdateDuplicate = !confirmUpdateDuplicate }
                        )
                    }
                }
                NeuTextField(
                    value = phoneType,
                    onValueChange = { phoneType = it },
                    label = "Phone type",
                    placeholder = "Mobile"
                )
                NeuTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = "Email (optional)",
                    placeholder = "name@domain.com",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                )
                NeuTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = "Notes (optional)",
                    placeholder = "Personal note"
                )
            }
        },
        confirmButton = {
            val canSave = name.trim().isNotEmpty() &&
                !phoneRequiredMissing &&
                phoneError == null &&
                (matchingDuplicate == null || confirmUpdateDuplicate)

            NeuButton(
                onClick = {
                    onSubmit(
                        editingCustomer?.id,
                        branchId,
                        name,
                        phone,
                        phoneType,
                        email.takeIf { it.isNotBlank() },
                        editingCustomer?.sourceContactId ?: importedDraft?.contactId,
                        editingCustomer?.sourceLookupKey ?: importedDraft?.lookupKey,
                        notes,
                        confirmUpdateDuplicate
                    )
                },
                enabled = canSave,
                primary = true
            ) {
                Text(
                    if (confirmUpdateDuplicate) "Update existing" else "Save party",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
