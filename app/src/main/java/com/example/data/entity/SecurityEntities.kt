package com.example.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "backup_records")
data class BackupRecordEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val filePath: String,
    val backupType: String, // Manual, Scheduled, PreRestoreSafety
    val encryptionAlgorithm: String,
    val checksumSha256: String,
    val recordCount: Int,
    val totalAmountChecksumPaisa: Long,
    val schemaVersion: Int,
    val status: String, // Completed, Failed, Verified
    val createdByUserId: String,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "restore_records")
data class RestoreRecordEntity(
    @PrimaryKey val id: String,
    val backupId: String,
    val backupFileName: String,
    val safetyBackupId: String,
    val status: String, // Completed, RolledBack, Failed
    val verifiedRecordCount: Int,
    val verifiedBranchCount: Int,
    val verifiedTotalPaisa: Long,
    val discrepancyNotes: String,
    val restoredByUserId: String,
    val restoredByName: String,
    val restoredAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "sync_queue",
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["status", "createdAt"])
    ]
)
data class SyncQueueEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val entityType: String,
    val entityId: String,
    val idempotencyKey: String,
    val payloadSummary: String,
    val status: String, // Pending, Synced, Conflict, Failed
    val retryCount: Int,
    val lastError: String?,
    val createdAt: Long,
    val syncedAt: Long?
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "audit_logs",
    indices = [
        Index(value = ["branchId", "createdAt"]),
        Index(value = ["action"]),
        Index(value = ["createdAt"])
    ]
)
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val branchId: String,
    val userId: String,
    val userName: String,
    val userRole: String,
    val action: String,
    val entityType: String,
    val entityId: String,
    val summary: String,
    val reason: String,
    val integrityHash: String,
    val previousHash: String,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "payment_provider_configs",
    indices = [Index(value = ["providerCode"], unique = true)]
)
data class PaymentProviderConfigEntity(
    @PrimaryKey val id: String,
    val providerCode: String, // BKASH, NAGAD, ROCKET, BANK_GW, BANGLA_QR
    val displayName: String,
    val merchantIdMasked: String,
    val environmentMode: String, // Sandbox, Production
    val hasCredentials: Boolean,
    val isEnabled: Boolean,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "subscription_records")
data class SubscriptionRecordEntity(
    @PrimaryKey val id: String,
    val planTier: String, // Internal, Standard, MultiBranch
    val billingCycle: String, // Free, Monthly, Annual
    val status: String, // Active, GracePeriod, Expired, Cancelled
    val amountPaisa: Long,
    val maxBranches: Int,
    val isCommercialModeEnabled: Boolean,
    val startedAt: Long,
    val expiresAt: Long?,
    val graceEndsAt: Long?,
    val lastVerifiedRef: String,
    val updatedAt: Long
)

object ConsentTypes {
    const val TERMS_OF_SERVICE = "TERMS_OF_SERVICE"
    const val PRIVACY_POLICY_ACK = "PRIVACY_POLICY_ACK"
    const val MARKETING_COMMUNICATIONS = "MARKETING_COMMUNICATIONS"
}

object ConsentStatuses {
    const val GRANTED = "Granted"
    const val DECLINED = "Declined"
    const val WITHDRAWN = "Withdrawn"
}

object LegalVersions {
    const val CURRENT_POLICY_VERSION = "2026.11.28"
    const val CURRENT_TERMS_VERSION = "2026.11.28"
}

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "consent_records",
    indices = [
        Index(value = ["userId", "consentType", "recordedAtMillis"]),
        Index(value = ["consentType"])
    ]
)
data class ConsentRecordEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val usernameSnapshot: String,
    val consentType: String, // TERMS_OF_SERVICE, PRIVACY_POLICY_ACK, MARKETING_COMMUNICATIONS
    val status: String, // Granted, Declined, Withdrawn
    val documentVersion: String,
    val sourceMethod: String, // LoginConsentGate, SettingsPrivacyCenter
    val timezoneId: String,
    val recordedAtMillis: Long,
    val withdrawnAtMillis: Long? = null
)

