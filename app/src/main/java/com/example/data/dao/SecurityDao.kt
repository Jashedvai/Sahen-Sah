package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BackupRecordEntity
import com.example.data.entity.ConsentRecordEntity
import com.example.data.entity.PaymentProviderConfigEntity
import com.example.data.entity.RestoreRecordEntity
import com.example.data.entity.SubscriptionRecordEntity
import com.example.data.entity.SyncQueueEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SecurityDao {
    // Audit Logs (Append-only in normal app operations)
    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC, id DESC LIMIT 300")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY createdAt DESC, id DESC")
    suspend fun getAllAuditLogsSync(): List<AuditLogEntity>

    @Query("SELECT integrityHash FROM audit_logs ORDER BY id DESC LIMIT 1")
    suspend fun getLatestAuditHash(): String?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditLog(log: AuditLogEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLogs(logs: List<AuditLogEntity>)

    // Backups & Restores
    @Query("SELECT * FROM backup_records ORDER BY createdAt DESC LIMIT 60")
    fun observeBackups(): Flow<List<BackupRecordEntity>>

    @Query("SELECT * FROM backup_records ORDER BY createdAt DESC")
    suspend fun getAllBackupsSync(): List<BackupRecordEntity>

    @Query("SELECT * FROM backup_records WHERE id = :id LIMIT 1")
    suspend fun getBackupById(id: String): BackupRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBackup(backup: BackupRecordEntity)

    @Update
    suspend fun updateBackup(backup: BackupRecordEntity)

    @Query("DELETE FROM backup_records WHERE id = :id")
    suspend fun deleteBackupById(id: String)

    @Query("SELECT * FROM restore_records ORDER BY restoredAt DESC LIMIT 60")
    fun observeRestores(): Flow<List<RestoreRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRestoreRecord(record: RestoreRecordEntity)

    // Offline Sync Queue
    @Query("SELECT * FROM sync_queue ORDER BY createdAt DESC LIMIT 200")
    fun observeSyncQueue(): Flow<List<SyncQueueEntity>>

    @Query("SELECT * FROM sync_queue WHERE status IN ('Pending', 'Failed') ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPendingSyncItems(limit: Int = 50): List<SyncQueueEntity>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status IN ('Pending', 'Failed')")
    suspend fun countPendingSyncItems(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSyncItem(item: SyncQueueEntity)

    @Update
    suspend fun updateSyncItem(item: SyncQueueEntity)

    // Payment Provider Configs
    @Query("SELECT * FROM payment_provider_configs ORDER BY displayName ASC")
    fun observePaymentProviders(): Flow<List<PaymentProviderConfigEntity>>

    @Query("SELECT * FROM payment_provider_configs ORDER BY displayName ASC")
    suspend fun getAllPaymentProvidersSync(): List<PaymentProviderConfigEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaymentProvider(config: PaymentProviderConfigEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPaymentProviders(configs: List<PaymentProviderConfigEntity>)

    // Subscription
    @Query("SELECT * FROM subscription_records LIMIT 1")
    fun observeSubscription(): Flow<SubscriptionRecordEntity?>

    @Query("SELECT * FROM subscription_records LIMIT 1")
    suspend fun getSubscriptionSync(): SubscriptionRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubscription(sub: SubscriptionRecordEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogsForRestore()

    @Query("DELETE FROM payment_provider_configs")
    suspend fun clearPaymentProviders()

    @Query("DELETE FROM subscription_records")
    suspend fun clearSubscription()

    // Consent Records
    @Query("SELECT * FROM consent_records ORDER BY recordedAtMillis DESC")
    fun observeAllConsents(): Flow<List<ConsentRecordEntity>>

    @Query("SELECT * FROM consent_records WHERE userId = :userId ORDER BY recordedAtMillis DESC")
    suspend fun getConsentsForUserSync(userId: String): List<ConsentRecordEntity>

    @Query("SELECT * FROM consent_records ORDER BY recordedAtMillis DESC")
    suspend fun getAllConsentsSync(): List<ConsentRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConsent(record: ConsentRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConsents(records: List<ConsentRecordEntity>)

    @Query("DELETE FROM consent_records WHERE userId = :userId")
    suspend fun deleteConsentsForUser(userId: String)

    @Query("DELETE FROM consent_records")
    suspend fun clearConsents()
}
