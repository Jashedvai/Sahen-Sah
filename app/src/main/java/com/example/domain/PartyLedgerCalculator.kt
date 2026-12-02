package com.example.domain

import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.format.Formatters
import com.example.data.entity.CustomerEntity
import com.example.data.entity.FinancialTransactionEntity

enum class PartyDueStatus(val label: String) {
    UNPAID("Unpaid"),
    PARTIAL("Partially paid"),
    PAID("Paid"),
    NO_ENTRIES("No entries")
}

data class PartyDueSummary(
    val partyKey: String,
    val displayName: String,
    val phone: String,
    val customer: CustomerEntity?,
    val totalCostPaisa: Long,
    val totalPaidPaisa: Long,
    val totalDuePaisa: Long,
    val status: PartyDueStatus,
    val openTransactions: List<FinancialTransactionEntity>,
    val allTransactions: List<FinancialTransactionEntity>,
    val lastActivityAt: Long
) {
    val hasValidPhone: Boolean
        get() = phone.isNotBlank() && PhoneNumberNormalizer.normalize(phone).isValid
}

data class MedicinePeriodStats(
    val totalCostPaisa: Long,
    val totalPaidPaisa: Long,
    val remainingDuePaisa: Long,
    val medicineEntryCount: Int,
    val paymentReceiptCount: Int
)

object PartyLedgerCalculator {

    private const val DAY_MS = 86_400_000L

    fun partyKey(partyName: String, partyPhone: String): String {
        val normPhone = PhoneNumberNormalizer.normalizedKeyOrEmpty(partyPhone)
        return if (normPhone.isNotEmpty()) {
            "phone:$normPhone"
        } else {
            "name:${partyName.trim().lowercase()}"
        }
    }

    fun reversedReferenceSet(transactions: List<FinancialTransactionEntity>): Set<String> {
        val reversed = HashSet<String>()
        for (tx in transactions) {
            if (tx.transactionType == TransactionTypes.REVERSAL && tx.referenceNo.startsWith("RVS-")) {
                reversed.add(tx.referenceNo.removePrefix("RVS-"))
            }
        }
        return reversed
    }

    fun activeTransactions(transactions: List<FinancialTransactionEntity>): List<FinancialTransactionEntity> {
        val reversedRefs = reversedReferenceSet(transactions)
        return transactions.filter { tx ->
            tx.transactionType != TransactionTypes.REVERSAL &&
                tx.referenceNo !in reversedRefs
        }
    }

    fun isMedicineDueEntry(tx: FinancialTransactionEntity): Boolean {
        return tx.transactionType == TransactionTypes.RECOGNIZED_REVENUE ||
            tx.transactionType == TransactionTypes.RECEIVABLE
    }

    fun buildPartySummaries(
        customers: List<CustomerEntity>,
        transactions: List<FinancialTransactionEntity>
    ): List<PartyDueSummary> {
        val activeTxs = activeTransactions(transactions)
        val activeCustomers = customers.filter { it.isActive }
        val activeCustomerById = activeCustomers.associateBy { it.id }
        val activeCustomerByKey = LinkedHashMap<String, CustomerEntity>()
        for (cus in activeCustomers) {
            val key = partyKey(cus.name, cus.displayPhone)
            activeCustomerByKey.putIfAbsent(key, cus)
        }

        val groupCustomers = LinkedHashMap<String, CustomerEntity>()
        for (cus in activeCustomers) {
            groupCustomers["cus:${cus.id}"] = cus
        }

        val txsByGroup = LinkedHashMap<String, MutableList<FinancialTransactionEntity>>()
        for (tx in activeTxs) {
            val linkedActive = tx.customerId?.let { activeCustomerById[it] }
                ?: activeCustomerByKey[partyKey(tx.partyName, tx.partyPhone)]
            val groupKey = if (linkedActive != null) {
                "cus:${linkedActive.id}"
            } else {
                partyKey(tx.partyName, tx.partyPhone)
            }
            txsByGroup.getOrPut(groupKey) { ArrayList() }.add(tx)
        }

        val allKeys = LinkedHashSet<String>()
        allKeys.addAll(groupCustomers.keys)
        allKeys.addAll(txsByGroup.keys)

        return allKeys.mapNotNull { key ->
            val customer = groupCustomers[key]
            val partyTxs = txsByGroup[key].orEmpty().sortedByDescending { it.transactionDate }
            if (customer == null && partyTxs.isEmpty()) return@mapNotNull null

            val medicineEntries = partyTxs.filter { isMedicineDueEntry(it) }
            val collectionReceipts = partyTxs.filter { it.transactionType == TransactionTypes.CASH_INFLOW }

            val totalCostPaisa = medicineEntries.sumOf { it.amountPaisa }
            val totalDuePaisa = medicineEntries.sumOf { it.outstandingPaisa.coerceAtLeast(0L) }
            val surplusOverpayment = collectionReceipts.sumOf { extractOverpaymentPaisa(it.notes) }
            val totalPaidPaisa = (totalCostPaisa - totalDuePaisa).coerceAtLeast(0L) + surplusOverpayment

            val status = when {
                medicineEntries.isEmpty() -> PartyDueStatus.NO_ENTRIES
                totalDuePaisa <= 0L -> PartyDueStatus.PAID
                totalPaidPaisa > 0L -> PartyDueStatus.PARTIAL
                else -> PartyDueStatus.UNPAID
            }

            val displayName = customer?.name
                ?: partyTxs.firstOrNull { it.partyName.isNotBlank() }?.partyName
                ?: "Unnamed party"
            val phone = customer?.displayPhone?.takeIf { it.isNotBlank() }
                ?: partyTxs.firstOrNull { it.partyPhone.isNotBlank() }?.partyPhone
                ?: ""
            val openEntries = medicineEntries
                .filter { it.outstandingPaisa > 0L }
                .sortedBy { it.transactionDate }
            val lastActivity = maxOf(
                customer?.updatedAt ?: 0L,
                partyTxs.maxOfOrNull { it.transactionDate } ?: 0L
            )

            PartyDueSummary(
                partyKey = key,
                displayName = displayName,
                phone = phone,
                customer = customer,
                totalCostPaisa = totalCostPaisa,
                totalPaidPaisa = totalPaidPaisa,
                totalDuePaisa = totalDuePaisa,
                status = status,
                openTransactions = openEntries,
                allTransactions = partyTxs,
                lastActivityAt = lastActivity
            )
        }.sortedWith(
            compareByDescending<PartyDueSummary> { it.totalDuePaisa > 0L }
                .thenByDescending { it.totalDuePaisa }
                .thenBy { it.displayName.lowercase() }
        )
    }

    fun computeOverallStats(transactions: List<FinancialTransactionEntity>): MedicinePeriodStats {
        val active = activeTransactions(transactions)
        val med = active.filter { isMedicineDueEntry(it) }
        val receipts = active.filter { it.transactionType == TransactionTypes.CASH_INFLOW }
        val totalCost = med.sumOf { it.amountPaisa }
        val totalDue = med.sumOf { it.outstandingPaisa.coerceAtLeast(0L) }
        val surplus = receipts.sumOf { extractOverpaymentPaisa(it.notes) }
        val totalPaid = (totalCost - totalDue).coerceAtLeast(0L) + surplus
        return MedicinePeriodStats(
            totalCostPaisa = totalCost,
            totalPaidPaisa = totalPaid,
            remainingDuePaisa = totalDue,
            medicineEntryCount = med.size,
            paymentReceiptCount = receipts.size
        )
    }

    fun computePeriodStats(
        transactions: List<FinancialTransactionEntity>,
        startMillis: Long,
        endMillis: Long
    ): MedicinePeriodStats {
        val active = activeTransactions(transactions).filter { it.transactionDate in startMillis..endMillis }
        val med = active.filter { isMedicineDueEntry(it) }
        val receipts = active.filter { it.transactionType == TransactionTypes.CASH_INFLOW }
        val totalCost = med.sumOf { it.amountPaisa }
        val remainingInPeriod = med.sumOf { it.outstandingPaisa.coerceAtLeast(0L) }
        val initialPaidInPeriod = med.sumOf { (it.amountPaisa - it.outstandingPaisa).coerceAtLeast(0L) }
        val extraReceiptsInPeriod = receipts.sumOf { it.amountPaisa }
        val totalCollected = initialPaidInPeriod + extraReceiptsInPeriod
        return MedicinePeriodStats(
            totalCostPaisa = totalCost,
            totalPaidPaisa = totalCollected,
            remainingDuePaisa = remainingInPeriod,
            medicineEntryCount = med.size,
            paymentReceiptCount = receipts.size
        )
    }

    fun buildDailyMedicineTrend(
        transactions: List<FinancialTransactionEntity>,
        days: Int = 7
    ): List<TrendPoint> {
        if (days <= 0) return emptyList()
        val windowStart = Formatters.daysAgoMillis((days - 1).toLong())
        val windowEnd = windowStart + (days.toLong() * DAY_MS) - 1L
        val costBuckets = LongArray(days)
        val paidBuckets = LongArray(days)
        val active = activeTransactions(transactions)

        for (tx in active) {
            if (tx.transactionDate < windowStart || tx.transactionDate > windowEnd) continue
            val idx = ((tx.transactionDate - windowStart) / DAY_MS).toInt()
            if (idx !in 0 until days) continue
            when {
                isMedicineDueEntry(tx) -> {
                    costBuckets[idx] += tx.amountPaisa
                    paidBuckets[idx] += (tx.amountPaisa - tx.outstandingPaisa).coerceAtLeast(0L)
                }
                tx.transactionType == TransactionTypes.CASH_INFLOW -> {
                    paidBuckets[idx] += tx.amountPaisa
                }
            }
        }

        return (0 until days).map { i ->
            val dayStart = windowStart + (i.toLong() * DAY_MS)
            TrendPoint(
                label = Formatters.shortDay(dayStart),
                primaryPaisa = costBuckets[i],
                secondaryPaisa = paidBuckets[i]
            )
        }
    }

    private fun extractOverpaymentPaisa(notes: String): Long {
        val marker = "OVERPAY_PAISA="
        val idx = notes.indexOf(marker)
        if (idx < 0) return 0L
        val start = idx + marker.length
        val digits = notes.substring(start).takeWhile { it.isDigit() }
        return digits.toLongOrNull() ?: 0L
    }
}
