package com.example.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "financial_transactions",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["referenceNo"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["branchId", "transactionDate"]),
        Index(value = ["accountId"]),
        Index(value = ["customerId"]),
        Index(value = ["transactionDate"]),
        Index(value = ["transactionType", "isVerified", "transactionDate"]),
        Index(value = ["syncStatus"])
    ]
)
data class FinancialTransactionEntity(
    @PrimaryKey val id: String,
    val referenceNo: String,
    val branchId: String,
    val accountId: String,
    val transactionType: String, // RecognizedRevenue, DirectCogs, CashInflow, CashOutflow, Receivable, Payable, Refund, Reversal
    val category: String,
    val partyName: String,
    val partyPhone: String,
    val amountPaisa: Long,
    val cogsPaisa: Long?, // Null indicates COGS not recorded; flagged as incomplete profit source
    val isCogsVerified: Boolean,
    val isVerified: Boolean,
    val isFinalized: Boolean,
    val outstandingPaisa: Long,
    val paymentMethod: String,
    val notes: String,
    val transactionDate: Long,
    val createdByUserId: String,
    val syncStatus: String, // Synced, PendingSync, Conflict, Failed
    val idempotencyKey: String,
    val createdAt: Long,
    val updatedAt: Long,
    val customerId: String? = null
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "expense_records",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["referenceNo"]),
        Index(value = ["branchId", "expenseDate"]),
        Index(value = ["category"]),
        Index(value = ["accountId"]),
        Index(value = ["expenseDate"]),
        Index(value = ["paymentStatus", "expenseDate"])
    ]
)
data class ExpenseRecordEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val accountId: String,
    val category: String,
    val amountPaisa: Long,
    val expenseDate: Long,
    val description: String,
    val referenceNo: String,
    val paymentMethod: String,
    val paymentStatus: String, // Paid, Pending, Partial
    val attachmentUri: String?,
    val attachmentName: String?,
    val isFinalized: Boolean,
    val createdByUserId: String,
    val createdByName: String,
    val idempotencyKey: String,
    val createdAt: Long,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "expense_history",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["expenseId"])]
)
data class ExpenseHistoryEntity(
    @PrimaryKey val id: String,
    val expenseId: String,
    val editedByUserId: String,
    val editedByName: String,
    val previousAmountPaisa: Long,
    val newAmountPaisa: Long,
    val previousCategory: String,
    val newCategory: String,
    val changeNote: String,
    val changedAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "payment_records",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = FinancialAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["referenceNo"]),
        Index(value = ["branchId"]),
        Index(value = ["accountId"]),
        Index(value = ["externalRef"]),
        Index(value = ["status", "createdAt"])
    ]
)
data class PaymentRecordEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val accountId: String,
    val provider: String, // Cash, Bank, bKash, Nagad, Rocket, BanglaQR
    val direction: String, // Inbound, Outbound, Refund
    val amountPaisa: Long,
    val referenceNo: String,
    val externalRef: String,
    val partyName: String,
    val status: String, // Pending, Matched, Reconciled, Mismatched, Duplicate, Failed, Reversed
    val isSandbox: Boolean,
    val idempotencyKey: String,
    val createdByUserId: String,
    val createdAt: Long,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "reconciliation_records",
    foreignKeys = [
        ForeignKey(
            entity = PaymentRecordEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["paymentId"]),
        Index(value = ["branchId"])
    ]
)
data class ReconciliationRecordEntity(
    @PrimaryKey val id: String,
    val paymentId: String,
    val branchId: String,
    val recordedRef: String,
    val providerRef: String,
    val recordedAmountPaisa: Long,
    val providerAmountPaisa: Long,
    val recordedDate: Long,
    val providerDate: Long,
    val status: String, // Pending, Matched, Reconciled, Mismatched, Duplicate, Failed, Reversed
    val discrepancyReason: String,
    val reconciledByUserId: String,
    val reconciledByName: String,
    val reconciledAt: Long,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "budget_records",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [Index(value = ["branchId", "periodMonth"])]
)
data class BudgetRecordEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val title: String,
    val category: String?, // Null means overall branch budget
    val periodMonth: String, // YYYY-MM
    val limitAmountPaisa: Long,
    val alertThresholdPercent: Int = 80,
    val isActive: Boolean = true,
    val createdByUserId: String,
    val createdAt: Long,
    val updatedAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "reminder_records",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = FinancialTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["dedupeKey"], unique = true),
        Index(value = ["branchId"]),
        Index(value = ["transactionId"]),
        Index(value = ["customerId"])
    ]
)
data class ReminderRecordEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val transactionId: String?,
    val customerId: String? = null,
    val partyName: String,
    val partyPhone: String,
    val outstandingPaisa: Long,
    val channel: String, // SMS, WhatsApp, PaymentLink
    val language: String, // English, Bangla
    val messagePreview: String,
    val deliveryStatus: String, // Handed off, Scheduled, Failed
    val scheduledAt: Long,
    val sentAt: Long?,
    val dedupeKey: String,
    val createdByUserId: String,
    val createdAt: Long
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "customers",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["branchId", "normalizedPhone"]),
        Index(value = ["branchId", "name"]),
        Index(value = ["sourceContactId"]),
        Index(value = ["updatedAt"])
    ]
)
data class CustomerEntity(
    @PrimaryKey val id: String,
    val branchId: String,
    val name: String,
    val displayPhone: String,
    val normalizedPhone: String,
    val phoneType: String, // Mobile, Work, Home, Main, Other, Manual
    val email: String?,
    val sourceContactId: String?,
    val sourceLookupKey: String?,
    val notes: String,
    val isActive: Boolean = true,
    val createdByUserId: String,
    val syncStatus: String,
    val createdAt: Long,
    val updatedAt: Long
)
