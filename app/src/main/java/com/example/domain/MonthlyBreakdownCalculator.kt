package com.example.domain

import androidx.compose.runtime.Immutable
import com.example.core.format.Formatters
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialTransactionEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Immutable
data class MonthlyIncomeExpensePoint(
    val yearMonth: String,
    val shortLabel: String,
    val fullLabel: String,
    val incomePaisa: Long,
    val expensePaisa: Long,
    val netPaisa: Long,
    val entryCount: Int
)

object MonthlyBreakdownCalculator {

    private val shortMonthFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM", Locale.US).apply {
            timeZone = Formatters.DHAKA_TIMEZONE
        }
    }

    private val fullMonthFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM yyyy", Locale.US).apply {
            timeZone = Formatters.DHAKA_TIMEZONE
        }
    }

    fun buildMonthlyBreakdown(
        transactions: List<FinancialTransactionEntity>,
        expenses: List<ExpenseRecordEntity> = emptyList(),
        months: Int = 6,
        anchorMillis: Long = System.currentTimeMillis()
    ): List<MonthlyIncomeExpensePoint> {
        if (months <= 0) return emptyList()

        val monthKeys = ArrayList<String>(months)
        val shortLabels = ArrayList<String>(months)
        val fullLabels = ArrayList<String>(months)

        val cal = Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
            timeInMillis = anchorMillis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -(months - 1))
        }

        val shortFmt = shortMonthFormat.get()!!
        val fullFmt = fullMonthFormat.get()!!

        repeat(months) {
            val date = Date(cal.timeInMillis)
            monthKeys.add(Formatters.yearMonth(cal.timeInMillis))
            shortLabels.add(shortFmt.format(date))
            fullLabels.add(fullFmt.format(date))
            cal.add(Calendar.MONTH, 1)
        }

        val indexByMonth = HashMap<String, Int>(months * 2)
        monthKeys.forEachIndexed { idx, key -> indexByMonth[key] = idx }

        val incomeBuckets = LongArray(months)
        val expenseBuckets = LongArray(months)
        val countBuckets = IntArray(months)

        val activeTxs = PartyLedgerCalculator.activeTransactions(transactions)
        for (tx in activeTxs) {
            val idx = indexByMonth[Formatters.yearMonth(tx.transactionDate)] ?: continue
            countBuckets[idx] += 1
            when (tx.transactionType) {
                TransactionTypes.CASH_INFLOW -> {
                    incomeBuckets[idx] += tx.amountPaisa.coerceAtLeast(0L)
                }
                TransactionTypes.RECOGNIZED_REVENUE,
                TransactionTypes.RECEIVABLE -> {
                    incomeBuckets[idx] += (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                    val cogs = tx.cogsPaisa
                    if (cogs != null && cogs > 0L) {
                        expenseBuckets[idx] += cogs
                    }
                }
                TransactionTypes.CASH_OUTFLOW,
                TransactionTypes.DIRECT_COGS,
                TransactionTypes.REFUND -> {
                    expenseBuckets[idx] += tx.amountPaisa.coerceAtLeast(0L)
                }
            }
        }

        for (exp in expenses) {
            val idx = indexByMonth[Formatters.yearMonth(exp.expenseDate)] ?: continue
            countBuckets[idx] += 1
            expenseBuckets[idx] += exp.amountPaisa.coerceAtLeast(0L)
        }

        return (0 until months).map { i ->
            val inc = incomeBuckets[i]
            val exp = expenseBuckets[i]
            MonthlyIncomeExpensePoint(
                yearMonth = monthKeys[i],
                shortLabel = shortLabels[i],
                fullLabel = fullLabels[i],
                incomePaisa = inc,
                expensePaisa = exp,
                netPaisa = inc - exp,
                entryCount = countBuckets[i]
            )
        }
    }
}
