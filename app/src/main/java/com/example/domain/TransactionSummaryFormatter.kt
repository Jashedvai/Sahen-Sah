package com.example.domain

import com.example.core.format.Formatters
import com.example.data.entity.FinancialTransactionEntity

data class TransactionSummaryReport(
    val generatedAtMillis: Long,
    val totalActiveTransactions: Int,
    val medicineEntryCount: Int,
    val paymentReceiptCount: Int,
    val reversedEntryCount: Int,
    val totalMedicineCostPaisa: Long,
    val totalCollectedPaisa: Long,
    val totalRemainingDuePaisa: Long,
    val formattedText: String
)

object TransactionSummaryFormatter {

    fun generate(
        transactions: List<FinancialTransactionEntity>,
        branchName: String = "Horinadighi Branch",
        branchAddress: String = "Solaiman Building, Harinadighi",
        generatedAtMillis: Long = System.currentTimeMillis()
    ): TransactionSummaryReport {
        val activeTxs = PartyLedgerCalculator.activeTransactions(transactions)
            .sortedWith(
                compareByDescending<FinancialTransactionEntity> { it.transactionDate }
                    .thenByDescending { it.createdAt }
            )
        val reversedRefs = PartyLedgerCalculator.reversedReferenceSet(transactions)
        val reversedCount = transactions.count {
            it.transactionType == TransactionTypes.REVERSAL || it.referenceNo in reversedRefs
        }
        val overallStats = PartyLedgerCalculator.computeOverallStats(transactions)

        val sb = StringBuilder()
        sb.appendLine("J.H. Medicine — $branchName")
        sb.appendLine("Financial transactions summary report")
        sb.appendLine("Branch address: $branchAddress")
        sb.appendLine("Generated: ${Formatters.dateTime(generatedAtMillis)}")
        sb.appendLine("----------------------------------------")
        sb.appendLine("Register totals")
        sb.appendLine("Active transactions: ${Formatters.count(activeTxs.size)}")
        sb.appendLine("Medicine entries: ${Formatters.count(overallStats.medicineEntryCount)}")
        sb.appendLine("Payment receipts: ${Formatters.count(overallStats.paymentReceiptCount)}")
        if (reversedCount > 0) {
            sb.appendLine("Reversed entries excluded from totals: ${Formatters.count(reversedCount)}")
        }
        sb.appendLine("Total medicine cost: ${Formatters.currency(overallStats.totalCostPaisa)}")
        sb.appendLine("Total paid and collected: ${Formatters.currency(overallStats.totalPaidPaisa)}")
        sb.appendLine("Remaining due balance: ${Formatters.currency(overallStats.remainingDuePaisa)}")
        sb.appendLine("----------------------------------------")
        sb.appendLine("All financial transactions (${Formatters.count(activeTxs.size)})")

        if (activeTxs.isEmpty()) {
            sb.appendLine("No financial transactions recorded yet.")
        } else {
            activeTxs.forEachIndexed { index, tx ->
                val isPaymentReceipt = tx.transactionType == TransactionTypes.CASH_INFLOW
                val typeLabel = when {
                    isPaymentReceipt -> "Payment receipt"
                    PartyLedgerCalculator.isMedicineDueEntry(tx) -> "Medicine entry"
                    else -> tx.category.ifBlank { tx.transactionType }
                }
                val amountLabel = if (isPaymentReceipt) {
                    Formatters.signedCurrencyDelta(tx.amountPaisa)
                } else {
                    Formatters.currency(tx.amountPaisa)
                }

                sb.append("${index + 1}. [${Formatters.date(tx.transactionDate)}] ${tx.referenceNo} | $typeLabel")
                sb.appendLine()
                sb.append("   Party: ${tx.partyName}")
                if (tx.partyPhone.isNotBlank()) {
                    sb.append(" (${tx.partyPhone})")
                }
                sb.appendLine()
                if (isPaymentReceipt) {
                    sb.appendLine("   Collected: $amountLabel | Method: ${tx.paymentMethod}")
                } else {
                    val paidNow = (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                    sb.appendLine(
                        "   Cost: $amountLabel | Paid: ${Formatters.currency(paidNow)} | Due: ${Formatters.currency(tx.outstandingPaisa)}"
                    )
                }
                if (tx.notes.isNotBlank()) {
                    sb.appendLine("   Note: ${tx.notes}")
                }
            }
        }

        sb.appendLine("----------------------------------------")
        sb.append("Copyright © 2026 Jashed")

        return TransactionSummaryReport(
            generatedAtMillis = generatedAtMillis,
            totalActiveTransactions = activeTxs.size,
            medicineEntryCount = overallStats.medicineEntryCount,
            paymentReceiptCount = overallStats.paymentReceiptCount,
            reversedEntryCount = reversedCount,
            totalMedicineCostPaisa = overallStats.totalCostPaisa,
            totalCollectedPaisa = overallStats.totalPaidPaisa,
            totalRemainingDuePaisa = overallStats.remainingDuePaisa,
            formattedText = sb.toString()
        )
    }
}
