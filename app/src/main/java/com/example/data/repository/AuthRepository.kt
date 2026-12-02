package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BranchEntity
import com.example.data.entity.ConsentRecordEntity
import com.example.data.entity.ConsentStatuses
import com.example.data.entity.ConsentTypes
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.LegalVersions
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.PasswordHasher
import com.example.domain.RbacAuthorizationException
import com.example.domain.RbacGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.TimeZone
import java.util.UUID

class AuthRepository(private val db: SahenSahDatabase) {
    private val coreDao = db.coreDao()
    private val securityDao = db.securityDao()

    private val _session = MutableStateFlow<AuthenticatedSession?>(null)
    val session: StateFlow<AuthenticatedSession?> = _session.asStateFlow()

    val rolesFlow: Flow<List<RoleEntity>> = coreDao.observeRoles()
    val usersFlow: Flow<List<UserEntity>> = coreDao.observeUsers()
    val consentsFlow: Flow<List<ConsentRecordEntity>> = securityDao.observeAllConsents()

    fun observeConsentsForUser(userId: String): Flow<List<ConsentRecordEntity>> =
        consentsFlow.map { all -> all.filter { it.userId == userId } }

    suspend fun getConsentsForUserSync(userId: String): List<ConsentRecordEntity> =
        securityDao.getConsentsForUserSync(userId)

    suspend fun hasCompletedRequiredConsents(userId: String): Boolean {
        val records = securityDao.getConsentsForUserSync(userId)
        val latestTerms = records.firstOrNull { it.consentType == ConsentTypes.TERMS_OF_SERVICE }
        val latestPrivacy = records.firstOrNull { it.consentType == ConsentTypes.PRIVACY_POLICY_ACK }
        val termsOk = latestTerms?.status == ConsentStatuses.GRANTED &&
            latestTerms.documentVersion == LegalVersions.CURRENT_TERMS_VERSION
        val privacyOk = latestPrivacy?.status == ConsentStatuses.GRANTED &&
            latestPrivacy.documentVersion == LegalVersions.CURRENT_POLICY_VERSION
        return termsOk && privacyOk
    }

    suspend fun canSendMarketingCommunications(userId: String): Boolean {
        val latest = securityDao.getConsentsForUserSync(userId)
            .firstOrNull { it.consentType == ConsentTypes.MARKETING_COMMUNICATIONS }
        return latest?.status == ConsentStatuses.GRANTED
    }

    suspend fun appendAuditLog(
        branchId: String,
        userId: String,
        userName: String,
        userRole: String,
        action: String,
        entityType: String,
        entityId: String,
        summary: String,
        reason: String = ""
    ) {
        val now = System.currentTimeMillis()
        val prevHash = securityDao.getLatestAuditHash() ?: PasswordHasher.sha256Hex("GENESIS|SahenSahJH")
        val raw = "$prevHash|$action|$entityType|$entityId|$branchId|$userId|$summary|$now"
        val hash = PasswordHasher.sha256Hex(raw)
        securityDao.insertAuditLog(
            AuditLogEntity(
                branchId = branchId,
                userId = userId,
                userName = userName,
                userRole = userRole,
                action = action,
                entityType = entityType,
                entityId = entityId,
                summary = summary,
                reason = reason,
                integrityHash = hash,
                previousHash = prevHash,
                createdAt = now
            )
        )
    }

    suspend fun login(username: String, password: String): Result<AuthenticatedSession> {
        DatabaseSeeder.ensureSeeded(db)
        val cleanUser = username.trim().lowercase()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter username and passcode."))
        }
        val user = coreDao.getUserByUsername(cleanUser)
            ?: return Result.failure(IllegalArgumentException("Invalid username or passcode."))

        val now = System.currentTimeMillis()
        if (!user.isActive) {
            appendAuditLog("br_main", user.id, user.fullName, "Inactive", "Failed login", "User", user.id, "Inactive account login attempt.")
            return Result.failure(IllegalStateException("Account is deactivated."))
        }

        if (user.lockedUntil > now) {
            val remainingSec = ((user.lockedUntil - now) / 1000L).coerceAtLeast(1L)
            return Result.failure(IllegalStateException("Too many failed attempts. Wait $remainingSec seconds."))
        }

        val role = coreDao.getRoleById(user.roleId)
            ?: return Result.failure(IllegalStateException("Assigned role not found."))

        val valid = withContext(Dispatchers.Default) {
            PasswordHasher.verifyPassword(password.toCharArray(), user.passwordSalt, user.passwordHash)
        }
        if (!valid) {
            val nextFailed = user.failedAttempts + 1
            val lockUntil = if (nextFailed >= 5) now + 60_000L else 0L
            coreDao.updateUser(user.copy(failedAttempts = nextFailed, lockedUntil = lockUntil))
            appendAuditLog(
                branchId = RbacGuard.parseBranchIds(user.assignedBranchIdsCsv).firstOrNull() ?: "br_main",
                userId = user.id,
                userName = user.fullName,
                userRole = role.name,
                action = "Failed login",
                entityType = "User",
                entityId = user.id,
                summary = "Failed login attempt ($nextFailed of 5)."
            )
            return Result.failure(IllegalArgumentException("Invalid username or passcode."))
        }

        val updatedUser = user.copy(failedAttempts = 0, lockedUntil = 0L, lastLoginAt = now)
        coreDao.updateUser(updatedUser)

        val permissions = RbacGuard.parsePermissions(role.permissionsCsv)
        val branches = RbacGuard.parseBranchIds(user.assignedBranchIdsCsv)
        val newSession = AuthenticatedSession(
            user = updatedUser,
            role = role,
            permissions = permissions,
            allowedBranchIds = branches,
            sessionStartedAt = now,
            lastActiveAt = now
        )
        _session.value = newSession

        appendAuditLog(
            branchId = branches.firstOrNull() ?: "br_main",
            userId = updatedUser.id,
            userName = updatedUser.fullName,
            userRole = role.name,
            action = "User login",
            entityType = "User",
            entityId = updatedUser.id,
            summary = "Signed in as ${role.name}."
        )
        return Result.success(newSession)
    }

    suspend fun requireValidSession(): AuthenticatedSession {
        val current = _session.value
            ?: throw RbacAuthorizationException("Authentication required to perform this action.")
        val now = System.currentTimeMillis()
        if (current.isExpired(now)) {
            _session.value = null
            throw RbacAuthorizationException("Session expired. Sign in again to continue.")
        }
        val dbUser = coreDao.getUserById(current.user.id)
        if (dbUser == null || !dbUser.isActive) {
            _session.value = null
            throw RbacAuthorizationException("Account is no longer active or has been deleted.")
        }
        return current
    }

    suspend fun verifyCurrentUserReauth(password: String): Boolean {
        val current = _session.value ?: return false
        val latest = coreDao.getUserById(current.user.id) ?: return false
        if (!latest.isActive) {
            _session.value = null
            return false
        }
        val now = System.currentTimeMillis()
        if (latest.lockedUntil > now) {
            return false
        }
        val valid = withContext(Dispatchers.Default) {
            PasswordHasher.verifyPassword(password.toCharArray(), latest.passwordSalt, latest.passwordHash)
        }
        if (!valid) {
            val nextFailed = latest.failedAttempts + 1
            val lockUntil = if (nextFailed >= 5) now + 60_000L else 0L
            coreDao.updateUser(latest.copy(failedAttempts = nextFailed, lockedUntil = lockUntil))
            appendAuditLog(
                branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                userId = latest.id,
                userName = latest.fullName,
                userRole = current.role.name,
                action = "Failed re-authentication",
                entityType = "User",
                entityId = latest.id,
                summary = "Failed passcode verification attempt ($nextFailed of 5)."
            )
            return false
        }
        if (latest.failedAttempts > 0 || latest.lockedUntil > 0L) {
            coreDao.updateUser(latest.copy(failedAttempts = 0, lockedUntil = 0L))
        }
        return true
    }

    suspend fun recordConsentGateDecisions(
        acceptedTerms: Boolean,
        acknowledgedPrivacyPolicy: Boolean,
        marketingConsentOptIn: Boolean,
        sourceMethod: String = "LoginConsentGate"
    ): Result<Unit> = runCatching {
        val current = requireValidSession()
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault().id
        val existingMarketing = securityDao.getConsentsForUserSync(current.user.id)
            .firstOrNull { it.consentType == ConsentTypes.MARKETING_COMMUNICATIONS }

        val marketingStatus = when {
            marketingConsentOptIn -> ConsentStatuses.GRANTED
            existingMarketing?.status == ConsentStatuses.GRANTED -> ConsentStatuses.WITHDRAWN
            else -> ConsentStatuses.DECLINED
        }
        val marketingWithdrawnAt = if (marketingStatus == ConsentStatuses.WITHDRAWN) now else null

        val records = listOf(
            ConsentRecordEntity(
                id = "cns_${UUID.randomUUID().toString().take(10)}",
                userId = current.user.id,
                usernameSnapshot = current.user.username,
                consentType = ConsentTypes.TERMS_OF_SERVICE,
                status = if (acceptedTerms) ConsentStatuses.GRANTED else ConsentStatuses.DECLINED,
                documentVersion = LegalVersions.CURRENT_TERMS_VERSION,
                sourceMethod = sourceMethod,
                timezoneId = tz,
                recordedAtMillis = now,
                withdrawnAtMillis = null
            ),
            ConsentRecordEntity(
                id = "cns_${UUID.randomUUID().toString().take(10)}",
                userId = current.user.id,
                usernameSnapshot = current.user.username,
                consentType = ConsentTypes.PRIVACY_POLICY_ACK,
                status = if (acknowledgedPrivacyPolicy) ConsentStatuses.GRANTED else ConsentStatuses.DECLINED,
                documentVersion = LegalVersions.CURRENT_POLICY_VERSION,
                sourceMethod = sourceMethod,
                timezoneId = tz,
                recordedAtMillis = now,
                withdrawnAtMillis = null
            ),
            ConsentRecordEntity(
                id = "cns_${UUID.randomUUID().toString().take(10)}",
                userId = current.user.id,
                usernameSnapshot = current.user.username,
                consentType = ConsentTypes.MARKETING_COMMUNICATIONS,
                status = marketingStatus,
                documentVersion = LegalVersions.CURRENT_POLICY_VERSION,
                sourceMethod = sourceMethod,
                timezoneId = tz,
                recordedAtMillis = now,
                withdrawnAtMillis = marketingWithdrawnAt
            )
        )

        db.withTransaction {
            securityDao.insertConsents(records)
            appendAuditLog(
                branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                userId = current.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "Consent decision",
                entityType = "ConsentRecord",
                entityId = current.user.id,
                summary = "Recorded legal selections: terms=$acceptedTerms, privacyAck=$acknowledgedPrivacyPolicy, marketing=$marketingStatus."
            )
        }

        if (!acceptedTerms || !acknowledgedPrivacyPolicy) {
            logout()
            throw IllegalStateException("Terms and Conditions acceptance and Privacy Policy acknowledgement are required to use the register.")
        }
    }

    suspend fun setMarketingConsent(
        granted: Boolean,
        sourceMethod: String = "SettingsPrivacyCenter"
    ): Result<ConsentRecordEntity> = runCatching {
        val current = requireValidSession()
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault().id
        val prior = securityDao.getConsentsForUserSync(current.user.id)
            .firstOrNull { it.consentType == ConsentTypes.MARKETING_COMMUNICATIONS }
        val status = when {
            granted -> ConsentStatuses.GRANTED
            prior?.status == ConsentStatuses.GRANTED -> ConsentStatuses.WITHDRAWN
            else -> ConsentStatuses.DECLINED
        }
        val record = ConsentRecordEntity(
            id = "cns_${UUID.randomUUID().toString().take(10)}",
            userId = current.user.id,
            usernameSnapshot = current.user.username,
            consentType = ConsentTypes.MARKETING_COMMUNICATIONS,
            status = status,
            documentVersion = LegalVersions.CURRENT_POLICY_VERSION,
            sourceMethod = sourceMethod,
            timezoneId = tz,
            recordedAtMillis = now,
            withdrawnAtMillis = if (status == ConsentStatuses.WITHDRAWN) now else null
        )
        db.withTransaction {
            securityDao.insertConsent(record)
            appendAuditLog(
                branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                userId = current.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "Consent update",
                entityType = "ConsentRecord",
                entityId = record.id,
                summary = "Marketing communications preference set to $status."
            )
        }
        record
    }

    suspend fun withdrawRequiredLegalConsent(
        consentType: String,
        sourceMethod: String = "SettingsPrivacyCenter"
    ): Result<Unit> = runCatching {
        require(consentType == ConsentTypes.TERMS_OF_SERVICE || consentType == ConsentTypes.PRIVACY_POLICY_ACK) {
            "Unsupported legal consent withdrawal type."
        }
        val current = requireValidSession()
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault().id
        val version = if (consentType == ConsentTypes.TERMS_OF_SERVICE) {
            LegalVersions.CURRENT_TERMS_VERSION
        } else {
            LegalVersions.CURRENT_POLICY_VERSION
        }
        val record = ConsentRecordEntity(
            id = "cns_${UUID.randomUUID().toString().take(10)}",
            userId = current.user.id,
            usernameSnapshot = current.user.username,
            consentType = consentType,
            status = ConsentStatuses.WITHDRAWN,
            documentVersion = version,
            sourceMethod = sourceMethod,
            timezoneId = tz,
            recordedAtMillis = now,
            withdrawnAtMillis = now
        )
        db.withTransaction {
            securityDao.insertConsent(record)
            appendAuditLog(
                branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                userId = current.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "Consent withdrawal",
                entityType = "ConsentRecord",
                entityId = record.id,
                summary = "Withdrew $consentType ($version); session closed."
            )
        }
        _session.value = null
    }

    suspend fun changePasscode(currentPassword: String, newPassword: String): Result<Unit> = runCatching {
        val current = requireValidSession()
        require(verifyCurrentUserReauth(currentPassword)) {
            "Current passcode verification failed or account is temporarily locked."
        }
        val trimmedNew = newPassword.trim()
        require(trimmedNew.length >= 6) { "New passcode must be at least 6 characters." }
        require(trimmedNew != currentPassword.trim()) { "New passcode must differ from your current passcode." }

        val (salt, hash) = withContext(Dispatchers.Default) {
            val s = PasswordHasher.generateSalt()
            s to PasswordHasher.hashPasswordStrong(trimmedNew.toCharArray(), s)
        }
        val latest = coreDao.getUserById(current.user.id) ?: error("User account not found.")
        val updated = latest.copy(
            passwordSalt = salt,
            passwordHash = hash,
            failedAttempts = 0,
            lockedUntil = 0L
        )
        db.withTransaction {
            coreDao.updateUser(updated)
            appendAuditLog(
                branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                userId = updated.id,
                userName = updated.fullName,
                userRole = current.role.name,
                action = "Credential change",
                entityType = "User",
                entityId = updated.id,
                summary = "Updated login passcode using PBKDF2-HMAC-SHA256 (100k iterations)."
            )
        }
        _session.value = current.copy(user = updated)
    }

    suspend fun deleteAccount(
        targetUserId: String? = null,
        reauthPassword: String,
        wipeShopDataConfirmed: Boolean = false,
        appContext: Context? = null
    ): Result<String> = runCatching {
        val current = requireValidSession()
        val effectiveTargetId = targetUserId?.takeIf { it.isNotBlank() } ?: current.user.id
        val isSelfDelete = effectiveTargetId == current.user.id

        if (!isSelfDelete) {
            RbacGuard.requireOwnerOnly(current, "deleting another user account")
            RbacGuard.requirePermission(current, AppPermission.MANAGE_USERS)
        }

        require(verifyCurrentUserReauth(reauthPassword)) {
            "Passcode verification failed or account is temporarily locked."
        }

        val targetUser = coreDao.getUserById(effectiveTargetId)
            ?: error("Target user account not found.")

        val activeOwners = coreDao.countActiveUsersByRole(RbacGuard.ROLE_OWNER_ID)
        val isSoleActiveOwner = targetUser.roleId == RbacGuard.ROLE_OWNER_ID && activeOwners <= 1

        if (isSoleActiveOwner && !wipeShopDataConfirmed) {
            throw IllegalStateException(
                "Sole Owner account cannot be deleted without confirming complete Horinadighi shop data wipe, or adding another Owner first."
            )
        }

        if (isSoleActiveOwner && wipeShopDataConfirmed) {
            val accountingDao = db.accountingDao()
            db.withTransaction {
                accountingDao.clearReminders()
                accountingDao.clearBudgets()
                accountingDao.clearReconciliations()
                accountingDao.clearPayments()
                accountingDao.clearExpenseHistory()
                accountingDao.clearExpenses()
                accountingDao.clearTransactions()
                accountingDao.clearCustomers()
                coreDao.getAllAccountsSync().forEach { acc ->
                    if (acc.currentBalancePaisa != 0L) {
                        coreDao.adjustAccountBalance(acc.id, -acc.currentBalancePaisa, System.currentTimeMillis())
                    }
                }
                securityDao.clearConsents()
                db.noteDao().clearAll()
                coreDao.clearUsers()
                appendAuditLog(
                    branchId = "br_main",
                    userId = "deleted_owner",
                    userName = "Deleted owner",
                    userRole = "System",
                    action = "Account and data deletion",
                    entityType = "System",
                    entityId = targetUser.id,
                    summary = "Deleted sole Owner account and cleared local register, customer, reminder, and consent records."
                )
            }
            appContext?.let { ctx ->
                File(ctx.filesDir, "backups").deleteRecursively()
                File(ctx.filesDir, "exports").deleteRecursively()
            }
            _session.value = null
            "Account and local Horinadighi shop records deleted."
        } else {
            db.withTransaction {
                securityDao.deleteConsentsForUser(targetUser.id)
                coreDao.deleteUserById(targetUser.id)
                appendAuditLog(
                    branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                    userId = if (isSelfDelete) "deleted_user" else current.user.id,
                    userName = if (isSelfDelete) "Deleted account" else current.user.fullName,
                    userRole = current.role.name,
                    action = "Account deletion",
                    entityType = "User",
                    entityId = targetUser.id,
                    summary = "Deleted account credentials and consent records (${targetUser.roleId}); Horinadighi Branch ledger retained."
                )
            }
            if (isSelfDelete) {
                _session.value = null
            }
            "Account credentials and consent records deleted."
        }
    }

    suspend fun setupInitialOwnerAccount(
        username: String,
        fullName: String,
        phone: String,
        rawPassword: String
    ): Result<AuthenticatedSession> = runCatching {
        require(coreDao.getAllUsersSync().isEmpty()) {
            "An Owner account already exists. Sign in to manage accounts."
        }
        val cleanUser = username.trim().lowercase()
        val cleanName = fullName.trim()
        require(cleanUser.length >= 3) { "Username must be at least 3 characters." }
        require(cleanName.isNotEmpty()) { "Full name is required." }
        require(rawPassword.length >= 6) { "Passcode must be at least 6 characters." }

        val now = System.currentTimeMillis()
        val (salt, hash) = withContext(Dispatchers.Default) {
            val s = PasswordHasher.generateSalt()
            s to PasswordHasher.hashPasswordStrong(rawPassword.toCharArray(), s)
        }
        val ownerRole = coreDao.getRoleById(RbacGuard.ROLE_OWNER_ID) ?: RoleEntity(
            id = RbacGuard.ROLE_OWNER_ID,
            name = "Owner",
            description = "Full access for J.H. Medicine (Horinadighi Branch).",
            isSystemRole = true,
            permissionsCsv = RbacGuard.serializePermissions(RbacGuard.ownerPermissions),
            createdAt = now
        )
        val ownerUser = UserEntity(
            id = "usr_owner_${UUID.randomUUID().toString().take(6)}",
            username = cleanUser,
            fullName = cleanName,
            phone = phone.trim(),
            passwordHash = hash,
            passwordSalt = salt,
            roleId = ownerRole.id,
            assignedBranchIdsCsv = "br_main",
            isActive = true,
            createdAt = now,
            lastLoginAt = now
        )

        db.withTransaction {
            if (coreDao.getBranchById("br_main") == null) {
                coreDao.insertBranch(
                    BranchEntity(
                        id = "br_main",
                        code = "HN-01",
                        name = "Horinadighi Branch",
                        address = "Solaiman Building, Harinadighi",
                        phone = phone.trim(),
                        managerName = cleanName,
                        isActive = true,
                        isHeadOffice = true,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            }
            coreDao.insertRole(ownerRole)
            if (coreDao.getAccountById("acc_cash_main") == null) {
                coreDao.insertAccount(
                    FinancialAccountEntity(
                        id = "acc_cash_main",
                        branchId = "br_main",
                        name = "Horinadighi Register",
                        accountType = "Cash",
                        accountNumberMasked = "HN-REG-01",
                        openingBalancePaisa = 0L,
                        currentBalancePaisa = 0L,
                        isActive = true,
                        updatedAt = now
                    )
                )
            }
            coreDao.insertUser(ownerUser)
            appendAuditLog(
                branchId = "br_main",
                userId = ownerUser.id,
                userName = ownerUser.fullName,
                userRole = ownerRole.name,
                action = "Owner setup",
                entityType = "User",
                entityId = ownerUser.id,
                summary = "Initialized Owner account for Horinadighi Branch."
            )
        }

        val session = AuthenticatedSession(
            user = ownerUser,
            role = ownerRole,
            permissions = RbacGuard.parsePermissions(ownerRole.permissionsCsv),
            allowedBranchIds = setOf("br_main"),
            sessionStartedAt = now,
            lastActiveAt = now
        )
        _session.value = session
        session
    }

    suspend fun logout() {
        val current = _session.value ?: return
        runCatching {
            appendAuditLog(
                branchId = current.allowedBranchIds.firstOrNull() ?: "br_main",
                userId = current.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "User logout",
                entityType = "User",
                entityId = current.user.id,
                summary = "Signed out."
            )
        }
        _session.value = null
    }

    fun touchSession() {
        val current = _session.value ?: return
        val now = System.currentTimeMillis()
        if (current.isExpired(now)) {
            _session.value = null
            return
        }
        _session.value = current.copy(lastActiveAt = now)
    }

    suspend fun createUser(
        username: String,
        fullName: String,
        phone: String,
        rawPassword: String,
        roleId: String,
        branchIds: Set<String>
    ): Result<UserEntity> = runCatching {
        val current = _session.value
        RbacGuard.requirePermission(current, AppPermission.MANAGE_USERS)

        // Prevent vertical privilege escalation: non-Owners cannot create Owner accounts
        if (roleId == RbacGuard.ROLE_OWNER_ID && current!!.role.id != RbacGuard.ROLE_OWNER_ID) {
            throw RbacAuthorizationException("Only the Owner can assign the Owner role.")
        }
        require(username.trim().length >= 3) { "Username must be at least 3 characters." }
        require(fullName.trim().isNotEmpty()) { "Full name is required." }
        require(rawPassword.length >= 6) { "Passcode must be at least 6 characters." }
        require(branchIds.isNotEmpty()) { "Assign at least one branch." }

        val cleanUsername = username.trim().lowercase()
        require(coreDao.getUserByUsername(cleanUsername) == null) { "Username already exists." }

        val (salt, hash) = withContext(Dispatchers.Default) {
            val s = PasswordHasher.generateSalt()
            s to PasswordHasher.hashPasswordStrong(rawPassword.toCharArray(), s)
        }
        val user = UserEntity(
            id = "usr_${UUID.randomUUID().toString().take(8)}",
            username = cleanUsername,
            fullName = fullName.trim(),
            phone = phone.trim(),
            passwordHash = hash,
            passwordSalt = salt,
            roleId = roleId,
            assignedBranchIdsCsv = branchIds.joinToString(","),
            isActive = true,
            createdAt = System.currentTimeMillis()
        )
        db.withTransaction {
            coreDao.insertUser(user)
            appendAuditLog(
                branchId = branchIds.first(),
                userId = current!!.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "Permission change",
                entityType = "User",
                entityId = user.id,
                summary = "Created user ${user.fullName} with role $roleId."
            )
        }
        user
    }

    suspend fun updateUserAccess(
        targetUserId: String,
        newRoleId: String,
        newBranchIds: Set<String>,
        isActive: Boolean
    ): Result<Unit> = runCatching {
        val current = _session.value
        RbacGuard.requirePermission(current, AppPermission.MANAGE_USERS)
        val target = coreDao.getUserById(targetUserId) ?: error("User not found.")

        if (target.roleId == RbacGuard.ROLE_OWNER_ID && current!!.role.id != RbacGuard.ROLE_OWNER_ID) {
            throw RbacAuthorizationException("Cannot modify Owner account.")
        }
        if (newRoleId == RbacGuard.ROLE_OWNER_ID && current!!.role.id != RbacGuard.ROLE_OWNER_ID) {
            throw RbacAuthorizationException("Only the Owner can grant Owner privileges.")
        }
        require(newBranchIds.isNotEmpty()) { "At least one branch must be assigned." }

        db.withTransaction {
            val updated = target.copy(
                roleId = newRoleId,
                assignedBranchIdsCsv = newBranchIds.joinToString(","),
                isActive = isActive
            )
            coreDao.updateUser(updated)
            appendAuditLog(
                branchId = newBranchIds.first(),
                userId = current!!.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "Permission change",
                entityType = "User",
                entityId = updated.id,
                summary = "Updated access for ${updated.fullName}: role=$newRoleId, active=$isActive."
            )
            if (_session.value?.user?.id == updated.id) {
                val role = coreDao.getRoleById(newRoleId)!!
                _session.value = _session.value?.copy(
                    user = updated,
                    role = role,
                    permissions = RbacGuard.parsePermissions(role.permissionsCsv),
                    allowedBranchIds = newBranchIds
                )
            }
        }
    }

    suspend fun saveCustomRole(
        roleId: String?,
        name: String,
        description: String,
        permissions: Set<AppPermission>
    ): Result<RoleEntity> = runCatching {
        val current = _session.value
        RbacGuard.requireOwnerOnly(current, "custom role management")
        require(name.trim().isNotEmpty()) { "Role name is required." }
        require(permissions.isNotEmpty()) { "Select at least one permission." }

        val existing = roleId?.let { coreDao.getRoleById(it) }
        if (existing != null && existing.id == RbacGuard.ROLE_OWNER_ID) {
            throw RbacAuthorizationException("Owner role permissions cannot be restricted.")
        }

        val role = RoleEntity(
            id = existing?.id ?: "role_custom_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            description = description.trim().ifEmpty { "Custom role" },
            isSystemRole = existing?.isSystemRole ?: false,
            permissionsCsv = RbacGuard.serializePermissions(permissions),
            createdAt = existing?.createdAt ?: System.currentTimeMillis()
        )

        db.withTransaction {
            coreDao.insertRole(role)
            appendAuditLog(
                branchId = "br_main",
                userId = current!!.user.id,
                userName = current.user.fullName,
                userRole = current.role.name,
                action = "Permission change",
                entityType = "Role",
                entityId = role.id,
                summary = "Saved role ${role.name} with ${permissions.size} permissions."
            )
        }
        // Immediately refresh active session permissions if current user holds this role
        if (_session.value?.role?.id == role.id) {
            _session.value = _session.value?.copy(
                role = role,
                permissions = permissions
            )
        }
        role
    }
}
