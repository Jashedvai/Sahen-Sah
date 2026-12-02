package com.example.data.repository

import androidx.room.withTransaction
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.format.Formatters
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.BranchEntity
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.PaymentProviderConfigEntity
import com.example.data.entity.PaymentRecordEntity
import com.example.data.entity.ReconciliationRecordEntity
import com.example.data.entity.ReminderRecordEntity
import com.example.data.entity.SubscriptionRecordEntity
import com.example.domain.AppPermission
import com.example.domain.PaymentCallbackVerificationResult
import com.example.domain.PaymentGatewayRegistry
import com.example.domain.PaymentRequestPayload
import com.example.domain.ProviderSettlementLine
import com.example.domain.RbacGuard
import com.example.domain.ReconciliationEngine
import com.example.domain.ReconciliationStatuses
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class OperationsRepository(
    private val db: SahenSahDatabase,
    private val authRepository: AuthRepository
) {
    private val coreDao = db.coreDao()
    private val accountingDao = db.accountingDao()
    private val securityDao = db.securityDao()

    val branchesFlow: Flow<List<BranchEntity>> = coreDao.observeBranches()
    val paymentsFlow: Flow<List<PaymentRecordEntity>> = accountingDao.observePayments()
    val reconciliationsFlow: Flow<List<ReconciliationRecordEntity>> = accountingDao.observeReconciliations()
    val budgetsFlow: Flow<List<BudgetRecordEntity>> = accountingDao.observeBudgets()
    val remindersFlow: Flow<List<ReminderRecordEntity>> = accountingDao.observeReminders()
    val paymentProvidersFlow: Flow<List<PaymentProviderConfigEntity>> = securityDao.observePaymentProviders()
    val subscriptionFlow: Flow<SubscriptionRecordEntity?> = securityDao.observeSubscription()

    suspend fun recordAndEvaluatePayment(
        branchId: String,
        accountId: String,
        provider: String,
        amountPaisa: Long,
        referenceNo: String,
        externalRef: String,
        partyName: String,
        providerSettlementAmountPaisa: Long?,
        providerSettlementStatus: String?
    ): Result<ReconciliationRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_RECONCILIATION)
        RbacGuard.requireBranchAccess(session, branchId)
        require(amountPaisa > 0L) { "Payment amount must be greater than zero." }
        require(referenceNo.trim().isNotEmpty()) { "Transaction reference is required." }

        val now = System.currentTimeMillis()
        val cleanExtRef = externalRef.trim()
        val existingWithExt = if (cleanExtRef.isNotEmpty()) {
            accountingDao.getPaymentsByExternalRef(cleanExtRef)
        } else {
            emptyList()
        }

        val payment = PaymentRecordEntity(
            id = "pay_${UUID.randomUUID().toString().take(8)}",
            branchId = branchId,
            accountId = accountId,
            provider = provider,
            direction = "Inbound",
            amountPaisa = amountPaisa,
            referenceNo = referenceNo.trim(),
            externalRef = cleanExtRef,
            partyName = partyName.trim().ifEmpty { "Counter settlement" },
            status = ReconciliationStatuses.PENDING,
            isSandbox = false,
            idempotencyKey = "pay_${referenceNo.trim()}_$now",
            createdByUserId = session!!.user.id,
            createdAt = now,
            updatedAt = now
        )

        val settlementLine = if (providerSettlementAmountPaisa != null && cleanExtRef.isNotEmpty()) {
            ProviderSettlementLine(
                providerRef = cleanExtRef,
                providerAmountPaisa = providerSettlementAmountPaisa,
                providerDate = now,
                providerStatus = providerSettlementStatus ?: "Settled"
            )
        } else {
            null
        }

        val rec = ReconciliationEngine.evaluateMatch(
            payment = payment,
            settlementLine = settlementLine,
            existingMatchingExternalRefs = existingWithExt,
            actorUserId = session.user.id,
            actorName = session.user.fullName,
            nowMillis = now
        )

        val updatedPayment = payment.copy(status = rec.status)
        db.withTransaction {
            accountingDao.insertPayment(updatedPayment)
            accountingDao.insertReconciliation(rec)
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Payment reconciliation",
                entityType = "PaymentRecord",
                entityId = updatedPayment.id,
                summary = "Recorded ${updatedPayment.referenceNo} with status ${rec.status}."
            )
        }
        rec
    }

    suspend fun authorizeManualReconcile(
        paymentId: String,
        targetStatus: String,
        providerRef: String,
        providerAmountPaisa: Long,
        reason: String
    ): Result<ReconciliationRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_RECONCILIATION)
        val payment = accountingDao.getPaymentById(paymentId) ?: error("Payment not found.")
        RbacGuard.requireBranchAccess(session, payment.branchId)
        require(reason.trim().length >= 3) { "Reconciliation note is required." }

        val now = System.currentTimeMillis()
        val rec = ReconciliationRecordEntity(
            id = "rec_${UUID.randomUUID().toString().take(8)}",
            paymentId = payment.id,
            branchId = payment.branchId,
            recordedRef = payment.referenceNo,
            providerRef = providerRef.trim().ifEmpty { payment.externalRef },
            recordedAmountPaisa = payment.amountPaisa,
            providerAmountPaisa = providerAmountPaisa,
            recordedDate = payment.createdAt,
            providerDate = now,
            status = targetStatus,
            discrepancyReason = reason.trim(),
            reconciledByUserId = session!!.user.id,
            reconciledByName = session.user.fullName,
            reconciledAt = now,
            createdAt = now
        )
        db.withTransaction {
            accountingDao.updatePayment(payment.copy(status = targetStatus, externalRef = rec.providerRef, updatedAt = now))
            accountingDao.insertReconciliation(rec)
            authRepository.appendAuditLog(
                branchId = payment.branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Payment reconciliation",
                entityType = "PaymentRecord",
                entityId = payment.id,
                summary = "Manual reconciliation set ${payment.referenceNo} to $targetStatus.",
                reason = reason.trim()
            )
        }
        rec
    }

    suspend fun saveBudget(
        branchId: String,
        title: String,
        category: String?,
        periodMonth: String,
        limitAmountPaisa: Long,
        alertThresholdPercent: Int
    ): Result<BudgetRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_BUDGETS)
        RbacGuard.requireBranchAccess(session, branchId)
        require(title.trim().isNotEmpty()) { "Budget title is required." }
        require(limitAmountPaisa > 0L) { "Budget limit must be greater than zero." }
        require(alertThresholdPercent in 10..100) { "Alert threshold must be between 10% and 100%." }

        val now = System.currentTimeMillis()
        val budget = BudgetRecordEntity(
            id = "bud_${UUID.randomUUID().toString().take(8)}",
            branchId = branchId,
            title = title.trim(),
            category = category,
            periodMonth = periodMonth,
            limitAmountPaisa = limitAmountPaisa,
            alertThresholdPercent = alertThresholdPercent,
            isActive = true,
            createdByUserId = session!!.user.id,
            createdAt = now,
            updatedAt = now
        )
        db.withTransaction {
            accountingDao.insertBudget(budget)
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "BudgetRecord",
                entityId = budget.id,
                summary = "Created budget ${budget.title} (${Formatters.currency(limitAmountPaisa)})."
            )
        }
        budget
    }

    data class BulkReminderRecipient(
        val customerId: String?,
        val partyName: String,
        val partyPhone: String,
        val outstandingPaisa: Long,
        val message: String
    )

    fun buildDefaultReminderMessage(
        partyName: String,
        outstandingPaisa: Long,
        language: String
    ): String {
        val amountText = Formatters.currency(outstandingPaisa)
        return if (language == "Bangla") {
            "আসসালামু আলাইকুম, $partyName। জে.এইচ. মেডিসিন (হরিণাদীঘি শাখা)-এর হিসাব অনুযায়ী আপনার বকেয়া $amountText। আপনি যদি ইতিমধ্যে পরিশোধ করে থাকেন, অনুগ্রহ করে আমাদের জানান। ধন্যবাদ।"
        } else {
            "Assalamu Alaikum, $partyName. According to our J.H. Medicine Horinadighi Branch records, your outstanding balance is $amountText. If you have already paid, please let us know. Thank you."
        }
    }

    suspend fun sendVerifiedReminder(
        transactionId: String,
        channel: String,
        language: String,
        customMessage: String? = null
    ): Result<ReminderRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.SEND_REMINDERS)

        val tx = accountingDao.getTransactionById(transactionId) ?: error("Transaction record not found.")
        RbacGuard.requireBranchAccess(session, tx.branchId)
        require(tx.isVerified && tx.outstandingPaisa > 0L) {
            "Reminders can only be sent for verified records with an outstanding balance."
        }
        require(tx.partyPhone.isNotBlank()) { "Party phone number is missing on this record." }

        val phoneCheck = PhoneNumberNormalizer.normalize(tx.partyPhone)
        require(phoneCheck.isValid) { "Party phone number is not valid for messaging." }

        val message = customMessage?.trim()?.takeIf { it.isNotEmpty() }
            ?: buildDefaultReminderMessage(tx.partyName, tx.outstandingPaisa, language)

        val now = System.currentTimeMillis()
        val reminder = ReminderRecordEntity(
            id = "rem_${UUID.randomUUID().toString().take(8)}",
            branchId = tx.branchId,
            transactionId = tx.id,
            customerId = null,
            partyName = tx.partyName,
            partyPhone = tx.partyPhone,
            outstandingPaisa = tx.outstandingPaisa,
            channel = channel,
            language = language,
            messagePreview = message,
            deliveryStatus = "Handed off",
            scheduledAt = now,
            sentAt = now,
            dedupeKey = "rem_${UUID.randomUUID()}",
            createdByUserId = session!!.user.id,
            createdAt = now
        )

        db.withTransaction {
            accountingDao.insertReminder(reminder)
            authRepository.appendAuditLog(
                branchId = tx.branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "ReminderRecord",
                entityId = reminder.id,
                summary = "Handed off $channel ($language) reminder for ${tx.partyName} (${tx.referenceNo}) to messaging app."
            )
        }
        reminder
    }

    suspend fun sendCustomerReminder(
        customerId: String,
        channel: String,
        language: String,
        amountPaisa: Long,
        customMessage: String
    ): Result<ReminderRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.SEND_REMINDERS)

        val customer = accountingDao.getCustomerById(customerId) ?: error("Customer record not found.")
        RbacGuard.requireBranchAccess(session, customer.branchId)
        require(customer.displayPhone.isNotBlank()) { "Party has no phone number on file." }
        val phoneCheck = PhoneNumberNormalizer.normalize(customer.displayPhone)
        require(phoneCheck.isValid) { "Party phone number is not valid for messaging." }
        require(amountPaisa >= 0L) { "Amount cannot be negative." }
        val cleanMsg = customMessage.trim()
        require(cleanMsg.isNotEmpty()) { "Reminder message is required." }

        val now = System.currentTimeMillis()
        val reminder = ReminderRecordEntity(
            id = "rem_${UUID.randomUUID().toString().take(8)}",
            branchId = customer.branchId,
            transactionId = null,
            customerId = customer.id,
            partyName = customer.name,
            partyPhone = customer.displayPhone,
            outstandingPaisa = amountPaisa,
            channel = channel,
            language = language,
            messagePreview = cleanMsg,
            deliveryStatus = "Handed off",
            scheduledAt = now,
            sentAt = now,
            dedupeKey = "rem_${UUID.randomUUID()}",
            createdByUserId = session!!.user.id,
            createdAt = now
        )

        db.withTransaction {
            accountingDao.insertReminder(reminder)
            authRepository.appendAuditLog(
                branchId = customer.branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "ReminderRecord",
                entityId = reminder.id,
                summary = "Handed off $channel ($language) party reminder for ${customer.name} to messaging app."
            )
        }
        reminder
    }

    suspend fun sendPartyReminder(
        customerId: String?,
        partyName: String,
        partyPhone: String,
        outstandingPaisa: Long,
        channel: String,
        language: String,
        customMessage: String
    ): Result<ReminderRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.SEND_REMINDERS)
        val branchId = "br_main"
        RbacGuard.requireBranchAccess(session, branchId)
        require(partyPhone.isNotBlank()) { "Party phone number is required." }
        require(PhoneNumberNormalizer.normalize(partyPhone).isValid) { "Party phone number is not valid." }
        val cleanMsg = customMessage.trim()
        require(cleanMsg.isNotEmpty()) { "Reminder message is required." }

        val now = System.currentTimeMillis()
        val reminder = ReminderRecordEntity(
            id = "rem_${UUID.randomUUID().toString().take(8)}",
            branchId = branchId,
            transactionId = null,
            customerId = customerId,
            partyName = partyName.trim(),
            partyPhone = partyPhone.trim(),
            outstandingPaisa = outstandingPaisa.coerceAtLeast(0L),
            channel = channel,
            language = language,
            messagePreview = cleanMsg,
            deliveryStatus = "Handed off",
            scheduledAt = now,
            sentAt = now,
            dedupeKey = "rem_${UUID.randomUUID()}",
            createdByUserId = session!!.user.id,
            createdAt = now
        )

        db.withTransaction {
            accountingDao.insertReminder(reminder)
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "ReminderRecord",
                entityId = reminder.id,
                summary = "Prepared $channel ($language) due reminder for ${reminder.partyName} (${Formatters.currency(reminder.outstandingPaisa)})."
            )
        }
        reminder
    }

    suspend fun recordBulkReminderHandoffs(
        recipients: List<BulkReminderRecipient>,
        channel: String,
        language: String
    ): Result<List<ReminderRecordEntity>> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.SEND_REMINDERS)
        val branchId = "br_main"
        RbacGuard.requireBranchAccess(session, branchId)
        val validRecipients = recipients.filter {
            it.partyPhone.isNotBlank() &&
                PhoneNumberNormalizer.normalize(it.partyPhone).isValid &&
                it.message.isNotBlank()
        }
        require(validRecipients.isNotEmpty()) { "Select at least one party with a valid phone number." }

        val now = System.currentTimeMillis()
        val records = validRecipients.map { rec ->
            ReminderRecordEntity(
                id = "rem_${UUID.randomUUID().toString().take(8)}",
                branchId = branchId,
                transactionId = null,
                customerId = rec.customerId,
                partyName = rec.partyName.trim(),
                partyPhone = rec.partyPhone.trim(),
                outstandingPaisa = rec.outstandingPaisa.coerceAtLeast(0L),
                channel = channel,
                language = language,
                messagePreview = rec.message.trim(),
                deliveryStatus = "Handed off",
                scheduledAt = now,
                sentAt = now,
                dedupeKey = "rem_${UUID.randomUUID()}",
                createdByUserId = session!!.user.id,
                createdAt = now
            )
        }

        db.withTransaction {
            records.forEach { accountingDao.insertReminder(it) }
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record creation",
                entityType = "ReminderRecord",
                entityId = records.first().id,
                summary = "Handed off bulk $channel ($language) reminder for ${records.size} parties."
            )
        }
        records
    }

    suspend fun saveBranch(
        branchId: String?,
        code: String,
        name: String,
        address: String,
        phone: String,
        managerName: String,
        isActive: Boolean
    ): Result<BranchEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_BRANCHES)
        require(code.trim().isNotEmpty()) { "Branch code is required." }
        require(name.trim().isNotEmpty()) { "Branch name is required." }

        val sub = securityDao.getSubscriptionSync()
        if (branchId == null && sub != null && sub.isCommercialModeEnabled) {
            val currentCount = coreDao.getAllBranchesSync().size
            require(currentCount < sub.maxBranches) {
                "Branch limit (${sub.maxBranches}) reached for ${sub.planTier} plan."
            }
        }

        val now = System.currentTimeMillis()
        val existing = branchId?.let { coreDao.getBranchById(it) }
        val branch = BranchEntity(
            id = existing?.id ?: "br_${UUID.randomUUID().toString().take(8)}",
            code = code.trim().uppercase(),
            name = name.trim(),
            address = address.trim(),
            phone = phone.trim(),
            managerName = managerName.trim(),
            isActive = if (existing?.isHeadOffice == true) true else isActive,
            isHeadOffice = existing?.isHeadOffice ?: false,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )
        db.withTransaction {
            coreDao.insertBranch(branch)
            authRepository.appendAuditLog(
                branchId = branch.id,
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Branch change",
                entityType = "Branch",
                entityId = branch.id,
                summary = "${if (existing == null) "Created" else "Updated"} branch ${branch.name} (${branch.code})."
            )
        }
        branch
    }

    suspend fun generateQrPaymentRequest(
        branchId: String,
        providerCode: String,
        amountPaisa: Long,
        partyName: String
    ): Result<PaymentRequestPayload> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_RECONCILIATION)
        RbacGuard.requireBranchAccess(session, branchId)
        require(amountPaisa > 0L) { "Payment request amount must be greater than zero." }

        val config = securityDao.getAllPaymentProvidersSync().firstOrNull { it.providerCode == providerCode }
            ?: error("Provider configuration not found.")
        require(config.isEnabled) { "${config.displayName} is currently disabled." }

        val now = System.currentTimeMillis()
        val refNo = "QR-${providerCode.take(3)}-${now.toString().takeLast(6)}"
        val idempotencyKey = "qr_${UUID.randomUUID().toString().take(12)}"

        val adapter = PaymentGatewayRegistry.getAdapter(providerCode)
        val payload = adapter.createPaymentRequest(
            referenceNo = refNo,
            idempotencyKey = idempotencyKey,
            amountPaisa = amountPaisa,
            merchantIdMasked = config.merchantIdMasked,
            isProductionConfigured = config.hasCredentials && config.environmentMode == "Production"
        )

        val branchAccounts = coreDao.getAllAccountsSync().filter { it.branchId == branchId && it.isActive }
        val accountId = branchAccounts.firstOrNull()?.id ?: error("No active account in branch.")

        val payment = PaymentRecordEntity(
            id = "pay_${UUID.randomUUID().toString().take(8)}",
            branchId = branchId,
            accountId = accountId,
            provider = config.displayName,
            direction = "Inbound",
            amountPaisa = amountPaisa,
            referenceNo = refNo,
            externalRef = "",
            partyName = partyName.trim().ifEmpty { "QR Request" },
            status = ReconciliationStatuses.PENDING,
            isSandbox = payload.isSandbox,
            idempotencyKey = idempotencyKey,
            createdByUserId = session!!.user.id,
            createdAt = now,
            updatedAt = now
        )
        db.withTransaction {
            accountingDao.insertPayment(payment)
            authRepository.appendAuditLog(
                branchId = branchId,
                userId = session.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Payment configuration change",
                entityType = "PaymentRequest",
                entityId = payment.id,
                summary = "Generated ${config.displayName} QR request $refNo (${if (payload.isSandbox) "Sandbox" else "Live"})."
            )
        }
        payload
    }

    fun verifySandboxPaymentCallback(
        providerCode: String,
        referenceNo: String,
        amountPaisa: Long,
        signatureHex: String,
        sandboxSecret: String
    ): PaymentCallbackVerificationResult {
        val adapter = PaymentGatewayRegistry.getAdapter(providerCode)
        return adapter.verifyCallback(
            referenceNo = referenceNo,
            amountPaisa = amountPaisa,
            callbackSignatureHex = signatureHex,
            sandboxSecret = sandboxSecret,
            isProductionConfigured = false
        )
    }

    suspend fun togglePaymentProvider(providerCode: String, enabled: Boolean, merchantIdMasked: String): Result<Unit> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requirePermission(session, AppPermission.MANAGE_PAYMENTS)
        val current = securityDao.getAllPaymentProvidersSync().firstOrNull { it.providerCode == providerCode }
            ?: error("Provider not found.")
        val updated = current.copy(
            isEnabled = enabled,
            merchantIdMasked = merchantIdMasked.trim().ifEmpty { current.merchantIdMasked },
            updatedAt = System.currentTimeMillis()
        )
        db.withTransaction {
            securityDao.insertPaymentProvider(updated)
            authRepository.appendAuditLog(
                branchId = "br_main",
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Payment configuration change",
                entityType = "PaymentProvider",
                entityId = updated.id,
                summary = "Updated ${updated.displayName}: enabled=$enabled, mode=${updated.environmentMode}."
            )
        }
    }

    suspend fun updateSubscriptionPlan(
        isCommercialEnabled: Boolean,
        planTier: String,
        billingCycle: String,
        status: String
    ): Result<SubscriptionRecordEntity> = runCatching {
        val session = authRepository.session.value
        RbacGuard.requireOwnerOnly(session, "subscription management")
        val now = System.currentTimeMillis()
        val maxBranches = when (planTier) {
            "MultiBranch" -> 25
            "Standard" -> 3
            else -> 10
        }
        val amountPaisa = when {
            !isCommercialEnabled || planTier == "Internal" || billingCycle == "Free" -> 0L
            planTier == "Standard" && billingCycle == "Monthly" -> 150_000L
            planTier == "Standard" && billingCycle == "Annual" -> 1_500_000L
            planTier == "MultiBranch" && billingCycle == "Monthly" -> 350_000L
            else -> 3_500_000L
        }
        val sub = SubscriptionRecordEntity(
            id = "sub_default",
            planTier = if (isCommercialEnabled) planTier else "Internal",
            billingCycle = if (isCommercialEnabled) billingCycle else "Free",
            status = if (isCommercialEnabled) status else "Active",
            amountPaisa = amountPaisa,
            maxBranches = maxBranches,
            isCommercialModeEnabled = isCommercialEnabled,
            startedAt = now,
            expiresAt = if (isCommercialEnabled) now + 30L * 86_400_000L else null,
            graceEndsAt = if (isCommercialEnabled) now + 37L * 86_400_000L else null,
            lastVerifiedRef = if (isCommercialEnabled) "SUB-${now.toString().takeLast(6)}" else "INTERNAL-LICENSE",
            updatedAt = now
        )
        db.withTransaction {
            securityDao.insertSubscription(sub)
            authRepository.appendAuditLog(
                branchId = "br_main",
                userId = session!!.user.id,
                userName = session.user.fullName,
                userRole = session.role.name,
                action = "Record modification",
                entityType = "Subscription",
                entityId = sub.id,
                summary = "Updated subscription: commercial=$isCommercialEnabled, plan=${sub.planTier}, status=${sub.status}."
            )
        }
        sub
    }
}
