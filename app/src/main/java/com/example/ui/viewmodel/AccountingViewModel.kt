package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.format.Formatters
import com.example.data.entity.BranchEntity
import com.example.data.entity.CustomerEntity
import com.example.data.entity.ExpenseHistoryEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.DuplicateCustomerException
import com.example.data.repository.OperationsRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.AccountingEngine
import com.example.domain.PartyDueSummary
import com.example.domain.PartyLedgerCalculator
import com.example.domain.ReportExporter
import com.example.domain.ReportTableData
import com.example.domain.SummaryPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class AccountingActionFeedback(
    val message: String? = null,
    val isError: Boolean = false,
    val lastExportedFile: File? = null,
    val duplicateCustomer: CustomerEntity? = null
)

class AccountingViewModel(
    private val authRepository: AuthRepository,
    private val accountingRepository: AccountingRepository,
    operationsRepository: OperationsRepository,
    private val reportExporter: ReportExporter,
    private val securityRepository: SecurityRepository? = null
) : ViewModel() {

    val accounts: StateFlow<List<FinancialAccountEntity>> = combine(
        authRepository.session,
        accountingRepository.accountsFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<FinancialTransactionEntity>> = combine(
        authRepository.session,
        accountingRepository.transactionsFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<ExpenseRecordEntity>> = combine(
        authRepository.session,
        accountingRepository.expensesFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val branches: StateFlow<List<BranchEntity>> = combine(
        authRepository.session,
        operationsRepository.branchesFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.id) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = combine(
        authRepository.session,
        accountingRepository.customersFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val partySummaries: StateFlow<List<PartyDueSummary>> = combine(
        customers,
        transactions
    ) { cusList, txList ->
        PartyLedgerCalculator.buildPartySummaries(cusList, txList)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _feedback = MutableStateFlow(AccountingActionFeedback())
    val feedback: StateFlow<AccountingActionFeedback> = _feedback.asStateFlow()

    fun observeExpenseHistory(expenseId: String): Flow<List<ExpenseHistoryEntity>> =
        accountingRepository.observeExpenseHistory(expenseId)

    fun periodRange(period: SummaryPeriod): Pair<Long, Long> {
        val now = System.currentTimeMillis()
        val start = when (period) {
            SummaryPeriod.DAILY -> Formatters.startOfTodayMillis()
            SummaryPeriod.WEEKLY -> Formatters.daysAgoMillis(6)
            SummaryPeriod.MONTHLY -> Formatters.daysAgoMillis(29)
            SummaryPeriod.YEARLY -> Formatters.daysAgoMillis(364)
        }
        return Pair(start, now)
    }

    fun computeCashForPeriod(period: SummaryPeriod, branchId: String?) =
        periodRange(period).let { (start, end) ->
            AccountingEngine.computeCashSummary(accounts.value, transactions.value, expenses.value, start, end, branchId)
        }

    fun computeProfitForPeriod(period: SummaryPeriod, branchId: String?) =
        periodRange(period).let { (start, end) ->
            AccountingEngine.computeProfit(transactions.value, expenses.value, start, end, branchId)
        }

    fun createTransaction(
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
        customerId: String? = null
    ) {
        viewModelScope.launch {
            val res = accountingRepository.createTransaction(
                branchId = branchId,
                accountId = accountId,
                transactionType = transactionType,
                category = category,
                partyName = partyName,
                partyPhone = partyPhone,
                amountPaisa = amountPaisa,
                cogsPaisa = cogsPaisa,
                outstandingPaisa = outstandingPaisa,
                paymentMethod = paymentMethod,
                notes = notes,
                transactionDate = transactionDate,
                customerId = customerId
            )
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Recorded transaction ${it.referenceNo}.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Failed to record transaction.", isError = true) }
            )
        }
    }

    fun reverseTransaction(txId: String, reason: String) {
        viewModelScope.launch {
            val res = accountingRepository.reverseTransaction(txId, reason)
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Recorded reversal ${it.referenceNo}.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Could not reverse transaction.", isError = true) }
            )
        }
    }

    fun collectDuePayment(txId: String, accountId: String, collectedPaisa: Long, notes: String) {
        viewModelScope.launch {
            val res = accountingRepository.collectDuePayment(txId, accountId, collectedPaisa, notes)
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Recorded payment ${it.referenceNo} (${Formatters.currency(it.amountPaisa)}).") },
                onFailure = { AccountingActionFeedback(it.message ?: "Could not record payment.", isError = true) }
            )
        }
    }

    fun collectPartyPayment(
        partyName: String,
        partyPhone: String,
        collectedPaisa: Long,
        notes: String = "",
        paymentDate: Long = System.currentTimeMillis(),
        allowOverpayment: Boolean = false,
        customerId: String? = null
    ) {
        viewModelScope.launch {
            val res = accountingRepository.collectPartyPayment(
                partyName = partyName,
                partyPhone = partyPhone,
                collectedPaisa = collectedPaisa,
                notes = notes,
                paymentDate = paymentDate,
                allowOverpayment = allowOverpayment,
                customerId = customerId
            )
            _feedback.value = res.fold(
                onSuccess = {
                    AccountingActionFeedback("Payment ${it.referenceNo} saved (${Formatters.currency(it.amountPaisa)}).")
                },
                onFailure = {
                    AccountingActionFeedback(it.message ?: "Could not record payment.", isError = true)
                }
            )
        }
    }

    fun createExpense(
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
        finalizeImmediately: Boolean
    ) {
        viewModelScope.launch {
            val res = accountingRepository.createExpense(
                branchId = branchId,
                accountId = accountId,
                category = category,
                amountPaisa = amountPaisa,
                expenseDate = expenseDate,
                description = description,
                referenceNo = referenceNo,
                paymentMethod = paymentMethod,
                paymentStatus = paymentStatus,
                attachmentUri = attachmentUri,
                attachmentName = attachmentName,
                finalizeImmediately = finalizeImmediately
            )
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Expense ${it.referenceNo} saved.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Failed to save expense.", isError = true) }
            )
        }
    }

    fun updateExpense(
        expenseId: String,
        newCategory: String,
        newAmountPaisa: Long,
        newDescription: String,
        newPaymentStatus: String,
        changeNote: String
    ) {
        viewModelScope.launch {
            val res = accountingRepository.updateExpense(
                expenseId = expenseId,
                newCategory = newCategory,
                newAmountPaisa = newAmountPaisa,
                newDescription = newDescription,
                newPaymentStatus = newPaymentStatus,
                changeNote = changeNote
            )
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Expense ${it.referenceNo} updated.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Update blocked.", isError = true) }
            )
        }
    }

    fun createAccount(
        branchId: String,
        name: String,
        accountType: String,
        accountNumberMasked: String,
        openingBalancePaisa: Long
    ) {
        viewModelScope.launch {
            val res = accountingRepository.createAccount(branchId, name, accountType, accountNumberMasked, openingBalancePaisa)
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Account ${it.name} created.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Could not create account.", isError = true) }
            )
        }
    }

    fun exportExpenses(filteredExpenses: List<ExpenseRecordEntity>, asPdf: Boolean, shareAfter: Boolean = false) {
        viewModelScope.launch {
            runCatching {
                val report = withContext(Dispatchers.Default) {
                    var totalPaisa = 0L
                    var paidPaisa = 0L
                    val rows = filteredExpenses.map {
                        totalPaisa += it.amountPaisa
                        if (it.paymentStatus == "Paid") paidPaisa += it.amountPaisa
                        listOf(
                            it.referenceNo,
                            it.category,
                            Formatters.date(it.expenseDate),
                            it.paymentMethod,
                            it.paymentStatus,
                            Formatters.currency(it.amountPaisa)
                        )
                    }
                    ReportTableData(
                        title = "Expense ledger report",
                        subtitle = "Authorized branch scope",
                        dateRangeLabel = "${filteredExpenses.size} records",
                        headers = listOf("Reference", "Category", "Date", "Method", "Status", "Amount"),
                        rows = rows,
                        summaryLines = listOf(
                            "Total recorded expenses" to Formatters.currency(totalPaisa),
                            "Paid expenses" to Formatters.currency(paidPaisa)
                        )
                    )
                }
                val file = withContext(Dispatchers.IO) {
                    if (asPdf) {
                        reportExporter.exportPdf(report, "expenses_report")
                    } else {
                        reportExporter.exportExcelCsv(report, "expenses_report")
                    }
                }
                if (shareAfter) {
                    reportExporter.shareFile(
                        file,
                        if (asPdf) "application/pdf" else "text/csv",
                        "Share expense report"
                    )
                }
                file
            }.onSuccess { file ->
                _feedback.value = AccountingActionFeedback("Exported ${file.name}.", lastExportedFile = file)
            }.onFailure { err ->
                _feedback.value = AccountingActionFeedback(err.message ?: "Export failed.", isError = true)
            }
        }
    }

    fun saveCustomer(
        customerId: String?,
        branchId: String,
        name: String,
        displayPhone: String,
        phoneType: String,
        email: String?,
        sourceContactId: String?,
        sourceLookupKey: String?,
        notes: String,
        updateDuplicateIfFound: Boolean = false,
        onSaved: (CustomerEntity) -> Unit = {},
        onDuplicateFound: (CustomerEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = accountingRepository.saveOrUpdateCustomer(
                customerId = customerId,
                branchId = branchId,
                name = name,
                displayPhone = displayPhone,
                phoneType = phoneType,
                email = email,
                sourceContactId = sourceContactId,
                sourceLookupKey = sourceLookupKey,
                notes = notes,
                updateDuplicateIfFound = updateDuplicateIfFound
            )
            res.onSuccess { saved ->
                _feedback.value = AccountingActionFeedback(
                    message = "Customer ${saved.name} saved."
                )
                onSaved(saved)
            }.onFailure { err ->
                if (err is DuplicateCustomerException) {
                    _feedback.value = AccountingActionFeedback(
                        message = err.message,
                        isError = true,
                        duplicateCustomer = err.existingCustomer
                    )
                    onDuplicateFound(err.existingCustomer)
                } else {
                    _feedback.value = AccountingActionFeedback(
                        message = err.message ?: "Could not save customer.",
                        isError = true
                    )
                }
            }
        }
    }

    fun syncCustomerWithDevice(
        customer: CustomerEntity,
        contactsRepository: PhoneContactsRepository
    ) {
        val contactId = customer.sourceContactId ?: return
        viewModelScope.launch {
            if (!contactsRepository.hasReadContactsPermission()) {
                _feedback.value = AccountingActionFeedback(
                    message = "Contacts permission is needed to refresh ${customer.name} from phone.",
                    isError = true
                )
                return@launch
            }
            val latest = contactsRepository.fetchLatestSourceContact(contactId, customer.sourceLookupKey)
            if (latest == null) {
                _feedback.value = AccountingActionFeedback(
                    message = "Linked phone contact for ${customer.name} is no longer on this device; saved ledger record kept intact.",
                    isError = false
                )
                return@launch
            }
            val res = accountingRepository.syncCustomerFromDeviceContact(customer.id, latest)
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Synced ${it.name} from phone contacts.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Could not sync customer.", isError = true) }
            )
        }
    }

    fun archiveCustomer(customerId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val res = accountingRepository.deactivateCustomer(customerId)
            res.onSuccess { onDone() }
            _feedback.value = res.fold(
                onSuccess = { AccountingActionFeedback("Customer archived from active directory.") },
                onFailure = { AccountingActionFeedback(it.message ?: "Could not archive customer.", isError = true) }
            )
        }
    }

    fun permanentlyDeleteCustomer(
        customerId: String?,
        partyName: String,
        partyPhone: String,
        deleteTransactions: Boolean,
        onDeleted: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = accountingRepository.permanentlyDeleteCustomer(
                customerId = customerId,
                partyName = partyName,
                partyPhone = partyPhone,
                deleteTransactions = deleteTransactions
            )
            res.onSuccess { onDeleted() }
            _feedback.value = res.fold(
                onSuccess = { removedTxs ->
                    if (deleteTransactions) {
                        AccountingActionFeedback("Deleted $partyName and $removedTxs ledger records.")
                    } else {
                        AccountingActionFeedback("Deleted $partyName from saved parties.")
                    }
                },
                onFailure = { AccountingActionFeedback(it.message ?: "Could not delete party.", isError = true) }
            )
        }
    }

    fun purgeLedgerData(
        paidOnly: Boolean,
        reauthPassword: String,
        onResult: (Result<Int>) -> Unit = {}
    ) {
        viewModelScope.launch {
            if (securityRepository != null) {
                val backupRes = securityRepository.createBackup("PreDeleteSafety")
                if (backupRes.isFailure) {
                    val err = backupRes.exceptionOrNull() ?: IllegalStateException("Could not create pre-delete safety backup.")
                    _feedback.value = AccountingActionFeedback(err.message, isError = true)
                    onResult(Result.failure(err))
                    return@launch
                }
            }
            val res = accountingRepository.purgeLedgerData(paidOnly, reauthPassword)
            _feedback.value = res.fold(
                onSuccess = { count ->
                    AccountingActionFeedback(
                        if (paidOnly) "Removed $count settled (paid) customer and ledger records."
                        else "Cleared $count customer and register records."
                    )
                },
                onFailure = { AccountingActionFeedback(it.message ?: "Data cleanup blocked.", isError = true) }
            )
            onResult(res)
        }
    }

    fun exportCustomerRegister(
        partySummaries: List<PartyDueSummary>,
        asPdf: Boolean,
        shareAfter: Boolean = true
    ) {
        viewModelScope.launch {
            runCatching {
                val report = withContext(Dispatchers.Default) {
                    var totalCost = 0L
                    var totalPaid = 0L
                    var totalDue = 0L
                    val rows = partySummaries.map { p ->
                        totalCost += p.totalCostPaisa
                        totalPaid += p.totalPaidPaisa
                        totalDue += p.totalDuePaisa
                        listOf(
                            p.displayName,
                            p.phone.ifBlank { "No phone" },
                            Formatters.currency(p.totalCostPaisa),
                            Formatters.currency(p.totalPaidPaisa),
                            Formatters.currency(p.totalDuePaisa),
                            p.status.label
                        )
                    }
                    ReportTableData(
                        title = "Customer due and payment register",
                        subtitle = "Horinadighi Branch",
                        dateRangeLabel = "${partySummaries.size} parties",
                        headers = listOf("Customer", "Phone", "Cost", "Paid", "Due", "Status"),
                        rows = rows,
                        summaryLines = listOf(
                            "Total medicine cost" to Formatters.currency(totalCost),
                            "Total collected payments" to Formatters.currency(totalPaid),
                            "Total remaining due" to Formatters.currency(totalDue)
                        )
                    )
                }
                val file = withContext(Dispatchers.IO) {
                    if (asPdf) {
                        reportExporter.exportPdf(report, "jh_medicine_register")
                    } else {
                        reportExporter.exportExcelCsv(report, "jh_medicine_register")
                    }
                }
                if (shareAfter) {
                    reportExporter.shareFile(
                        file,
                        if (asPdf) "application/pdf" else "text/csv",
                        "Share customer register"
                    )
                }
                file
            }.onSuccess { file ->
                _feedback.value = AccountingActionFeedback("Exported ${file.name}.", lastExportedFile = file)
            }.onFailure { err ->
                _feedback.value = AccountingActionFeedback(err.message ?: "Export failed.", isError = true)
            }
        }
    }

    fun clearFeedback() {
        _feedback.value = AccountingActionFeedback()
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val accountingRepository: AccountingRepository,
        private val operationsRepository: OperationsRepository,
        private val reportExporter: ReportExporter,
        private val securityRepository: SecurityRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AccountingViewModel(
                authRepository,
                accountingRepository,
                operationsRepository,
                reportExporter,
                securityRepository
            ) as T
        }
    }
}
