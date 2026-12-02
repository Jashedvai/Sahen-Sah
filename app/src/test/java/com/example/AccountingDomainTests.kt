package com.example

import com.example.core.format.Formatters
import com.example.data.entity.BranchEntity
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.entity.PaymentRecordEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.domain.AccountingEngine
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PasswordHasher
import com.example.domain.PaymentGatewayRegistry
import com.example.domain.ProviderSettlementLine
import com.example.domain.RbacAuthorizationException
import com.example.domain.RbacGuard
import com.example.domain.ReconciliationEngine
import com.example.domain.ReconciliationStatuses
import com.example.domain.StandardBangladeshPaymentAdapter
import com.example.domain.TransactionTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingDomainTests {

    @Test
    fun `currency and number formatting match unified Bangladesh standard`() {
        assertEquals("৳ 1,250.00", Formatters.currency(125_000L))
        assertEquals("-৳ 450.00", Formatters.currency(-45_000L))
        assertEquals("80.5%", Formatters.percent(80.5))
    }

    @Test
    fun `cash summary calculates opening plus inflow minus outflow accurately`() {
        val now = System.currentTimeMillis()
        val accounts = listOf(
            FinancialAccountEntity("a1", "br_main", "Cash", "Cash", "01", 500_000L, 500_000L, true, now)
        )
        val txs = listOf(
            FinancialTransactionEntity(
                id = "t1", referenceNo = "REV-1", branchId = "br_main", accountId = "a1",
                transactionType = TransactionTypes.RECOGNIZED_REVENUE, category = "Counter",
                partyName = "Walk-in", partyPhone = "", amountPaisa = 300_000L,
                cogsPaisa = 200_000L, isCogsVerified = true, isVerified = true, isFinalized = true,
                outstandingPaisa = 50_000L, paymentMethod = "Cash", notes = "",
                transactionDate = now, createdByUserId = "u1", syncStatus = "Synced",
                idempotencyKey = "k1", createdAt = now, updatedAt = now
            )
        )
        val expenses = listOf(
            ExpenseRecordEntity(
                id = "e1", branchId = "br_main", accountId = "a1", category = "Electricity",
                amountPaisa = 100_000L, expenseDate = now, description = "Bill",
                referenceNo = "EXP-1", paymentMethod = "Cash", paymentStatus = "Paid",
                attachmentUri = null, attachmentName = null, isFinalized = false,
                createdByUserId = "u1", createdByName = "Owner", idempotencyKey = "ek1",
                createdAt = now, updatedAt = now
            )
        )

        val summary = AccountingEngine.computeCashSummary(accounts, txs, expenses, now - 1000L, now + 1000L)
        assertEquals(500_000L, summary.openingCashPaisa)
        assertEquals(250_000L, summary.totalCashInflowPaisa)
        assertEquals(100_000L, summary.totalCashOutflowPaisa)
        assertEquals(150_000L, summary.netCashMovementPaisa)
        assertEquals(650_000L, summary.closingCashPaisa)
    }

    @Test
    fun `profit calculation flags missing COGS instead of fabricating values`() {
        val now = System.currentTimeMillis()
        val txs = listOf(
            FinancialTransactionEntity(
                id = "t1", referenceNo = "REV-1", branchId = "br_main", accountId = "a1",
                transactionType = TransactionTypes.RECOGNIZED_REVENUE, category = "Counter",
                partyName = "Clinic", partyPhone = "", amountPaisa = 400_000L,
                cogsPaisa = null, isCogsVerified = false, isVerified = true, isFinalized = false,
                outstandingPaisa = 0L, paymentMethod = "Cash", notes = "",
                transactionDate = now, createdByUserId = "u1", syncStatus = "Synced",
                idempotencyKey = "k1", createdAt = now, updatedAt = now
            )
        )
        val result = AccountingEngine.computeProfit(txs, emptyList(), now - 1000L, now + 1000L)
        assertFalse(result.isDataComplete)
        assertEquals(1, result.incompleteCogsCount)
        assertEquals(400_000L, result.incompleteCogsRevenuePaisa)
        assertEquals(0L, result.costOfGoodsSoldPaisa)
    }

    @Test
    fun `profit calculation separates gross operating and net profit with refunds`() {
        val now = System.currentTimeMillis()
        val txs = listOf(
            FinancialTransactionEntity(
                id = "t1", referenceNo = "REV-1", branchId = "br_main", accountId = "a1",
                transactionType = TransactionTypes.RECOGNIZED_REVENUE, category = "Counter",
                partyName = "Clinic", partyPhone = "", amountPaisa = 1_000_000L,
                cogsPaisa = 600_000L, isCogsVerified = true, isVerified = true, isFinalized = true,
                outstandingPaisa = 0L, paymentMethod = "Cash", notes = "",
                transactionDate = now, createdByUserId = "u1", syncStatus = "Synced",
                idempotencyKey = "k1", createdAt = now, updatedAt = now
            ),
            FinancialTransactionEntity(
                id = "t2", referenceNo = "RFD-1", branchId = "br_main", accountId = "a1",
                transactionType = TransactionTypes.REFUND, category = "Refund",
                partyName = "Clinic", partyPhone = "", amountPaisa = 100_000L,
                cogsPaisa = null, isCogsVerified = true, isVerified = true, isFinalized = true,
                outstandingPaisa = 0L, paymentMethod = "Cash", notes = "",
                transactionDate = now, createdByUserId = "u1", syncStatus = "Synced",
                idempotencyKey = "k2", createdAt = now, updatedAt = now
            )
        )
        val expenses = listOf(
            ExpenseRecordEntity(
                "e1", "br_main", "a1", "Rent", 150_000L, now, "Rent", "EXP-1",
                "Bank", "Paid", null, null, true, "u1", "Owner", "ek1", now, now
            )
        )
        val result = AccountingEngine.computeProfit(txs, expenses, now - 1000L, now + 1000L)
        assertTrue(result.isDataComplete)
        assertEquals(900_000L, result.netRecognizedRevenuePaisa)
        assertEquals(300_000L, result.grossProfitPaisa) // 900k - 600k
        assertEquals(150_000L, result.operatingProfitPaisa) // 300k - 150k
        assertEquals(150_000L, result.netProfitPaisa)
    }

    @Test
    fun `reconciliation detects duplicate external references and mismatched amounts`() {
        val now = System.currentTimeMillis()
        val existing = PaymentRecordEntity(
            id = "p0", branchId = "br_main", accountId = "a1", provider = "bKash",
            direction = "Inbound", amountPaisa = 100_000L, referenceNo = "BK-1",
            externalRef = "TRX-DUP", partyName = "A", status = ReconciliationStatuses.RECONCILED,
            isSandbox = false, idempotencyKey = "ip0", createdByUserId = "u1",
            createdAt = now, updatedAt = now
        )
        val newPay = existing.copy(id = "p1", referenceNo = "BK-2", idempotencyKey = "ip1")
        val dupRec = ReconciliationEngine.evaluateMatch(
            payment = newPay,
            settlementLine = ProviderSettlementLine("TRX-DUP", 100_000L, now, "Settled"),
            existingMatchingExternalRefs = listOf(existing),
            actorUserId = "u1",
            actorName = "Accountant",
            nowMillis = now
        )
        assertEquals(ReconciliationStatuses.DUPLICATE, dupRec.status)

        val mismatchPay = existing.copy(id = "p2", referenceNo = "BK-3", externalRef = "TRX-999", idempotencyKey = "ip2")
        val mismatchRec = ReconciliationEngine.evaluateMatch(
            payment = mismatchPay,
            settlementLine = ProviderSettlementLine("TRX-999", 95_000L, now, "Settled"),
            existingMatchingExternalRefs = emptyList(),
            actorUserId = "u1",
            actorName = "Accountant",
            nowMillis = now
        )
        assertEquals(ReconciliationStatuses.MISMATCHED, mismatchRec.status)
    }

    @Test
    fun `payment callback verification rejects forged signatures`() {
        val adapter = PaymentGatewayRegistry.getAdapter("BKASH")
        val validSig = StandardBangladeshPaymentAdapter.signHmacSha256("BKASH|QR-101|50000", "SECRET_1")
        val okResult = adapter.verifyCallback("QR-101", 50_000L, validSig, "SECRET_1", false)
        assertTrue(okResult.isAuthentic)
        assertEquals(ReconciliationStatuses.PENDING, okResult.status)

        val forgedResult = adapter.verifyCallback("QR-101", 50_000L, "deadbeef00", "SECRET_1", false)
        assertFalse(forgedResult.isAuthentic)
        assertEquals(ReconciliationStatuses.FAILED, forgedResult.status)
    }

    @Test
    fun `budget alert triggers at configured threshold`() {
        val now = System.currentTimeMillis()
        val month = Formatters.currentYearMonth()
        val budgets = listOf(
            BudgetRecordEntity("b1", "br_main", "Power", "Electricity", month, 100_000L, 80, true, "u1", now, now)
        )
        val expenses = listOf(
            ExpenseRecordEntity(
                "e1", "br_main", "a1", "Electricity", 85_000L, now, "Bill", "EXP-1",
                "Cash", "Paid", null, null, false, "u1", "Owner", "ik1", now, now
            )
        )
        val results = AccountingEngine.computeBudgetUtilizations(budgets, expenses)
        assertEquals(1, results.size)
        assertTrue(results.first().isAlertTriggered)
        assertFalse(results.first().isOverspent)
        assertEquals(85.0, results.first().utilizationPercent, 0.1)
    }

    @Test
    fun `pbkdf2 password hashing verifies matching password and rejects wrong password`() {
        val salt = PasswordHasher.generateSalt()
        val hash = PasswordHasher.hashPassword("123456".toCharArray(), salt)
        assertTrue(PasswordHasher.verifyPassword("123456".toCharArray(), salt, hash))
        assertFalse(PasswordHasher.verifyPassword("654321".toCharArray(), salt, hash))
    }

    @Test
    fun `rbac guard blocks unauthorized permissions and cross-branch access`() {
        val now = System.currentTimeMillis()
        val managerRole = RoleEntity(
            id = RbacGuard.ROLE_MANAGER_ID,
            name = "Manager",
            description = "Branch manager",
            isSystemRole = true,
            permissionsCsv = RbacGuard.serializePermissions(RbacGuard.managerPermissions),
            createdAt = now
        )
        val user = UserEntity(
            id = "u_mgr", username = "tariq", fullName = "Tariq", phone = "",
            passwordHash = "h", passwordSalt = "s", roleId = managerRole.id,
            assignedBranchIdsCsv = "br_station", isActive = true, createdAt = now
        )
        val session = AuthenticatedSession(
            user = user,
            role = managerRole,
            permissions = RbacGuard.managerPermissions,
            allowedBranchIds = setOf("br_station"),
            sessionStartedAt = now,
            lastActiveAt = now
        )

        RbacGuard.requireBranchAccess(session, "br_station")
        assertThrows(RbacAuthorizationException::class.java) {
            RbacGuard.requireBranchAccess(session, "br_main")
        }
        assertThrows(RbacAuthorizationException::class.java) {
            RbacGuard.requirePermission(session, AppPermission.RESTORE_BACKUPS)
        }
        assertThrows(RbacAuthorizationException::class.java) {
            RbacGuard.requireOwnerOnly(session, "custom role management")
        }
    }

    @Test
    fun `viewer role allows viewing financial data and prices while blocking all modifications`() {
        val now = System.currentTimeMillis()
        val viewerRole = RoleEntity(
            id = RbacGuard.ROLE_VIEWER_ID,
            name = "Viewer",
            description = "Read-only viewer",
            isSystemRole = true,
            permissionsCsv = RbacGuard.serializePermissions(RbacGuard.viewerPermissions),
            createdAt = now
        )
        val viewerUser = UserEntity(
            id = "usr_viewer", username = "viewer", fullName = "Read-only Viewer", phone = "",
            passwordHash = "h", passwordSalt = "s", roleId = viewerRole.id,
            assignedBranchIdsCsv = "br_main,br_station", isActive = true, createdAt = now
        )
        val viewerSession = AuthenticatedSession(
            user = viewerUser,
            role = viewerRole,
            permissions = RbacGuard.viewerPermissions,
            allowedBranchIds = setOf("br_main", "br_station"),
            sessionStartedAt = now,
            lastActiveAt = now
        )

        RbacGuard.requireBranchAccess(viewerSession, "br_main")
        RbacGuard.requireBranchAccess(viewerSession, "br_station")
        RbacGuard.requirePermission(viewerSession, AppPermission.VIEW_DASHBOARD)
        RbacGuard.requirePermission(viewerSession, AppPermission.VIEW_CUSTOMERS)
        RbacGuard.requirePermission(viewerSession, AppPermission.VIEW_ACCOUNTING)
        RbacGuard.requirePermission(viewerSession, AppPermission.VIEW_EXPENSES)
        RbacGuard.requirePermission(viewerSession, AppPermission.VIEW_CASH_SUMMARY)

        val blockedMutations = listOf(
            AppPermission.MANAGE_CUSTOMERS,
            AppPermission.MANAGE_ACCOUNTING,
            AppPermission.MANAGE_EXPENSES,
            AppPermission.APPROVE_SENSITIVE,
            AppPermission.MANAGE_RECONCILIATION,
            AppPermission.EXPORT_REPORTS,
            AppPermission.MANAGE_BUDGETS,
            AppPermission.SEND_REMINDERS,
            AppPermission.MANAGE_BRANCHES,
            AppPermission.MANAGE_BACKUPS,
            AppPermission.RESTORE_BACKUPS,
            AppPermission.MANAGE_USERS,
            AppPermission.MANAGE_PAYMENTS,
            AppPermission.MANAGE_SETTINGS
        )
        blockedMutations.forEach { perm ->
            assertThrows(RbacAuthorizationException::class.java) {
                RbacGuard.requirePermission(viewerSession, perm)
            }
        }
    }
}
