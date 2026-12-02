package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.contacts.SelectedContactDetails
import com.example.core.format.Formatters
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.CustomerEntity
import com.example.data.entity.ExpenseHistoryEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.entity.SyncQueueEntity
import com.example.domain.AppPermission
import com.example.domain.ExpenseCategories
import com.example.domain.PartyLedgerCalculator
import com.example.domain.RbacAuthorizationException
import com.example.domain.RbacGuard
import com.example.domain.TransactionTypes
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class DuplicateCustomerException(
    val existingCustomer: CustomerEntity
) : IllegalStateException("Customer with this phone number already exists: ${existingCustomer.name}.")

class AccountingRepository(
    private val db: SahenSahDatabase,
    private val authRepository: AuthRepository,
    private val onSyncEnqueued: () -> Unit = {}
) {
    private val coreDao = db.coreDao()
    private val accountingDao = db.accountingDao()
    private val securityDao = db.securityDao()

    val accountsFlow: Flow<List<FinancialAccountEntity>> = coreDao.observeAccounts()
    val transactionsFlow: Flow<List<FinancialTransactionEntity>> = accountingDao.observeTransactions()
    val expensesFlow: Flow<List<ExpenseRecordEntity>> = accountingDao.observeExpenses()
    val customersFlow: Flow<List<CustomerEntity>> = accountingDao.observeCustomers()

    fun observeExpenseHistory(expenseId: String): Flow<List<ExpenseHistoryEntity>> =
        accountingDao.observeExpenseHistory(expenseId)

    suspend fun createTransaction(
        branchId: String,
        accountId: String,
        transactionType: String,
        category: String,
        partyName: String,
        partyPhone: String,
        amountPaisa: Long,
        cogsPaisa: Long?,
        outstandingPaisa: Long,
        paymentMethod: String,
        notes: String,
        transactionDate: Long,
        customerId: String? = null,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Result<FinancialTransactionEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_ACCOUNTING)
        RbacGuard.requireBranchAccess(session, branchId)

        require(amountPaisa in 1L..RbacGuard.MAX_LEDGER_PAISA) { "Amount must be within valid register limits." }
        require(outstandingPaisa in 0L..amountPaisa) { "Outstanding amount must be between 0 and total amount." }
        require(transactionDate > 0L) { "Transaction date must be valid." }
        require(partyName.length <= 120) { "Party name must be 120 characters or fewer." }
        require(notes.length <= 1000) { "Notes must be 1000 characters or fewer." }
        require(category.length <= 60) { "Category must be 60 characters or fewer." }

        val existing = accountingDao.getTransactionByIdempotency(idempotencyKey)
        if (existing != null) return@runCatching existing

        val account = coreDao.getAccountById(accountId) ?: error("Account not found.")
        require(account.branchId == branchId) { "Account does not belong to selected branch." }

        val resolvedCustomerId = customerId?.takeIf { it.isNotBlank() }
            ?: PhoneNumberNormalizer.normalize(partyPhone).takeIf { it.isValid && it.normalizedKey.isNotEmpty() }
                ?.let { norm -> accountingDao.getCustomerByNormalizedPhone(branchId, norm.normalizedKey)?.id }

        val now = System.currentTimeMillis()
        val prefix = when (transactionType) {
            TransactionTypes.RECOGNIZED_REVENUE -> "REV"
            TransactionTypes.DIRECT_COGS -> "CGS"
            TransactionTypes.RECEIVABLE -> "RCV"
            TransactionTypes.PAYABLE -> "PAY"
            TransactionTypes.REFUND -> "RFD"
            TransactionTypes.REVERSAL -> "RVS"
            TransactionTypes.CASH_INFLOW -> "CIN"
            else -> "COT"
        }
        val refNo = "$prefix-${now.toString().takeLast(6)}-${UUID.randomUUID().toString().take(3).uppercase()}"

        val tx = FinancialTransactionEntity(
            id = "tx_${UUID.randomUUID().toString().take(10)}",
            referenceNo = refNo,
            branchId = branchId,
            accountId = accountId,
            transactionType = transactionType,
            category = category.trim().ifEmpty { "General" },
            partyName = partyName.trim().ifEmpty { "Walk-in Ledger" },
            partyPhone = partyPhone.trim(),
            amountPaisa = amountPaisa,
            cogsPaisa = cogsPaisa,
            isCogsVerified = cogsPaisa != null,
            isVerified = true,
            isFinalized = true,
            outstandingPaisa = outstandingPaisa,
            paymentMethod = paymentMethod,
            notes = notes.trim(),
            transactionDate = transactionDate,
            createdByUserId = session!!.user.id,
            syncStatus = "PendingSync",
            idempotencyKey = idempotencyKey,
            createdAt = now,
            updatedAt = now,
            customerId = resolvedCustomerId
        )

        val paidPaisa = (amountPaisa - outstandingPaisa).coerceAtLeast(0L)
        val accountDelta = when (transactionType) {
            TransactionTypes.RECOGNIZED_REVENUE, TransactionTypes.CASH_INFLOW -> paidPaisa
            TransactionTypes.CASH_OUTFLOW, TransactionTypes.DIRECT_COGS, TransactionTypes.REFUND -> -paidPaisa
            else -> 0L
        }

        db.withTransaction {
            accountingDao.insertTransaction(tx)
            if (accountDelta != 0L) {
                coreDao.adjustAccountBalance(accountId, accountDelta, now)
            }
            securityDao.insertSyncItem(
                SyncQueueEntity(
                    id = "sync_${UUID.randomUUID().toString().take(8)}",
                    branchId = branchId,
                    entityType = "FinancialTransaction",
                    entityId = tx.id,
                    idempotencyKey = idempotencyKey,
                    payloadSummary = "${tx.referenceNo} (${Formatters.currency(tx.amountPaisa)})",
                    status = "Pending",
                    retryCount = 0,
                    lastError = null,
                    createdAt = now,
                    syncedAt = null
                )
            )
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "FinancialTransaction",
                entityId = tx.id,
                summary = "Recorded ${tx.transactionType} ${tx.referenceNo} for ${Formatters.currency(tx.amountPaisa)}."
            )
        }
        onSyncEnqueued()
        tx
    }

    suspend fun reverseTransaction(originalTxId: String, reason: String): Result<FinancialTransactionEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.APPROVE_SENSITIVE)
        require(reason.trim().length >= 4) { "Reversal reason is required." }

        val orig = accountingDao.getTransactionById(originalTxId) ?: error("Transaction not found.")
        RbacGuard.requireBranchAccess(session, orig.branchId)
        require(orig.transactionType != TransactionTypes.REVERSAL) { "Cannot reverse a reversal entry." }

        val now = System.currentTimeMillis()
        val reversal = FinancialTransactionEntity(
            id = "tx_${UUID.randomUUID().toString().take(10)}",
            referenceNo = "RVS-${orig.referenceNo}",
            branchId = orig.branchId,
            accountId = orig.accountId,
            transactionType = TransactionTypes.REVERSAL,
            category = "Reversal",
            partyName = orig.partyName,
            partyPhone = orig.partyPhone,
            amountPaisa = orig.amountPaisa,
            cogsPaisa = orig.cogsPaisa,
            isCogsVerified = true,
            isVerified = true,
            isFinalized = true,
            outstandingPaisa = 0L,
            paymentMethod = orig.paymentMethod,
            notes = "Reversal of ${orig.referenceNo}: ${reason.trim()}",
            transactionDate = now,
            createdByUserId = session!!.user.id,
            syncStatus = "PendingSync",
            idempotencyKey = "rvs_${orig.id}",
            createdAt = now,
            updatedAt = now,
            customerId = orig.customerId
        )

        db.withTransaction {
            val settled = (orig.amountPaisa - orig.outstandingPaisa).coerceAtLeast(0L)
            val delta = when (orig.transactionType) {
                TransactionTypes.RECOGNIZED_REVENUE, TransactionTypes.CASH_INFLOW -> -settled
                TransactionTypes.CASH_OUTFLOW, TransactionTypes.DIRECT_COGS -> settled
                else -> 0L
            }
            accountingDao.updateTransaction(orig.copy(outstandingPaisa = 0L, updatedAt = now))
            accountingDao.insertTransaction(reversal)
            if (delta != 0L) {
                coreDao.adjustAccountBalance(orig.accountId, delta, now)
            }
            authRepository.appendAuditLog(
                branchId = orig.branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Transaction reversal",
                entityType = "FinancialTransaction",
                entityId = orig.id,
                summary = "Reversed ${orig.referenceNo} (${Formatters.currency(orig.amountPaisa)}).",
                reason = reason.trim()
            )
        }
        reversal
    }

    /**
     * Records a partial or full payment against a party's open medicine dues (FIFO oldest-first),
     * enforces overpayment protection unless explicitly confirmed, and writes a verified receipt.
     */
    suspend fun collectPartyPayment(
        partyName: String,
        partyPhone: String,
        collectedPaisa: Long,
        notes: String = "",
        paymentDate: Long = System.currentTimeMillis(),
        allowOverpayment: Boolean = false,
        customerId: String? = null,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Result<FinancialTransactionEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_ACCOUNTING)

        val branchId = "br_main"
        RbacGuard.requireBranchAccess(session, branchId)
        require(collectedPaisa in 1L..RbacGuard.MAX_LEDGER_PAISA) { "Payment amount must be within valid register limits." }
        require(paymentDate > 0L) { "Payment date must be valid." }
        require(notes.length <= 1000) { "Notes must be 1000 characters or fewer." }

        val existingReceipt = accountingDao.getTransactionByIdempotency(idempotencyKey)
        if (existingReceipt != null) return@runCatching existingReceipt

        val targetKey = PartyLedgerCalculator.partyKey(partyName, partyPhone)
        val resolvedCustomerId = customerId?.takeIf { it.isNotBlank() }
            ?: PhoneNumberNormalizer.normalize(partyPhone).takeIf { it.isValid && it.normalizedKey.isNotEmpty() }
                ?.let { norm -> accountingDao.getCustomerByNormalizedPhone(branchId, norm.normalizedKey)?.id }

        val allTxs = accountingDao.getAllTransactionsSync()
        val openEntries = PartyLedgerCalculator.activeTransactions(allTxs)
            .filter { tx ->
                tx.branchId == branchId &&
                    PartyLedgerCalculator.isMedicineDueEntry(tx) &&
                    tx.outstandingPaisa > 0L &&
                    ((resolvedCustomerId != null && tx.customerId == resolvedCustomerId) ||
                        PartyLedgerCalculator.partyKey(tx.partyName, tx.partyPhone) == targetKey)
            }
            .sortedBy { it.transactionDate }

        val totalOpenDue = openEntries.sumOf { it.outstandingPaisa }
        require(totalOpenDue > 0L) { "This party has no remaining due balance." }
        if (!allowOverpayment && collectedPaisa > totalOpenDue) {
            throw IllegalArgumentException(
                "Payment exceeds remaining due (${Formatters.currency(totalOpenDue)}). Confirm overpayment if intentional."
            )
        }

        val registerAccount = coreDao.getAccountById("acc_cash_main")
            ?: coreDao.getAllAccountsSync().firstOrNull { it.branchId == branchId && it.isActive }
            ?: error("Horinadighi Register account not found.")

        val now = System.currentTimeMillis()
        var remainingToApply = collectedPaisa
        val updatedEntries = ArrayList<FinancialTransactionEntity>(openEntries.size)
        for (entry in openEntries) {
            if (remainingToApply <= 0L) break
            val applied = minOf(remainingToApply, entry.outstandingPaisa)
            updatedEntries.add(
                entry.copy(
                    outstandingPaisa = entry.outstandingPaisa - applied,
                    updatedAt = now
                )
            )
            remainingToApply -= applied
        }

        val surplusOverpay = (collectedPaisa - totalOpenDue).coerceAtLeast(0L)
        val newTotalDue = (totalOpenDue - collectedPaisa).coerceAtLeast(0L)
        val refNo = "PAY-${now.toString().takeLast(6)}-${UUID.randomUUID().toString().take(3).uppercase()}"
        val cleanPartyName = partyName.trim().ifEmpty { openEntries.first().partyName }
        val cleanPhone = partyPhone.trim().ifEmpty { openEntries.first().partyPhone }
        val finalCustomerId = resolvedCustomerId ?: openEntries.firstOrNull { it.customerId != null }?.customerId

        val receiptNote = buildString {
            append("Payment received")
            if (notes.isNotBlank()) {
                append(" · ")
                append(notes.trim())
            }
            append(" · Remaining due: ${Formatters.currency(newTotalDue)}")
            if (surplusOverpay > 0L) {
                append(" [OVERPAY_PAISA=$surplusOverpay]")
            }
        }

        val receipt = FinancialTransactionEntity(
            id = "tx_${UUID.randomUUID().toString().take(10)}",
            referenceNo = refNo,
            branchId = branchId,
            accountId = registerAccount.id,
            transactionType = TransactionTypes.CASH_INFLOW,
            category = "Due collection",
            partyName = cleanPartyName,
            partyPhone = cleanPhone,
            amountPaisa = collectedPaisa,
            cogsPaisa = null,
            isCogsVerified = true,
            isVerified = true,
            isFinalized = true,
            outstandingPaisa = 0L,
            paymentMethod = "Cash",
            notes = receiptNote,
            transactionDate = paymentDate,
            createdByUserId = session!!.user.id,
            syncStatus = "PendingSync",
            idempotencyKey = idempotencyKey,
            createdAt = now,
            updatedAt = now,
            customerId = finalCustomerId
        )

        db.withTransaction {
            for (updated in updatedEntries) {
                accountingDao.updateTransaction(updated)
            }
            accountingDao.insertTransaction(receipt)
            coreDao.adjustAccountBalance(registerAccount.id, collectedPaisa, now)
            securityDao.insertSyncItem(
                SyncQueueEntity(
                    id = "sync_${UUID.randomUUID().toString().take(8)}",
                    branchId = branchId,
                    entityType = "FinancialTransaction",
                    entityId = receipt.id,
                    idempotencyKey = idempotencyKey,
                    payloadSummary = "${receipt.referenceNo} (${Formatters.currency(collectedPaisa)})",
                    status = "Pending",
                    retryCount = 0,
                    lastError = null,
                    createdAt = now,
                    syncedAt = null
                )
            )
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Due collection",
                entityType = "FinancialTransaction",
                entityId = receipt.id,
                summary = "Collected ${Formatters.currency(collectedPaisa)} from $cleanPartyName. Remaining due: ${Formatters.currency(newTotalDue)}.",
                reason = notes.trim()
            )
        }
        onSyncEnqueued()
        receipt
    }

    /**
     * Records an additional or final collection installment against an open due ledger entry.
     * Reduces the original transaction's outstandingPaisa, credits the selected account balance,
     * and appends a verified CashInflow collection receipt with full timestamp and audit trail.
     */
    suspend fun collectDuePayment(
        originalTxId: String,
        accountId: String,
        collectedPaisa: Long,
        notes: String = "",
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Result<FinancialTransactionEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_ACCOUNTING)

        val orig = accountingDao.getTransactionById(originalTxId) ?: error("Due record not found.")
        RbacGuard.requireBranchAccess(session, orig.branchId)
        require(orig.outstandingPaisa > 0L) { "This entry has no remaining due." }
        require(collectedPaisa in 1L..orig.outstandingPaisa) {
            "Collection amount must be between ৳ 0.01 and ${Formatters.currency(orig.outstandingPaisa)}."
        }

        val existingReceipt = accountingDao.getTransactionByIdempotency(idempotencyKey)
        if (existingReceipt != null) return@runCatching existingReceipt

        val account = coreDao.getAccountById(accountId) ?: error("Collection account not found.")
        require(account.branchId == orig.branchId) { "Selected account does not match branch." }

        val now = System.currentTimeMillis()
        val remaining = orig.outstandingPaisa - collectedPaisa
        val refNo = "COL-${now.toString().takeLast(6)}-${UUID.randomUUID().toString().take(3).uppercase()}"
        val receiptNote = buildString {
            append("Payment against ${orig.referenceNo}")
            if (notes.isNotBlank()) {
                append(" · ")
                append(notes.trim())
            }
            append(" · Remaining due: ${Formatters.currency(remaining)}")
        }

        val collectionReceipt = FinancialTransactionEntity(
            id = "tx_${UUID.randomUUID().toString().take(10)}",
            referenceNo = refNo,
            branchId = orig.branchId,
            accountId = account.id,
            transactionType = TransactionTypes.CASH_INFLOW,
            category = "Due collection",
            partyName = orig.partyName,
            partyPhone = orig.partyPhone,
            amountPaisa = collectedPaisa,
            cogsPaisa = null,
            isCogsVerified = true,
            isVerified = true,
            isFinalized = true,
            outstandingPaisa = 0L,
            paymentMethod = account.accountType,
            notes = receiptNote,
            transactionDate = now,
            createdByUserId = session!!.user.id,
            syncStatus = "PendingSync",
            idempotencyKey = idempotencyKey,
            createdAt = now,
            updatedAt = now,
            customerId = orig.customerId
        )

        db.withTransaction {
            accountingDao.updateTransaction(orig.copy(outstandingPaisa = remaining, updatedAt = now))
            accountingDao.insertTransaction(collectionReceipt)
            coreDao.adjustAccountBalance(account.id, collectedPaisa, now)
            securityDao.insertSyncItem(
                SyncQueueEntity(
                    id = "sync_${UUID.randomUUID().toString().take(8)}",
                    branchId = orig.branchId,
                    entityType = "FinancialTransaction",
                    entityId = collectionReceipt.id,
                    idempotencyKey = idempotencyKey,
                    payloadSummary = "${collectionReceipt.referenceNo} (${Formatters.currency(collectedPaisa)})",
                    status = "Pending",
                    retryCount = 0,
                    lastError = null,
                    createdAt = now,
                    syncedAt = null
                )
            )
            authRepository.appendAuditLog(
                branchId = orig.branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Due collection",
                entityType = "FinancialTransaction",
                entityId = orig.id,
                summary = "Collected ${Formatters.currency(collectedPaisa)} from ${orig.partyName} (${orig.referenceNo}). Remaining: ${Formatters.currency(remaining)}.",
                reason = notes.trim()
            )
        }
        onSyncEnqueued()
        collectionReceipt
    }

    suspend fun createExpense(
        branchId: String,
        accountId: String,
        category: String,
        amountPaisa: Long,
        expenseDate: Long,
        description: String,
        referenceNo: String,
        paymentMethod: String,
        paymentStatus: String,
        attachmentUri: String?,
        attachmentName: String?,
        finalizeImmediately: Boolean,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Result<ExpenseRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_EXPENSES)
        RbacGuard.requireBranchAccess(session, branchId)

        require(amountPaisa in 1L..RbacGuard.MAX_LEDGER_PAISA) { "Expense amount must be within valid register limits." }
        require(expenseDate > 0L) { "Expense date must be valid." }
        require(category in ExpenseCategories.all) { "Select a valid expense category." }

        val existing = accountingDao.getExpenseByIdempotency(idempotencyKey)
        if (existing != null) return@runCatching existing

        if (attachmentName != null) {
            val cleanName = attachmentName.trim()
            require(!cleanName.contains("..") && !cleanName.contains('/') && !cleanName.contains('\\')) {
                "Invalid attachment filename."
            }
            val lower = cleanName.lowercase()
            val blockedExt = listOf(".apk", ".dex", ".jar", ".so", ".sh", ".exe", ".js", ".html")
            require(blockedExt.none { lower.endsWith(it) }) {
                "Unsupported or unsafe attachment file type."
            }
            val validExt = lower.endsWith(".pdf") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp")
            val isSafeContentUri = attachmentUri?.startsWith("content://") == true && !cleanName.contains('.')
            require(validExt || isSafeContentUri) {
                "Attachment must be a valid image or PDF document."
            }
        }

        val account = coreDao.getAccountById(accountId) ?: error("Account not found.")
        require(account.branchId == branchId) { "Account must belong to the selected branch." }

        val now = System.currentTimeMillis()
        val finalRef = referenceNo.trim().ifEmpty {
            "EXP-${now.toString().takeLast(6)}-${UUID.randomUUID().toString().take(3).uppercase()}"
        }

        val expense = ExpenseRecordEntity(
            id = "exp_${UUID.randomUUID().toString().take(10)}",
            branchId = branchId,
            accountId = accountId,
            category = category,
            amountPaisa = amountPaisa,
            expenseDate = expenseDate,
            description = description.trim().ifEmpty { "$category expense" },
            referenceNo = finalRef,
            paymentMethod = paymentMethod,
            paymentStatus = paymentStatus,
            attachmentUri = attachmentUri,
            attachmentName = attachmentName,
            isFinalized = finalizeImmediately,
            createdByUserId = session!!.user.id,
            createdByName = session.user.fullName,
            idempotencyKey = idempotencyKey,
            createdAt = now,
            updatedAt = now
        )

        db.withTransaction {
            accountingDao.insertExpense(expense)
            if (paymentStatus == "Paid") {
                coreDao.adjustAccountBalance(accountId, -amountPaisa, now)
            }
            securityDao.insertSyncItem(
                SyncQueueEntity(
                    id = "sync_${UUID.randomUUID().toString().take(8)}",
                    branchId = branchId,
                    entityType = "ExpenseRecord",
                    entityId = expense.id,
                    idempotencyKey = idempotencyKey,
                    payloadSummary = "${expense.referenceNo} (${Formatters.currency(expense.amountPaisa)})",
                    status = "Pending",
                    retryCount = 0,
                    lastError = null,
                    createdAt = now,
                    syncedAt = null
                )
            )
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "ExpenseRecord",
                entityId = expense.id,
                summary = "Recorded $category expense ${expense.referenceNo} for ${Formatters.currency(amountPaisa)}."
            )
        }
        onSyncEnqueued()
        expense
    }

    suspend fun updateExpense(
        expenseId: String,
        newCategory: String,
        newAmountPaisa: Long,
        newDescription: String,
        newPaymentStatus: String,
        changeNote: String
    ): Result<ExpenseRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_EXPENSES)

        val current = accountingDao.getExpenseById(expenseId) ?: error("Expense record not found.")
        RbacGuard.requireBranchAccess(session, current.branchId)

        if (current.isFinalized && !session!!.hasPermission(AppPermission.APPROVE_SENSITIVE)) {
            throw RbacAuthorizationException("Finalized financial records require approval permission to modify.")
        }
        require(newAmountPaisa > 0L) { "Expense amount must be greater than zero." }
        require(newCategory in ExpenseCategories.all) { "Select a valid expense category." }

        val now = System.currentTimeMillis()
        val updated = current.copy(
            category = newCategory,
            amountPaisa = newAmountPaisa,
            description = newDescription.trim(),
            paymentStatus = newPaymentStatus,
            updatedAt = now
        )

        db.withTransaction {
            accountingDao.updateExpense(updated)
            accountingDao.insertExpenseHistory(
                ExpenseHistoryEntity(
                    id = "eh_${UUID.randomUUID().toString().take(8)}",
                    expenseId = current.id,
                    editedByUserId = session!!.user.id,
                    editedByName = session.user.fullName,
                    previousAmountPaisa = current.amountPaisa,
                    newAmountPaisa = newAmountPaisa,
                    previousCategory = current.category,
                    newCategory = newCategory,
                    changeNote = changeNote.trim().ifEmpty { "Updated expense record" },
                    changedAt = now
                )
            )

            // Adjust account balance delta accurately
            val oldOutflow = if (current.paymentStatus == "Paid") current.amountPaisa else 0L
            val newOutflow = if (newPaymentStatus == "Paid") newAmountPaisa else 0L
            val balanceDelta = oldOutflow - newOutflow
            if (balanceDelta != 0L) {
                coreDao.adjustAccountBalance(current.accountId, balanceDelta, now)
            }

            authRepository.appendAuditLog(
                branchId = current.branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record modification",
                entityType = "ExpenseRecord",
                entityId = current.id,
                summary = "Updated ${current.referenceNo} from ${Formatters.currency(current.amountPaisa)} to ${Formatters.currency(newAmountPaisa)}.",
                reason = changeNote.trim()
            )
        }
        updated
    }

    suspend fun createAccount(
        branchId: String,
        name: String,
        accountType: String,
        accountNumberMasked: String,
        openingBalancePaisa: Long
    ): Result<FinancialAccountEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_ACCOUNTING)
        RbacGuard.requireBranchAccess(session, branchId)
        require(name.trim().isNotEmpty()) { "Account name is required." }

        val now = System.currentTimeMillis()
        val account = FinancialAccountEntity(
            id = "acc_${UUID.randomUUID().toString().take(8)}",
            branchId = branchId,
            name = name.trim(),
            accountType = accountType,
            accountNumberMasked = accountNumberMasked.trim().ifEmpty { "N/A" },
            openingBalancePaisa = openingBalancePaisa,
            currentBalancePaisa = openingBalancePaisa,
            isActive = true,
            updatedAt = now
        )
        db.withTransaction {
            coreDao.insertAccount(account)
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "FinancialAccount",
                entityId = account.id,
                summary = "Added $accountType account ${account.name}."
            )
        }
        account
    }

    suspend fun findDuplicateCustomer(branchId: String, rawPhone: String): CustomerEntity? {
        val norm = PhoneNumberNormalizer.normalize(rawPhone)
        if (!norm.isValid || norm.normalizedKey.isEmpty()) return null
        return accountingDao.getCustomerByNormalizedPhone(branchId, norm.normalizedKey)
    }

    suspend fun saveOrUpdateCustomer(
        customerId: String?,
        branchId: String,
        name: String,
        displayPhone: String,
        phoneType: String,
        email: String?,
        sourceContactId: String?,
        sourceLookupKey: String?,
        notes: String,
        updateDuplicateIfFound: Boolean = false
    ): Result<CustomerEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_CUSTOMERS)
        RbacGuard.requireBranchAccess(session, branchId)

        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Customer name is required." }

        val rawPhone = displayPhone.trim()
        val phoneResult = PhoneNumberNormalizer.normalize(rawPhone)
        if (rawPhone.isNotEmpty() && !phoneResult.isValid) {
            throw IllegalArgumentException("Enter a valid phone number or leave phone blank.")
        }

        val normalizedKey = if (rawPhone.isNotEmpty()) phoneResult.normalizedKey else ""
        val cleanEmail = email?.trim()?.takeIf { it.isNotEmpty() }

        val existingById = customerId?.let { accountingDao.getCustomerById(it) }
        val duplicateByPhone = if (normalizedKey.isNotEmpty()) {
            accountingDao.getCustomerByNormalizedPhone(branchId, normalizedKey)
                ?.takeIf { it.id != existingById?.id }
        } else {
            null
        }
        val duplicateBySource = if (!sourceContactId.isNullOrBlank()) {
            accountingDao.getCustomerBySourceContact(branchId, sourceContactId)
                ?.takeIf { it.id != existingById?.id }
        } else {
            null
        }

        val matchedDuplicate = duplicateByPhone ?: duplicateBySource
        if (matchedDuplicate != null && !updateDuplicateIfFound) {
            throw DuplicateCustomerException(matchedDuplicate)
        }

        val targetExisting = existingById ?: matchedDuplicate
        val now = System.currentTimeMillis()

        val saved = if (targetExisting != null) {
            targetExisting.copy(
                branchId = branchId,
                name = cleanName,
                displayPhone = rawPhone,
                normalizedPhone = normalizedKey,
                phoneType = phoneType.trim().ifEmpty { targetExisting.phoneType },
                email = cleanEmail,
                sourceContactId = sourceContactId ?: targetExisting.sourceContactId,
                sourceLookupKey = sourceLookupKey ?: targetExisting.sourceLookupKey,
                notes = notes.trim(),
                syncStatus = "PendingSync",
                updatedAt = now
            )
        } else {
            CustomerEntity(
                id = "cus_${UUID.randomUUID().toString().take(8)}",
                branchId = branchId,
                name = cleanName,
                displayPhone = rawPhone,
                normalizedPhone = normalizedKey,
                phoneType = phoneType.trim().ifEmpty { if (sourceContactId != null) "Mobile" else "Manual" },
                email = cleanEmail,
                sourceContactId = sourceContactId,
                sourceLookupKey = sourceLookupKey,
                notes = notes.trim(),
                isActive = true,
                createdByUserId = session!!.user.id,
                syncStatus = "PendingSync",
                createdAt = now,
                updatedAt = now
            )
        }

        val oldPartyKey = targetExisting?.let { PartyLedgerCalculator.partyKey(it.name, it.displayPhone) }
        val newPartyKey = PartyLedgerCalculator.partyKey(saved.name, saved.displayPhone)

        db.withTransaction {
            if (targetExisting != null) {
                accountingDao.updateCustomer(saved)
            } else {
                accountingDao.insertCustomer(saved)
            }

            // Preserve and propagate relational linkage to associated ledger entries
            val allBranchTxs = accountingDao.getAllTransactionsSync().filter { it.branchId == branchId }
            for (tx in allBranchTxs) {
                val txKey = PartyLedgerCalculator.partyKey(tx.partyName, tx.partyPhone)
                val belongsToSaved = tx.customerId == saved.id ||
                    (tx.customerId == null && (txKey == oldPartyKey || (normalizedKey.isNotEmpty() && txKey == newPartyKey)))
                if (belongsToSaved && (tx.customerId != saved.id || tx.partyName != saved.name || tx.partyPhone != saved.displayPhone)) {
                    accountingDao.updateTransaction(
                        tx.copy(
                            customerId = saved.id,
                            partyName = saved.name,
                            partyPhone = saved.displayPhone,
                            updatedAt = now
                        )
                    )
                }
            }

            securityDao.insertSyncItem(
                SyncQueueEntity(
                    id = "sync_${UUID.randomUUID().toString().take(8)}",
                    branchId = branchId,
                    entityType = "Customer",
                    entityId = saved.id,
                    idempotencyKey = "cus_${saved.id}_$now",
                    payloadSummary = "Customer ${saved.name}",
                    status = "Pending",
                    retryCount = 0,
                    lastError = null,
                    createdAt = now,
                    syncedAt = null
                )
            )
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = if (targetExisting == null) "Record creation" else "Record modification",
                entityType = "Customer",
                entityId = saved.id,
                summary = "${if (targetExisting == null) "Saved" else "Updated"} customer ${saved.name}."
            )
        }
        onSyncEnqueued()
        saved
    }

    suspend fun syncCustomerFromDeviceContact(
        customerId: String,
        latestDetails: SelectedContactDetails?
    ): Result<CustomerEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_CUSTOMERS)
        val existing = accountingDao.getCustomerById(customerId) ?: error("Customer record not found.")
        RbacGuard.requireBranchAccess(session, existing.branchId)

        if (latestDetails == null) {
            return@runCatching existing
        }

        val nextPhone = latestDetails.selectedPhone?.displayNumber?.trim().orEmpty()
        val nextNorm = if (nextPhone.isNotEmpty()) PhoneNumberNormalizer.normalizedKeyOrEmpty(nextPhone) else existing.normalizedPhone
        val nextDisplay = nextPhone.ifEmpty { existing.displayPhone }
        val nextType = latestDetails.selectedPhone?.typeLabel ?: existing.phoneType
        val nextEmail = latestDetails.email ?: existing.email

        if (existing.name == latestDetails.displayName &&
            existing.displayPhone == nextDisplay &&
            existing.normalizedPhone == nextNorm &&
            existing.email == nextEmail &&
            existing.sourceLookupKey == latestDetails.lookupKey
        ) {
            return@runCatching existing
        }

        val now = System.currentTimeMillis()
        val updated = existing.copy(
            name = latestDetails.displayName,
            displayPhone = nextDisplay,
            normalizedPhone = nextNorm,
            phoneType = nextType,
            email = nextEmail,
            sourceContactId = latestDetails.contactId,
            sourceLookupKey = latestDetails.lookupKey,
            syncStatus = "PendingSync",
            updatedAt = now
        )
        db.withTransaction {
            accountingDao.updateCustomer(updated)
            authRepository.appendAuditLog(
                branchId = existing.branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record modification",
                entityType = "Customer",
                entityId = updated.id,
                summary = "Refreshed customer ${updated.name} from device contact."
            )
        }
        updated
    }

    suspend fun deactivateCustomer(customerId: String): Result<Unit> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_CUSTOMERS)
        val existing = accountingDao.getCustomerById(customerId) ?: error("Customer record not found.")
        RbacGuard.requireBranchAccess(session, existing.branchId)
        val now = System.currentTimeMillis()
        db.withTransaction {
            accountingDao.updateCustomer(existing.copy(isActive = false, syncStatus = "PendingSync", updatedAt = now))
            authRepository.appendAuditLog(
                branchId = existing.branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record modification",
                entityType = "Customer",
                entityId = existing.id,
                summary = "Archived customer ${existing.name}."
            )
        }
    }

    /**
     * Permanently deletes a customer record (and optionally all associated medicine/payment history,
     * including settled/paid accounts) with atomic account balance adjustment and SHA-256 audit entry.
     */
    suspend fun permanentlyDeleteCustomer(
        customerId: String?,
        partyName: String,
        partyPhone: String,
        deleteTransactions: Boolean = true
    ): Result<Int> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_CUSTOMERS)
        if (deleteTransactions) {
            RbacGuard.requirePermission(session, AppPermission.APPROVE_SENSITIVE)
        }

        val existingCustomer = customerId?.let { accountingDao.getCustomerById(it) }
        val branchId = existingCustomer?.branchId ?: "br_main"
        RbacGuard.requireBranchAccess(session, branchId)

        val targetKey = PartyLedgerCalculator.partyKey(partyName, partyPhone)
        val allTxs = accountingDao.getAllTransactionsSync().filter { it.branchId == branchId }
        val matchingTxs = allTxs.filter { tx ->
            (customerId != null && tx.customerId == customerId) ||
                (tx.customerId == null && PartyLedgerCalculator.partyKey(tx.partyName, tx.partyPhone) == targetKey)
        }

        val now = System.currentTimeMillis()
        var removedTxCount = 0

        db.withTransaction {
            if (deleteTransactions && matchingTxs.isNotEmpty()) {
                val activeRefSet = matchingTxs.map { it.referenceNo }.toSet()
                val relatedReversals = allTxs.filter { tx ->
                    tx.transactionType == TransactionTypes.REVERSAL &&
                        tx.referenceNo.startsWith("RVS-") &&
                        tx.referenceNo.removePrefix("RVS-") in activeRefSet
                }
                val toDelete = (matchingTxs + relatedReversals).distinctBy { it.id }

                val accountAdjustments = LinkedHashMap<String, Long>()
                for (tx in toDelete) {
                    val settled = (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                    val undoDelta = when (tx.transactionType) {
                        TransactionTypes.RECOGNIZED_REVENUE, TransactionTypes.CASH_INFLOW -> -settled
                        TransactionTypes.CASH_OUTFLOW, TransactionTypes.DIRECT_COGS, TransactionTypes.REFUND -> settled
                        else -> 0L
                    }
                    if (undoDelta != 0L) {
                        accountAdjustments[tx.accountId] = (accountAdjustments[tx.accountId] ?: 0L) + undoDelta
                    }
                }
                accountAdjustments.forEach { (accId, delta) ->
                    if (delta != 0L) coreDao.adjustAccountBalance(accId, delta, now)
                }

                toDelete.chunked(200).forEach { chunk ->
                    accountingDao.deleteTransactionsByIds(chunk.map { it.id })
                }
                removedTxCount = toDelete.size
            }

            if (existingCustomer != null) {
                accountingDao.deleteCustomerById(existingCustomer.id)
            }

            val labelName = existingCustomer?.name ?: partyName.trim().ifEmpty { "Unnamed party" }
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record deletion",
                entityType = "Customer",
                entityId = existingCustomer?.id ?: targetKey,
                summary = if (deleteTransactions) {
                    "Permanently deleted $labelName and $removedTxCount ledger entries."
                } else {
                    "Permanently deleted contact $labelName while keeping ledger entries."
                }
            )
        }
        removedTxCount
    }

    /**
     * Owner-only controlled data cleanup for Settings: either remove settled (Paid) customer records
     * or clear all customer and register ledger entries after passcode re-authentication.
     */
    suspend fun purgeLedgerData(paidOnly: Boolean, reauthPassword: String): Result<Int> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requireOwnerOnly(session, "ledger data deletion")
        RbacGuard.requirePermission(session, AppPermission.APPROVE_SENSITIVE)
        require(authRepository.verifyCurrentUserReauth(reauthPassword)) {
            "Re-authentication passcode verification failed."
        }

        val branchId = "br_main"
        val now = System.currentTimeMillis()
        var deletedCount = 0

        db.withTransaction {
            val allCustomers = accountingDao.getAllCustomersSync().filter { it.branchId == branchId }
            val allTxs = accountingDao.getAllTransactionsSync().filter { it.branchId == branchId }

            if (!paidOnly) {
                accountingDao.clearReminders()
                accountingDao.clearTransactions()
                accountingDao.clearCustomers()
                coreDao.getAccountById("acc_cash_main")?.let { acc ->
                    if (acc.currentBalancePaisa != 0L) {
                        coreDao.adjustAccountBalance(acc.id, -acc.currentBalancePaisa, now)
                    }
                }
                deletedCount = allTxs.size + allCustomers.size
            } else {
                val summaries = PartyLedgerCalculator.buildPartySummaries(allCustomers, allTxs)
                val paidSummaries = summaries.filter {
                    it.totalDuePaisa == 0L && it.status == com.example.domain.PartyDueStatus.PAID
                }
                val txsToDelete = paidSummaries.flatMap { it.allTransactions }.distinctBy { it.id }
                val cusToDelete = paidSummaries.mapNotNull { it.customer?.id }.distinct()

                val accountAdjustments = LinkedHashMap<String, Long>()
                for (tx in txsToDelete) {
                    val settled = (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                    val undoDelta = when (tx.transactionType) {
                        TransactionTypes.RECOGNIZED_REVENUE, TransactionTypes.CASH_INFLOW -> -settled
                        TransactionTypes.CASH_OUTFLOW, TransactionTypes.DIRECT_COGS, TransactionTypes.REFUND -> settled
                        else -> 0L
                    }
                    if (undoDelta != 0L) {
                        accountAdjustments[tx.accountId] = (accountAdjustments[tx.accountId] ?: 0L) + undoDelta
                    }
                }
                accountAdjustments.forEach { (accId, delta) ->
                    if (delta != 0L) coreDao.adjustAccountBalance(accId, delta, now)
                }

                txsToDelete.chunked(200).forEach { chunk ->
                    accountingDao.deleteTransactionsByIds(chunk.map { it.id })
                }
                cusToDelete.chunked(200).forEach { chunk ->
                    accountingDao.deleteCustomersByIds(chunk)
                }
                deletedCount = txsToDelete.size + cusToDelete.size
            }

            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Controlled data purge",
                entityType = "Register",
                entityId = if (paidOnly) "paid_records" else "all_register_records",
                summary = if (paidOnly) {
                    "Deleted $deletedCount settled (paid) customer and ledger records."
                } else {
                    "Cleared all $deletedCount customer and register records."
                }
            )
        }
        deletedCount
    }
}
