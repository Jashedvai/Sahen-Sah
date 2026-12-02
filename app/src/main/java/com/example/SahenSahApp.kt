package com.example

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.network.NetworkMonitor
import com.example.core.network.OfflineSyncScheduler
import com.example.core.performance.DevicePerformanceMonitor
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.NotesRepository
import com.example.data.repository.OperationsRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.ReportExporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "sahen_sah_settings")

class SettingsPreferences(private val context: Context) {
    private val keyDarkMode = booleanPreferencesKey("dark_mode")
    private val keyThemeMode = stringPreferencesKey("theme_mode")
    private val keyAccent = stringPreferencesKey("accent_key")
    private val keyCompactDensity = booleanPreferencesKey("compact_density")
    private val keyPerformanceOverride = stringPreferencesKey("performance_override")
    private val keyLowMemoryMode = booleanPreferencesKey("low_memory_mode")
    private val keyReducedAnimations = booleanPreferencesKey("reduced_animations")
    private val keyAutoSyncOnline = booleanPreferencesKey("auto_sync_online")
    private val keyNotifyReminders = booleanPreferencesKey("notify_reminders")
    private val keyNotifyFinancialAlerts = booleanPreferencesKey("notify_financial_alerts")
    private val keyNotifyBackup = booleanPreferencesKey("notify_backup")
    private val keyNotifySync = booleanPreferencesKey("notify_sync")
    private val keyNotifyBranch = booleanPreferencesKey("notify_branch")
    private val keyAutoSaveImportedContacts = booleanPreferencesKey("auto_save_imported_contacts")
    private val keyAppLockTimeoutMinutes = intPreferencesKey("app_lock_timeout_minutes")
    private val keyAutoBackupEnabled = booleanPreferencesKey("auto_backup_enabled")
    private val keyRetentionCount = intPreferencesKey("backup_retention_count")
    private val keyContactsPermissionAsked = booleanPreferencesKey("contacts_permission_asked")
    private val keyLanguage = stringPreferencesKey("app_language")
    private val keyDateFormat = stringPreferencesKey("date_format_pattern")

    private val safeDataFlow: Flow<Preferences> = context.settingsDataStore.data.catch { exception ->
        if (exception is IOException) {
            emit(emptyPreferences())
        } else {
            throw exception
        }
    }

    val darkModeFlow: Flow<Boolean> = safeDataFlow.map { it[keyDarkMode] ?: false }
    val themeModeFlow: Flow<String> = safeDataFlow.map { prefs ->
        prefs[keyThemeMode] ?: if (prefs[keyDarkMode] == true) "dark" else "system"
    }
    val accentKeyFlow: Flow<String> = safeDataFlow.map { it[keyAccent] ?: "blue" }
    val compactDensityFlow: Flow<Boolean> = safeDataFlow.map { it[keyCompactDensity] ?: false }
    val performanceOverrideFlow: Flow<String> = safeDataFlow.map { it[keyPerformanceOverride] ?: "auto" }
    val lowMemoryModeFlow: Flow<Boolean> = safeDataFlow.map { it[keyLowMemoryMode] ?: false }
    val reducedAnimationsFlow: Flow<Boolean> = safeDataFlow.map { it[keyReducedAnimations] ?: false }
    val autoSyncOnlineFlow: Flow<Boolean> = safeDataFlow.map { it[keyAutoSyncOnline] ?: true }
    val notifyRemindersFlow: Flow<Boolean> = safeDataFlow.map { it[keyNotifyReminders] ?: true }
    val notifyFinancialAlertsFlow: Flow<Boolean> = safeDataFlow.map { it[keyNotifyFinancialAlerts] ?: true }
    val notifyBackupFlow: Flow<Boolean> = safeDataFlow.map { it[keyNotifyBackup] ?: true }
    val notifySyncFlow: Flow<Boolean> = safeDataFlow.map { it[keyNotifySync] ?: true }
    val notifyBranchFlow: Flow<Boolean> = safeDataFlow.map { it[keyNotifyBranch] ?: true }
    val autoSaveImportedContactsFlow: Flow<Boolean> = safeDataFlow.map { it[keyAutoSaveImportedContacts] ?: true }
    val appLockTimeoutMinutesFlow: Flow<Int> = safeDataFlow.map { it[keyAppLockTimeoutMinutes] ?: 0 }
    val autoBackupFlow: Flow<Boolean> = safeDataFlow.map { it[keyAutoBackupEnabled] ?: true }
    val retentionCountFlow: Flow<Int> = safeDataFlow.map { it[keyRetentionCount] ?: 10 }
    val contactsPermissionAskedFlow: Flow<Boolean> = safeDataFlow.map { it[keyContactsPermissionAsked] ?: false }
    val languageFlow: Flow<String> = safeDataFlow.map { it[keyLanguage] ?: "en" }
    val dateFormatFlow: Flow<String> = safeDataFlow.map { it[keyDateFormat] ?: "dd MMM yyyy" }

    suspend fun setDarkMode(enabled: Boolean) {
        context.settingsDataStore.edit {
            it[keyDarkMode] = enabled
            it[keyThemeMode] = if (enabled) "dark" else "light"
        }
    }

    suspend fun setThemeMode(mode: String) {
        val safe = if (mode in setOf("system", "light", "dark")) mode else "system"
        context.settingsDataStore.edit {
            it[keyThemeMode] = safe
            if (safe == "dark") it[keyDarkMode] = true
            else if (safe == "light") it[keyDarkMode] = false
        }
    }

    suspend fun setAccentKey(key: String) {
        val safe = if (key in setOf("blue", "indigo", "teal", "green")) key else "blue"
        context.settingsDataStore.edit { it[keyAccent] = safe }
    }

    suspend fun setCompactDensity(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyCompactDensity] = enabled }
    }

    suspend fun setPerformanceOverride(mode: String) {
        val safe = if (mode in setOf("auto", "balanced", "low_ram")) mode else "auto"
        context.settingsDataStore.edit { it[keyPerformanceOverride] = safe }
    }

    suspend fun setLowMemoryMode(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyLowMemoryMode] = enabled }
    }

    suspend fun setReducedAnimations(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyReducedAnimations] = enabled }
    }

    suspend fun setAutoSyncOnline(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyAutoSyncOnline] = enabled }
    }

    suspend fun setNotifyReminders(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyNotifyReminders] = enabled }
    }

    suspend fun setNotifyFinancialAlerts(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyNotifyFinancialAlerts] = enabled }
    }

    suspend fun setNotifyBackup(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyNotifyBackup] = enabled }
    }

    suspend fun setNotifySync(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyNotifySync] = enabled }
    }

    suspend fun setNotifyBranch(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyNotifyBranch] = enabled }
    }

    suspend fun setAutoSaveImportedContacts(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyAutoSaveImportedContacts] = enabled }
    }

    suspend fun setAppLockTimeoutMinutes(minutes: Int) {
        val safe = if (minutes in setOf(0, 5, 15)) minutes else 0
        context.settingsDataStore.edit { it[keyAppLockTimeoutMinutes] = safe }
    }

    suspend fun setAutoBackup(enabled: Boolean) {
        context.settingsDataStore.edit { it[keyAutoBackupEnabled] = enabled }
    }

    suspend fun setRetentionCount(count: Int) {
        context.settingsDataStore.edit { it[keyRetentionCount] = count.coerceIn(1, 50) }
    }

    suspend fun setContactsPermissionAsked(asked: Boolean = true) {
        context.settingsDataStore.edit { it[keyContactsPermissionAsked] = asked }
    }

    suspend fun setLanguage(languageCode: String) {
        val safe = if (languageCode in setOf("en", "bn")) languageCode else "en"
        context.settingsDataStore.edit { it[keyLanguage] = safe }
    }

    suspend fun setDateFormat(pattern: String) {
        val safe = if (pattern in setOf("dd MMM yyyy", "dd/MM/yyyy", "yyyy-MM-dd")) pattern else "dd MMM yyyy"
        context.settingsDataStore.edit { it[keyDateFormat] = safe }
    }
}

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val performanceMonitor by lazy { DevicePerformanceMonitor(appContext) }
    val networkMonitor by lazy { NetworkMonitor(appContext) }
    val database: SahenSahDatabase by lazy { SahenSahDatabase.getInstance(appContext) }
    val authRepository by lazy { AuthRepository(database) }
    val phoneContactsRepository by lazy { PhoneContactsRepository(appContext, performanceMonitor) }
    val accountingRepository by lazy {
        AccountingRepository(database, authRepository) {
            OfflineSyncScheduler.schedulePendingSync(appContext)
        }
    }
    val operationsRepository by lazy { OperationsRepository(database, authRepository) }
    val notesRepository by lazy { NotesRepository(database.noteDao()) }
    val securityRepository by lazy { SecurityRepository(appContext, database, authRepository, networkMonitor) }
    val reportExporter by lazy { ReportExporter(appContext) }
    val settingsPreferences by lazy { SettingsPreferences(appContext) }
}

class SahenSahApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.performanceMonitor.refresh()
            DatabaseSeeder.seedIfEmpty(container.database)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) {
            container.performanceMonitor.onTrimMemory(level)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::container.isInitialized) {
            container.performanceMonitor.onLowMemory()
        }
    }
}
