package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.data.entity.ConsentRecordEntity
import com.example.data.entity.ConsentTypes
import com.example.domain.AuthenticatedSession
import com.example.domain.RbacGuard
import com.example.ui.components.NeuTextField
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.theme.LocalNeuPalette

@Composable
fun ChangePasscodeDialog(
    onConfirm: (currentPasscode: String, newPasscode: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var currentPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Change login passcode",
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Passcodes are protected with 100,000-iteration PBKDF2-HMAC-SHA256 hashing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
                NeuTextField(
                    value = currentPass,
                    onValueChange = {
                        currentPass = it
                        errorText = null
                    },
                    label = "Current passcode",
                    placeholder = "Enter current passcode",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.testTag("change_pass_current")
                )
                NeuTextField(
                    value = newPass,
                    onValueChange = {
                        newPass = it
                        errorText = null
                    },
                    label = "New passcode",
                    placeholder = "Minimum 6 characters",
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.testTag("change_pass_new")
                )
                NeuTextField(
                    value = confirmPass,
                    onValueChange = {
                        confirmPass = it
                        errorText = null
                    },
                    label = "Confirm new passcode",
                    placeholder = "Re-enter new passcode",
                    visualTransformation = PasswordVisualTransformation(),
                    errorText = errorText,
                    modifier = Modifier.testTag("change_pass_confirm")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmedNew = newPass.trim()
                    when {
                        currentPass.isEmpty() -> errorText = "Enter your current passcode."
                        trimmedNew.length < 6 -> errorText = "New passcode must be at least 6 characters."
                        trimmedNew != confirmPass.trim() -> errorText = "New passcodes do not match."
                        else -> onConfirm(currentPass, trimmedNew)
                    }
                },
                modifier = Modifier.testTag("change_pass_submit")
            ) {
                Text("Update passcode")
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
fun DeleteAccountDialog(
    session: AuthenticatedSession,
    isSoleOwner: Boolean,
    onConfirmDelete: (reauthPassword: String, wipeShopDataConfirmed: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var passcode by remember { mutableStateOf("") }
    var wipeShopDataConfirmed by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Delete account",
                style = MaterialTheme.typography.titleLarge,
                color = palette.danger
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Account: ${session.user.fullName} (@${session.user.username})",
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.primaryText
                )
                Text(
                    text = if (isSoleOwner) {
                        "What is deleted immediately: All login credentials, consent records, customers, medicine dues, payments, reminders, backups, and exports on this device when shop wipe is confirmed."
                    } else {
                        "What is deleted immediately: Your login credentials, user profile, all stored legal/marketing consent records, and active session.\n\nWhat is retained: Horinadighi Branch customer dues, payment receipts, and anonymized audit logs are kept for shop accounting integrity."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )

                Text(
                    text = "External deletion request: jashed7118@gmail.com",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedText
                )

                if (isSoleOwner) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.danger.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .border(1.dp, palette.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { wipeShopDataConfirmed = !wipeShopDataConfirmed }
                            .padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = wipeShopDataConfirmed,
                                onCheckedChange = { wipeShopDataConfirmed = it },
                                colors = CheckboxDefaults.colors(checkedColor = palette.danger),
                                modifier = Modifier.testTag("delete_account_wipe_checkbox")
                            )
                            Text(
                                text = "I am the sole Owner and confirm deleting all local Horinadighi shop ledger data, customers, backups, and exports along with my account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.primaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                NeuTextField(
                    value = passcode,
                    onValueChange = {
                        passcode = it
                        errorText = null
                    },
                    label = "Confirm passcode",
                    placeholder = "Enter current passcode",
                    visualTransformation = PasswordVisualTransformation(),
                    errorText = errorText,
                    modifier = Modifier.testTag("delete_account_passcode")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        passcode.isBlank() -> errorText = "Enter your current passcode to confirm."
                        isSoleOwner && !wipeShopDataConfirmed -> {
                            errorText = "Confirm shop data deletion above or add another Owner in Users first."
                        }
                        else -> onConfirmDelete(passcode, wipeShopDataConfirmed)
                    }
                },
                modifier = Modifier.testTag("delete_account_confirm")
            ) {
                Text("Delete permanently", color = palette.danger)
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
fun ConsentHistoryDialog(
    records: List<ConsentRecordEntity>,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Consent and acknowledgement history",
                style = MaterialTheme.typography.titleLarge,
                color = palette.primaryText
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (records.isEmpty()) {
                    Text(
                        text = "No consent records stored for this account yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                } else {
                    records.forEach { rec ->
                        val typeLabel = when (rec.consentType) {
                            ConsentTypes.TERMS_OF_SERVICE -> "Terms of Service"
                            ConsentTypes.PRIVACY_POLICY_ACK -> "Privacy Policy Acknowledgement"
                            ConsentTypes.MARKETING_COMMUNICATIONS -> "Marketing Communications"
                            else -> rec.consentType
                        }
                        val tone = when (rec.status) {
                            "Granted" -> StatusTone.Success
                            "Withdrawn" -> StatusTone.Warning
                            else -> StatusTone.Neutral
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.secondarySurface, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.primaryText,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusTag(text = rec.status, tone = tone)
                            }
                            Text(
                                text = "Recorded: ${Formatters.dateTime(rec.recordedAtMillis)} (${rec.timezoneId})",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                            Text(
                                text = "Version ${rec.documentVersion} · Source: ${rec.sourceMethod}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.mutedText
                            )
                            if (rec.withdrawnAtMillis != null) {
                                Text(
                                    text = "Withdrawn: ${Formatters.dateTime(rec.withdrawnAtMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.warning
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}
