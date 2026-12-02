package com.example.domain

import com.example.core.format.Formatters
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity

object ExpenseCategories {
    val all = listOf(
        "Rent",
        "Electricity",
        "Water",
        "Internet",
        "Employee salaries",
        "Transportation",
        "Maintenance",
        "Equipment",
        "Packaging",
        "Administrative expenses",
        "Other expenses"
    )
}

object TransactionTypes {
    const val RECOGNIZED_REVENUE = "RecognizedRevenue"
    const val DIRECT_COGS = "DirectCogs"
    const val CASH_INFLOW = "CashInflow"
    const val CASH_OUTFLOW = "CashOutflow"
    const val RECEIVABLE = "Receivable"
    const val PAYABLE = "Payable"
    const val REFUND = "Refund"
    const val REVERSAL = "Reversal"
}

enum class SummaryPeriod(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly")
}

data class CashSummaryResult(
    val openingCashPaisa: Long,
    val closingCashPaisa: Long,
    val totalCashInflowPaisa: Long,
    val totalCashOutflowPaisa: Long,
    val netCashMovementPaisa: Long,
    val totalRecordedExpensesPaisa: Long,
    val bankBalancePaisa: Long,
    val mfsBalancePaisa: Long,
    val cashOnHandPaisa: Long,
    val verifiedTransactionCount: Int
)

data class ProfitCalculationResult(
    val recognizedRevenuePaisa: Long,
    val refundsAndReversalsPaisa: Long,
    val netRecognizedRevenuePaisa: Long,
    val costOfGoodsSoldPaisa: Long,
    val grossProfitPaisa: Long,
    val operatingExpensesPaisa: Long,
    val operatingProfitPaisa: Long,
    val netProfitPaisa: Long,
    val profitMarginPercent: Double,
    val incompleteCogsCount: Int,
    val incompleteCogsRevenuePaisa: Long,
    val isDataComplete: Boolean
)

data class BudgetUtilizationResult(
    val budget: BudgetRecordEntity,
    val actualSpentPaisa: Long,
    val utilizationPercent: Double,
    val isAlertTriggered: Boolean,
    val isOverspent: Boolean
)

data class TrendPoint(
    val label: String,
    val primaryPaisa: Long,
    val secondaryPaisa: Long
)

object AccountingEngine {

    private const val DAY_MS = 86_400_000L

    fun computeCashSummary(
        accounts: List<FinancialAccountEntity>,
        transactions: List<FinancialTransactionEntity>,
        expenses: List<ExpenseRecordEntity>,
        startMillis: Long,
        endMillis: Long,
        branchFilterId: String? = null
    ): CashSummaryResult {
        var openingCash = 0L
        var cashOnHand = 0L
        var bankBalance = 0L
        var mfsBalance = 0L

        for (acc in accounts) {
            if (!acc.isActive) continue
            if (branchFilterId != null && acc.branchId != branchFilterId) continue
            when (acc.accountType) {
                "Cash" -> {
                    openingCash += acc.openingBalancePaisa
                    cashOnHand += acc.currentBalancePaisa
                }
                "Bank" -> bankBalance += acc.currentBalancePaisa
                "bKash", "Nagad", "Rocket" -> mfsBalance += acc.currentBalancePaisa
            }
        }

        var txInflows = 0L
        var txOutflows = 0L
        var verifiedCount = 0

        for (tx in transactions) {
            if (!tx.isVerified) continue
            if (tx.transactionDate !in startMillis..endMillis) continue
            if (branchFilterId != null && tx.branchId != branchFilterId) continue
            verifiedCount++
            when (tx.transactionType) {
                TransactionTypes.CASH_INFLOW,
                TransactionTypes.RECOGNIZED_REVENUE -> {
                    txInflows += (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                }
                TransactionTypes.CASH_OUTFLOW,
                TransactionTypes.DIRECT_COGS,
                TransactionTypes.REFUND,
                TransactionTypes.REVERSAL -> {
                    txOutflows += tx.amountPaisa
                }
            }
        }

        var paidExpensesOutflow = 0L
        var totalRecordedExpenses = 0L
        for (exp in expenses) {
            if (exp.expenseDate !in startMillis..endMillis) continue
            if (branchFilterId != null && exp.branchId != branchFilterId) continue
            totalRecordedExpenses += exp.amountPaisa
            if (exp.paymentStatus == "Paid") {
                paidExpensesOutflow += exp.amountPaisa
            }
        }

        val totalOutflows = txOutflows + paidExpensesOutflow
        val netCashMovement = txInflows - totalOutflows
        val closingCash = openingCash + netCashMovement

        return CashSummaryResult(
            openingCashPaisa = openingCash,
            closingCashPaisa = closingCash,
            totalCashInflowPaisa = txInflows,
            totalCashOutflowPaisa = totalOutflows,
            netCashMovementPaisa = netCashMovement,
            totalRecordedExpensesPaisa = totalRecordedExpenses,
            bankBalancePaisa = bankBalance,
            mfsBalancePaisa = mfsBalance,
            cashOnHandPaisa = cashOnHand,
            verifiedTransactionCount = verifiedCount
        )
    }

    fun computeProfit(
        transactions: List<FinancialTransactionEntity>,
        expenses: List<ExpenseRecordEntity>,
        startMillis: Long,
        endMillis: Long,
        branchFilterId: String? = null
    ): ProfitCalculationResult {
        val seenTxIds = HashSet<String>(transactions.size.coerceAtLeast(16))
        var grossRecognizedRevenue = 0L
        var refundsAndReversals = 0L
        var embeddedCogs = 0L
        var standaloneCogs = 0L
        var incompleteCogsCount = 0
        var incompleteCogsRevenue = 0L

        for (tx in transactions) {
            if (!tx.isVerified) continue
            if (tx.transactionDate !in startMillis..endMillis) continue
            if (branchFilterId != null && tx.branchId != branchFilterId) continue
            if (!seenTxIds.add(tx.id)) continue

            when (tx.transactionType) {
                TransactionTypes.RECOGNIZED_REVENUE -> {
                    grossRecognizedRevenue += tx.amountPaisa
                    embeddedCogs += (tx.cogsPaisa ?: 0L)
                    if (tx.cogsPaisa == null || !tx.isCogsVerified) {
                        incompleteCogsCount++
                        incompleteCogsRevenue += tx.amountPaisa
                    }
                }
                TransactionTypes.REFUND,
                TransactionTypes.REVERSAL -> {
                    refundsAndReversals += tx.amountPaisa
                }
                TransactionTypes.DIRECT_COGS -> {
                    standaloneCogs += tx.amountPaisa
                }
            }
        }

        val seenExpenseIds = HashSet<String>(expenses.size.coerceAtLeast(16))
        var operatingExpenses = 0L
        for (exp in expenses) {
            if (exp.expenseDate !in startMillis..endMillis) continue
            if (branchFilterId != null && exp.branchId != branchFilterId) continue
            if (seenExpenseIds.add(exp.id)) {
                operatingExpenses += exp.amountPaisa
            }
        }

        val netRecognizedRevenue = (grossRecognizedRevenue - refundsAndReversals).coerceAtLeast(0L)
        val totalCogs = embeddedCogs + standaloneCogs
        val grossProfit = netRecognizedRevenue - totalCogs
        val operatingProfit = grossProfit - operatingExpenses
        val netProfit = operatingProfit

        val marginPercent = if (netRecognizedRevenue > 0L) {
            (netProfit.toDouble() / netRecognizedRevenue.toDouble()) * 100.0
        } else {
            0.0
        }

        return ProfitCalculationResult(
            recognizedRevenuePaisa = grossRecognizedRevenue,
            refundsAndReversalsPaisa = refundsAndReversals,
            netRecognizedRevenuePaisa = netRecognizedRevenue,
            costOfGoodsSoldPaisa = totalCogs,
            grossProfitPaisa = grossProfit,
            operatingExpensesPaisa = operatingExpenses,
            operatingProfitPaisa = operatingProfit,
            netProfitPaisa = netProfit,
            profitMarginPercent = marginPercent,
            incompleteCogsCount = incompleteCogsCount,
            incompleteCogsRevenuePaisa = incompleteCogsRevenue,
            isDataComplete = incompleteCogsCount == 0
        )
    }

    /**
     * Single-pass indexed aggregation: O(E + B) instead of O(B * E).
     */
    fun computeBudgetUtilizations(
        budgets: List<BudgetRecordEntity>,
        expenses: List<ExpenseRecordEntity>,
        branchFilterId: String? = null
    ): List<BudgetUtilizationResult> {
        val activeBudgets = ArrayList<BudgetRecordEntity>(budgets.size)
        val relevantBranchMonths = HashSet<String>()
        for (b in budgets) {
            if (!b.isActive) continue
            if (branchFilterId != null && b.branchId != branchFilterId) continue
            activeBudgets.add(b)
            relevantBranchMonths.add("${b.branchId}|${b.periodMonth}")
        }
        if (activeBudgets.isEmpty()) return emptyList()

        // Pre-aggregate expenses once by (branchId|yearMonth) and (branchId|yearMonth|category)
        val overallTotals = HashMap<String, Long>(relevantBranchMonths.size * 2)
        val categoryTotals = HashMap<String, Long>(expenses.size.coerceAtLeast(16))

        for (exp in expenses) {
            if (branchFilterId != null && exp.branchId != branchFilterId) continue
            val expMonth = Formatters.yearMonth(exp.expenseDate)
            val bmKey = "${exp.branchId}|$expMonth"
            if (bmKey !in relevantBranchMonths) continue
            overallTotals[bmKey] = (overallTotals[bmKey] ?: 0L) + exp.amountPaisa
            val catKey = "$bmKey|${exp.category}"
            categoryTotals[catKey] = (categoryTotals[catKey] ?: 0L) + exp.amountPaisa
        }

        return activeBudgets.map { budget ->
            val bmKey = "${budget.branchId}|${budget.periodMonth}"
            val actualSpent = if (budget.category == null) {
                overallTotals[bmKey] ?: 0L
            } else {
                categoryTotals["$bmKey|${budget.category}"] ?: 0L
            }
            val utilization = if (budget.limitAmountPaisa > 0L) {
                (actualSpent.toDouble() / budget.limitAmountPaisa.toDouble()) * 100.0
            } else {
                0.0
            }
            BudgetUtilizationResult(
                budget = budget,
                actualSpentPaisa = actualSpent,
                utilizationPercent = utilization,
                isAlertTriggered = utilization >= budget.alertThresholdPercent.toDouble(),
                isOverspent = actualSpent > budget.limitAmountPaisa
            )
        }
    }

    /**
     * Single-pass bucket accumulation for trend points: O(T + E + days) instead of O(days * (T + E)).
     */
    fun buildDailyTrendPoints(
        transactions: List<FinancialTransactionEntity>,
        expenses: List<ExpenseRecordEntity>,
        days: Int = 7,
        branchFilterId: String? = null
    ): List<TrendPoint> {
        if (days <= 0) return emptyList()
        val windowStart = Formatters.daysAgoMillis((days - 1).toLong())
        val windowEnd = windowStart + (days.toLong() * DAY_MS) - 1L

        val revBuckets = LongArray(days)
        val expBuckets = LongArray(days)

        for (tx in transactions) {
            if (!tx.isVerified) continue
            if (tx.transactionDate < windowStart || tx.transactionDate > windowEnd) continue
            if (branchFilterId != null && tx.branchId != branchFilterId) continue
            if (tx.transactionType != TransactionTypes.RECOGNIZED_REVENUE &&
                tx.transactionType != TransactionTypes.CASH_INFLOW
            ) continue
            val idx = ((tx.transactionDate - windowStart) / DAY_MS).toInt()
            if (idx in 0 until days) {
                revBuckets[idx] += tx.amountPaisa
            }
        }

        for (exp in expenses) {
            if (exp.expenseDate < windowStart || exp.expenseDate > windowEnd) continue
            if (branchFilterId != null && exp.branchId != branchFilterId) continue
            val idx = ((exp.expenseDate - windowStart) / DAY_MS).toInt()
            if (idx in 0 until days) {
                expBuckets[idx] += exp.amountPaisa
            }
        }

        val points = ArrayList<TrendPoint>(days)
        for (i in 0 until days) {
            val dayStart = windowStart + (i.toLong() * DAY_MS)
            points.add(
                TrendPoint(
                    label = Formatters.shortDay(dayStart),
                    primaryPaisa = revBuckets[i],
                    secondaryPaisa = expBuckets[i]
                )
            )
        }
        return points
    }
}
