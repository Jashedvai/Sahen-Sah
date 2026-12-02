package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.SettingsPreferences
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.performance.DevicePerformanceMonitor
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BackupRecordEntity
import com.example.data.entity.RestoreRecordEntity
import com.example.data.entity.SyncQueueEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.RestorePreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class StorageUsageStats(
    val totalStorageBytes: Long = 0L,
    val backupBytes: Long = 0L,
    val cacheEntryCount: Int = 0
)

@Immutable
data class SecurityUiState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val restorePreview: RestorePreview? = null,
    val auditChainIntact: Boolean? = null,
    val auditChainCount: Int = 0
)

class SecurityViewModel(
    private val authRepository: AuthRepository,
    private val securityRepository: SecurityRepository,
    private val settingsPreferences: SettingsPreferences,
    private val performanceMonitor: DevicePerformanceMonitor? = null,
    private val appContext: android.content.Context? = null
) : ViewModel() {

    val backups: StateFlow<List<BackupRecordEntity>> = securityRepository.backupsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val restores: StateFlow<List<RestoreRecordEntity>> = securityRepository.restoresFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncQueue: StateFlow<List<SyncQueueEntity>> = combine(
        authRepository.session,
        securityRepository.syncQueueFlow
    ) { session, items ->
        items.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = combine(
        authRepository.session,
        securityRepository.auditLogsFlow
    ) { session, logs ->
        logs.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val darkMode: StateFlow<Boolean> = settingsPreferences.darkModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val themeMode: StateFlow<String> = settingsPreferences.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "system")

    val accentKey: StateFlow<String> = settingsPreferences.accentKeyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "blue")

    val compactDensity: StateFlow<Boolean> = settingsPreferences.compactDensityFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val performanceOverride: StateFlow<String> = settingsPreferences.performanceOverrideFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "auto")

    val lowMemoryMode: StateFlow<Boolean> = settingsPreferences.lowMemoryModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val reducedAnimations: StateFlow<Boolean> = settingsPreferences.reducedAnimationsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val autoSyncOnline: StateFlow<Boolean> = settingsPreferences.autoSyncOnlineFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val notifyReminders: StateFlow<Boolean> = settingsPreferences.notifyRemindersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val notifyFinancialAlerts: StateFlow<Boolean> = settingsPreferences.notifyFinancialAlertsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val notifyBackup: StateFlow<Boolean> = settingsPreferences.notifyBackupFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val notifySync: StateFlow<Boolean> = settingsPreferences.notifySyncFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val notifyBranch: StateFlow<Boolean> = settingsPreferences.notifyBranchFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val autoSaveImportedContacts: StateFlow<Boolean> = settingsPreferences.autoSaveImportedContactsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val appLockTimeoutMinutes: StateFlow<Int> = settingsPreferences.appLockTimeoutMinutesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val autoBackupEnabled: StateFlow<Boolean> = settingsPreferences.autoBackupFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val retentionCount: StateFlow<Int> = settingsPreferences.retentionCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 10)

    val language: StateFlow<String> = settingsPreferences.languageFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "en")

    val dateFormat: StateFlow<String> = settingsPreferences.dateFormatFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "dd MMM yyyy")

    private val _storageStats = MutableStateFlow(StorageUsageStats())
    val storageStats: StateFlow<StorageUsageStats> = _storageStats.asStateFlow()

    private val _uiState = MutableStateFlow(SecurityUiState())
    val uiState: StateFlow<SecurityUiState> = _uiState.asStateFlow()

    fun refreshStorageStats() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) {
                val ctx = appContext
                var backupBytes = 0L
                var totalBytes = 0L
                if (ctx != null) {
                    val backupDir = File(ctx.filesDir, "backups")
                    if (backupDir.exists()) {
                        backupBytes += backupDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                    }
                    val exportDir = File(ctx.filesDir, "exports")
                    val exportBytes = if (exportDir.exists()) {
                        exportDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                    } else 0L
                    val dbFile = ctx.getDatabasePath("sahen_sah_accounting.db")
                    val dbBytes = if (dbFile.exists()) dbFile.length() else 0L
                    val walFile = File("${dbFile.absolutePath}-wal")
                    val walBytes = if (walFile.exists()) walFile.length() else 0L
                    totalBytes = dbBytes + walBytes + backupBytes + exportBytes
                }
                StorageUsageStats(
                    totalStorageBytes = totalBytes,
                    backupBytes = backupBytes,
                    cacheEntryCount = performanceMonitor?.summaryCache?.size() ?: 0
                )
            }
            _storageStats.value = stats
        }
    }

    fun clearAllCaches(contactsRepository: PhoneContactsRepository) {
        viewModelScope.launch {
            val cleared = withContext(Dispatchers.Default) {
                val countBefore = performanceMonitor?.summaryCache?.size() ?: 0
                performanceMonitor?.summaryCache?.clear()
                contactsRepository.clearTransientCaches()
                countBefore
            }
            refreshStorageStats()
            _uiState.value = _uiState.value.copy(
                message = "Cleared $cleared cached summary entries and contact thumbnail cache.",
                isError = false
            )
        }
    }

    fun createBackup(type: String = "Manual") {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, message = null)
            val res = securityRepository.createBackup(type)
            _uiState.value = res.fold(
                onSuccess = {
                    refreshStorageStats()
                    _uiState.value.copy(
                        isBusy = false,
                        message = "Encrypted backup ${it.fileName} verified (${it.recordCount} records).",
                        isError = false
                    )
                },
                onFailure = {
                    _uiState.value.copy(
                        isBusy = false,
                        message = it.message ?: "Backup creation failed.",
                        isError = true
                    )
                }
            )
        }
    }

    fun inspectBackupForRestore(backupId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, message = null)
            val res = securityRepository.inspectBackup(backupId)
            _uiState.value = res.fold(
                onSuccess = { preview ->
                    _uiState.value.copy(
                        isBusy = false,
                        restorePreview = preview,
                        isError = false
                    )
                },
                onFailure = { err ->
                    _uiState.value.copy(
                        isBusy = false,
                        restorePreview = null,
                        message = err.message ?: "Backup verification failed.",
                        isError = true
                    )
                }
            )
        }
    }

    fun confirmRestore(backupId: String, reauthPassword: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, message = null)
            val res = securityRepository.restoreFromBackup(backupId, reauthPassword)
            _uiState.value = res.fold(
                onSuccess = { record ->
                    refreshStorageStats()
                    _uiState.value.copy(
                        isBusy = false,
                        restorePreview = null,
                        message = "Restored ${record.verifiedRecordCount} records with safety backup preserved.",
                        isError = false
                    )
                },
                onFailure = { err ->
                    _uiState.value.copy(
                        isBusy = false,
                        restorePreview = null,
                        message = err.message ?: "Restore rolled back; existing data preserved.",
                        isError = true
                    )
                }
            )
        }
    }

    fun dismissRestorePreview() {
        _uiState.value = _uiState.value.copy(restorePreview = null)
    }

    fun runManualSync() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            val batchSize = performanceMonitor?.config?.value?.syncBatchSize ?: 25
            val res = securityRepository.synchronizePendingQueue(batchSize = batchSize)
            _uiState.value = res.fold(
                onSuccess = { count ->
                    _uiState.value.copy(isBusy = false, message = "Synchronized $count queued operations.", isError = false)
                },
                onFailure = { err ->
                    _uiState.value.copy(isBusy = false, message = err.message ?: "Sync failed.", isError = true)
                }
            )
        }
    }

    fun verifyAuditChain() {
        viewModelScope.launch {
            val (intact, count) = securityRepository.verifyAuditTrailIntegrity()
            _uiState.value = _uiState.value.copy(
                auditChainIntact = intact,
                auditChainCount = count,
                message = if (intact) {
                    "Verified SHA-256 chain across $count audit entries."
                } else {
                    "Audit hash chain mismatch detected."
                },
                isError = !intact
            )
        }
    }

    fun setDarkMode(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setDarkMode(enabled) }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { settingsPreferences.setThemeMode(mode) }
    }

    fun setAccentKey(key: String) {
        viewModelScope.launch { settingsPreferences.setAccentKey(key) }
    }

    fun setCompactDensity(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setCompactDensity(enabled) }
    }

    fun setPerformanceOverride(mode: String) {
        viewModelScope.launch { settingsPreferences.setPerformanceOverride(mode) }
    }

    fun setLowMemoryMode(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setLowMemoryMode(enabled) }
    }

    fun setReducedAnimations(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setReducedAnimations(enabled) }
    }

    fun setAutoSyncOnline(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setAutoSyncOnline(enabled) }
    }

    fun setNotifyReminders(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setNotifyReminders(enabled) }
    }

    fun setNotifyFinancialAlerts(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setNotifyFinancialAlerts(enabled) }
    }

    fun setNotifyBackup(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setNotifyBackup(enabled) }
    }

    fun setNotifySync(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setNotifySync(enabled) }
    }

    fun setNotifyBranch(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setNotifyBranch(enabled) }
    }

    fun setAutoSaveImportedContacts(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setAutoSaveImportedContacts(enabled) }
    }

    fun setAppLockTimeoutMinutes(minutes: Int) {
        viewModelScope.launch { settingsPreferences.setAppLockTimeoutMinutes(minutes) }
    }

    fun setAutoBackup(enabled: Boolean) {
        viewModelScope.launch { settingsPreferences.setAutoBackup(enabled) }
    }

    fun setRetentionCount(count: Int) {
        viewModelScope.launch { settingsPreferences.setRetentionCount(count) }
    }

    fun setLanguage(languageCode: String) {
        viewModelScope.launch { settingsPreferences.setLanguage(languageCode) }
    }

    fun setDateFormat(pattern: String) {
        viewModelScope.launch { settingsPreferences.setDateFormat(pattern) }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val securityRepository: SecurityRepository,
        private val settingsPreferences: SettingsPreferences,
        private val performanceMonitor: DevicePerformanceMonitor? = null,
        private val appContext: android.content.Context? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SecurityViewModel(authRepository, securityRepository, settingsPreferences, performanceMonitor, appContext) as T
        }
    }
}
