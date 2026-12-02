package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.DatabaseMigrations
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.OperationsRepository
import com.example.domain.PartyDueStatus
import com.example.domain.PartyLedgerCalculator
import com.example.domain.RbacAuthorizationException
import com.example.domain.TransactionTypes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CollectionRegisterTests {

    private lateinit var context: Context
    private lateinit var db: SahenSahDatabase
    private lateinit var authRepo: AuthRepository
    private lateinit var accountingRepo: AccountingRepository
    private lateinit var opsRepo: OperationsRepository

    @Before
    fun setup() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            db = Room.inMemoryDatabaseBuilder(context, SahenSahDatabase::class.java)
                .allowMainThreadQueries()
                .build()
            DatabaseSeeder.seedIfEmpty(db)
            authRepo = AuthRepository(db)
            accountingRepo = AccountingRepository(db, authRepo)
            opsRepo = OperationsRepository(db, authRepo)
        }
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `fresh register contains single Horinadighi branch and zero fabricated entries`() = runBlocking {
        val branches = db.coreDao().getAllBranchesSync()
        val accounts = db.coreDao().getAllAccountsSync()
        val customers = db.accountingDao().getAllCustomersSync()
        val txs = db.accountingDao().getAllTransactionsSync()

        assertEquals(1, branches.size)
        assertEquals("br_main", branches.first().id)
        assertEquals("Horinadighi Branch", branches.first().name)
        assertEquals(1, accounts.size)
        assertEquals("acc_cash_main", accounts.first().id)
        assertEquals(0L, accounts.first().openingBalancePaisa)
        assertEquals(0L, accounts.first().currentBalancePaisa)
        assertTrue(customers.isEmpty())
        assertTrue(txs.isEmpty())
    }

    @Test
    fun `medicine entry with zero initial paid sets remaining due equal to actual cost`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val now = System.currentTimeMillis()
        val tx = accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = "Rahim Mia",
            partyPhone = "01712345678",
            amountPaisa = 50_000L,
            cogsPaisa = null,
            outstandingPaisa = 50_000L,
            paymentMethod = "Cash",
            notes = "Antibiotic course",
            transactionDate = now
        ).getOrThrow()

        assertEquals(50_000L, tx.amountPaisa)
        assertEquals(50_000L, tx.outstandingPaisa)

        val summaries = PartyLedgerCalculator.buildPartySummaries(
            customers = db.accountingDao().getAllCustomersSync(),
            transactions = db.accountingDao().getAllTransactionsSync()
        )
        assertEquals(1, summaries.size)
        val party = summaries.first()
        assertEquals("Rahim Mia", party.displayName)
        assertEquals(50_000L, party.totalCostPaisa)
        assertEquals(0L, party.totalPaidPaisa)
        assertEquals(50_000L, party.totalDuePaisa)
        assertEquals(PartyDueStatus.UNPAID, party.status)
    }

    @Test
    fun `partial and final FIFO collections recalculate remaining due and generate receipts`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val t1Time = 1_700_000_000_000L
        val t2Time = 1_700_086_400_000L

        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = "Karim Ali",
            partyPhone = "01812345678",
            amountPaisa = 40_000L,
            cogsPaisa = null,
            outstandingPaisa = 40_000L,
            paymentMethod = "Cash",
            notes = "Fever medicine",
            transactionDate = t1Time
        ).getOrThrow()

        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = "Karim Ali",
            partyPhone = "01812345678",
            amountPaisa = 30_000L,
            cogsPaisa = null,
            outstandingPaisa = 10_000L, // 20,000 initially paid
            paymentMethod = "Cash",
            notes = "Follow-up tablets",
            transactionDate = t2Time
        ).getOrThrow()

        val partialReceipt = accountingRepo.collectPartyPayment(
            partyName = "Karim Ali",
            partyPhone = "01812345678",
            collectedPaisa = 25_000L,
            notes = "Evening collection",
            paymentDate = t2Time + 3_600_000L
        ).getOrThrow()
        assertEquals(TransactionTypes.CASH_INFLOW, partialReceipt.transactionType)
        assertEquals(25_000L, partialReceipt.amountPaisa)

        val midSummary = PartyLedgerCalculator.buildPartySummaries(
            customers = emptyList(),
            transactions = db.accountingDao().getAllTransactionsSync()
        ).first()
        assertEquals(70_000L, midSummary.totalCostPaisa)
        assertEquals(45_000L, midSummary.totalPaidPaisa)
        assertEquals(25_000L, midSummary.totalDuePaisa)
        assertEquals(PartyDueStatus.PARTIAL, midSummary.status)

        accountingRepo.collectPartyPayment(
            partyName = "Karim Ali",
            partyPhone = "01812345678",
            collectedPaisa = 25_000L,
            notes = "Settled in full",
            paymentDate = t2Time + 7_200_000L
        ).getOrThrow()

        val finalSummary = PartyLedgerCalculator.buildPartySummaries(
            customers = emptyList(),
            transactions = db.accountingDao().getAllTransactionsSync()
        ).first()
        assertEquals(70_000L, finalSummary.totalCostPaisa)
        assertEquals(70_000L, finalSummary.totalPaidPaisa)
        assertEquals(0L, finalSummary.totalDuePaisa)
        assertEquals(PartyDueStatus.PAID, finalSummary.status)
    }

    @Test
    fun `overpayment is blocked unless explicitly confirmed`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val now = System.currentTimeMillis()
        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = "Salma Begum",
            partyPhone = "01911223344",
            amountPaisa = 20_000L,
            cogsPaisa = null,
            outstandingPaisa = 20_000L,
            paymentMethod = "Cash",
            notes = "Syrup",
            transactionDate = now
        ).getOrThrow()

        val blocked = accountingRepo.collectPartyPayment(
            partyName = "Salma Begum",
            partyPhone = "01911223344",
            collectedPaisa = 25_000L,
            allowOverpayment = false
        )
        assertTrue(blocked.isFailure)

        val confirmed = accountingRepo.collectPartyPayment(
            partyName = "Salma Begum",
            partyPhone = "01911223344",
            collectedPaisa = 25_000L,
            allowOverpayment = true
        )
        assertTrue(confirmed.isSuccess)

        val party = PartyLedgerCalculator.buildPartySummaries(
            customers = emptyList(),
            transactions = db.accountingDao().getAllTransactionsSync()
        ).first()
        assertEquals(0L, party.totalDuePaisa)
        assertEquals(25_000L, party.totalPaidPaisa)
    }

    @Test
    fun `archiving a party hides customer record while preserving historical dues and entries`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val cus = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Nurul Islam",
            displayPhone = "01711112222",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = "Regular buyer"
        ).getOrThrow()

        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = "Nurul Islam",
            partyPhone = "01711112222",
            amountPaisa = 35_000L,
            cogsPaisa = null,
            outstandingPaisa = 35_000L,
            paymentMethod = "Cash",
            notes = "Prescription due",
            transactionDate = System.currentTimeMillis()
        ).getOrThrow()

        accountingRepo.deactivateCustomer(cus.id).getOrThrow()

        val activeCustomers = db.accountingDao().getAllCustomersSync().filter { it.isActive }
        assertTrue(activeCustomers.isEmpty())

        val summaries = PartyLedgerCalculator.buildPartySummaries(
            customers = db.accountingDao().getAllCustomersSync(),
            transactions = db.accountingDao().getAllTransactionsSync()
        )
        assertEquals(1, summaries.size)
        assertEquals("Nurul Islam", summaries.first().displayName)
        assertEquals(35_000L, summaries.first().totalDuePaisa)
    }

    @Test
    fun `bulk and repeated reminders record handoffs cleanly for valid phone numbers`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val recipients = listOf(
            OperationsRepository.BulkReminderRecipient(
                customerId = null,
                partyName = "Rafiq",
                partyPhone = "01711000011",
                outstandingPaisa = 15_000L,
                message = opsRepo.buildDefaultReminderMessage("Rafiq", 15_000L, "English")
            ),
            OperationsRepository.BulkReminderRecipient(
                customerId = null,
                partyName = "Shafiq",
                partyPhone = "01811000022",
                outstandingPaisa = 22_000L,
                message = opsRepo.buildDefaultReminderMessage("Shafiq", 22_000L, "Bangla")
            )
        )

        val firstBatch = opsRepo.recordBulkReminderHandoffs(recipients, "SMS", "English").getOrThrow()
        assertEquals(2, firstBatch.size)

        val secondSingle = opsRepo.sendPartyReminder(
            customerId = null,
            partyName = "Rafiq",
            partyPhone = "01711000011",
            outstandingPaisa = 15_000L,
            channel = "WhatsApp",
            language = "English",
            customMessage = recipients.first().message
        ).getOrThrow()
        assertEquals("WhatsApp", secondSingle.channel)
        assertEquals(3, db.accountingDao().getAllRemindersSync().size)
    }

    @Test
    fun `editing customer name and phone keeps all historical transactions linked via customerId`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val saved = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Jamal Uddin",
            displayPhone = "01755001122",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = "Initial note"
        ).getOrThrow()

        val tx = accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = saved.name,
            partyPhone = saved.displayPhone,
            amountPaisa = 60_000L,
            cogsPaisa = null,
            outstandingPaisa = 60_000L,
            paymentMethod = "Cash",
            notes = "Inhaler",
            transactionDate = System.currentTimeMillis(),
            customerId = saved.id
        ).getOrThrow()
        assertEquals(saved.id, tx.customerId)

        accountingRepo.saveOrUpdateCustomer(
            customerId = saved.id,
            branchId = "br_main",
            name = "Jamal Hossain",
            displayPhone = "01855009988",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = "Updated phone"
        ).getOrThrow()

        val summaries = PartyLedgerCalculator.buildPartySummaries(
            customers = db.accountingDao().getAllCustomersSync(),
            transactions = db.accountingDao().getAllTransactionsSync()
        )
        assertEquals(1, summaries.size)
        val updatedParty = summaries.first()
        assertEquals("cus:${saved.id}", updatedParty.partyKey)
        assertEquals("Jamal Hossain", updatedParty.displayName)
        assertEquals("01855009988", updatedParty.phone)
        assertEquals(60_000L, updatedParty.totalDuePaisa)
        assertEquals(1, updatedParty.allTransactions.size)
    }

    @Test
    fun `permanent delete removes settled customer and transactions cleanly and can also keep history when unchecked`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val c1 = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Paid Customer",
            displayPhone = "01710000001",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = ""
        ).getOrThrow()

        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = c1.name,
            partyPhone = c1.displayPhone,
            amountPaisa = 25_000L,
            cogsPaisa = null,
            outstandingPaisa = 0L,
            paymentMethod = "Cash",
            notes = "Paid in full",
            transactionDate = System.currentTimeMillis(),
            customerId = c1.id
        ).getOrThrow()

        val c2 = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Contact Only Delete",
            displayPhone = "01710000002",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = ""
        ).getOrThrow()

        val tx2 = accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = c2.name,
            partyPhone = c2.displayPhone,
            amountPaisa = 15_000L,
            cogsPaisa = null,
            outstandingPaisa = 15_000L,
            paymentMethod = "Cash",
            notes = "Keep history",
            transactionDate = System.currentTimeMillis(),
            customerId = c2.id
        ).getOrThrow()

        val deletedWithTxs = accountingRepo.permanentlyDeleteCustomer(
            customerId = c1.id,
            partyName = c1.name,
            partyPhone = c1.displayPhone,
            deleteTransactions = true
        ).getOrThrow()
        assertEquals(1, deletedWithTxs)
        assertNull(db.accountingDao().getCustomerById(c1.id))

        val deletedProfileOnly = accountingRepo.permanentlyDeleteCustomer(
            customerId = c2.id,
            partyName = c2.name,
            partyPhone = c2.displayPhone,
            deleteTransactions = false
        ).getOrThrow()
        assertEquals(0, deletedProfileOnly)
        assertNull(db.accountingDao().getCustomerById(c2.id))

        val remainingTxs = db.accountingDao().getAllTransactionsSync()
        assertEquals(1, remainingTxs.size)
        assertEquals(tx2.id, remainingTxs.first().id)
        assertNull(remainingTxs.first().customerId)
    }

    @Test
    fun `owner purgeLedgerData enforces owner reauth and deletes paid-only or all records cleanly`() = runBlocking {
        authRepo.login("jashim", "901786").getOrThrow()
        val paidCus = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Settled Patient",
            displayPhone = "01720000001",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = ""
        ).getOrThrow()
        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = paidCus.name,
            partyPhone = paidCus.displayPhone,
            amountPaisa = 30_000L,
            cogsPaisa = null,
            outstandingPaisa = 0L,
            paymentMethod = "Cash",
            notes = "Paid",
            transactionDate = System.currentTimeMillis(),
            customerId = paidCus.id
        ).getOrThrow()

        val unpaidCus = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Due Patient",
            displayPhone = "01720000002",
            phoneType = "Mobile",
            email = null,
            sourceContactId = null,
            sourceLookupKey = null,
            notes = ""
        ).getOrThrow()
        accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = unpaidCus.name,
            partyPhone = unpaidCus.displayPhone,
            amountPaisa = 40_000L,
            cogsPaisa = null,
            outstandingPaisa = 40_000L,
            paymentMethod = "Cash",
            notes = "Due",
            transactionDate = System.currentTimeMillis(),
            customerId = unpaidCus.id
        ).getOrThrow()

        // Wrong passcode fails
        val wrongPass = accountingRepo.purgeLedgerData(paidOnly = true, reauthPassword = "wrong")
        assertTrue(wrongPass.isFailure)

        // Paid-only purge removes only Settled Patient & adjusts cash balance
        val paidRemoved = accountingRepo.purgeLedgerData(paidOnly = true, reauthPassword = "901786").getOrThrow()
        assertEquals(2, paidRemoved)
        assertNull(db.accountingDao().getCustomerById(paidCus.id))
        assertEquals(1, db.accountingDao().getAllCustomersSync().size)
        assertEquals(1, db.accountingDao().getAllTransactionsSync().size)
        assertEquals(0L, db.coreDao().getAccountById("acc_cash_main")!!.currentBalancePaisa)

        // Viewer is blocked from purging
        authRepo.logout()
        authRepo.login("viewer", "123456").getOrThrow()
        val viewerAttempt = accountingRepo.purgeLedgerData(paidOnly = false, reauthPassword = "123456")
        assertTrue(viewerAttempt.isFailure)
        assertTrue(viewerAttempt.exceptionOrNull() is RbacAuthorizationException)

        // Owner clears remaining records
        authRepo.logout()
        authRepo.login("jashim", "901786").getOrThrow()
        val allRemoved = accountingRepo.purgeLedgerData(paidOnly = false, reauthPassword = "901786").getOrThrow()
        assertEquals(2, allRemoved)
        assertTrue(db.accountingDao().getAllCustomersSync().isEmpty())
        assertTrue(db.accountingDao().getAllTransactionsSync().isEmpty())
    }

    @Test
    fun `migration 3 to 4 adds customerId FK column and backfills historical ledger records`() = runBlocking {
        val dbFile = File(context.cacheDir, "migration_3_4_test.db").apply {
            if (exists()) delete()
        }

        // First create clean Room v4 schema on disk to copy exact non-tx tables, then downgrade financial_transactions to v3 shape
        val seedDb = Room.databaseBuilder(context, SahenSahDatabase::class.java, dbFile.absolutePath)
            .allowMainThreadQueries()
            .build()
        DatabaseSeeder.seedIfEmpty(seedDb)
        seedDb.close()

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(7) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {}
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                    override fun onDowngrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        rawDb.execSQL("PRAGMA foreign_keys = OFF")
        rawDb.execSQL(
            """
            INSERT INTO `customers` (`id`, `branchId`, `name`, `displayPhone`, `normalizedPhone`, `phoneType`, `email`, `sourceContactId`, `sourceLookupKey`, `notes`, `isActive`, `createdByUserId`, `syncStatus`, `createdAt`, `updatedAt`)
            VALUES ('cus_m3', 'br_main', 'Migrated Party', '01712345678', '+8801712345678', 'Mobile', NULL, NULL, NULL, '', 1, 'usr_owner', 'PendingSync', 1000, 1000)
            """.trimIndent()
        )
        // Recreate financial_transactions strictly as version 3 (exact v3 columns without customerId)
        rawDb.execSQL("DROP TABLE IF EXISTS `notes`")
        rawDb.execSQL("DROP TABLE `financial_transactions`")
        rawDb.execSQL(
            """
            CREATE TABLE `financial_transactions` (
                `id` TEXT NOT NULL,
                `referenceNo` TEXT NOT NULL,
                `branchId` TEXT NOT NULL,
                `accountId` TEXT NOT NULL,
                `transactionType` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `partyName` TEXT NOT NULL,
                `partyPhone` TEXT NOT NULL,
                `amountPaisa` INTEGER NOT NULL,
                `cogsPaisa` INTEGER,
                `isCogsVerified` INTEGER NOT NULL,
                `isVerified` INTEGER NOT NULL,
                `isFinalized` INTEGER NOT NULL,
                `outstandingPaisa` INTEGER NOT NULL,
                `paymentMethod` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `transactionDate` INTEGER NOT NULL,
                `createdByUserId` TEXT NOT NULL,
                `syncStatus` TEXT NOT NULL,
                `idempotencyKey` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`branchId`) REFERENCES `branches`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                FOREIGN KEY(`accountId`) REFERENCES `financial_accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        rawDb.execSQL("CREATE UNIQUE INDEX `index_financial_transactions_referenceNo` ON `financial_transactions` (`referenceNo`)")
        rawDb.execSQL("CREATE UNIQUE INDEX `index_financial_transactions_idempotencyKey` ON `financial_transactions` (`idempotencyKey`)")
        rawDb.execSQL("CREATE INDEX `index_financial_transactions_branchId_transactionDate` ON `financial_transactions` (`branchId`, `transactionDate`)")
        rawDb.execSQL("CREATE INDEX `index_financial_transactions_accountId` ON `financial_transactions` (`accountId`)")
        rawDb.execSQL("CREATE INDEX `index_financial_transactions_transactionDate` ON `financial_transactions` (`transactionDate`)")
        rawDb.execSQL("CREATE INDEX `index_financial_transactions_transactionType_isVerified_transactionDate` ON `financial_transactions` (`transactionType`, `isVerified`, `transactionDate`)")
        rawDb.execSQL("CREATE INDEX `index_financial_transactions_syncStatus` ON `financial_transactions` (`syncStatus`)")
        rawDb.execSQL(
            """
            INSERT INTO `financial_transactions` (
                `id`, `referenceNo`, `branchId`, `accountId`, `transactionType`, `category`,
                `partyName`, `partyPhone`, `amountPaisa`, `cogsPaisa`, `isCogsVerified`, `isVerified`,
                `isFinalized`, `outstandingPaisa`, `paymentMethod`, `notes`, `transactionDate`,
                `createdByUserId`, `syncStatus`, `idempotencyKey`, `createdAt`, `updatedAt`
            ) VALUES (
                'tx_m3', 'MED-MIG-1', 'br_main', 'acc_cash_main', 'RecognizedRevenue', 'Medicine due',
                'Migrated Party', '01712345678', 50000, NULL, 1, 1,
                0, 50000, 'Cash', 'Historical entry', 1000,
                'usr_owner', 'PendingSync', 'idem_m3', 1000, 1000
            )
            """.trimIndent()
        )
        rawDb.execSQL("PRAGMA user_version = 3")
        rawDb.close()
        helper.close()

        // Reopen with Room v7 + MIGRATION_3_4..MIGRATION_6_7 to trigger real Room schema validation & backfill
        val upgradedDb = Room.databaseBuilder(context, SahenSahDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                DatabaseMigrations.MIGRATION_3_4,
                DatabaseMigrations.MIGRATION_4_5,
                DatabaseMigrations.MIGRATION_5_6,
                DatabaseMigrations.MIGRATION_6_7
            )
            .allowMainThreadQueries()
            .build()
        val migratedTxs = upgradedDb.accountingDao().getAllTransactionsSync()
        assertEquals(1, migratedTxs.size)
        assertEquals("cus_m3", migratedTxs.first().customerId)
        upgradedDb.close()
        dbFile.delete()
        Unit
    }
}
