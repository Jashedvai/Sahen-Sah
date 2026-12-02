package com.example.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.CustomerEntity
import com.example.data.entity.ExpenseHistoryEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.entity.PaymentRecordEntity
import com.example.data.entity.ReconciliationRecordEntity
import com.example.data.entity.ReminderRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountingDao {
    // Transactions
    @Query("SELECT * FROM financial_transactions ORDER BY transactionDate DESC, createdAt DESC")
    fun observeTransactions(): Flow<List<FinancialTransactionEntity>>

    @Query("SELECT * FROM financial_transactions WHERE transactionDate >= :sinceMillis ORDER BY transactionDate DESC, createdAt DESC LIMIT :limit")
    fun observeTransactionsSince(sinceMillis: Long, limit: Int): Flow<List<FinancialTransactionEntity>>

    @Query("SELECT * FROM financial_transactions ORDER BY transactionDate DESC, createdAt DESC")
    suspend fun getAllTransactionsSync(): List<FinancialTransactionEntity>

    @Query("SELECT * FROM financial_transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): FinancialTransactionEntity?

    @Query("SELECT * FROM financial_transactions WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getTransactionByIdempotency(key: String): FinancialTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(tx: FinancialTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(txs: List<FinancialTransactionEntity>)

    @Query("SELECT * FROM financial_transactions WHERE customerId = :customerId ORDER BY transactionDate DESC, createdAt DESC")
    suspend fun getTransactionsByCustomerIdSync(customerId: String): List<FinancialTransactionEntity>

    @Update
    suspend fun updateTransaction(tx: FinancialTransactionEntity)

    @Query("DELETE FROM financial_transactions WHERE id IN (:txIds)")
    suspend fun deleteTransactionsByIds(txIds: List<String>)

    // Expenses & History
    @Query("SELECT * FROM expense_records ORDER BY expenseDate DESC, createdAt DESC")
    fun observeExpenses(): Flow<List<ExpenseRecordEntity>>

    @Query("SELECT * FROM expense_records WHERE expenseDate >= :sinceMillis ORDER BY expenseDate DESC, createdAt DESC LIMIT :limit")
    fun observeExpensesSince(sinceMillis: Long, limit: Int): Flow<List<ExpenseRecordEntity>>

    @Query("SELECT * FROM expense_records ORDER BY expenseDate DESC, createdAt DESC")
    suspend fun getAllExpensesSync(): List<ExpenseRecordEntity>

    @Query("SELECT * FROM expense_records WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: String): ExpenseRecordEntity?

    @Query("SELECT * FROM expense_records WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getExpenseByIdempotency(key: String): ExpenseRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExpense(expense: ExpenseRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenses(expenses: List<ExpenseRecordEntity>)

    @Update
    suspend fun updateExpense(expense: ExpenseRecordEntity)

    @Query("SELECT * FROM expense_history WHERE expenseId = :expenseId ORDER BY changedAt DESC")
    fun observeExpenseHistory(expenseId: String): Flow<List<ExpenseHistoryEntity>>

    @Query("SELECT * FROM expense_history ORDER BY changedAt DESC")
    suspend fun getAllExpenseHistorySync(): List<ExpenseHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExpenseHistory(history: ExpenseHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenseHistories(histories: List<ExpenseHistoryEntity>)

    // Payments & Reconciliation
    @Query("SELECT * FROM payment_records ORDER BY createdAt DESC LIMIT 250")
    fun observePayments(): Flow<List<PaymentRecordEntity>>

    @Query("SELECT * FROM payment_records ORDER BY createdAt DESC")
    suspend fun getAllPaymentsSync(): List<PaymentRecordEntity>

    @Query("SELECT * FROM payment_records WHERE id = :id LIMIT 1")
    suspend fun getPaymentById(id: String): PaymentRecordEntity?

    @Query("SELECT * FROM payment_records WHERE externalRef = :externalRef AND externalRef != ''")
    suspend fun getPaymentsByExternalRef(externalRef: String): List<PaymentRecordEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPayment(payment: PaymentRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayments(payments: List<PaymentRecordEntity>)

    @Update
    suspend fun updatePayment(payment: PaymentRecordEntity)

    @Query("SELECT * FROM reconciliation_records ORDER BY createdAt DESC LIMIT 250")
    fun observeReconciliations(): Flow<List<ReconciliationRecordEntity>>

    @Query("SELECT * FROM reconciliation_records ORDER BY createdAt DESC")
    suspend fun getAllReconciliationsSync(): List<ReconciliationRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReconciliation(record: ReconciliationRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReconciliations(records: List<ReconciliationRecordEntity>)

    // Budgets
    @Query("SELECT * FROM budget_records ORDER BY periodMonth DESC, title ASC")
    fun observeBudgets(): Flow<List<BudgetRecordEntity>>

    @Query("SELECT * FROM budget_records ORDER BY periodMonth DESC, title ASC")
    suspend fun getAllBudgetsSync(): List<BudgetRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: BudgetRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudgets(budgets: List<BudgetRecordEntity>)

    @Update
    suspend fun updateBudget(budget: BudgetRecordEntity)

    // Reminders
    @Query("SELECT * FROM reminder_records ORDER BY createdAt DESC")
    fun observeReminders(): Flow<List<ReminderRecordEntity>>

    @Query("SELECT * FROM reminder_records ORDER BY createdAt DESC")
    suspend fun getAllRemindersSync(): List<ReminderRecordEntity>

    @Query("SELECT * FROM reminder_records WHERE dedupeKey = :dedupeKey LIMIT 1")
    suspend fun getReminderByDedupeKey(dedupeKey: String): ReminderRecordEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReminder(reminder: ReminderRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminders(reminders: List<ReminderRecordEntity>)

    @Update
    suspend fun updateReminder(reminder: ReminderRecordEntity)

    // Customers
    @Query("SELECT * FROM customers WHERE isActive = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllCustomersSync(): List<CustomerEntity>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE branchId = :branchId AND normalizedPhone = :normalizedPhone AND normalizedPhone != '' AND isActive = 1 LIMIT 1")
    suspend fun getCustomerByNormalizedPhone(branchId: String, normalizedPhone: String): CustomerEntity?

    @Query("SELECT * FROM customers WHERE sourceContactId = :contactId AND branchId = :branchId AND isActive = 1 LIMIT 1")
    suspend fun getCustomerBySourceContact(branchId: String, contactId: String): CustomerEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCustomer(customer: CustomerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomers(customers: List<CustomerEntity>)

    @Update
    suspend fun updateCustomer(customer: CustomerEntity)

    @Query("DELETE FROM customers WHERE id = :customerId")
    suspend fun deleteCustomerById(customerId: String)

    @Query("DELETE FROM customers WHERE id IN (:customerIds)")
    suspend fun deleteCustomersByIds(customerIds: List<String>)

    // Clear helpers for atomic restore
    @Query("DELETE FROM customers")
    suspend fun clearCustomers()

    @Query("DELETE FROM reminder_records")
    suspend fun clearReminders()

    @Query("DELETE FROM budget_records")
    suspend fun clearBudgets()

    @Query("DELETE FROM reconciliation_records")
    suspend fun clearReconciliations()

    @Query("DELETE FROM payment_records")
    suspend fun clearPayments()

    @Query("DELETE FROM expense_history")
    suspend fun clearExpenseHistory()

    @Query("DELETE FROM expense_records")
    suspend fun clearExpenses()

    @Query("DELETE FROM financial_transactions")
    suspend fun clearTransactions()
}
