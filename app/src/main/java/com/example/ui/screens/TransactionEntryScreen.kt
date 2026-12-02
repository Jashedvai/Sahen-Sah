package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.contacts.SelectedContactDetails
import com.example.core.format.Formatters
import com.example.data.entity.BranchEntity
import com.example.data.entity.CustomerEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PartyDueSummary
import com.example.domain.TransactionTypes
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IncompleteDataBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuSwitch
import com.example.ui.components.NeuTextField
import com.example.ui.components.SavedCustomerPickerDialog
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.appleInsetSurface
import com.example.ui.components.dhakaMillisToUtcPickerMillis
import com.example.ui.components.utcPickerMillisToDhakaNoon
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.ContactPickerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEntryScreen(
    session: AuthenticatedSession,
    branches: List<BranchEntity>,
    accounts: List<FinancialAccountEntity>,
    customers: List<CustomerEntity>,
    partySummaries: List<PartyDueSummary> = emptyList(),
    initialPartyKey: String? = null,
    autoSaveImportedContacts: Boolean,
    contactPickerViewModel: ContactPickerViewModel,
    onSubmitTransaction: (
        branchId: String,
        accountId: String,
        type: String,
        category: String,
        partyName: String,
        partyPhone: String,
        amountPaisa: Long,
        cogsPaisa: Long?,
        outstandingPaisa: Long,
        paymentMethod: String,
        notes: String,
        transactionDate: Long,
        customerId: String?
    ) -> Unit,
    onSaveImportedCustomer: (
        branchId: String,
        name: String,
        phone: String,
        phoneType: String,
        email: String?,
        sourceContactId: String?,
        sourceLookupKey: String?
    ) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val canManageAccounting = session.hasPermission(AppPermission.MANAGE_ACCOUNTING)
    val canManageCustomers = session.hasPermission(AppPermission.MANAGE_CUSTOMERS)

    if (!canManageAccounting) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(density.screenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            IncompleteDataBanner(
                title = "Read-only session",
                message = "Only the Owner account can add new medicine due entries."
            )
            NeuButton(onClick = onBack, primary = false) {
                Text("Return to overview", style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }

    val activeBranch = branches.firstOrNull { it.id == "br_main" } ?: branches.firstOrNull()
    val branchAccounts = remember(accounts, activeBranch) {
        accounts.filter { activeBranch != null && it.branchId == activeBranch.id && it.isActive }
    }
    val registerAccount = branchAccounts.firstOrNull { it.id == "acc_cash_main" } ?: branchAccounts.firstOrNull()

    if (activeBranch == null || registerAccount == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(density.screenPadding),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            EmptyStateCard(
                icon = Icons.Outlined.PersonOutline,
                title = "Register unavailable",
                subtitle = "Horinadighi Register is initializing. Return to the previous screen and reopen."
            )
            NeuButton(onClick = onBack, primary = false) {
                Text("Back", style = MaterialTheme.typography.labelLarge)
            }
        }
        return
    }

    val branchId = activeBranch.id
    val prelinkedParty = remember(initialPartyKey, partySummaries) {
        initialPartyKey?.let { key -> partySummaries.firstOrNull { it.partyKey == key } }
    }
    val prelinkedCustomer = remember(initialPartyKey, customers, prelinkedParty) {
        prelinkedParty?.customer ?: initialPartyKey?.let { key ->
            customers.firstOrNull { "cus:${it.id}" == key }
        }
    }
    val isLockedToCustomer = prelinkedParty != null || prelinkedCustomer != null

    var selectedCustomerId by remember(initialPartyKey, prelinkedCustomer?.id) {
        mutableStateOf(prelinkedCustomer?.id)
    }
    var partyName by remember(initialPartyKey, prelinkedParty?.displayName, prelinkedCustomer?.name) {
        mutableStateOf(prelinkedParty?.displayName ?: prelinkedCustomer?.name.orEmpty())
    }
    var partyPhone by remember(initialPartyKey, prelinkedParty?.phone, prelinkedCustomer?.displayPhone) {
        mutableStateOf(prelinkedParty?.phone ?: prelinkedCustomer?.displayPhone.orEmpty())
    }
    var costText by remember { mutableStateOf("") }
    var paidText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var entryDateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }

    var saveToDirectory by remember { mutableStateOf(false) }
    var pickedContact by remember { mutableStateOf<SelectedContactDetails?>(null) }
    var showSavedPicker by remember { mutableStateOf(false) }
    var showPhonePicker by remember { mutableStateOf(false) }

    val phoneCheck = remember(partyPhone) { PhoneNumberNormalizer.normalize(partyPhone) }
    val alreadySaved = remember(customers, branchId, phoneCheck, selectedCustomerId) {
        selectedCustomerId != null || (
            phoneCheck.isValid && phoneCheck.normalizedKey.isNotEmpty() &&
                customers.any { it.branchId == branchId && it.normalizedPhone == phoneCheck.normalizedKey }
            )
    }

    LaunchedEffect(alreadySaved) {
        if (alreadySaved) {
            saveToDirectory = false
        }
    }

    val costPaisa = remember(costText) { Formatters.parseMajorToPaisa(costText) }
    val paidPaisa = remember(paidText) {
        if (paidText.isBlank()) 0L else Formatters.parseMajorToPaisa(paidText)
    }
    val remainingDuePaisa = remember(costPaisa, paidPaisa) {
        if (costPaisa != null && paidPaisa != null) {
            (costPaisa - paidPaisa).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    val phoneError = if (partyPhone.isNotBlank() && !phoneCheck.isValid) {
        "Enter a valid phone number (01XXXXXXXXX or +8801XXXXXXXXX)."
    } else null
    val costError = if (costText.isNotBlank() && (costPaisa == null || costPaisa <= 0L)) {
        "Enter medicine cost above 0.00."
    } else null
    val paidError = when {
        paidText.isNotBlank() && (paidPaisa == null || paidPaisa < 0L) -> "Enter a valid non-negative amount."
        costPaisa != null && paidPaisa != null && paidPaisa > costPaisa ->
            "Initial payment cannot exceed medicine cost (${Formatters.currency(costPaisa)})."
        else -> null
    }

    val isValidEntry = partyName.trim().isNotEmpty() &&
        costPaisa != null &&
        costPaisa > 0L &&
        paidPaisa != null &&
        paidPaisa in 0L..costPaisa &&
        phoneError == null &&
        costError == null &&
        paidError == null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("transaction_entry_screen")
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(density.screenPadding),
            verticalArrangement = Arrangement.spacedBy(density.sectionGap)
        ) {
            // Single-branch Header Banner
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Add medicine entry",
                            style = MaterialTheme.typography.titleLarge,
                            color = palette.primaryText
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Horinadighi Branch · J.H. Medicine",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    StatusTag(text = "Horinadighi", tone = StatusTone.Accent)
                }
            }

            // Party & Contacts Integration
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Who received medicine",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.primaryText
                    )
                    if (isLockedToCustomer) {
                        StatusTag(text = "Linked customer", tone = StatusTone.Accent)
                    } else if (alreadySaved) {
                        StatusTag(text = "Saved party", tone = StatusTone.Success)
                    } else if (pickedContact != null) {
                        StatusTag(text = "Phone contact", tone = StatusTone.Accent)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                if (!isLockedToCustomer) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NeuButton(
                            onClick = { showSavedPicker = true },
                            primary = false,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("entry_pick_saved_customer")
                        ) {
                            Icon(Icons.Outlined.PersonOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Saved parties", style = MaterialTheme.typography.labelLarge)
                        }
                        NeuButton(
                            onClick = { showPhonePicker = true },
                            primary = false,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("entry_pick_phone_contact")
                        ) {
                            Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Phone contacts", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
                NeuTextField(
                    value = partyName,
                    onValueChange = {
                        partyName = it
                        selectedCustomerId = null
                    },
                    label = "Party name",
                    placeholder = "Receiver full name",
                    enabled = !isLockedToCustomer,
                    modifier = Modifier.testTag("entry_party_name_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
                NeuTextField(
                    value = partyPhone,
                    onValueChange = {
                        partyPhone = it
                        selectedCustomerId = null
                    },
                    label = "Phone number (optional)",
                    placeholder = "01XXXXXXXXX",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    errorText = phoneError,
                    enabled = !isLockedToCustomer,
                    modifier = Modifier.testTag("entry_party_phone_input")
                )

                if (canManageCustomers && partyName.isNotBlank() && !alreadySaved) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Save to parties list",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.primaryText
                            )
                            Text(
                                text = "Keep this contact for future due entries and reminders",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                        }
                        NeuSwitch(
                            checked = saveToDirectory,
                            onCheckedChange = { saveToDirectory = it },
                            contentDescription = "Save to parties list"
                        )
                    }
                }
            }

            // Medicine Cost, Initial Paid, Due, Date & Reason
            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Medicine cost and payment",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
                Spacer(modifier = Modifier.height(12.dp))
                NeuTextField(
                    value = costText,
                    onValueChange = { costText = it },
                    label = "Actual medicine cost (৳)",
                    placeholder = "0.00",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    errorText = costError,
                    modifier = Modifier.testTag("entry_amount_input")
                )
                Spacer(modifier = Modifier.height(12.dp))
                NeuTextField(
                    value = paidText,
                    onValueChange = { paidText = it },
                    label = "Amount paid now (৳)",
                    placeholder = "0.00",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    errorText = paidError,
                    modifier = Modifier.testTag("entry_paid_input")
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                        .clickable { showDatePicker = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("entry_date_selector"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarToday,
                            contentDescription = "Entry date",
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Date given",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    Text(
                        text = Formatters.date(entryDateMillis),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.primaryText
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                NeuTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = "Reason or personal note (optional)",
                    placeholder = "Why medicine was given",
                    singleLine = false,
                    modifier = Modifier.testTag("entry_notes_input")
                )

                if (costPaisa != null && costPaisa > 0L) {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    KeyValueRow("Total cost", Formatters.currency(costPaisa))
                    KeyValueRow("Paid now", Formatters.currency(paidPaisa ?: 0L))
                    KeyValueRow(
                        label = "Remaining due",
                        value = Formatters.currency(remainingDuePaisa),
                        highlight = remainingDuePaisa > 0L
                    )
                    KeyValueRow("Date", Formatters.date(entryDateMillis))
                }
            }

            CopyrightFooter()
        }

        // Sticky Bottom Bar
        HorizontalDivider(color = palette.hairline, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NeuButton(
                onClick = onBack,
                primary = false,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("transaction_entry_cancel_button")
            ) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
            NeuButton(
                onClick = {
                    val validCost = costPaisa ?: return@NeuButton
                    val cleanParty = partyName.trim()
                    val resolvedCusId = selectedCustomerId ?: customers.firstOrNull {
                        it.branchId == branchId &&
                            phoneCheck.isValid &&
                            phoneCheck.normalizedKey.isNotEmpty() &&
                            it.normalizedPhone == phoneCheck.normalizedKey
                    }?.id
                    onSubmitTransaction(
                        branchId,
                        registerAccount.id,
                        TransactionTypes.RECOGNIZED_REVENUE,
                        "Medicine due",
                        cleanParty,
                        partyPhone.trim(),
                        validCost,
                        null,
                        remainingDuePaisa,
                        registerAccount.accountType,
                        notes.trim(),
                        entryDateMillis,
                        resolvedCusId
                    )
                    if (saveToDirectory && !alreadySaved && cleanParty.isNotEmpty()) {
                        onSaveImportedCustomer(
                            branchId,
                            cleanParty,
                            partyPhone.trim(),
                            pickedContact?.selectedPhone?.typeLabel ?: "Manual",
                            pickedContact?.email,
                            pickedContact?.contactId,
                            pickedContact?.lookupKey
                        )
                    }
                    onBack()
                },
                enabled = isValidEntry,
                primary = true,
                modifier = Modifier
                    .weight(1.4f)
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("transaction_entry_submit_button")
            ) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save entry", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = dhakaMillisToUtcPickerMillis(entryDateMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { utc ->
                            entryDateMillis = utcPickerMillisToDhakaNoon(utc)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Done")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showSavedPicker) {
        SavedCustomerPickerDialog(
            customers = customers.filter { it.branchId == branchId },
            onSelectCustomer = { cus ->
                selectedCustomerId = cus.id
                partyName = cus.name
                partyPhone = cus.displayPhone
                pickedContact = null
                saveToDirectory = false
                showSavedPicker = false
            },
            onImportFromPhone = { showPhonePicker = true },
            onDismiss = { showSavedPicker = false }
        )
    }

    if (showPhonePicker) {
        ContactPickerDialog(
            viewModel = contactPickerViewModel,
            onContactSelected = { details ->
                selectedCustomerId = null
                partyName = details.displayName
                partyPhone = details.selectedPhone?.displayNumber.orEmpty()
                pickedContact = details
                saveToDirectory = canManageCustomers && autoSaveImportedContacts && !alreadySaved
                showPhonePicker = false
            },
            onManualFallback = { showPhonePicker = false },
            onDismiss = { showPhonePicker = false }
        )
    }
}
