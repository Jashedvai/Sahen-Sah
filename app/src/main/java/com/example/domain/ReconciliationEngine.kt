package com.example.domain

import com.example.data.entity.PaymentRecordEntity
import com.example.data.entity.ReconciliationRecordEntity
import java.util.UUID
import kotlin.math.abs

object ReconciliationStatuses {
    const val PENDING = "Pending"
    const val MATCHED = "Matched"
    const val RECONCILED = "Reconciled"
    const val MISMATCHED = "Mismatched"
    const val DUPLICATE = "Duplicate"
    const val FAILED = "Failed"
    const val REVERSED = "Reversed"
}

data class ProviderSettlementLine(
    val providerRef: String,
    val providerAmountPaisa: Long,
    val providerDate: Long,
    val providerStatus: String // Settled, Failed, Reversed
)

object ReconciliationEngine {

    /**
     * Evaluates a recorded payment against a provider/bank settlement line.
     * Never marks a payment as Reconciled without reliable confirmation or authorized manual approval.
     */
    fun evaluateMatch(
        payment: PaymentRecordEntity,
        settlementLine: ProviderSettlementLine?,
        existingMatchingExternalRefs: List<PaymentRecordEntity>,
        actorUserId: String,
        actorName: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ReconciliationRecordEntity {
        val duplicateDetected = existingMatchingExternalRefs.count {
            it.id != payment.id && it.externalRef.isNotBlank() && it.externalRef == payment.externalRef
        } > 0

        if (duplicateDetected) {
            return ReconciliationRecordEntity(
                id = UUID.randomUUID().toString(),
                paymentId = payment.id,
                branchId = payment.branchId,
                recordedRef = payment.referenceNo,
                providerRef = settlementLine?.providerRef ?: payment.externalRef,
                recordedAmountPaisa = payment.amountPaisa,
                providerAmountPaisa = settlementLine?.providerAmountPaisa ?: 0L,
                recordedDate = payment.createdAt,
                providerDate = settlementLine?.providerDate ?: payment.createdAt,
                status = ReconciliationStatuses.DUPLICATE,
                discrepancyReason = "Duplicate external reference detected across recorded payments.",
                reconciledByUserId = actorUserId,
                reconciledByName = actorName,
                reconciledAt = nowMillis,
                createdAt = nowMillis
            )
        }

        if (settlementLine == null) {
            return ReconciliationRecordEntity(
                id = UUID.randomUUID().toString(),
                paymentId = payment.id,
                branchId = payment.branchId,
                recordedRef = payment.referenceNo,
                providerRef = payment.externalRef,
                recordedAmountPaisa = payment.amountPaisa,
                providerAmountPaisa = 0L,
                recordedDate = payment.createdAt,
                providerDate = payment.createdAt,
                status = ReconciliationStatuses.PENDING,
                discrepancyReason = "Missing provider settlement record.",
                reconciledByUserId = actorUserId,
                reconciledByName = actorName,
                reconciledAt = nowMillis,
                createdAt = nowMillis
            )
        }

        val status = when {
            settlementLine.providerStatus == ReconciliationStatuses.FAILED -> ReconciliationStatuses.FAILED
            settlementLine.providerStatus == ReconciliationStatuses.REVERSED -> ReconciliationStatuses.REVERSED
            settlementLine.providerAmountPaisa != payment.amountPaisa -> ReconciliationStatuses.MISMATCHED
            abs(settlementLine.providerDate - payment.createdAt) > 3L * 86_400_000L -> ReconciliationStatuses.MISMATCHED
            else -> ReconciliationStatuses.MATCHED
        }

        val reason = when (status) {
            ReconciliationStatuses.MISMATCHED -> {
                if (settlementLine.providerAmountPaisa != payment.amountPaisa) {
                    "Amount differs from provider settlement."
                } else {
                    "Settlement date differs by more than 3 days."
                }
            }
            ReconciliationStatuses.FAILED -> "Provider reported transaction failure."
            ReconciliationStatuses.REVERSED -> "Provider reported transaction reversal."
            else -> "Reference, amount, and date matched provider record."
        }

        return ReconciliationRecordEntity(
            id = UUID.randomUUID().toString(),
            paymentId = payment.id,
            branchId = payment.branchId,
            recordedRef = payment.referenceNo,
            providerRef = settlementLine.providerRef,
            recordedAmountPaisa = payment.amountPaisa,
            providerAmountPaisa = settlementLine.providerAmountPaisa,
            recordedDate = payment.createdAt,
            providerDate = settlementLine.providerDate,
            status = status,
            discrepancyReason = reason,
            reconciledByUserId = actorUserId,
            reconciledByName = actorName,
            reconciledAt = nowMillis,
            createdAt = nowMillis
        )
    }
}
