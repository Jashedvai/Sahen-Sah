package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.ViewCompact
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.format.Formatters
import com.example.data.entity.ConsentRecordEntity
import com.example.data.entity.ConsentStatuses
import com.example.data.entity.ConsentTypes
import com.example.data.entity.LegalVersions
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PartyDueSummary
import com.example.domain.RbacGuard
import com.example.ui.components.AppleSettingsRow
import com.example.ui.components.AppleSettingsSection
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.ContactInitialsAvatar
import com.example.ui.components.CopyrightFooter
import com.example.ui.components.FilterSquareChip
import com.example.ui.components.IncompleteDataBanner
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuSegmentedControl
import com.example.ui.components.NeuSwitch
import com.example.ui.components.ReauthDialog
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.navigation.AppRoutes
import com.example.ui.theme.LocalAppDensity
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.viewmodel.StorageUsageStats
import java.util.Locale

private enum class LanguageChoice(val code: String, val label: String) {
    ENGLISH("en", "English"),
    BENGALI("bn", "বাংলা");

    companion object {
        fun fromCode(code: String) = entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

private enum class DateFormatChoice(val pattern: String, val label: String) {
    READABLE("dd MMM yyyy", "15 Jan 2026"),
    SLASH("dd/MM/yyyy", "15/01/2026"),
    ISO("yyyy-MM-dd", "2026-01-15");

    companion object {
        fun fromPattern(pattern: String) = entries.firstOrNull { it.pattern == pattern } ?: READABLE
    }
}

private enum class ThemeChoice(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

private enum class PerfChoice(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    BALANCED("balanced", "Balanced"),
    LOW_RAM("low_ram", "Low-RAM");

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

private enum class AppLockChoice(val minutes: Int, val label: String) {
    OFF(0, "Off"),
    FIVE(5, "5 min"),
    FIFTEEN(15, "15 min");

    companion object {
        fun fromMinutes(minutes: Int) = entries.firstOrNull { it.minutes == minutes } ?: OFF
    }
}

// Legal documents and disclosures live in LegalDocumentDialog (LegalDialogsAndGate.kt)

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}

@Composable
fun SettingsScreen(
    session: AuthenticatedSession,
    themeMode: String,
    compactDensity: Boolean,
    language: String = "en",
    dateFormat: String = "dd MMM yyyy",
    performanceOverride: String,
    lowMemoryMode: Boolean,
    reducedAnimations: Boolean,
    autoSyncOnline: Boolean,
    notifyReminders: Boolean,
    notifyBackup: Boolean,
    notifySync: Boolean,
    autoSaveImportedContacts: Boolean,
    appLockTimeoutMinutes: Int,
    autoBackupEnabled: Boolean,
    retentionCount: Int,
    partySummaries: List<PartyDueSummary> = emptyList(),
    storageStats: StorageUsageStats,
    hardwareTierLabel: String,
    effectiveTierLabel: String,
    isNetworkOnline: Boolean,
    hasContactsPermission: Boolean,
    securityMessage: String?,
    securityMessageIsError: Boolean,
    accountingFeedbackMessage: String? = null,
    accountingFeedbackIsError: Boolean = false,
    authMessage: String? = null,
    authMessageIsError: Boolean = false,
    userConsents: List<ConsentRecordEntity> = emptyList(),
    activeOwnerCount: Int = 1,
    onSetThemeMode: (String) -> Unit,
    onSetCompactDensity: (Boolean) -> Unit,
    onSetLanguage: (String) -> Unit = {},
    onSetDateFormat: (String) -> Unit = {},
    onSetPerformanceOverride: (String) -> Unit,
    onSetLowMemoryMode: (Boolean) -> Unit,
    onSetReducedAnimations: (Boolean) -> Unit,
    onSetAutoSyncOnline: (Boolean) -> Unit,
    onSetNotifyReminders: (Boolean) -> Unit,
    onSetNotifyBackup: (Boolean) -> Unit,
    onSetNotifySync: (Boolean) -> Unit,
    onSetAutoSaveImportedContacts: (Boolean) -> Unit,
    onSetAppLockTimeoutMinutes: (Int) -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onSetRetentionCount: (Int) -> Unit,
    onRefreshStorageStats: () -> Unit,
    onClearCaches: () -> Unit,
    onExportRegister: (Boolean) -> Unit = {},
    onPurgeLedgerData: (Boolean, String) -> Unit = { _, _ -> },
    onChangePasscode: (String, String) -> Unit = { _, _ -> },
    onSetMarketingConsent: (Boolean) -> Unit = {},
    onWithdrawLegalConsent: (String) -> Unit = {},
    onDeleteAccount: (String, Boolean) -> Unit = { _, _ -> },
    onNavigateRoute: (String) -> Unit,
    onClearSecurityMessage: () -> Unit,
    onClearAccountingFeedback: () -> Unit = {},
    onClearAuthMessage: () -> Unit = {},
    onLogout: () -> Unit
) {
    val palette = LocalNeuPalette.current
    val density = LocalAppDensity.current
    val context = LocalContext.current
    var activeLegalDoc by remember { mutableStateOf<LegalDocumentType?>(null) }
    var showBranchInfoModal by remember { mutableStateOf(false) }
    var showChangePasscodeDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showConsentHistoryDialog by remember { mutableStateOf(false) }
    var showWithdrawLegalConfirm by remember { mutableStateOf(false) }
    var pendingPurgePaidOnly by remember { mutableStateOf<Boolean?>(null) }
    var reauthPurgePaidOnly by remember { mutableStateOf<Boolean?>(null) }

    val canManageSettings = session.hasPermission(AppPermission.MANAGE_SETTINGS)
    val canApproveSensitive = session.hasPermission(AppPermission.APPROVE_SENSITIVE)
    val isSoleOwner = session.role.id == RbacGuard.ROLE_OWNER_ID && activeOwnerCount <= 1
    val marketingOptedIn = remember(userConsents) {
        userConsents.firstOrNull { it.consentType == ConsentTypes.MARKETING_COMMUNICATIONS }?.status == ConsentStatuses.GRANTED
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(density.screenPadding),
        verticalArrangement = Arrangement.spacedBy(density.sectionGap)
    ) {
        if (securityMessage != null) {
            item {
                LedgerCard(padding = 12.dp, highlightBorder = !securityMessageIsError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = securityMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (securityMessageIsError) palette.danger else palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearSecurityMessage) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        if (accountingFeedbackMessage != null) {
            item {
                LedgerCard(padding = 12.dp, highlightBorder = !accountingFeedbackIsError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = accountingFeedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (accountingFeedbackIsError) palette.danger else palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearAccountingFeedback) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        if (authMessage != null) {
            item {
                LedgerCard(padding = 12.dp, highlightBorder = !authMessageIsError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = authMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (authMessageIsError) palette.danger else palette.accent,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearAuthMessage) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        if (!canManageSettings) {
            item {
                IncompleteDataBanner(
                    title = "Read-only session active",
                    message = "You can view parties, dues, payments, and display settings. Only the Owner can modify security or backup policies."
                )
            }
        }

        // 1. Account & Profile
        item {
            AppleSettingsSection(title = "Account and profile") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ContactInitialsAvatar(name = session.user.fullName, size = 48.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = session.user.fullName,
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.primaryText
                        )
                        Text(
                            text = "@${session.user.username} · Horinadighi Branch",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryText
                        )
                    }
                    StatusTag(text = session.role.name, tone = StatusTone.Accent)
                }
                AppleSettingsRow(
                    title = "Change passcode",
                    subtitle = "Update passcode with 100,000-iteration PBKDF2 protection",
                    icon = Icons.Outlined.Key,
                    showChevron = true,
                    onClick = { showChangePasscodeDialog = true },
                    modifier = Modifier.testTag("change_passcode_row")
                )
                AppleSettingsRow(
                    title = "Delete account",
                    subtitle = "Remove login credentials and consents; review ledger retention",
                    icon = Icons.Outlined.DeleteOutline,
                    iconTint = palette.danger,
                    showChevron = true,
                    onClick = { showDeleteAccountDialog = true },
                    modifier = Modifier.testTag("delete_account_row")
                )
                AppleSettingsRow(
                    title = "Sign out",
                    subtitle = "End active session",
                    icon = Icons.AutoMirrored.Outlined.Logout,
                    iconTint = palette.danger,
                    showDivider = false,
                    onClick = onLogout,
                    modifier = Modifier.testTag("logout_button")
                )
            }
        }

        // 2. Appearance (Single accent, Theme & Compact layout only)
        item {
            AppleSettingsSection(
                title = "Appearance",
                footer = "Adjust light or dark theme and row density."
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(palette.accentSoft, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.DarkMode,
                                contentDescription = "Theme",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text("Theme", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuSegmentedControl(
                        options = ThemeChoice.entries,
                        selected = ThemeChoice.fromKey(themeMode),
                        labelOf = { it.label },
                        onSelect = { onSetThemeMode(it.key) },
                        modifier = Modifier.testTag("theme_mode_segmented")
                    )
                }

                AppleSettingsRow(
                    title = "Compact layout",
                    subtitle = "Tighter card padding for smaller screens",
                    icon = Icons.Outlined.ViewCompact,
                    showDivider = false,
                    trailing = {
                        NeuSwitch(
                            checked = compactDensity,
                            onCheckedChange = onSetCompactDensity,
                            contentDescription = "Compact layout",
                            modifier = Modifier.testTag("compact_density_switch")
                        )
                    }
                )
            }
        }

        // 2b. Language & Regional Format
        item {
            AppleSettingsSection(
                title = "Language and regional format",
                footer = "Sample date display: ${Formatters.date(System.currentTimeMillis())}"
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(palette.accentSoft, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Language,
                                contentDescription = "Language",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text("Language", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuSegmentedControl(
                        options = LanguageChoice.entries,
                        selected = LanguageChoice.fromCode(language),
                        labelOf = { it.label },
                        onSelect = { onSetLanguage(it.code) },
                        modifier = Modifier.testTag("language_segmented")
                    )
                }

                AppleSettingsRow(
                    title = "Currency format",
                    subtitle = "BDT (৳) · Unified display: ৳ 1,250.00",
                    icon = Icons.Outlined.Payments,
                    trailing = {
                        StatusTag(text = "BDT", tone = StatusTone.Neutral)
                    }
                )

                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(palette.accentSoft, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.CalendarToday,
                                contentDescription = "Date format",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text("Date format", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuSegmentedControl(
                        options = DateFormatChoice.entries,
                        selected = DateFormatChoice.fromPattern(dateFormat),
                        labelOf = { it.label },
                        onSelect = { onSetDateFormat(it.pattern) },
                        modifier = Modifier.testTag("date_format_segmented")
                    )
                }
            }
        }

        // 3. Performance & Storage
        item {
            AppleSettingsSection(
                title = "Performance and storage",
                footer = "Detected hardware: $hardwareTierLabel. Active profile: $effectiveTierLabel."
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(palette.accentSoft, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Speed,
                                contentDescription = "Performance profile",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text("Performance profile", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuSegmentedControl(
                        options = PerfChoice.entries,
                        selected = PerfChoice.fromKey(performanceOverride),
                        labelOf = { it.label },
                        onSelect = { onSetPerformanceOverride(it.key) }
                    )
                }

                AppleSettingsRow(
                    title = "Low-memory mode",
                    subtitle = "Caps cache entries, chart points, and page sizes",
                    icon = Icons.Outlined.Memory,
                    trailing = {
                        NeuSwitch(
                            checked = lowMemoryMode,
                            onCheckedChange = onSetLowMemoryMode,
                            contentDescription = "Low-memory mode"
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Reduce motion",
                    subtitle = "Disables route slide transitions and chart reveal motion",
                    icon = Icons.Outlined.Speed,
                    trailing = {
                        NeuSwitch(
                            checked = reducedAnimations,
                            onCheckedChange = onSetReducedAnimations,
                            contentDescription = "Reduce motion"
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Auto-sync when online",
                    subtitle = if (isNetworkOnline) "Connected · Background queue active" else "Offline · Queued until network returns",
                    icon = Icons.Outlined.Sync,
                    trailing = {
                        NeuSwitch(
                            checked = autoSyncOnline,
                            onCheckedChange = onSetAutoSyncOnline,
                            contentDescription = "Auto-sync when online"
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Local storage and cache",
                    subtitle = "App data ${formatBytes(storageStats.totalStorageBytes)} · ${storageStats.cacheEntryCount} cached items",
                    icon = Icons.Outlined.CleaningServices,
                    showDivider = false,
                    onClick = onRefreshStorageStats,
                    trailing = {
                        TextButton(
                            onClick = onClearCaches,
                            modifier = Modifier.testTag("clear_cache_button")
                        ) {
                            Text("Clear cache")
                        }
                    }
                )
            }
        }

        // 4. Notifications
        item {
            AppleSettingsSection(
                title = "Notifications",
                footer = "Choose which due and backup notices are enabled."
            ) {
                AppleSettingsRow(
                    title = "Due reminder notices",
                    subtitle = "Reminder prompts for parties with open dues",
                    icon = Icons.Outlined.NotificationsNone,
                    trailing = {
                        NeuSwitch(
                            checked = notifyReminders,
                            onCheckedChange = onSetNotifyReminders,
                            contentDescription = "Due reminder notices"
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Backup notices",
                    subtitle = "Notify when no encrypted backup exists",
                    icon = Icons.Outlined.Backup,
                    trailing = {
                        NeuSwitch(
                            checked = notifyBackup,
                            onCheckedChange = onSetNotifyBackup,
                            contentDescription = "Backup notices"
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Offline sync notices",
                    subtitle = "Track pending offline queue updates",
                    icon = Icons.Outlined.Sync,
                    showDivider = false,
                    trailing = {
                        NeuSwitch(
                            checked = notifySync,
                            onCheckedChange = onSetNotifySync,
                            contentDescription = "Offline sync notices"
                        )
                    }
                )
            }
        }

        // 5. Contacts & Privacy
        item {
            AppleSettingsSection(
                title = "Contacts and privacy",
                footer = "Contacts are read locally via Android ContactsContract only when picking a party."
            ) {
                if (session.hasPermission(AppPermission.VIEW_CUSTOMERS)) {
                    AppleSettingsRow(
                        title = "Parties and contact import",
                        subtitle = "${Formatters.count(partySummaries.size)} tracked parties · Import from phone contacts",
                        icon = Icons.Outlined.PeopleOutline,
                        showChevron = true,
                        onClick = { onNavigateRoute(AppRoutes.CUSTOMERS) },
                        modifier = Modifier.testTag("settings_open_parties_row")
                    )
                }
                AppleSettingsRow(
                    title = "Phone contacts permission",
                    subtitle = if (hasContactsPermission) "Granted in Android settings" else "Tap to review Android permission",
                    icon = Icons.Outlined.Contacts,
                    onClick = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        runCatching { context.startActivity(intent) }
                    },
                    trailing = {
                        StatusTag(
                            text = if (hasContactsPermission) "Granted" else "Not granted",
                            tone = if (hasContactsPermission) StatusTone.Success else StatusTone.Warning
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Auto-save imported contacts",
                    subtitle = "Save imported contacts into the Parties list when adding an entry",
                    icon = Icons.Outlined.Contacts,
                    showDivider = false,
                    trailing = {
                        NeuSwitch(
                            checked = autoSaveImportedContacts,
                            onCheckedChange = onSetAutoSaveImportedContacts,
                            contentDescription = "Auto-save imported contacts"
                        )
                    }
                )
            }
        }

        // 6. Security & Audit
        item {
            AppleSettingsSection(title = "Security and audit") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .background(palette.accentSoft, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Lock,
                                contentDescription = "Session lock timeout",
                                tint = palette.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text("Session lock timeout", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                            Text("Require passcode after leaving app", style = MaterialTheme.typography.bodySmall, color = palette.secondaryText)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    NeuSegmentedControl(
                        options = AppLockChoice.entries,
                        selected = AppLockChoice.fromMinutes(appLockTimeoutMinutes),
                        labelOf = { it.label },
                        onSelect = { onSetAppLockTimeoutMinutes(it.minutes) }
                    )
                }

                if (session.hasPermission(AppPermission.MANAGE_USERS)) {
                    AppleSettingsRow(
                        title = "Users and access control",
                        subtitle = "Manage Owner and Viewer accounts",
                        icon = Icons.Outlined.PeopleOutline,
                        showChevron = true,
                        onClick = { onNavigateRoute(AppRoutes.USERS_ROLES) }
                    )
                }
                if (session.hasPermission(AppPermission.VIEW_AUDIT_LOGS)) {
                    AppleSettingsRow(
                        title = "Audit log hash chain",
                        subtitle = "Inspect tamper-evident SHA-256 history",
                        icon = Icons.Outlined.History,
                        showChevron = true,
                        showDivider = false,
                        onClick = { onNavigateRoute(AppRoutes.AUDIT_LOGS) }
                    )
                }
            }
        }

        // 7. Data & Backup
        item {
            AppleSettingsSection(
                title = "Data and backup",
                footer = "Encrypted snapshots are stored locally with AES-256-GCM integrity verification."
            ) {
                AppleSettingsRow(
                    title = "Scheduled encrypted backup",
                    subtitle = "Daily automatic snapshot protection",
                    icon = Icons.Outlined.Backup,
                    trailing = {
                        if (canManageSettings) {
                            NeuSwitch(
                                checked = autoBackupEnabled,
                                onCheckedChange = onToggleAutoBackup,
                                contentDescription = "Scheduled encrypted backup",
                                modifier = Modifier.testTag("auto_backup_switch")
                            )
                        } else {
                            StatusTag(
                                text = if (autoBackupEnabled) "Enabled" else "Manual",
                                tone = if (autoBackupEnabled) StatusTone.Success else StatusTone.Neutral
                            )
                        }
                    }
                )

                if (canManageSettings) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("Snapshot retention limit", style = MaterialTheme.typography.titleSmall, color = palette.primaryText)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 20, 30).forEach { count ->
                                FilterSquareChip(
                                    label = "$count copies",
                                    selected = retentionCount == count,
                                    onClick = { onSetRetentionCount(count) }
                                )
                            }
                        }
                    }
                }

                AppleSettingsRow(
                    title = "Export records (CSV)",
                    subtitle = "${Formatters.count(partySummaries.size)} parties · Spreadsheet-ready ledger export",
                    icon = Icons.Outlined.Description,
                    showChevron = true,
                    onClick = { onExportRegister(false) },
                    modifier = Modifier.testTag("export_register_csv")
                )

                AppleSettingsRow(
                    title = "Export records (PDF)",
                    subtitle = "Formatted Horinadighi register summary for sharing",
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    showChevron = true,
                    onClick = { onExportRegister(true) },
                    modifier = Modifier.testTag("export_register_pdf")
                )

                AppleSettingsRow(
                    title = "Backup and restore",
                    subtitle = "${formatBytes(storageStats.backupBytes)} across verified backup archives",
                    icon = Icons.Outlined.Backup,
                    showChevron = session.hasPermission(AppPermission.MANAGE_BACKUPS),
                    showDivider = canApproveSensitive,
                    onClick = if (session.hasPermission(AppPermission.MANAGE_BACKUPS)) {
                        { onNavigateRoute(AppRoutes.BACKUP_RESTORE) }
                    } else null
                )

                if (canApproveSensitive) {
                    val paidCount = remember(partySummaries) {
                        partySummaries.count { it.totalDuePaisa == 0L && it.allTransactions.isNotEmpty() }
                    }
                    AppleSettingsRow(
                        title = "Delete settled (paid) records",
                        subtitle = "$paidCount paid parties eligible · Auto safety backup created first",
                        icon = Icons.Outlined.DeleteOutline,
                        iconTint = palette.warning,
                        showChevron = true,
                        onClick = { pendingPurgePaidOnly = true },
                        modifier = Modifier.testTag("purge_paid_records_button")
                    )
                    AppleSettingsRow(
                        title = "Clear all customer and register records",
                        subtitle = "Removes all parties, medicine entries, and receipts after safety backup",
                        icon = Icons.Outlined.DeleteOutline,
                        iconTint = palette.danger,
                        showChevron = true,
                        showDivider = false,
                        onClick = { pendingPurgePaidOnly = false },
                        modifier = Modifier.testTag("purge_all_records_button")
                    )
                }
            }
        }

        // 7b. Privacy, consent & store disclosures
        item {
            AppleSettingsSection(
                title = "Privacy, consent and store disclosures",
                footer = "Marketing consent is optional and withdrawable at any time. Support or external deletion: jashed7118@gmail.com"
            ) {
                AppleSettingsRow(
                    title = "Marketing communications",
                    subtitle = "Optional promotional notices; not required to use the register",
                    icon = Icons.Outlined.MarkEmailRead,
                    trailing = {
                        NeuSwitch(
                            checked = marketingOptedIn,
                            onCheckedChange = onSetMarketingConsent,
                            contentDescription = "Marketing communications consent",
                            modifier = Modifier.testTag("marketing_consent_switch")
                        )
                    }
                )
                AppleSettingsRow(
                    title = "Consent and acknowledgement history",
                    subtitle = "${userConsents.size} stored entries · Policy v${LegalVersions.CURRENT_POLICY_VERSION}",
                    icon = Icons.Outlined.VerifiedUser,
                    showChevron = true,
                    onClick = { showConsentHistoryDialog = true },
                    modifier = Modifier.testTag("consent_history_row")
                )
                AppleSettingsRow(
                    title = "Play and App Store disclosures",
                    subtitle = "Truthful on-device storage, permissions, and encryption summary",
                    icon = Icons.Outlined.Description,
                    showChevron = true,
                    onClick = { activeLegalDoc = LegalDocumentType.STORE_DISCLOSURES },
                    modifier = Modifier.testTag("store_disclosures_row")
                )
                AppleSettingsRow(
                    title = "Withdraw legal consent",
                    subtitle = "Withdraw Privacy acknowledgement and close current session",
                    icon = Icons.Outlined.PrivacyTip,
                    iconTint = palette.warning,
                    showChevron = true,
                    showDivider = false,
                    onClick = { showWithdrawLegalConfirm = true },
                    modifier = Modifier.testTag("withdraw_legal_consent_row")
                )
            }
        }

        // 8. About
        item {
            AppleSettingsSection(title = "About") {
                AppleSettingsRow(
                    title = "J.H. Medicine",
                    subtitle = "Horinadighi Branch · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    icon = Icons.Outlined.Info
                )
                AppleSettingsRow(
                    title = "Privacy policy",
                    subtitle = "Version ${LegalVersions.CURRENT_POLICY_VERSION} · Local-first storage and contacts scope",
                    icon = Icons.Outlined.PrivacyTip,
                    showChevron = true,
                    onClick = { activeLegalDoc = LegalDocumentType.PRIVACY_POLICY }
                )
                AppleSettingsRow(
                    title = "Terms of service",
                    subtitle = "Version ${LegalVersions.CURRENT_TERMS_VERSION} · Role permissions and audit rules",
                    icon = Icons.Outlined.Gavel,
                    showChevron = true,
                    onClick = { activeLegalDoc = LegalDocumentType.TERMS_OF_SERVICE }
                )
                AppleSettingsRow(
                    title = "Branch details",
                    subtitle = "Solaiman Building, Harinadighi · jashed7118@gmail.com",
                    icon = Icons.Outlined.SupportAgent,
                    showChevron = true,
                    showDivider = false,
                    onClick = { showBranchInfoModal = true }
                )
            }
        }

        item { CopyrightFooter() }
    }

    activeLegalDoc?.let { doc ->
        LegalDocumentDialog(doc = doc, onDismiss = { activeLegalDoc = null })
    }

    if (showBranchInfoModal) {
        AlertDialog(
            onDismissRequest = { showBranchInfoModal = false },
            containerColor = palette.primarySurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text("Branch information", style = MaterialTheme.typography.titleLarge, color = palette.primaryText)
            },
            text = {
                Text(
                    text = "J.H. Medicine — Horinadighi Branch\nSolaiman Building, Harinadighi\nManaged by Jashim Uddin\nEmail: jashed7118@gmail.com\nPhone: 01812901786\nCopyright © 2026 Jashed",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
            },
            confirmButton = {
                TextButton(onClick = { showBranchInfoModal = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showChangePasscodeDialog) {
        ChangePasscodeDialog(
            onConfirm = { curr, next ->
                onChangePasscode(curr, next)
                showChangePasscodeDialog = false
            },
            onDismiss = { showChangePasscodeDialog = false }
        )
    }

    if (showDeleteAccountDialog) {
        DeleteAccountDialog(
            session = session,
            isSoleOwner = isSoleOwner,
            onConfirmDelete = { pass, wipe ->
                onDeleteAccount(pass, wipe)
                showDeleteAccountDialog = false
            },
            onDismiss = { showDeleteAccountDialog = false }
        )
    }

    if (showConsentHistoryDialog) {
        ConsentHistoryDialog(
            records = userConsents,
            onDismiss = { showConsentHistoryDialog = false }
        )
    }

    if (showWithdrawLegalConfirm) {
        ConfirmActionDialog(
            title = "Withdraw Privacy acknowledgement",
            message = "Withdrawing required Privacy Policy acknowledgement records a timestamped withdrawal and signs out of your current session immediately.",
            confirmLabel = "Withdraw and sign out",
            isDestructive = true,
            onConfirm = {
                onWithdrawLegalConsent(ConsentTypes.PRIVACY_POLICY_ACK)
                showWithdrawLegalConfirm = false
            },
            onDismiss = { showWithdrawLegalConfirm = false }
        )
    }

    if (pendingPurgePaidOnly != null) {
        val paidOnly = pendingPurgePaidOnly!!
        ConfirmActionDialog(
            title = if (paidOnly) "Delete settled records" else "Clear all register records",
            message = if (paidOnly) {
                "An encrypted PreDeleteSafety backup will be created automatically before permanently removing all paid customer profiles and settled transactions."
            } else {
                "An encrypted PreDeleteSafety backup will be created automatically before permanently clearing all customers, medicine entries, and payment receipts."
            },
            confirmLabel = "Continue",
            isDestructive = true,
            onConfirm = {
                reauthPurgePaidOnly = paidOnly
                pendingPurgePaidOnly = null
            },
            onDismiss = { pendingPurgePaidOnly = null }
        )
    }

    if (reauthPurgePaidOnly != null) {
        val paidOnly = reauthPurgePaidOnly!!
        ReauthDialog(
            title = "Owner authorization required",
            description = if (paidOnly) {
                "Enter Owner passcode to create a safety backup and delete settled (paid) records."
            } else {
                "Enter Owner passcode to create a safety backup and clear all customer and register records."
            },
            onConfirm = { passcode ->
                onPurgeLedgerData(paidOnly, passcode)
                reauthPurgePaidOnly = null
            },
            onDismiss = { reauthPurgePaidOnly = null }
        )
    }
}
