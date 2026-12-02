package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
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
import com.example.core.format.Formatters
import com.example.domain.PartyDueSummary
import com.example.ui.theme.LocalNeuPalette
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Converts a DatePicker UTC midnight timestamp into noon in Asia/Dhaka for the same calendar date
 * so date formatting never shifts across midnight boundaries.
 */
fun utcPickerMillisToDhakaNoon(utcMillis: Long): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
        timeInMillis = utcMillis
    }
    return Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
        set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
        set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun dhakaMillisToUtcPickerMillis(localMillis: Long): Long {
    val localCal = Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
        timeInMillis = localMillis
    }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US).apply {
        set(Calendar.YEAR, localCal.get(Calendar.YEAR))
        set(Calendar.MONTH, localCal.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, localCal.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordPaymentDialog(
    party: PartyDueSummary,
    onDismiss: () -> Unit,
    onConfirmPayment: (
        collectedPaisa: Long,
        notes: String,
        paymentDateMillis: Long,
        allowOverpayment: Boolean
    ) -> Unit
) {
    val palette = LocalNeuPalette.current
    var amountText by remember(party.partyKey) {
        mutableStateOf(String.format(Locale.US, "%.2f", party.totalDuePaisa / 100.0))
    }
    var notes by remember(party.partyKey) { mutableStateOf("") }
    var paymentDateMillis by remember(party.partyKey) { mutableLongStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var allowOverpay by remember(party.partyKey) { mutableStateOf(false) }

    val parsedAmount = remember(amountText) { Formatters.parseMajorToPaisa(amountText) }
    val isOverpayment = parsedAmount != null && parsedAmount > party.totalDuePaisa
    val projectedDue = remember(parsedAmount, party.totalDuePaisa) {
        if (parsedAmount == null) party.totalDuePaisa
        else (party.totalDuePaisa - parsedAmount).coerceAtLeast(0L)
    }
    val amountError = when {
        amountText.isBlank() -> null
        parsedAmount == null || parsedAmount <= 0L -> "Enter an amount above 0.00"
        isOverpayment && !allowOverpay -> "Exceeds remaining due (${Formatters.currency(party.totalDuePaisa)})"
        else -> null
    }
    val canSubmit = parsedAmount != null &&
        parsedAmount > 0L &&
        (!isOverpayment || allowOverpay)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Record payment",
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LedgerCard(flat = true, padding = 12.dp) {
                    Text(
                        text = party.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = palette.primaryText
                    )
                    if (party.phone.isNotBlank()) {
                        Text(
                            text = party.phone,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    KeyValueRow("Total cost", Formatters.currency(party.totalCostPaisa))
                    KeyValueRow("Total paid", Formatters.currency(party.totalPaidPaisa))
                    KeyValueRow("Remaining due", Formatters.currency(party.totalDuePaisa), highlight = true)
                }

                NeuTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Payment amount (৳)",
                    placeholder = "0.00",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    errorText = amountError,
                    modifier = Modifier.testTag("record_payment_amount_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .appleInsetSurface(cornerRadius = 12.dp, surfaceColor = palette.secondarySurface)
                        .clickable { showDatePicker = true }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarToday,
                            contentDescription = "Payment date",
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Payment date",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    Text(
                        text = Formatters.date(paymentDateMillis),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.primaryText
                    )
                }

                NeuTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = "Note (optional)",
                    placeholder = "Installment or note",
                    singleLine = true,
                    modifier = Modifier.testTag("record_payment_notes_input")
                )

                if (isOverpayment) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .appleInsetSurface(
                                cornerRadius = 12.dp,
                                surfaceColor = palette.warning.copy(alpha = 0.10f),
                                focusColor = palette.warning.copy(alpha = 0.45f)
                            )
                            .clickable { allowOverpay = !allowOverpay }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = allowOverpay,
                            onCheckedChange = { allowOverpay = it }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Confirm overpayment above remaining due",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.primaryText
                        )
                    }
                }

                if (parsedAmount != null && parsedAmount > 0L) {
                    KeyValueRow(
                        label = "New remaining due",
                        value = Formatters.currency(projectedDue),
                        highlight = projectedDue > 0L
                    )
                }
            }
        },
        confirmButton = {
            NeuButton(
                onClick = {
                    val amt = parsedAmount ?: return@NeuButton
                    onConfirmPayment(amt, notes.trim(), paymentDateMillis, allowOverpay)
                },
                enabled = canSubmit,
                primary = true,
                modifier = Modifier.testTag("confirm_record_payment_button")
            ) {
                Text("Save payment", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = dhakaMillisToUtcPickerMillis(paymentDateMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { selectedUtc ->
                            paymentDateMillis = utcPickerMillisToDhakaNoon(selectedUtc)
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
}
