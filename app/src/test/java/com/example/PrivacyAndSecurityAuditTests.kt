package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.DatabaseMigrations
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.ConsentStatuses
import com.example.data.entity.ConsentTypes
import com.example.data.entity.LegalVersions
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.CryptoBackupManager
import com.example.domain.PasswordHasher
import com.example.domain.PaymentGatewayRegistry
import com.example.domain.RbacAuthorizationException
import com.example.domain.RbacGuard
import com.example.domain.ReportExporter
import com.example.domain.ReportTableData
import com.example.domain.TransactionTypes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PrivacyAndSecurityAuditTests {

    private lateinit var context: Context
    private lateinit var db: SahenSahDatabase
    private lateinit var authRepo: AuthRepository
    private lateinit var accountingRepo: AccountingRepository
    private lateinit var securityRepo: SecurityRepository

    @Before
    fun setup() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, SahenSahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        DatabaseSeeder.seedIfEmpty(db)
        authRepo = AuthRepository(db)
        accountingRepo = AccountingRepository(db, authRepo)
        securityRepo = SecurityRepository(context, db, authRepo)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `consent decisions are stored separately without defaults and marketing stays optional`() = runBlocking {
        val session = authRepo.login("jashim", "901786").getOrThrow()
        assertFalse(authRepo.hasCompletedRequiredConsents(session.user.id))
        assertFalse(authRepo.canSendMarketingCommunications(session.user.id))

        // Grant Terms + Privacy Ack, decline optional Marketing
        val okRes = authRepo.recordConsentGateDecisions(
            acceptedTerms = true,
            acknowledgedPrivacyPolicy = true,
            marketingConsentOptIn = false
        )
        assertTrue(okRes.isSuccess)
        assertTrue(authRepo.hasCompletedRequiredConsents(session.user.id))
        assertFalse(authRepo.canSendMarketingCommunications(session.user.id))

        val records = authRepo.getConsentsForUserSync(session.user.id)
        assertEquals(3, records.size)
        val byType = records.associateBy { it.consentType }
        assertEquals(ConsentStatuses.GRANTED, byType[ConsentTypes.TERMS_OF_SERVICE]?.status)
        assertEquals(ConsentStatuses.GRANTED, byType[ConsentTypes.PRIVACY_POLICY_ACK]?.status)
        assertEquals(ConsentStatuses.DECLINED, byType[ConsentTypes.MARKETING_COMMUNICATIONS]?.status)
        assertTrue(byType[ConsentTypes.TERMS_OF_SERVICE]!!.timezoneId.isNotBlank())
        assertEquals(LegalVersions.CURRENT_POLICY_VERSION, byType[ConsentTypes.PRIVACY_POLICY_ACK]?.documentVersion)

        // Opt-in and then withdraw Marketing consent
        authRepo.setMarketingConsent(true).getOrThrow()
        assertTrue(authRepo.canSendMarketingCommunications(session.user.id))
        val withdrawn = authRepo.setMarketingConsent(false).getOrThrow()
        assertEquals(ConsentStatuses.WITHDRAWN, withdrawn.status)
        assertNotNull(withdrawn.withdrawnAtMillis)
        assertFalse(authRepo.canSendMarketingCommunications(session.user.id))

        // Declining required legal notice closes session
        authRepo.withdrawRequiredLegalConsent(ConsentTypes.PRIVACY_POLICY_ACK).getOrThrow()
        assertNull(authRepo.session.value)
        assertFalse(authRepo.hasCompletedRequiredConsents(session.user.id))
    }

    @Test
    fun `declining required terms signs out and blocks consent completion`() = runBlocking {
        val session = authRepo.login("viewer", "123456").getOrThrow()
        val failRes = authRepo.recordConsentGateDecisions(
            acceptedTerms = false,
            acknowledgedPrivacyPolicy = true,
            marketingConsentOptIn = true
        )
        assertTrue(failRes.isFailure)
        assertNull(authRepo.session.value)
        assertFalse(authRepo.hasCompletedRequiredConsents(session.user.id))
    }

    @Test
    fun `account deletion enforces IDOR check brute-force lockout and no resurrection`() = runBlocking {
        // Login as Viewer and try IDOR deletion on Owner account
        authRepo.login("viewer", "123456").getOrThrow()
        val idorAttempt = authRepo.deleteAccount(
            targetUserId = "usr_owner",
            reauthPassword = "123456",
            wipeShopDataConfirmed = false,
            appContext = context
        )
        assertTrue(idorAttempt.isFailure)
        assertTrue(idorAttempt.exceptionOrNull() is RbacAuthorizationException)

        // Verify reauth lockout triggers after 5 wrong passcodes
        repeat(5) {
            assertFalse(authRepo.verifyCurrentUserReauth("000000"))
        }
        val lockedViewer = db.coreDao().getUserById("usr_viewer")!!
        assertEquals(5, lockedViewer.failedAttempts)
        assertTrue(lockedViewer.lockedUntil > System.currentTimeMillis())

        // Reset lockout cleanly for self-deletion PoC
        db.coreDao().updateUser(lockedViewer.copy(failedAttempts = 0, lockedUntil = 0L))

        // Owner records real customer + due before viewer deletes their own account
        authRepo.logout()
        authRepo.login("jashim", "901786").getOrThrow()
        val customer = accountingRepo.saveOrUpdateCustomer(
            customerId = null,
            branchId = "br_main",
            name = "Karim Mia",
            displayPhone = "01711112222",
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
            partyName = customer.name,
            partyPhone = customer.displayPhone,
            amountPaisa = 50_000L,
            cogsPaisa = null,
            outstandingPaisa = 50_000L,
            paymentMethod = "Cash",
            notes = "Antibiotic course",
            transactionDate = System.currentTimeMillis(),
            customerId = customer.id
        ).getOrThrow()
        authRepo.logout()

        // Viewer records consent then deletes own account -> credentials + consents deleted, ledger retained, session closed
        val viewerSession = authRepo.login("viewer", "123456").getOrThrow()
        authRepo.recordConsentGateDecisions(true, true, false).getOrThrow()
        val selfDel = authRepo.deleteAccount(
            targetUserId = null,
            reauthPassword = "123456",
            wipeShopDataConfirmed = false,
            appContext = context
        )
        assertTrue(selfDel.isSuccess)
        assertNull(authRepo.session.value)
        assertNull(db.coreDao().getUserById(viewerSession.user.id))
        assertTrue(authRepo.getConsentsForUserSync(viewerSession.user.id).isEmpty())

        // Ensure DatabaseSeeder does NOT resurrect deleted viewer account
        DatabaseSeeder.seedIfEmpty(db)
        assertNull(db.coreDao().getUserById("usr_viewer"))

        // Shop customer & transaction ledger remain intact
        assertEquals(1, db.accountingDao().getAllCustomersSync().size)
        assertEquals(1, db.accountingDao().getAllTransactionsSync().size)

        // Sole Owner blocked from deleting without confirming full shop wipe
        authRepo.login("jashim", "901786").getOrThrow()
        val blockedOwnerDel = authRepo.deleteAccount(
            targetUserId = null,
            reauthPassword = "901786",
            wipeShopDataConfirmed = false,
            appContext = context
        )
        assertTrue(blockedOwnerDel.isFailure)
        assertNotNull(db.coreDao().getUserById("usr_owner"))

        // Confirmed sole Owner wipe deletes all local shop records + credentials and permits fresh owner setup
        val fullWipe = authRepo.deleteAccount(
            targetUserId = null,
            reauthPassword = "901786",
            wipeShopDataConfirmed = true,
            appContext = context
        )
        assertTrue(fullWipe.isSuccess)
        assertNull(authRepo.session.value)
        assertTrue(db.coreDao().getAllUsersSync().isEmpty())
        assertTrue(db.accountingDao().getAllCustomersSync().isEmpty())
        assertTrue(db.accountingDao().getAllTransactionsSync().isEmpty())
        assertTrue(db.securityDao().getAllConsentsSync().isEmpty())

        val recreated = authRepo.setupInitialOwnerAccount("jashim", "Jashim Uddin", "01812901786", "654321").getOrThrow()
        assertEquals(RbacGuard.ROLE_OWNER_ID, recreated.role.id)
    }

    @Test
    fun `security PoCs verify password hashing v2 path traversal CSV formula neutralization attachment checks and replay guard`() = runBlocking {
        // 1. PBKDF2 v2 strong hash + legacy 10k backward compatibility
        val salt = PasswordHasher.generateSalt()
        val v2 = PasswordHasher.hashPasswordStrong("123456".toCharArray(), salt)
        val v1 = PasswordHasher.hashPassword("123456".toCharArray(), salt)
        assertTrue(v2.startsWith("v2$100000$"))
        assertTrue(PasswordHasher.verifyPassword("123456".toCharArray(), salt, v2))
        assertTrue(PasswordHasher.verifyPassword("123456".toCharArray(), salt, v1))
        assertFalse(PasswordHasher.verifyPassword("000000".toCharArray(), salt, v2))

        // 2. CryptoBackupManager path confinement rejects ../ escape attempts
        val backupMgr = CryptoBackupManager(context)
        val outsideAttempt = runCatching {
            backupMgr.inspectAndVerifyBackup(
                backupId = "bak_evil",
                filePath = File(context.filesDir, "backups/../../outside.ssb").absolutePath,
                expectedChecksum = ""
            )
        }
        assertTrue(outsideAttempt.isFailure)

        // 3. ReportExporter sanitizes traversal filename & neutralizes CSV formula injection
        val exporter = ReportExporter(context)
        val csvFile = exporter.exportExcelCsv(
            report = ReportTableData(
                title = "Formula Check",
                subtitle = "Horinadighi",
                dateRangeLabel = "All",
                headers = listOf("Party", "Notes"),
                rows = listOf(listOf("=CMD('calc')", "+2+5")),
                summaryLines = listOf("Total" to "@SUM(A1)")
            ),
            filePrefix = "../../evil/prefix"
        )
        assertTrue(csvFile.canonicalPath.startsWith(File(context.filesDir, "exports").canonicalPath))
        val csvContent = csvFile.readText()
        assertTrue(csvContent.contains("\"'=CMD('calc')\""))
        assertTrue(csvContent.contains("\"'+2+5\""))
        assertTrue(csvContent.contains("\"'@SUM(A1)\""))

        // 4. AccountingRepository customerId preservation, bounds, and attachment blocking
        authRepo.login("jashim", "901786").getOrThrow()
        val cus = accountingRepo.saveOrUpdateCustomer(null, "br_main", "Rafiq", "01799998888", "Mobile", null, null, null, "").getOrThrow()
        val dueTx = accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.RECOGNIZED_REVENUE,
            category = "Medicine due",
            partyName = cus.name,
            partyPhone = cus.displayPhone,
            amountPaisa = 20_000L,
            cogsPaisa = null,
            outstandingPaisa = 20_000L,
            paymentMethod = "Cash",
            notes = "",
            transactionDate = System.currentTimeMillis(),
            customerId = cus.id
        ).getOrThrow()
        val colTx = accountingRepo.collectDuePayment(dueTx.id, "acc_cash_main", 5_000L).getOrThrow()
        assertEquals(cus.id, colTx.customerId)
        val rvsTx = accountingRepo.reverseTransaction(dueTx.id, "Entry correction").getOrThrow()
        assertEquals(cus.id, rvsTx.customerId)

        val evilAttachment = accountingRepo.createExpense(
            branchId = "br_main",
            accountId = "acc_cash_main",
            category = "Other",
            amountPaisa = 1_000L,
            expenseDate = System.currentTimeMillis(),
            description = "Test",
            referenceNo = "",
            paymentMethod = "Cash",
            paymentStatus = "Paid",
            attachmentUri = "content://com.attacker/payload.apk",
            attachmentName = "payload.apk",
            finalizeImmediately = true
        )
        assertTrue(evilAttachment.isFailure)

        val overflowAmount = accountingRepo.createTransaction(
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.CASH_INFLOW,
            category = "Other",
            partyName = "Limit Test",
            partyPhone = "",
            amountPaisa = RbacGuard.MAX_LEDGER_PAISA + 1L,
            cogsPaisa = null,
            outstandingPaisa = 0L,
            paymentMethod = "Cash",
            notes = "",
            transactionDate = System.currentTimeMillis()
        )
        assertTrue(overflowAmount.isFailure)

        // 5. PaymentGatewaySandbox rejects blank secrets, stale replay timestamps, and duplicate nonces
        val adapter = PaymentGatewayRegistry.getAdapter("BKASH")
        val now = 1_750_000_000_000L
        val sig = com.example.domain.StandardBangladeshPaymentAdapter.signHmacSha256("BKASH|REF-9|10000", "SECRET")
        assertFalse(adapter.verifyCallback("REF-9", 10_000L, sig, "", true).isAuthentic)
        assertFalse(adapter.verifyCallback("REF-9", 10_000L, sig, "SECRET", true, callbackTimestampMs = now - 600_000L, nowMs = now).isAuthentic)
        val nonces = mutableSetOf<String>()
        assertTrue(adapter.verifyCallback("REF-9", 10_000L, sig, "SECRET", true, callbackTimestampMs = now, nonce = "n1", seenNonces = nonces, nowMs = now).isAuthentic)
        assertFalse(adapter.verifyCallback("REF-9", 10_000L, sig, "SECRET", true, callbackTimestampMs = now, nonce = "n1", seenNonces = nonces, nowMs = now).isAuthentic)
    }

    @Test
    fun `migration 4 to 5 creates consent_records table without fabricating consent entries`() = runBlocking {
        val dbFile = File(context.cacheDir, "migration_4_5_test.db").apply {
            if (exists()) delete()
        }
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
        rawDb.execSQL("DROP TABLE IF EXISTS `notes`")
        rawDb.execSQL("DROP TABLE IF EXISTS `consent_records`")
        rawDb.execSQL("PRAGMA user_version = 4")
        rawDb.close()
        helper.close()

        val upgradedDb = Room.databaseBuilder(context, SahenSahDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                DatabaseMigrations.MIGRATION_4_5,
                DatabaseMigrations.MIGRATION_5_6,
                DatabaseMigrations.MIGRATION_6_7
            )
            .allowMainThreadQueries()
            .build()
        val consents = upgradedDb.securityDao().getAllConsentsSync()
        assertTrue(consents.isEmpty())
        assertFalse(upgradedDb.coreDao().getAllUsersSync().isEmpty())
        upgradedDb.close()
        dbFile.delete()
        Unit
    }

    @Test
    fun `owner password 901786 authenticates rejects legacy default and rotates untouched legacy installs safely`() = runBlocking {
        // Fresh seeded owner authenticates with 901786 and rejects 123456
        assertTrue(authRepo.login("jashim", "123456").isFailure)
        assertTrue(authRepo.login("jashim", "901786").isSuccess)
        authRepo.logout()

        // Simulate an existing on-device row still storing legacy default "123456"
        val owner = db.coreDao().getUserById("usr_owner")!!
        val legacySalt = PasswordHasher.generateSalt()
        val legacyHash = PasswordHasher.hashPasswordStrong("123456".toCharArray(), legacySalt)
        db.coreDao().updateUser(owner.copy(passwordSalt = legacySalt, passwordHash = legacyHash))

        // Running seedIfEmpty rotates legacy default to 901786 with v2 PBKDF2 hashing
        DatabaseSeeder.seedIfEmpty(db)
        val rotated = db.coreDao().getUserById("usr_owner")!!
        assertTrue(rotated.passwordHash.startsWith("v2$100000$"))
        assertTrue(authRepo.login("jashim", "123456").isFailure)
        assertTrue(authRepo.login("jashim", "901786").isSuccess)

        // Changing passcode to a custom value must NOT be overwritten by subsequent seedIfEmpty calls
        authRepo.changePasscode("901786", "778899").getOrThrow()
        authRepo.logout()
        DatabaseSeeder.seedIfEmpty(db)
        assertTrue(authRepo.login("jashim", "901786").isFailure)
        assertTrue(authRepo.login("jashim", "778899").isSuccess)
    }
}
