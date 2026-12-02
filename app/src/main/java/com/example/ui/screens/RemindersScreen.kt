package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.format.Formatters
import com.example.data.entity.BranchEntity
import com.example.data.entity.ReminderRecordEntity
import com.example.data.repository.OperationsRepository
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PartyDueSummary
import com.example.ui.components.ContactPickerDialog
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FilterSquareChip
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuSegmentedControl
import com.example.ui.components.NeuTextField
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.TabularBodyStyle
import com.example.ui.viewmodel.ContactPickerViewModel
import com.example.ui.viewmodel.OperationsFeedback

private data class SingleReminderDraft(
    val party: PartyDueSummary,
    val channel: String,
    val language: String
)

private fun formatReminderMessage(
    partyName: String,
    outstandingPaisa: Long,
    language: String
): String {
    val amountText = Formatters.currency(outstandingPaisa)
    return if (language == "Bangla") {
        "আসসালামু আলাইকুম, $partyName। জে.এইচ. মেডিসিন (হরিণাদীঘি শাখা)-এর হিসাব অনুযায়ী আপনার বকেয়া $amountText। আপনি যদি ইতিমধ্যে পরিশোধ করে থাকেন, অনুগ্রহ করে আমাদের জানান। ধন্যবাদ।"
    } else {
        "Assalamu Alaikum, $partyName. According to our J.H. Medicine Horinadighi Branch records, your outstanding balance is $amountText. If you have already paid, please let us know. Thank you."
    }
}

@Composable
fun RemindersScreen(
    session: AuthenticatedSession,
    branches: List<BranchEntity>,
    partySummaries: List<PartyDueSummary>,
    reminders: List<ReminderRecordEntity>,
    feedback: OperationsFeedback,
    contactPickerViewModel: ContactPickerViewModel,
    onSendPartyReminder: (
        customerId: String?,
        partyName: String,
        partyPhone: String,
        outstandingPaisa: Long,
        channel: String,
        language: String,
        customMessage: String
    ) -> Unit,
    onSendBulkReminders: (
        recipients: List<OperationsRepository.BulkReminderRecipient>,
        channel: String,
        language: String
    ) -> Unit,
    onImportContactCustomer: (
        branchId: String,
        name: String,
        phone: String,
        phoneType: String,
        email: String?,
        sourceContactId: String?,
        sourceLookupKey: String?
    ) -> Unit,
    onClearFeedback: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val context = LocalContext.current

    var selectedLanguage by remember { mutableStateOf("English") }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var singleDraft by remember { mutableStateOf<SingleReminderDraft?>(null) }
    var bulkRecipients by remember { mutableStateOf<List<PartyDueSummary>?>(null) }
    var showPhonePicker by remember { mutableStateOf(false) }

    val canSend = session.hasPermission(AppPermission.SEND_REMINDERS)
    val canManageCustomers = session.hasPermission(AppPermission.MANAGE_CUSTOMERS)

    val openDueParties = remember(partySummaries) {
        partySummaries.filter { it.totalDuePaisa > 0L }
    }
    val messageableDueParties = remember(openDueParties) {
        openDueParties.filter { it.hasValidPhone }
    }
    val selectedParties = remember(messageableDueParties, selectedKeys) {
        messageableDueParties.filter { it.partyKey in selectedKeys }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("reminders_screen"),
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
                        text = "Due reminders",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Review and confirm before opening SMS or WhatsApp",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                if (canManageCustomers) {
                    NeuButton(
                        onClick = { showPhonePicker = true },
                        primary = false,
                        modifier = Modifier.testTag("reminders_import_contact_button")
                    ) {
                        Icon(Icons.Outlined.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Import", style = MaterialTheme.typography.labelLarge)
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

        item {
            NeuSegmentedControl(
                options = listOf("English", "Bangla"),
                selected = selectedLanguage,
                labelOf = { "$it template" },
                onSelect = { selectedLanguage = it }
            )
        }

        // Bulk selection controls
        if (canSend && messageableDueParties.isNotEmpty()) {
            item {
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bulk selection",
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.primaryText
                            )
                            Text(
                                text = "${selectedParties.size} of ${messageableDueParties.size} reachable parties selected",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterSquareChip(
                                label = if (selectedParties.size == messageableDueParties.size) {
                                    "Deselect all"
                                } else {
                                    "Select all with due"
                                },
                                selected = selectedParties.size == messageableDueParties.size && messageableDueParties.isNotEmpty(),
                                onClick = {
                                    selectedKeys = if (selectedParties.size == messageableDueParties.size) {
                                        emptySet()
                                    } else {
                                        messageableDueParties.map { it.partyKey }.toSet()
                                    }
                                },
                                modifier = Modifier.testTag("select_all_due_button")
                            )
                        }
                    }
                    if (selectedParties.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        NeuButton(
                            onClick = { bulkRecipients = selectedParties },
                            primary = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("send_bulk_reminders_button")
                        ) {
                            Icon(Icons.Outlined.NotificationsNone, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Review and send to selected (${selectedParties.size})",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Parties with outstanding dues (${openDueParties.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        if (openDueParties.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.NotificationsNone,
                    title = "No parties with open dues",
                    subtitle = "Parties with remaining medicine balances will appear here."
                )
            }
        } else {
            items(openDueParties, key = { it.partyKey }, contentType = { "due_party" }) { party ->
                val isSelected = party.partyKey in selectedKeys
                LedgerCard(
                    padding = 12.dp,
                    highlightBorder = isSelected,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canSend && party.hasValidPhone) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { checked ->
                                    selectedKeys = if (checked) {
                                        selectedKeys + party.partyKey
                                    } else {
                                        selectedKeys - party.partyKey
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = party.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.primaryText
                            )
                            Text(
                                text = if (party.hasValidPhone) {
                                    party.phone
                                } else if (party.phone.isNotBlank()) {
                                    "${party.phone} · Invalid phone"
                                } else {
                                    "No phone on file"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (party.hasValidPhone) palette.secondaryText else palette.warning
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = Formatters.currency(party.totalDuePaisa),
                            style = TabularBodyStyle,
                            color = palette.accent
                        )
                    }
                    if (canSend && party.hasValidPhone) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NeuButton(
                                onClick = {
                                    singleDraft = SingleReminderDraft(
                                        party = party,
                                        channel = "SMS",
                                        language = selectedLanguage
                                    )
                                },
                                primary = true,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Sms, contentDescription = "SMS", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("SMS", style = MaterialTheme.typography.labelLarge)
                            }
                            NeuButton(
                                onClick = {
                                    singleDraft = SingleReminderDraft(
                                        party = party,
                                        channel = "WhatsApp",
                                        language = selectedLanguage
                                    )
                                },
                                primary = false,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = "WhatsApp", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("WhatsApp", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Reminder history (${reminders.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        items(reminders, key = { it.id }, contentType = { "reminder_history" }) { rem ->
            LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${rem.partyName} · ${rem.channel} (${rem.language})",
                            style = MaterialTheme.typography.titleSmall,
                            color = palette.primaryText
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(rem.messagePreview, style = MaterialTheme.typography.bodySmall, color = palette.secondaryText)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(Formatters.dateTime(rem.createdAt), style = MaterialTheme.typography.bodySmall, color = palette.mutedText)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    StatusTag(
                        text = rem.deliveryStatus,
                        tone = if (rem.deliveryStatus == "Failed") StatusTone.Error else StatusTone.Accent
                    )
                }
            }
        }

        item { CopyrightFooter() }
    }

    if (singleDraft != null) {
        val draft = singleDraft!!
        SingleReminderReviewDialog(
            draft = draft,
            onDismiss = { singleDraft = null },
            onConfirm = { editedMessage ->
                onSendPartyReminder(
                    draft.party.customer?.id,
                    draft.party.displayName,
                    draft.party.phone,
                    draft.party.totalDuePaisa,
                    draft.channel,
                    draft.language,
                    editedMessage
                )
                launchMessagingIntent(
                    context = context,
                    channel = draft.channel,
                    phone = draft.party.phone,
                    message = editedMessage
                )
                singleDraft = null
            }
        )
    }

    if (bulkRecipients != null && bulkRecipients!!.isNotEmpty()) {
        val recipients = bulkRecipients!!
        BulkReminderReviewDialog(
            recipients = recipients,
            language = selectedLanguage,
            onDismiss = { bulkRecipients = null },
            onSendSingleNext = { party, channel, msg, alreadyLogged ->
                if (!alreadyLogged) {
                    val bulkPayload = recipients.map { rec ->
                        OperationsRepository.BulkReminderRecipient(
                            customerId = rec.customer?.id,
                            partyName = rec.displayName,
                            partyPhone = rec.phone,
                            outstandingPaisa = rec.totalDuePaisa,
                            message = formatReminderMessage(rec.displayName, rec.totalDuePaisa, selectedLanguage)
                        )
                    }
                    onSendBulkReminders(bulkPayload, channel, selectedLanguage)
                }
                launchMessagingIntent(
                    context = context,
                    channel = channel,
                    phone = party.phone,
                    message = msg
                )
            },
            onSendGroupSms = { channel, commonMessage ->
                val bulkPayload = recipients.map { rec ->
                    OperationsRepository.BulkReminderRecipient(
                        customerId = rec.customer?.id,
                        partyName = rec.displayName,
                        partyPhone = rec.phone,
                        outstandingPaisa = rec.totalDuePaisa,
                        message = commonMessage
                    )
                }
                onSendBulkReminders(bulkPayload, channel, selectedLanguage)
                val phoneTargets = recipients.mapNotNull { rec ->
                    val norm = PhoneNumberNormalizer.normalize(rec.phone)
                    if (norm.isValid) norm.normalizedKey else null
                }
                if (phoneTargets.isNotEmpty()) {
                    val smsUri = "smsto:${phoneTargets.joinToString(",")}".toUri()
                    val smsIntent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
                        putExtra("sms_body", commonMessage)
                    }
                    runCatching { context.startActivity(smsIntent) }.onFailure {
                        Toast.makeText(context, "No SMS app available on this device.", Toast.LENGTH_SHORT).show()
                    }
                }
                selectedKeys = emptySet()
                bulkRecipients = null
            }
        )
    }

    if (showPhonePicker) {
        ContactPickerDialog(
            viewModel = contactPickerViewModel,
            onContactSelected = { details ->
                showPhonePicker = false
                val phone = details.selectedPhone?.displayNumber.orEmpty()
                onImportContactCustomer(
                    branches.firstOrNull()?.id ?: "br_main",
                    details.displayName,
                    phone,
                    details.selectedPhone?.typeLabel ?: "Mobile",
                    details.email,
                    details.contactId,
                    details.lookupKey
                )
            },
            onManualFallback = { showPhonePicker = false },
            onDismiss = { showPhonePicker = false }
        )
    }
}

private fun launchMessagingIntent(
    context: android.content.Context,
    channel: String,
    phone: String,
    message: String
) {
    val targetPhone = PhoneNumberNormalizer.normalize(phone)
    if (channel == "SMS") {
        val smsTarget = if (targetPhone.isValid) targetPhone.normalizedKey else phone
        val smsIntent = Intent(Intent.ACTION_SENDTO, "smsto:${Uri.encode(smsTarget)}".toUri()).apply {
            putExtra("sms_body", message)
        }
        runCatching { context.startActivity(smsIntent) }.onFailure {
            Toast.makeText(context, "No SMS app available on this device.", Toast.LENGTH_SHORT).show()
        }
    } else {
        val waDigits = PhoneNumberNormalizer.whatsappDigits(phone)
        val encoded = Uri.encode(message)
        val waIntent = Intent(Intent.ACTION_VIEW, "https://wa.me/$waDigits?text=$encoded".toUri())
        runCatching { context.startActivity(waIntent) }.onFailure {
            Toast.makeText(context, "No browser or WhatsApp app found.", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun SingleReminderReviewDialog(
    draft: SingleReminderDraft,
    onDismiss: () -> Unit,
    onConfirm: (message: String) -> Unit
) {
    val palette = LocalNeuPalette.current
    var messageBody by remember(draft) {
        mutableStateOf(
            formatReminderMessage(
                partyName = draft.party.displayName,
                outstandingPaisa = draft.party.totalDuePaisa,
                language = draft.language
            )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Review ${draft.channel} reminder",
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LedgerCard(flat = true, padding = 12.dp) {
                    Text(
                        text = draft.party.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.primaryText
                    )
                    Text(
                        text = "${draft.party.phone} · Due ${Formatters.currency(draft.party.totalDuePaisa)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }

                NeuTextField(
                    value = messageBody,
                    onValueChange = { messageBody = it },
                    label = "Message (${draft.language})",
                    singleLine = false
                )

                Text(
                    text = "Confirming opens ${draft.channel} with this recipient and message. Nothing sends automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )
            }
        },
        confirmButton = {
            NeuButton(
                onClick = { onConfirm(messageBody) },
                enabled = messageBody.trim().isNotEmpty(),
                primary = true
            ) {
                Text("Open ${draft.channel}", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun BulkReminderReviewDialog(
    recipients: List<PartyDueSummary>,
    language: String,
    onDismiss: () -> Unit,
    onSendSingleNext: (party: PartyDueSummary, channel: String, message: String, alreadyLogged: Boolean) -> Unit,
    onSendGroupSms: (channel: String, commonMessage: String) -> Unit
) {
    val palette = LocalNeuPalette.current
    var channel by remember { mutableStateOf("SMS") }
    var currentIndex by remember { mutableIntStateOf(0) }
    var loggedBulk by remember { mutableStateOf(false) }

    val totalDue = remember(recipients) { recipients.sumOf { it.totalDuePaisa } }
    val activeParty = recipients.getOrNull(currentIndex)
    var currentMessage by remember(currentIndex, language, recipients) {
        mutableStateOf(
            activeParty?.let {
                formatReminderMessage(it.displayName, it.totalDuePaisa, language)
            }.orEmpty()
        )
    }
    var groupSmsBody by remember(language) {
        mutableStateOf(
            if (language == "Bangla") {
                "আসসালামু আলাইকুম। জে.এইচ. মেডিসিন (হরিণাদীঘি শাখা)-এর হিসাব অনুযায়ী আপনার বকেয়া পরিশোধের অনুরোধ করা হলো। ইতিমধ্যে পরিশোধ করে থাকলে অনুগ্রহ করে আমাদের জানান। ধন্যবাদ।"
            } else {
                "Assalamu Alaikum. This is a due reminder from J.H. Medicine Horinadighi Branch. If you have already paid, please let us know. Thank you."
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Bulk reminder review (${recipients.size})",
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NeuSegmentedControl(
                    options = listOf("SMS", "WhatsApp"),
                    selected = channel,
                    labelOf = { it },
                    onSelect = { channel = it }
                )

                LedgerCard(flat = true, padding = 12.dp) {
                    KeyValueRow("Selected parties", Formatters.count(recipients.size))
                    KeyValueRow("Combined open due", Formatters.currency(totalDue), highlight = true)
                }

                if (activeParty != null) {
                    LedgerCard(flat = true, padding = 12.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recipient ${currentIndex + 1} of ${recipients.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent
                            )
                            Text(
                                text = Formatters.currency(activeParty.totalDuePaisa),
                                style = TabularBodyStyle,
                                color = palette.primaryText
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${activeParty.displayName} · ${activeParty.phone}",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    NeuTextField(
                        value = currentMessage,
                        onValueChange = { currentMessage = it },
                        label = "Personalized message ($language)",
                        singleLine = false
                    )
                }

                if (channel == "SMS") {
                    NeuTextField(
                        value = groupSmsBody,
                        onValueChange = { groupSmsBody = it },
                        label = "Optional single group SMS text",
                        singleLine = false
                    )
                }
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (activeParty != null) {
                    NeuButton(
                        onClick = {
                            onSendSingleNext(activeParty, channel, currentMessage, loggedBulk)
                            loggedBulk = true
                            if (currentIndex + 1 < recipients.size) {
                                currentIndex += 1
                            } else {
                                onDismiss()
                            }
                        },
                        enabled = currentMessage.trim().isNotEmpty(),
                        primary = true
                    ) {
                        Text(
                            text = if (currentIndex + 1 < recipients.size) {
                                "Send ${currentIndex + 1}/${recipients.size} and next"
                            } else {
                                "Send ${currentIndex + 1}/${recipients.size} and finish"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                if (channel == "SMS" && currentIndex == 0) {
                    NeuButton(
                        onClick = { onSendGroupSms(channel, groupSmsBody) },
                        enabled = groupSmsBody.trim().isNotEmpty(),
                        primary = false
                    ) {
                        Text("Open group SMS for all (${recipients.size})", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
