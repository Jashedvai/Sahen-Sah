package com.example.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.entity.BranchEntity
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.PaymentProviderConfigEntity
import com.example.data.entity.PaymentRecordEntity
import com.example.data.entity.ReconciliationRecordEntity
import com.example.data.entity.ReminderRecordEntity
import com.example.data.entity.SubscriptionRecordEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.OperationsRepository
import com.example.domain.PaymentCallbackVerificationResult
import com.example.domain.PaymentRequestPayload
import com.example.domain.ReportExporter
import com.example.domain.ReportTableData
import com.example.domain.StandardBangladeshPaymentAdapter
import kotlinx.coroutines.Dispatchers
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
data class OperationsFeedback(
    val message: String? = null,
    val isError: Boolean = false,
    val activeQrRequest: PaymentRequestPayload? = null,
    val callbackVerification: PaymentCallbackVerificationResult? = null,
    val lastReportFile: File? = null
)

class OperationsViewModel(
    authRepository: AuthRepository,
    private val operationsRepository: OperationsRepository,
    private val reportExporter: ReportExporter
) : ViewModel() {

    val branches: StateFlow<List<BranchEntity>> = combine(
        authRepository.session,
        operationsRepository.branchesFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.id) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allBranchesForAdmin: StateFlow<List<BranchEntity>> = operationsRepository.branchesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val payments: StateFlow<List<PaymentRecordEntity>> = combine(
        authRepository.session,
        operationsRepository.paymentsFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reconciliations: StateFlow<List<ReconciliationRecordEntity>> = combine(
        authRepository.session,
        operationsRepository.reconciliationsFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val budgets: StateFlow<List<BudgetRecordEntity>> = combine(
        authRepository.session,
        operationsRepository.budgetsFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reminders: StateFlow<List<ReminderRecordEntity>> = combine(
        authRepository.session,
        operationsRepository.remindersFlow
    ) { session, list ->
        list.filter { session?.canAccessBranch(it.branchId) == true }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentProviders: StateFlow<List<PaymentProviderConfigEntity>> = operationsRepository.paymentProvidersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subscription: StateFlow<SubscriptionRecordEntity?> = operationsRepository.subscriptionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _feedback = MutableStateFlow(OperationsFeedback())
    val feedback: StateFlow<OperationsFeedback> = _feedback.asStateFlow()

    fun recordAndEvaluatePayment(
        branchId: String,
        accountId: String,
        provider: String,
        amountPaisa: Long,
        referenceNo: String,
        externalRef: String,
        partyName: String,
        providerSettlementAmountPaisa: Long?,
        providerSettlementStatus: String?
    ) {
        viewModelScope.launch {
            val res = operationsRepository.recordAndEvaluatePayment(
                branchId, accountId, provider, amountPaisa, referenceNo, externalRef, partyName,
                providerSettlementAmountPaisa, providerSettlementStatus
            )
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Payment evaluated as ${it.status}.") },
                onFailure = { OperationsFeedback(it.message ?: "Payment evaluation failed.", isError = true) }
            )
        }
    }

    fun manualReconcile(paymentId: String, status: String, providerRef: String, providerAmountPaisa: Long, reason: String) {
        viewModelScope.launch {
            val res = operationsRepository.authorizeManualReconcile(paymentId, status, providerRef, providerAmountPaisa, reason)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Updated ${it.recordedRef} to ${it.status}.") },
                onFailure = { OperationsFeedback(it.message ?: "Reconciliation update denied.", isError = true) }
            )
        }
    }

    fun saveBudget(branchId: String, title: String, category: String?, periodMonth: String, limitPaisa: Long, alertThreshold: Int) {
        viewModelScope.launch {
            val res = operationsRepository.saveBudget(branchId, title, category, periodMonth, limitPaisa, alertThreshold)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Saved budget ${it.title}.") },
                onFailure = { OperationsFeedback(it.message ?: "Could not save budget.", isError = true) }
            )
        }
    }

    fun sendReminder(
        transactionId: String,
        channel: String,
        language: String,
        customMessage: String? = null
    ) {
        viewModelScope.launch {
            val res = operationsRepository.sendVerifiedReminder(transactionId, channel, language, customMessage)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Reminder handed off for ${it.partyName} via ${it.channel}.") },
                onFailure = { OperationsFeedback(it.message ?: "Could not prepare reminder.", isError = true) }
            )
        }
    }

    fun sendCustomerReminder(
        customerId: String,
        channel: String,
        language: String,
        amountPaisa: Long,
        customMessage: String
    ) {
        viewModelScope.launch {
            val res = operationsRepository.sendCustomerReminder(customerId, channel, language, amountPaisa, customMessage)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Reminder handed off for ${it.partyName} via ${it.channel}.") },
                onFailure = { OperationsFeedback(it.message ?: "Could not prepare reminder.", isError = true) }
            )
        }
    }

    fun sendPartyReminder(
        customerId: String?,
        partyName: String,
        partyPhone: String,
        outstandingPaisa: Long,
        channel: String,
        language: String,
        customMessage: String
    ) {
        viewModelScope.launch {
            val res = operationsRepository.sendPartyReminder(
                customerId = customerId,
                partyName = partyName,
                partyPhone = partyPhone,
                outstandingPaisa = outstandingPaisa,
                channel = channel,
                language = language,
                customMessage = customMessage
            )
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Reminder handed off for ${it.partyName} via ${it.channel}.") },
                onFailure = { OperationsFeedback(it.message ?: "Could not prepare reminder.", isError = true) }
            )
        }
    }

    fun sendBulkReminders(
        recipients: List<OperationsRepository.BulkReminderRecipient>,
        channel: String,
        language: String
    ) {
        viewModelScope.launch {
            val res = operationsRepository.recordBulkReminderHandoffs(recipients, channel, language)
            _feedback.value = res.fold(
                onSuccess = { list ->
                    OperationsFeedback("Prepared $channel handoff for ${list.size} parties.")
                },
                onFailure = {
                    OperationsFeedback(it.message ?: "Could not prepare bulk reminder.", isError = true)
                }
            )
        }
    }

    fun saveBranch(branchId: String?, code: String, name: String, address: String, phone: String, manager: String, active: Boolean) {
        viewModelScope.launch {
            val res = operationsRepository.saveBranch(branchId, code, name, address, phone, manager, active)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Saved branch ${it.name}.") },
                onFailure = { OperationsFeedback(it.message ?: "Branch save failed.", isError = true) }
            )
        }
    }

    fun generateQrRequest(branchId: String, providerCode: String, amountPaisa: Long, partyName: String) {
        viewModelScope.launch {
            val res = operationsRepository.generateQrPaymentRequest(branchId, providerCode, amountPaisa, partyName)
            _feedback.value = res.fold(
                onSuccess = {
                    OperationsFeedback(
                        message = "QR request ${it.referenceNo} generated in ${if (it.isSandbox) "Sandbox" else "Live"} mode.",
                        activeQrRequest = it
                    )
                },
                onFailure = { OperationsFeedback(it.message ?: "QR generation failed.", isError = true) }
            )
        }
    }

    fun verifySandboxCallback(request: PaymentRequestPayload, secret: String = "SANDBOX_KEY_2026") {
        val signature = StandardBangladeshPaymentAdapter.signHmacSha256(
            "${request.providerCode}|${request.referenceNo}|${request.amountPaisa}",
            secret
        )
        val result = operationsRepository.verifySandboxPaymentCallback(
            providerCode = request.providerCode,
            referenceNo = request.referenceNo,
            amountPaisa = request.amountPaisa,
            signatureHex = signature,
            sandboxSecret = secret
        )
        _feedback.value = _feedback.value.copy(
            callbackVerification = result,
            message = result.reason,
            isError = !result.isAuthentic
        )
    }

    fun togglePaymentProvider(providerCode: String, enabled: Boolean, merchantIdMasked: String) {
        viewModelScope.launch {
            val res = operationsRepository.togglePaymentProvider(providerCode, enabled, merchantIdMasked)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Updated provider configuration.") },
                onFailure = { OperationsFeedback(it.message ?: "Could not update provider.", isError = true) }
            )
        }
    }

    fun updateSubscription(commercial: Boolean, plan: String, cycle: String, status: String) {
        viewModelScope.launch {
            val res = operationsRepository.updateSubscriptionPlan(commercial, plan, cycle, status)
            _feedback.value = res.fold(
                onSuccess = { OperationsFeedback("Subscription updated to ${it.planTier}.") },
                onFailure = { OperationsFeedback(it.message ?: "Subscription update failed.", isError = true) }
            )
        }
    }

    fun exportReport(report: ReportTableData, prefix: String, format: String, share: Boolean = false, print: Boolean = false) {
        viewModelScope.launch {
            runCatching {
                val file = withContext(Dispatchers.IO) {
                    if (format == "PDF") {
                        reportExporter.exportPdf(report, prefix)
                    } else {
                        reportExporter.exportExcelCsv(report, prefix)
                    }
                }
                if (share) {
                    reportExporter.shareFile(file, if (format == "PDF") "application/pdf" else "text/csv", "Share ${report.title}")
                }
                if (print && format == "PDF") {
                    reportExporter.printPdfFile(file, report.title)
                }
                file
            }.onSuccess { file ->
                _feedback.value = _feedback.value.copy(
                    message = "Prepared ${file.name}.",
                    isError = false,
                    lastReportFile = file
                )
            }.onFailure { err ->
                _feedback.value = _feedback.value.copy(
                    message = err.message ?: "Report export failed.",
                    isError = true
                )
            }
        }
    }

    fun clearFeedback() {
        _feedback.value = OperationsFeedback()
    }

    class Factory(
        private val authRepository: AuthRepository,
        @Suppress("UNUSED_PARAMETER") accountingRepository: com.example.data.repository.AccountingRepository? = null,
        private val operationsRepository: OperationsRepository,
        @Suppress("UNUSED_PARAMETER") securityRepository: com.example.data.repository.SecurityRepository? = null,
        private val reportExporter: ReportExporter
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OperationsViewModel(authRepository, operationsRepository, reportExporter) as T
        }
    }
}
