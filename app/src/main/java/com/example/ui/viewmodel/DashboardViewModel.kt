package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.format.Formatters
import com.example.data.entity.BackupRecordEntity
import com.example.data.entity.BranchEntity
import com.example.data.entity.CustomerEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.entity.SyncQueueEntity
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.OperationsRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.AuthenticatedSession
import com.example.domain.MedicinePeriodStats
import com.example.domain.MonthlyBreakdownCalculator
import com.example.domain.MonthlyIncomeExpensePoint
import com.example.domain.PartyDueSummary
import com.example.domain.PartyLedgerCalculator
import com.example.domain.TrendPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

@Immutable
data class DashboardUiState(
    val isLoading: Boolean = true,
    val selectedBranchId: String? = null,
    val authorizedBranches: List<BranchEntity> = emptyList(),
    val medicineStats: MedicinePeriodStats = MedicinePeriodStats(0L, 0L, 0L, 0, 0),
    val current7dMedicineStats: MedicinePeriodStats = MedicinePeriodStats(0L, 0L, 0L, 0, 0),
    val previous7dCostPaisa: Long = 0L,
    val partySummaries: List<PartyDueSummary> = emptyList(),
    val openDueParties: List<PartyDueSummary> = emptyList(),
    val medicineTrendPoints: List<TrendPoint> = emptyList(),
    val previousPeriodRevenuePaisa: Long = 0L,
    val revenueDeltaPercent: Double = 0.0,
    val outstandingReceivablesPaisa: Long = 0L,
    val latestBackup: BackupRecordEntity? = null,
    val pendingSyncCount: Int = 0,
    val trendPoints: List<TrendPoint> = emptyList(),
    val monthlyIncomeExpense: List<MonthlyIncomeExpensePoint> = emptyList(),
    val recentTransactions: List<FinancialTransactionEntity> = emptyList(),
    val allTransactions: List<FinancialTransactionEntity> = emptyList(),
    val snapshotTimestamp: Long = 0L
)

private data class BaseDashboardBundle(
    val session: AuthenticatedSession?,
    val branches: List<BranchEntity>,
    val accounts: List<FinancialAccountEntity>,
    val transactions: List<FinancialTransactionEntity>,
    val customers: List<CustomerEntity>
)

private data class OpsDashboardBundle(
    val expenses: List<ExpenseRecordEntity>,
    val backups: List<BackupRecordEntity>,
    val syncQueue: List<SyncQueueEntity>,
    val selectedBranchId: String?
)

class DashboardViewModel(
    authRepository: AuthRepository,
    accountingRepository: AccountingRepository,
    operationsRepository: OperationsRepository,
    securityRepository: SecurityRepository
) : ViewModel() {

    private val _selectedBranchId = MutableStateFlow<String?>(null)

    private val baseDataFlow = combine(
        authRepository.session,
        operationsRepository.branchesFlow,
        accountingRepository.accountsFlow,
        accountingRepository.transactionsFlow,
        accountingRepository.customersFlow
    ) { session, branches, accounts, txs, customers ->
        BaseDashboardBundle(session, branches, accounts, txs, customers)
    }

    private val opsDataFlow = combine(
        accountingRepository.expensesFlow,
        securityRepository.backupsFlow,
        securityRepository.syncQueueFlow,
        _selectedBranchId
    ) { expenses, backups, syncQueue, selectedBranch ->
        OpsDashboardBundle(expenses, backups, syncQueue, selectedBranch)
    }

    val uiState: StateFlow<DashboardUiState> = combine(baseDataFlow, opsDataFlow) { base, ops ->
        val session = base.session
        val authorizedBranches = base.branches.filter { session?.canAccessBranch(it.id) == true }
        val allowedBranchIds = authorizedBranches.mapTo(HashSet(authorizedBranches.size.coerceAtLeast(2))) { it.id }

        val scopedTxs = base.transactions.filter { it.branchId in allowedBranchIds }
        val scopedExpenses = ops.expenses.filter { it.branchId in allowedBranchIds }
        val scopedCustomers = base.customers.filter { it.branchId in allowedBranchIds }

        val now = System.currentTimeMillis()
        val current7dStart = Formatters.daysAgoMillis(6)
        val prev7dStart = Formatters.daysAgoMillis(13)
        val prev7dEnd = current7dStart - 1L

        val overallStats = PartyLedgerCalculator.computeOverallStats(scopedTxs)
        val current7dStats = PartyLedgerCalculator.computePeriodStats(scopedTxs, current7dStart, now)
        val prev7dStats = PartyLedgerCalculator.computePeriodStats(scopedTxs, prev7dStart, prev7dEnd)
        val partySummaries = PartyLedgerCalculator.buildPartySummaries(scopedCustomers, scopedTxs)
        val openDueParties = partySummaries.filter { it.totalDuePaisa > 0L }
        val activeTxs = PartyLedgerCalculator.activeTransactions(scopedTxs)
        val recentTxs = activeTxs.take(8)
        val medTrend = PartyLedgerCalculator.buildDailyMedicineTrend(scopedTxs, days = 7)
        val monthlyBreakdown = MonthlyBreakdownCalculator.buildMonthlyBreakdown(
            transactions = scopedTxs,
            expenses = scopedExpenses,
            months = 6,
            anchorMillis = now
        )

        val deltaPercent = if (prev7dStats.totalCostPaisa > 0L) {
            ((current7dStats.totalCostPaisa - prev7dStats.totalCostPaisa).toDouble() / prev7dStats.totalCostPaisa.toDouble()) * 100.0
        } else {
            0.0
        }

        val pendingSync = ops.syncQueue.count { it.status == "Pending" || it.status == "Failed" }

        DashboardUiState(
            isLoading = false,
            selectedBranchId = "br_main",
            authorizedBranches = authorizedBranches,
            medicineStats = overallStats,
            current7dMedicineStats = current7dStats,
            previous7dCostPaisa = prev7dStats.totalCostPaisa,
            partySummaries = partySummaries,
            openDueParties = openDueParties,
            medicineTrendPoints = medTrend,
            previousPeriodRevenuePaisa = prev7dStats.totalCostPaisa,
            revenueDeltaPercent = deltaPercent,
            outstandingReceivablesPaisa = overallStats.remainingDuePaisa,
            latestBackup = ops.backups.firstOrNull(),
            pendingSyncCount = pendingSync,
            trendPoints = medTrend,
            monthlyIncomeExpense = monthlyBreakdown,
            recentTransactions = recentTxs,
            allTransactions = scopedTxs,
            snapshotTimestamp = now
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardUiState())

    fun selectBranch(branchId: String?) {
        _selectedBranchId.value = branchId
    }

    class Factory(
        private val authRepository: AuthRepository,
        private val accountingRepository: AccountingRepository,
        private val operationsRepository: OperationsRepository,
        private val securityRepository: SecurityRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(authRepository, accountingRepository, operationsRepository, securityRepository) as T
        }
    }
}
