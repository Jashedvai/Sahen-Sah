package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
import com.example.core.format.Formatters
import com.example.data.entity.BackupRecordEntity
import com.example.data.entity.RestoreRecordEntity
import com.example.data.entity.SyncQueueEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IncompleteDataBanner
import com.example.ui.components.KeyValueRow
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.ReauthDialog
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.SecurityUiState

@Composable
fun BackupRestoreScreen(
    session: AuthenticatedSession,
    backups: List<BackupRecordEntity>,
    restores: List<RestoreRecordEntity>,
    syncQueue: List<SyncQueueEntity>,
    autoBackupEnabled: Boolean,
    retentionCount: Int,
    uiState: SecurityUiState,
    isNetworkOnline: Boolean = true,
    performanceTierLabel: String? = null,
    onCreateBackup: (String) -> Unit,
    onInspectBackup: (String) -> Unit,
    onConfirmRestore: (String, String) -> Unit,
    onDismissPreview: () -> Unit,
    onRunSync: () -> Unit,
    onClearMessage: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var pendingReauthBackupId by remember { mutableStateOf<String?>(null) }
    val pendingCount = remember(syncQueue) { syncQueue.count { it.status != "Synced" } }

    val canBackup = session.hasPermission(AppPermission.MANAGE_BACKUPS)
    val canRestore = session.hasPermission(AppPermission.RESTORE_BACKUPS)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("backup_restore_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Backup, restore, and sync",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.primaryText
                    )
                    Text(
                        text = "AES-256-GCM encrypted backups with SHA-256 verification and atomic restore",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
                if (canBackup) {
                    NeuButton(
                        onClick = { onCreateBackup("Manual") },
                        enabled = !uiState.isBusy,
                        primary = true,
                        modifier = Modifier.testTag("create_backup_button")
                    ) {
                        Icon(Icons.Outlined.Backup, contentDescription = "Create backup", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Backup", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (uiState.message != null) {
            item {
                LedgerCard(padding = 12.dp, highlightBorder = !uiState.isError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isError) palette.danger else palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearMessage) { Text("Dismiss") }
                    }
                }
            }
        }

        // Status summary cards (varied width)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LedgerCard(modifier = Modifier.weight(1.25f)) {
                    Text("Backup policy", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                    Spacer(modifier = Modifier.height(8.dp))
                    KeyValueRow("Scheduled backup", if (autoBackupEnabled) "Enabled" else "Manual only")
                    KeyValueRow("Retention policy", "$retentionCount snapshots")
                    KeyValueRow("Last verified", backups.firstOrNull()?.let { Formatters.date(it.createdAt) } ?: "None")
                    KeyValueRow("Connectivity", if (isNetworkOnline) "Online" else "Offline deferred")
                    if (!performanceTierLabel.isNullOrBlank()) {
                        KeyValueRow("Device profile", performanceTierLabel)
                    }
                }
                LedgerCard(modifier = Modifier.weight(1f)) {
                    Text("Offline sync queue", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = Formatters.count(pendingCount),
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (pendingCount > 0) palette.accent else palette.primaryText
                    )
                    Text(
                        text = if (isNetworkOnline) "Idempotent pending records" else "Waiting for connectivity",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    NeuButton(
                        onClick = onRunSync,
                        enabled = !uiState.isBusy,
                        primary = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_sync_button")
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = "Sync now", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sync", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item {
            Text(
                "Encrypted backup versions (${backups.size})",
                style = MaterialTheme.typography.titleMedium,
                color = palette.primaryText
            )
        }

        if (backups.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Outlined.Backup,
                    title = "No backups created yet",
                    subtitle = "Create an encrypted snapshot before major ledger adjustments or restoration."
                )
            }
        } else {
            items(backups, key = { it.id }, contentType = { "backup_item" }) { bak ->
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(bak.fileName, style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                                StatusTag(text = bak.backupType, tone = StatusTone.Neutral)
                                StatusTag(text = bak.status, tone = StatusTone.Success)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "${bak.recordCount} records  |  Total ${Formatters.currency(bak.totalAmountChecksumPaisa)}  |  ${bak.encryptionAlgorithm}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                            Text(
                                "SHA-256: ${bak.checksumSha256.take(16)}...  |  ${Formatters.dateTime(bak.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedText
                            )
                        }
                        if (canRestore) {
                            Spacer(modifier = Modifier.width(8.dp))
                            NeuButton(
                                onClick = { onInspectBackup(bak.id) },
                                enabled = !uiState.isBusy,
                                primary = false,
                                modifier = Modifier.testTag("restore_inspect_${bak.id}")
                            ) {
                                Icon(Icons.Outlined.Restore, contentDescription = "Verify and restore", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Verify", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        if (restores.isNotEmpty()) {
            item {
                Text(
                    "Restoration reports (${restores.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.primaryText
                )
            }
            items(restores, key = { it.id }, contentType = { "restore_item" }) { res ->
                LedgerCard(padding = 12.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.backupFileName, style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                            Text(
                                res.discrepancyNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.secondaryText
                            )
                            Text(
                                "By ${res.restoredByName}  |  ${Formatters.dateTime(res.restoredAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.mutedText
                            )
                        }
                        StatusTag(
                            text = res.status,
                            tone = if (res.status == "Completed") StatusTone.Success else StatusTone.Error
                        )
                    }
                }
            }
        }

        item { CopyrightFooter() }
    }

    // Step 1: Restore Preview & Integrity Warning Dialog
    if (uiState.restorePreview != null) {
        val preview = uiState.restorePreview
        AlertDialog(
            onDismissRequest = onDismissPreview,
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Backup verification preview", style = MaterialTheme.typography.titleLarge, color = palette.primaryText) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.VerifiedUser,
                            contentDescription = "Verified",
                            tint = palette.success
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "AES-256-GCM decryption and SHA-256 checksum passed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.primaryText
                        )
                    }
                    KeyValueRow("File", preview.fileName)
                    KeyValueRow("Backup date", Formatters.dateTime(preview.createdAt))
                    KeyValueRow("Branch", "Horinadighi (${Formatters.count(preview.branchCount)})")
                    KeyValueRow("Total records", Formatters.count(preview.recordCount))
                    KeyValueRow("Financial total", Formatters.currency(preview.totalFinancialAmountPaisa), highlight = true)
                    IncompleteDataBanner(
                        title = "Overwrite warning",
                        message = "Restoring replaces active records atomically. A safety backup of your current database will be created automatically before restoration."
                    )
                }
            },
            confirmButton = {
                NeuButton(
                    onClick = {
                        val bId = preview.backupId
                        onDismissPreview()
                        pendingReauthBackupId = bId
                    },
                    primary = true,
                    modifier = Modifier.testTag("proceed_restore_button")
                ) {
                    Text("Proceed to restore", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPreview) { Text("Cancel") }
            }
        )
    }

    // Step 2: Re-authentication Dialog required for critical restoration
    if (pendingReauthBackupId != null) {
        ReauthDialog(
            title = "Authorize database restore",
            description = "Enter your Owner passcode to confirm atomic restoration.",
            onConfirm = { passcode ->
                val bId = pendingReauthBackupId!!
                pendingReauthBackupId = null
                onConfirmRestore(bId, passcode)
            },
            onDismiss = { pendingReauthBackupId = null }
        )
    }
}
