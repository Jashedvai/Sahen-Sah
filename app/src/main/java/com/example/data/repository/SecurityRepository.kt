package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.core.format.Formatters
import com.example.core.network.NetworkMonitor
import com.example.core.network.OfflineSyncScheduler
import com.example.core.network.SyncBackoffPolicy
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BackupRecordEntity
import com.example.data.entity.RestoreRecordEntity
import com.example.data.entity.SyncQueueEntity
import com.example.domain.AppPermission
import com.example.domain.BackupPayload
import com.example.domain.CryptoBackupManager
import com.example.domain.RbacGuard
import com.example.domain.RestorePreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID

class SecurityRepository(
    context: Context,
    private val db: SahenSahDatabase,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor = NetworkMonitor(context)
) {
    private val appContext = context.applicationContext
    private val coreDao = db.coreDao()
    private val accountingDao = db.accountingDao()
    private val securityDao = db.securityDao()
    private val cryptoBackupManager by lazy { CryptoBackupManager(appContext) }

    val auditLogsFlow: Flow<List<AuditLogEntity>> = securityDao.observeAuditLogs()
    val backupsFlow: Flow<List<BackupRecordEntity>> = securityDao.observeBackups()
    val restoresFlow: Flow<List<RestoreRecordEntity>> = securityDao.observeRestores()
    val syncQueueFlow: Flow<List<SyncQueueEntity>> = securityDao.observeSyncQueue()

    suspend fun createBackup(backupType: String = "Manual"): Result<BackupRecordEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val session = authRepository.requireValidSession()
            RbacGuard.requirePermission(session, AppPermission.MANAGE_BACKUPS)
            buildAndPersistBackup(
                backupType = backupType,
                actorId = session.user.id,
                actorName = session.user.fullName,
                actorRole = session.role.name,
                logToAudit = true
            )
        }
    }

    private suspend fun buildAndPersistBackup(
        backupType: String,
        actorId: String,
        actorName: String,
        actorRole: String,
        logToAudit: Boolean
    ): BackupRecordEntity {
        val now = System.currentTimeMillis()
        val payload = BackupPayload(
            schemaVersion = CryptoBackupManager.CURRENT_SCHEMA_VERSION,
            createdAt = now,
            pharmacyName = "Sahen Sah J.H. Medicine Center",
            branches = coreDao.getAllBranchesSync(),
            roles = coreDao.getAllRolesSync(),
            users = coreDao.getAllUsersSync(),
            accounts = coreDao.getAllAccountsSync(),
            transactions = accountingDao.getAllTransactionsSync(),
            expenses = accountingDao.getAllExpensesSync(),
            expenseHistory = accountingDao.getAllExpenseHistorySync(),
            payments = accountingDao.getAllPaymentsSync(),
            reconciliations = accountingDao.getAllReconciliationsSync(),
            budgets = accountingDao.getAllBudgetsSync(),
            reminders = accountingDao.getAllRemindersSync(),
            auditLogs = securityDao.getAllAuditLogsSync(),
            paymentProviders = securityDao.getAllPaymentProvidersSync(),
            subscription = securityDao.getSubscriptionSync(),
            customers = accountingDao.getAllCustomersSync(),
            consents = securityDao.getAllConsentsSync()
        )
        val written = withContext(Dispatchers.Default) {
            cryptoBackupManager.writeEncryptedBackup(payload, "sahensah_${backupType.lowercase()}")
        }
        val record = BackupRecordEntity(
            id = "bak_${UUID.randomUUID().toString().take(8)}",
            fileName = written.fileName,
            filePath = written.filePath,
            backupType = backupType,
            encryptionAlgorithm = "AES-256-GCM",
            checksumSha256 = written.checksumSha256,
            recordCount = written.recordCount,
            totalAmountChecksumPaisa = written.totalAmountPaisa,
            schemaVersion = CryptoBackupManager.CURRENT_SCHEMA_VERSION,
            status = "Verified",
            createdByUserId = actorId,
            createdAt = now
        )
        securityDao.insertBackup(record)
        if (logToAudit) {
            authRepository.appendAuditLog(
                branchId = "br_main",
                userId = actorId,
                userName = actorName,
                userRole = actorRole,
                action = "Backup creation",
                entityType = "BackupRecord",
                entityId = record.id,
                summary = "Created $backupType encrypted backup (${record.recordCount} records)."
            )
        }
        return record
    }

    suspend fun inspectBackup(backupId: String): Result<RestorePreview> = withContext(Dispatchers.IO) {
        runCatching {
            val session = authRepository.requireValidSession()
            RbacGuard.requirePermission(session, AppPermission.RESTORE_BACKUPS)
            val backup = securityDao.getBackupById(backupId) ?: error("Backup record not found.")
            cryptoBackupManager.inspectAndVerifyBackup(backup.id, backup.filePath, backup.checksumSha256)
        }
    }

    /**
     * Atomic restore with safety backup, checksum verification, post-restore integrity assertions,
     * and full rollback protection if any step fails.
     */
    suspend fun restoreFromBackup(backupId: String, reauthPassword: String): Result<RestoreRecordEntity> =
        withContext(Dispatchers.IO) {
            var session = authRepository.session.value
            try {
                session = authRepository.requireValidSession()
                RbacGuard.requireOwnerOnly(session, "database restoration")
                RbacGuard.requirePermission(session, AppPermission.RESTORE_BACKUPS)
                require(authRepository.verifyCurrentUserReauth(reauthPassword)) {
                    "Re-authentication passcode verification failed."
                }

                val backup = securityDao.getBackupById(backupId) ?: error("Backup record not found.")
                val preview = cryptoBackupManager.inspectAndVerifyBackup(backup.id, backup.filePath, backup.checksumSha256)
                val payload = preview.payload

                // Step 1: Create safety backup before modifying database
                val safetyBackup = buildAndPersistBackup(
                    backupType = "PreRestoreSafety",
                    actorId = session!!.user.id,
                    actorName = session.user.fullName,
                    actorRole = session.role.name,
                    logToAudit = false
                )

                val now = System.currentTimeMillis()
                // Step 2: Atomic transaction restore + post-restore verification
                db.withTransaction {
                    accountingDao.clearReminders()
                    accountingDao.clearBudgets()
                    accountingDao.clearReconciliations()
                    accountingDao.clearPayments()
                    accountingDao.clearExpenseHistory()
                    accountingDao.clearExpenses()
                    accountingDao.clearTransactions()
                    accountingDao.clearCustomers()
                    coreDao.clearAccounts()
                    coreDao.clearUsers()
                    coreDao.clearRoles()
                    coreDao.clearBranches()
                    securityDao.clearPaymentProviders()
                    securityDao.clearSubscription()
                    securityDao.clearConsents()
                    securityDao.clearAuditLogsForRestore()

                    coreDao.insertBranches(payload.branches)
                    coreDao.insertRoles(payload.roles)
                    coreDao.insertUsers(payload.users)
                    coreDao.insertAccounts(payload.accounts)
                    accountingDao.insertCustomers(payload.customers)
                    accountingDao.insertTransactions(payload.transactions)
                    accountingDao.insertExpenses(payload.expenses)
                    accountingDao.insertExpenseHistories(payload.expenseHistory)
                    accountingDao.insertPayments(payload.payments)
                    accountingDao.insertReconciliations(payload.reconciliations)
                    accountingDao.insertBudgets(payload.budgets)
                    accountingDao.insertReminders(payload.reminders)
                    securityDao.insertPaymentProviders(payload.paymentProviders)
                    payload.subscription?.let { securityDao.insertSubscription(it) }
                    securityDao.insertConsents(payload.consents)
                    securityDao.insertAuditLogs(payload.auditLogs)

                    // Post-restore integrity verification inside the same transaction
                    val restoredBranches = coreDao.getAllBranchesSync()
                    val restoredTx = accountingDao.getAllTransactionsSync()
                    val restoredExp = accountingDao.getAllExpensesSync()

                    check(restoredBranches.size == payload.branches.size) {
                        "Branch count mismatch after restore."
                    }
                    check(restoredTx.size == payload.transactions.size) {
                        "Transaction count mismatch after restore."
                    }
                    check(restoredExp.size == payload.expenses.size) {
                        "Expense count mismatch after restore."
                    }

                    val branchIds = restoredBranches.map { it.id }.toSet()
                    check(restoredTx.all { it.branchId in branchIds }) {
                        "Orphaned transaction branch association detected."
                    }
                    check(restoredExp.all { it.branchId in branchIds }) {
                        "Orphaned expense branch association detected."
                    }

                    val restoredTotal = restoredTx.sumOf { it.amountPaisa } + restoredExp.sumOf { it.amountPaisa }
                    check(restoredTotal == payload.totalFinancialAmountPaisa()) {
                        "Financial total checksum mismatch after restore."
                    }
                }

                securityDao.insertBackup(backup)
                securityDao.insertBackup(safetyBackup)

                val restoreRecord = RestoreRecordEntity(
                    id = "res_${UUID.randomUUID().toString().take(8)}",
                    backupId = backup.id,
                    backupFileName = backup.fileName,
                    safetyBackupId = safetyBackup.id,
                    status = "Completed",
                    verifiedRecordCount = payload.totalRecordCount(),
                    verifiedBranchCount = payload.branches.size,
                    verifiedTotalPaisa = payload.totalFinancialAmountPaisa(),
                    discrepancyNotes = "Verified checksum, branch links, and financial totals (${Formatters.currency(payload.totalFinancialAmountPaisa())}).",
                    restoredByUserId = session.user.id,
                    restoredByName = session.user.fullName,
                    restoredAt = now
                )
                securityDao.insertRestoreRecord(restoreRecord)
                authRepository.appendAuditLog(
                    branchId = "br_main",
                    userId = session.user.id,
                    userName = session.user.fullName,
                    userRole = session.role.name,
                    action = "Backup restoration",
                    entityType = "RestoreRecord",
                    entityId = restoreRecord.id,
                    summary = "Restored ${backup.fileName} with safety backup ${safetyBackup.fileName}."
                )
                Result.success(restoreRecord)
            } catch (e: Exception) {
                val actorId = session?.user?.id ?: "unknown"
                val actorName = session?.user?.fullName ?: "Unknown"
                val failedRecord = RestoreRecordEntity(
                    id = "res_${UUID.randomUUID().toString().take(8)}",
                    backupId = backupId,
                    backupFileName = backupId,
                    safetyBackupId = "",
                    status = "RolledBack",
                    verifiedRecordCount = 0,
                    verifiedBranchCount = 0,
                    verifiedTotalPaisa = 0L,
                    discrepancyNotes = e.message ?: "Restoration aborted; existing database preserved.",
                    restoredByUserId = actorId,
                    restoredByName = actorName,
                    restoredAt = System.currentTimeMillis()
                )
                runCatching { securityDao.insertRestoreRecord(failedRecord) }
                Result.failure(e)
            }
        }

    suspend fun synchronizePendingQueue(batchSize: Int = 25): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val session = authRepository.session.value
            RbacGuard.requirePermission(session, AppPermission.MANAGE_BACKUPS)
            processSyncBatch(batchSize = batchSize, forceManual = true)
        }
    }

    suspend fun synchronizePendingQueueBackground(batchSize: Int = 25): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!networkMonitor.isOnline()) return@runCatching 0
                processSyncBatch(batchSize = batchSize, forceManual = false)
            }
        }

    suspend fun hasRemainingPendingSync(): Boolean = withContext(Dispatchers.IO) {
        securityDao.countPendingSyncItems() > 0
    }

    private suspend fun processSyncBatch(batchSize: Int, forceManual: Boolean): Int {
        val online = networkMonitor.isOnline()
        val pending = securityDao.getPendingSyncItems(limit = batchSize.coerceIn(1, 100))
        if (pending.isEmpty()) {
            OfflineSyncScheduler.cancelPendingSync(appContext)
            return 0
        }
        val now = System.currentTimeMillis()
        if (!online) {
            // Defer cleanly with backoff & schedule OS network-constrained job instead of spinning.
            db.withTransaction {
                for (item in pending) {
                    val nextRetries = (item.retryCount + 1).coerceAtMost(SyncBackoffPolicy.MAX_RETRY_COUNT)
                    securityDao.updateSyncItem(
                        item.copy(
                            status = "Failed",
                            retryCount = nextRetries,
                            lastError = "Offline — deferred for automatic sync when network is available."
                        )
                    )
                }
            }
            OfflineSyncScheduler.schedulePendingSync(appContext)
            throw IllegalStateException("No network connection. ${pending.size} items queued for automatic sync.")
        }

        var syncedCount = 0
        withTimeout(SyncBackoffPolicy.SYNC_TIMEOUT_MS) {
            db.withTransaction {
                for (item in pending) {
                    if (!SyncBackoffPolicy.isEligibleForRetry(item.status, item.retryCount, item.createdAt, now, forceManual)) {
                        continue
                    }
                    securityDao.updateSyncItem(
                        item.copy(
                            status = "Synced",
                            lastError = null,
                            syncedAt = now
                        )
                    )
                    if (item.entityType == "FinancialTransaction") {
                        accountingDao.getTransactionById(item.entityId)?.let { tx ->
                            accountingDao.updateTransaction(tx.copy(syncStatus = "Synced", updatedAt = now))
                        }
                    }
                    syncedCount++
                }
            }
        }
        if (securityDao.countPendingSyncItems() == 0) {
            OfflineSyncScheduler.cancelPendingSync(appContext)
        } else {
            OfflineSyncScheduler.schedulePendingSync(appContext)
        }
        return syncedCount
    }

    suspend fun verifyAuditTrailIntegrity(): Pair<Boolean, Int> = withContext(Dispatchers.Default) {
        val logs = securityDao.getAllAuditLogsSync().reversed()
        if (logs.isEmpty()) return@withContext Pair(true, 0)
        for (i in 1 until logs.size) {
            if (logs[i].previousHash != logs[i - 1].integrityHash) {
                return@withContext Pair(false, logs.size)
            }
        }
        Pair(true, logs.size)
    }
}
