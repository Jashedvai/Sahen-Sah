package com.example.domain

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BranchEntity
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.ConsentRecordEntity
import com.example.data.entity.CustomerEntity
import com.example.data.entity.ExpenseHistoryEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.entity.PaymentProviderConfigEntity
import com.example.data.entity.PaymentRecordEntity
import com.example.data.entity.ReconciliationRecordEntity
import com.example.data.entity.ReminderRecordEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.SubscriptionRecordEntity
import com.example.data.entity.UserEntity
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@JsonClass(generateAdapter = true)
data class BackupPayload(
    val schemaVersion: Int,
    val createdAt: Long,
    val pharmacyName: String,
    val branches: List<BranchEntity>,
    val roles: List<RoleEntity>,
    val users: List<UserEntity>,
    val accounts: List<FinancialAccountEntity>,
    val transactions: List<FinancialTransactionEntity>,
    val expenses: List<ExpenseRecordEntity>,
    val expenseHistory: List<ExpenseHistoryEntity>,
    val payments: List<PaymentRecordEntity>,
    val reconciliations: List<ReconciliationRecordEntity>,
    val budgets: List<BudgetRecordEntity>,
    val reminders: List<ReminderRecordEntity>,
    val auditLogs: List<AuditLogEntity>,
    val paymentProviders: List<PaymentProviderConfigEntity>,
    val subscription: SubscriptionRecordEntity?,
    val customers: List<CustomerEntity> = emptyList(),
    val consents: List<ConsentRecordEntity> = emptyList()
) {
    fun totalRecordCount(): Int =
        branches.size + roles.size + users.size + accounts.size + transactions.size +
            expenses.size + expenseHistory.size + payments.size + reconciliations.size +
            budgets.size + reminders.size + auditLogs.size + paymentProviders.size +
            customers.size + consents.size + (if (subscription != null) 1 else 0)

    fun totalFinancialAmountPaisa(): Long =
        transactions.sumOf { it.amountPaisa } + expenses.sumOf { it.amountPaisa }
}

@JsonClass(generateAdapter = true)
data class BackupEnvelope(
    val formatVersion: Int = 1,
    val payloadJson: String,
    val payloadSha256: String,
    val recordCount: Int,
    val totalAmountPaisa: Long
)

data class RestorePreview(
    val backupId: String,
    val fileName: String,
    val schemaVersion: Int,
    val createdAt: Long,
    val branchCount: Int,
    val recordCount: Int,
    val totalFinancialAmountPaisa: Long,
    val checksumVerified: Boolean,
    val payload: BackupPayload
)

class CryptoBackupManager(private val context: Context) {

    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val payloadAdapter = moshi.adapter(BackupPayload::class.java)
    private val envelopeAdapter = moshi.adapter(BackupEnvelope::class.java)

    private val backupDir: File
        get() = File(context.filesDir, "backups").apply { if (!exists()) mkdirs() }

    private fun getOrCreateKey(): SecretKey {
        return try {
            val keyStore = KeyStore.getInstance("AndroidKeyStore")
            keyStore.load(null)
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) {
                existing
            } else {
                val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                val spec = KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                generator.init(spec)
                generator.generateKey()
            }
        } catch (ex: Exception) {
            // Only permit deterministic fallback when running under Robolectric JVM unit tests
            if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
                throw SecurityException("AndroidKeyStore is unavailable for encrypted backup protection.", ex)
            }
            val digest = PasswordHasher.sha256BytesHex("sahensah_robolectric_keystore_fallback_${context.packageName}".toByteArray())
            val keyBytes = digest.chunked(2).take(32).map { it.toInt(16).toByte() }.toByteArray()
            SecretKeySpec(keyBytes, "AES")
        }
    }

    data class WrittenBackup(
        val fileName: String,
        val filePath: String,
        val checksumSha256: String,
        val recordCount: Int,
        val totalAmountPaisa: Long
    )

    fun writeEncryptedBackup(payload: BackupPayload, prefix: String): WrittenBackup {
        val payloadJson = payloadAdapter.toJson(payload)
        val checksum = PasswordHasher.sha256Hex(payloadJson)
        val recordCount = payload.totalRecordCount()
        val totalAmount = payload.totalFinancialAmountPaisa()

        val envelope = BackupEnvelope(
            formatVersion = 1,
            payloadJson = payloadJson,
            payloadSha256 = checksum,
            recordCount = recordCount,
            totalAmountPaisa = totalAmount
        )
        val envelopeBytes = envelopeAdapter.toJson(envelope).toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(envelopeBytes)

        val buffer = ByteBuffer.allocate(4 + iv.size + encrypted.size)
        buffer.putInt(iv.size)
        buffer.put(iv)
        buffer.put(encrypted)

        val safePrefix = prefix.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "backup" }
        val fileName = "${safePrefix}_${payload.createdAt}.ssb"
        val outFile = File(backupDir, fileName)
        val canonicalRoot = backupDir.canonicalPath + File.separator
        require(outFile.canonicalPath.startsWith(canonicalRoot)) {
            "Invalid backup output path."
        }
        outFile.writeBytes(buffer.array())

        return WrittenBackup(
            fileName = fileName,
            filePath = outFile.absolutePath,
            checksumSha256 = checksum,
            recordCount = recordCount,
            totalAmountPaisa = totalAmount
        )
    }

    fun inspectAndVerifyBackup(backupId: String, filePath: String, expectedChecksum: String): RestorePreview {
        val file = File(filePath)
        val canonicalRoot = backupDir.canonicalPath + File.separator
        require(file.canonicalPath.startsWith(canonicalRoot)) {
            "Backup path must stay inside application backup storage."
        }
        require(file.exists() && file.canRead()) { "Backup file not found or unreadable." }

        val raw = file.readBytes()
        require(raw.size > 16) { "Backup file is corrupted or truncated." }

        val buffer = ByteBuffer.wrap(raw)
        val ivLength = buffer.int
        require(ivLength in 12..32 && buffer.remaining() > ivLength) { "Invalid encryption header." }

        val iv = ByteArray(ivLength)
        buffer.get(iv)
        val encryptedBytes = ByteArray(buffer.remaining())
        buffer.get(encryptedBytes)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val decryptedJson = String(cipher.doFinal(encryptedBytes), Charsets.UTF_8)

        val envelope = envelopeAdapter.fromJson(decryptedJson)
            ?: throw IllegalStateException("Backup envelope structure is invalid.")

        val actualChecksum = PasswordHasher.sha256Hex(envelope.payloadJson)
        val checksumMatches = actualChecksum == envelope.payloadSha256 &&
            (expectedChecksum.isBlank() || actualChecksum == expectedChecksum)

        require(checksumMatches) { "Backup integrity checksum verification failed." }

        val payload = payloadAdapter.fromJson(envelope.payloadJson)
            ?: throw IllegalStateException("Backup payload JSON could not be parsed.")

        require(payload.schemaVersion <= CURRENT_SCHEMA_VERSION) {
            "Backup schema version ${payload.schemaVersion} is newer than application version $CURRENT_SCHEMA_VERSION."
        }

        return RestorePreview(
            backupId = backupId,
            fileName = file.name,
            schemaVersion = payload.schemaVersion,
            createdAt = payload.createdAt,
            branchCount = payload.branches.size,
            recordCount = payload.totalRecordCount(),
            totalFinancialAmountPaisa = payload.totalFinancialAmountPaisa(),
            checksumVerified = checksumMatches,
            payload = payload
        )
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 3
        private const val KEY_ALIAS = "sahen_sah_backup_aes256_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
