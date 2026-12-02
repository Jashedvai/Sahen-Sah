package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.Note
import com.example.data.NoteDao
import com.example.data.dao.AccountingDao
import com.example.data.dao.CoreDao
import com.example.data.dao.SecurityDao
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BackupRecordEntity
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
import com.example.data.entity.RestoreRecordEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.SubscriptionRecordEntity
import com.example.data.entity.SyncQueueEntity
import com.example.data.entity.UserEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

object DatabaseMigrations {
    val MIGRATION_1_2_INDEX_STATEMENTS = listOf(
        "CREATE INDEX IF NOT EXISTS `index_financial_transactions_transactionDate` ON `financial_transactions` (`transactionDate`)",
        "CREATE INDEX IF NOT EXISTS `index_financial_transactions_transactionType_isVerified_transactionDate` ON `financial_transactions` (`transactionType`, `isVerified`, `transactionDate`)",
        "CREATE INDEX IF NOT EXISTS `index_financial_transactions_syncStatus` ON `financial_transactions` (`syncStatus`)",
        "CREATE INDEX IF NOT EXISTS `index_expense_records_expenseDate` ON `expense_records` (`expenseDate`)",
        "CREATE INDEX IF NOT EXISTS `index_expense_records_paymentStatus_expenseDate` ON `expense_records` (`paymentStatus`, `expenseDate`)",
        "CREATE INDEX IF NOT EXISTS `index_payment_records_externalRef` ON `payment_records` (`externalRef`)",
        "CREATE INDEX IF NOT EXISTS `index_payment_records_status_createdAt` ON `payment_records` (`status`, `createdAt`)",
        "CREATE INDEX IF NOT EXISTS `index_sync_queue_status_createdAt` ON `sync_queue` (`status`, `createdAt`)",
        "CREATE INDEX IF NOT EXISTS `index_audit_logs_createdAt` ON `audit_logs` (`createdAt`)"
    )

    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in MIGRATION_1_2_INDEX_STATEMENTS) {
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_2_3_CUSTOMER_STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS `customers` (
            `id` TEXT NOT NULL,
            `branchId` TEXT NOT NULL,
            `name` TEXT NOT NULL,
            `displayPhone` TEXT NOT NULL,
            `normalizedPhone` TEXT NOT NULL,
            `phoneType` TEXT NOT NULL,
            `email` TEXT,
            `sourceContactId` TEXT,
            `sourceLookupKey` TEXT,
            `notes` TEXT NOT NULL,
            `isActive` INTEGER NOT NULL,
            `createdByUserId` TEXT NOT NULL,
            `syncStatus` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`branchId`) REFERENCES `branches`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS `index_customers_branchId_normalizedPhone` ON `customers` (`branchId`, `normalizedPhone`)",
        "CREATE INDEX IF NOT EXISTS `index_customers_branchId_name` ON `customers` (`branchId`, `name`)",
        "CREATE INDEX IF NOT EXISTS `index_customers_sourceContactId` ON `customers` (`sourceContactId`)",
        "CREATE INDEX IF NOT EXISTS `index_customers_updatedAt` ON `customers` (`updatedAt`)"
    )

    val MIGRATION_2_3_REMINDER_STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS `reminder_records_new` (
            `id` TEXT NOT NULL,
            `branchId` TEXT NOT NULL,
            `transactionId` TEXT,
            `customerId` TEXT,
            `partyName` TEXT NOT NULL,
            `partyPhone` TEXT NOT NULL,
            `outstandingPaisa` INTEGER NOT NULL,
            `channel` TEXT NOT NULL,
            `language` TEXT NOT NULL,
            `messagePreview` TEXT NOT NULL,
            `deliveryStatus` TEXT NOT NULL,
            `scheduledAt` INTEGER NOT NULL,
            `sentAt` INTEGER,
            `dedupeKey` TEXT NOT NULL,
            `createdByUserId` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`branchId`) REFERENCES `branches`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
            FOREIGN KEY(`transactionId`) REFERENCES `financial_transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
            FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
        )
        """.trimIndent(),
        """
        INSERT INTO `reminder_records_new` (
            `id`, `branchId`, `transactionId`, `customerId`, `partyName`, `partyPhone`,
            `outstandingPaisa`, `channel`, `language`, `messagePreview`, `deliveryStatus`,
            `scheduledAt`, `sentAt`, `dedupeKey`, `createdByUserId`, `createdAt`
        )
        SELECT
            `id`, `branchId`, `transactionId`, NULL, `partyName`, `partyPhone`,
            `outstandingPaisa`, `channel`, `language`, `messagePreview`, `deliveryStatus`,
            `scheduledAt`, `sentAt`, `dedupeKey`, `createdByUserId`, `createdAt`
        FROM `reminder_records`
        """.trimIndent(),
        "DROP TABLE `reminder_records`",
        "ALTER TABLE `reminder_records_new` RENAME TO `reminder_records`",
        "CREATE UNIQUE INDEX IF NOT EXISTS `index_reminder_records_dedupeKey` ON `reminder_records` (`dedupeKey`)",
        "CREATE INDEX IF NOT EXISTS `index_reminder_records_branchId` ON `reminder_records` (`branchId`)",
        "CREATE INDEX IF NOT EXISTS `index_reminder_records_transactionId` ON `reminder_records` (`transactionId`)",
        "CREATE INDEX IF NOT EXISTS `index_reminder_records_customerId` ON `reminder_records` (`customerId`)"
    )

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in MIGRATION_2_3_CUSTOMER_STATEMENTS) {
                db.execSQL(sql)
            }
            for (sql in MIGRATION_2_3_REMINDER_STATEMENTS) {
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_3_4_STATEMENTS = listOf(
        "ALTER TABLE `financial_transactions` ADD COLUMN `customerId` TEXT DEFAULT NULL REFERENCES `customers`(`id`) ON DELETE SET NULL",
        "CREATE INDEX IF NOT EXISTS `index_financial_transactions_customerId` ON `financial_transactions` (`customerId`)",
        """
        UPDATE `financial_transactions`
        SET `customerId` = (
            SELECT `c`.`id` FROM `customers` AS `c`
            WHERE `c`.`branchId` = `financial_transactions`.`branchId`
              AND (
                  (`c`.`normalizedPhone` != '' AND `financial_transactions`.`partyPhone` != '' AND REPLACE(REPLACE(REPLACE(REPLACE(`financial_transactions`.`partyPhone`, ' ', ''), '-', ''), '+', ''), '(', '') LIKE '%' || SUBSTR(`c`.`normalizedPhone`, -10))
                  OR LOWER(TRIM(`c`.`name`)) = LOWER(TRIM(`financial_transactions`.`partyName`))
              )
            ORDER BY `c`.`isActive` DESC, `c`.`updatedAt` DESC
            LIMIT 1
        )
        WHERE `customerId` IS NULL
        """.trimIndent()
    )

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in MIGRATION_3_4_STATEMENTS) {
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_4_5_STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS `consent_records` (
            `id` TEXT NOT NULL,
            `userId` TEXT NOT NULL,
            `usernameSnapshot` TEXT NOT NULL,
            `consentType` TEXT NOT NULL,
            `status` TEXT NOT NULL,
            `documentVersion` TEXT NOT NULL,
            `sourceMethod` TEXT NOT NULL,
            `timezoneId` TEXT NOT NULL,
            `recordedAtMillis` INTEGER NOT NULL,
            `withdrawnAtMillis` INTEGER,
            PRIMARY KEY(`id`)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS `index_consent_records_userId_consentType_recordedAtMillis` ON `consent_records` (`userId`, `consentType`, `recordedAtMillis`)",
        "CREATE INDEX IF NOT EXISTS `index_consent_records_consentType` ON `consent_records` (`consentType`)"
    )

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in MIGRATION_4_5_STATEMENTS) {
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_5_6_STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS `notes` (
            `id` TEXT NOT NULL,
            `content` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `isCompleted` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
        )
        """.trimIndent(),
        "CREATE INDEX IF NOT EXISTS `index_notes_updatedAt` ON `notes` (`updatedAt`)"
    )

    val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in MIGRATION_5_6_STATEMENTS) {
                db.execSQL(sql)
            }
        }
    }

    val MIGRATION_6_7_STATEMENTS = listOf(
        """
        CREATE TABLE IF NOT EXISTS `notes_new` (
            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            `content` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            `isCompleted` INTEGER NOT NULL
        )
        """.trimIndent(),
        """
        INSERT INTO `notes_new` (`content`, `createdAt`, `updatedAt`, `isCompleted`)
        SELECT `content`, `createdAt`, `updatedAt`, `isCompleted` FROM `notes`
        """.trimIndent(),
        "DROP TABLE `notes`",
        "ALTER TABLE `notes_new` RENAME TO `notes`",
        "CREATE INDEX IF NOT EXISTS `index_notes_updatedAt` ON `notes` (`updatedAt`)"
    )

    val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            for (sql in MIGRATION_6_7_STATEMENTS) {
                db.execSQL(sql)
            }
        }
    }
}

@Database(
    entities = [
        BranchEntity::class,
        RoleEntity::class,
        UserEntity::class,
        FinancialAccountEntity::class,
        FinancialTransactionEntity::class,
        ExpenseRecordEntity::class,
        ExpenseHistoryEntity::class,
        PaymentRecordEntity::class,
        ReconciliationRecordEntity::class,
        BudgetRecordEntity::class,
        ReminderRecordEntity::class,
        CustomerEntity::class,
        BackupRecordEntity::class,
        RestoreRecordEntity::class,
        SyncQueueEntity::class,
        AuditLogEntity::class,
        PaymentProviderConfigEntity::class,
        SubscriptionRecordEntity::class,
        ConsentRecordEntity::class,
        Note::class
    ],
    version = 7,
    exportSchema = false
)
abstract class SahenSahDatabase : RoomDatabase() {
    abstract fun coreDao(): CoreDao
    abstract fun accountingDao(): AccountingDao
    abstract fun securityDao(): SecurityDao
    abstract fun noteDao(): NoteDao

    companion object {
        @Volatile
        private var INSTANCE: SahenSahDatabase? = null

        fun getInstance(context: Context): SahenSahDatabase {
            return INSTANCE ?: synchronized(this) {
                val ioExecutor = Dispatchers.IO.asExecutor()
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SahenSahDatabase::class.java,
                    "sahen_sah_accounting.db"
                )
                    .addMigrations(
                        DatabaseMigrations.MIGRATION_1_2,
                        DatabaseMigrations.MIGRATION_2_3,
                        DatabaseMigrations.MIGRATION_3_4,
                        DatabaseMigrations.MIGRATION_4_5,
                        DatabaseMigrations.MIGRATION_5_6,
                        DatabaseMigrations.MIGRATION_6_7
                    )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .setQueryExecutor(ioExecutor)
                    .setTransactionExecutor(ioExecutor)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
