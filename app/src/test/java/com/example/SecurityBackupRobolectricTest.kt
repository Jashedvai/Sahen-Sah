package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.OperationsRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.RbacAuthorizationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SecurityBackupRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: SahenSahDatabase
    private lateinit var authRepo: AuthRepository
    private lateinit var accountingRepo: AccountingRepository
    private lateinit var opsRepo: OperationsRepository
    private lateinit var securityRepo: SecurityRepository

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
            securityRepo = SecurityRepository(context, db, authRepo)
        }
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `expense idempotency prevents duplicate expense submission`() {
        runBlocking {
            authRepo.login("jashim", "901786").getOrThrow()
            val beforeCount = db.accountingDao().getAllExpensesSync().size
            val key = "unique_expense_key_1"

            val first = accountingRepo.createExpense(
                "br_main", "acc_cash_main", "Electricity", 50_000L,
                System.currentTimeMillis(), "Meter topup", "EXP-T1", "Cash", "Paid",
                null, null, false, key
            ).getOrThrow()

            val second = accountingRepo.createExpense(
                "br_main", "acc_cash_main", "Electricity", 50_000L,
                System.currentTimeMillis(), "Meter topup", "EXP-T1", "Cash", "Paid",
                null, null, false, key
            ).getOrThrow()

            assertEquals(first.id, second.id)
            assertEquals(beforeCount + 1, db.accountingDao().getAllExpensesSync().size)
        }
    }

    @Test
    fun `rbac seeds two users and blocks viewer from modifying any records`() {
        runBlocking {
            val users = db.coreDao().getAllUsersSync()
            val roles = db.coreDao().getAllRolesSync()
            assertEquals(2, users.size)
            assertEquals(2, roles.size)
            assertEquals(setOf("jashim", "viewer"), users.map { it.username }.toSet())

            authRepo.login("viewer", "123456").getOrThrow()
            val viewerExpenseResult = accountingRepo.createExpense(
                "br_main", "acc_cash_main", "Rent", 10_000L,
                System.currentTimeMillis(), "Blocked", "EXP-BLK", "Cash", "Paid",
                null, null, false
            )
            assertTrue(viewerExpenseResult.isFailure)
            assertTrue(viewerExpenseResult.exceptionOrNull() is RbacAuthorizationException)

            val viewerSyncResult = securityRepo.synchronizePendingQueue()
            assertTrue(viewerSyncResult.isFailure)
            assertTrue(viewerSyncResult.exceptionOrNull() is RbacAuthorizationException)
        }
    }

    @Test
    fun `encrypted backup restores cleanly and failed restore preserves original database`() {
        runBlocking {
            authRepo.login("jashim", "901786").getOrThrow()
            val backup = securityRepo.createBackup("Manual").getOrThrow()

            accountingRepo.createExpense(
                "br_main", "acc_cash_main", "Water", 25_000L,
                System.currentTimeMillis(), "Post-backup expense", "EXP-POST", "Cash", "Paid",
                null, null, false
            ).getOrThrow()

            val countAfterMutation = db.accountingDao().getAllExpensesSync().size

            val failedRestore = securityRepo.restoreFromBackup(backup.id, "wrong_pass")
            assertTrue(failedRestore.isFailure)
            assertEquals(countAfterMutation, db.accountingDao().getAllExpensesSync().size)

            val successRestore = securityRepo.restoreFromBackup(backup.id, "901786").getOrThrow()
            assertEquals("Completed", successRestore.status)
            assertEquals(countAfterMutation - 1, db.accountingDao().getAllExpensesSync().size)

            val (intact, count) = securityRepo.verifyAuditTrailIntegrity()
            assertTrue(intact)
            assertTrue(count >= 2)

            File(backup.filePath).delete()
        }
    }

    @Test
    fun `offline sync queue processes idempotently without duplicating records`() {
        runBlocking {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork!!
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Shadows.shadowOf(caps).addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            Shadows.shadowOf(cm).setNetworkCapabilities(network, caps)

            authRepo.login("jashim", "901786").getOrThrow()
            accountingRepo.saveOrUpdateCustomer(
                customerId = null,
                branchId = "br_main",
                name = "Abdul Karim",
                displayPhone = "01711000001",
                phoneType = "Mobile",
                email = null,
                sourceContactId = null,
                sourceLookupKey = null,
                notes = "Sync test"
            ).getOrThrow()
            val synced = securityRepo.synchronizePendingQueue().getOrThrow()
            assertTrue(synced >= 1)
            val secondRun = securityRepo.synchronizePendingQueue().getOrThrow()
            assertEquals(0, secondRun)
        }
    }

    @Test
    fun `subscription toggle does not corrupt financial records`() {
        runBlocking {
            authRepo.login("jashim", "901786").getOrThrow()
            val txCountBefore = db.accountingDao().getAllTransactionsSync().size
            opsRepo.updateSubscriptionPlan(true, "Standard", "Monthly", "Active").getOrThrow()
            opsRepo.updateSubscriptionPlan(false, "Internal", "Free", "Expired").getOrThrow()
            assertEquals(txCountBefore, db.accountingDao().getAllTransactionsSync().size)
        }
    }
}
