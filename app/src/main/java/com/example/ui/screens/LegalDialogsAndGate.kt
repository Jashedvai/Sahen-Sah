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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.entity.LegalVersions
import com.example.domain.AuthenticatedSession
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.appleCard
import com.example.ui.components.appleInsetSurface
import com.example.ui.theme.LocalNeuPalette

enum class LegalDocumentType(
    val title: String,
    val subtitle: String,
    val body: String
) {
    PRIVACY_POLICY(
        title = "Privacy policy",
        subtitle = "Version ${LegalVersions.CURRENT_POLICY_VERSION} · Local-first Horinadighi register",
        body = """
Controller: Jashim Uddin, Sahen Sah J.H. Medicine Center — Horinadighi Branch (Solaiman Building, Harinadighi).
Contact: jashed7118@gmail.com | 01812901786

1. Local-only processing
J.H. Medicine runs as an offline due and collection register on your device. No third-party advertising SDKs, analytics trackers, or developer cloud servers receive your register or customer data.

2. Information stored on this device
• Account access: username, display name, phone number, role (Owner or Viewer), salted PBKDF2-HMAC-SHA256 passcode hash, and sign-in security counters.
• Consent history: separate timestamped records for Terms of Service acceptance, Privacy Policy acknowledgement, and optional Marketing Communications consent.
• Medicine register: customer names, phone numbers, optional emails, due totals, payments, notes, and SHA-256 audit logs.

3. Contacts permission (READ_CONTACTS)
Phone contacts are accessed only when you open the Contact Picker or refresh a linked party. Only contacts you choose are copied into the local register.

4. Security & backups
Backups use AES-256-GCM encryption inside app-private storage (files/backups). Android cloud auto-backup and device transfer of databases, preferences, backups, and exports are disabled.

5. Account deletion
Open Settings -> Account and profile -> Delete account to remove your credentials and consent records immediately, or email jashed7118@gmail.com. Retaining or wiping branch accounting history is explained clearly before confirmation.
        """.trimIndent()
    ),
    TERMS_OF_SERVICE(
        title = "Terms of service",
        subtitle = "Version ${LegalVersions.CURRENT_TERMS_VERSION} · Single-branch operation",
        body = """
1. Authorized register usage
J.H. Medicine — Horinadighi Branch is restricted to authorized store roles (Owner and read-only Viewer). Viewer accounts may inspect balances and reports but cannot create, alter, or delete records.

2. Data accuracy & responsibility
All customer profiles, medicine costs, and payment collections must reflect genuine store transactions entered or imported by the user.

3. Audit trail integrity
Every sign-in, ledger addition, payment collection, reversal, backup, and account change appends a SHA-256 linked entry in the local audit log.

4. Passcode confidentiality
Account holders must safeguard their login passcode. Failed attempts trigger automatic temporary lockouts.

5. Support and branch operator
Sahen Sah J.H. Medicine Center — Solaiman Building, Harinadighi. Email: jashed7118@gmail.com.
        """.trimIndent()
    ),
    STORE_DISCLOSURES(
        title = "Play and App Store disclosures",
        subtitle = "Data safety summary · Version ${LegalVersions.CURRENT_POLICY_VERSION}",
        body = """
Google Play Data Safety & Apple App Store Privacy Summary

• Off-device data collection: None. All ledgers, contacts imported by the user, audit logs, and backups reside locally on this device.
• Data shared with third parties: None. No ads, analytics, or crash-telemetry SDKs are included.
• Contacts access: On-demand only when picking a party via Android ContactsContract.
• Data encryption: Local backups encrypted with AES-256-GCM; passcodes hashed with PBKDF2-HMAC-SHA256.
• Cloud auto-backup exclusion: android:allowBackup is false; SQLite database, preferences, backups, and exports are excluded.
• Account deletion path: Available in Settings -> Delete account and via support email jashed7118@gmail.com.
        """.trimIndent()
    )
}

@Composable
fun LegalDocumentDialog(
    doc: LegalDocumentType,
    onDismiss: () -> Unit
) {
    val palette = LocalNeuPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.primarySurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.primaryText
                )
                Text(
                    text = doc.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = doc.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
fun LegalConsentGateScreen(
    session: AuthenticatedSession,
    errorMessage: String?,
    onSubmitDecisions: (acceptedTerms: Boolean, acknowledgedPrivacy: Boolean, marketingOptIn: Boolean) -> Unit,
    onDeclineAndSignOut: () -> Unit
) {
    val palette = LocalNeuPalette.current
    // Critical: all checkboxes strictly UNCHECKED by default.
    var termsChecked by remember(session.user.id) { mutableStateOf(false) }
    var privacyAckChecked by remember(session.user.id) { mutableStateOf(false) }
    var marketingChecked by remember(session.user.id) { mutableStateOf(false) }
    var openDoc by remember { mutableStateOf<LegalDocumentType?>(null) }

    val canProceed = termsChecked && privacyAckChecked

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.mainBackground)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .appleCard(cornerRadius = 12.dp, surfaceColor = palette.primarySurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = "Legal and privacy consent",
                        tint = palette.accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Terms and privacy review",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Signed in as ${session.user.fullName} (${session.role.name})",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                StatusTag(text = "v${LegalVersions.CURRENT_POLICY_VERSION}", tone = StatusTone.Neutral)
            }

            LedgerCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Select each option below. None are pre-selected, and each choice is stored separately with date and time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )

                Spacer(modifier = Modifier.height(16.dp))

                ConsentCheckboxCard(
                    checked = termsChecked,
                    onCheckedChange = { termsChecked = it },
                    title = "Accept Terms and Conditions",
                    badgeText = "Required",
                    badgeTone = StatusTone.Accent,
                    description = "I accept the operating rules for J.H. Medicine (Horinadighi Branch), role restrictions, and SHA-256 audit logging.",
                    linkLabel = "Read Terms of Service",
                    onOpenLink = { openDoc = LegalDocumentType.TERMS_OF_SERVICE },
                    checkboxTestTag = "consent_terms_checkbox"
                )

                Spacer(modifier = Modifier.height(12.dp))

                ConsentCheckboxCard(
                    checked = privacyAckChecked,
                    onCheckedChange = { privacyAckChecked = it },
                    title = "Acknowledge Privacy Policy",
                    badgeText = "Required",
                    badgeTone = StatusTone.Accent,
                    description = "Acknowledgement of notice: I have read how J.H. Medicine stores ledgers locally on-device, reads contacts on demand, and lets me delete my account.",
                    linkLabel = "Read Privacy Policy",
                    onOpenLink = { openDoc = LegalDocumentType.PRIVACY_POLICY },
                    checkboxTestTag = "consent_privacy_ack_checkbox"
                )

                Spacer(modifier = Modifier.height(12.dp))

                ConsentCheckboxCard(
                    checked = marketingChecked,
                    onCheckedChange = { marketingChecked = it },
                    title = "Receive promotional updates and offers",
                    badgeText = "Optional",
                    badgeTone = StatusTone.Neutral,
                    description = "Optional consent for promotional notices or product updates. Not required to use the medicine register, and withdrawable anytime in Settings.",
                    linkLabel = "View Store Disclosures",
                    onOpenLink = { openDoc = LegalDocumentType.STORE_DISCLOSURES },
                    checkboxTestTag = "consent_marketing_checkbox"
                )

                if (!errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.danger.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .border(1.dp, palette.danger.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.danger
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NeuButton(
                        onClick = onDeclineAndSignOut,
                        primary = false,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("consent_decline_button")
                    ) {
                        Text("Decline and sign out", style = MaterialTheme.typography.labelLarge)
                    }
                    NeuButton(
                        onClick = {
                            onSubmitDecisions(
                                termsChecked,
                                privacyAckChecked,
                                marketingChecked
                            )
                        },
                        enabled = canProceed,
                        primary = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("consent_continue_button")
                    ) {
                        Text("Continue", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            CopyrightFooter()
        }
    }

    openDoc?.let { doc ->
        LegalDocumentDialog(doc = doc, onDismiss = { openDoc = null })
    }
}

@Composable
private fun ConsentCheckboxCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    badgeText: String,
    badgeTone: StatusTone,
    description: String,
    linkLabel: String,
    onOpenLink: () -> Unit,
    checkboxTestTag: String
) {
    val palette = LocalNeuPalette.current
    val shape = RoundedCornerShape(12.dp)
    val surfaceColor = if (checked) palette.accentSoft else palette.secondarySurface
    val borderColor = if (checked) palette.accent.copy(alpha = 0.45f) else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (borderColor != null) {
                    Modifier.appleCard(cornerRadius = 12.dp, surfaceColor = surfaceColor, borderColor = borderColor)
                } else {
                    Modifier.appleInsetSurface(cornerRadius = 12.dp, surfaceColor = surfaceColor)
                }
            )
            .clip(shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clickable { onCheckedChange(!checked) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = palette.accent,
                    uncheckedColor = palette.secondaryText
                ),
                modifier = Modifier.testTag(checkboxTestTag)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = palette.primaryText,
                modifier = Modifier.weight(1f)
            )
            StatusTag(text = badgeText, tone = badgeTone)
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondaryText,
            modifier = Modifier.padding(start = 12.dp, end = 4.dp)
        )
        Row(
            modifier = Modifier.padding(start = 4.dp),
            horizontalArrangement = Arrangement.Start
        ) {
            TextButton(onClick = onOpenLink) {
                Icon(
                    imageVector = when {
                        linkLabel.contains("Terms") -> Icons.Outlined.Gavel
                        linkLabel.contains("Privacy") -> Icons.Outlined.PrivacyTip
                        else -> Icons.Outlined.Description
                    },
                    contentDescription = linkLabel,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.size(4.dp))
                Text(linkLabel)
            }
        }
    }
}
