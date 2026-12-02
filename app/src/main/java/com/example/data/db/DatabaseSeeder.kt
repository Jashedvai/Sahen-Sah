package com.example.data.db

import android.util.Log
import androidx.room.withTransaction
import com.example.data.entity.AuditLogEntity
import com.example.data.entity.BranchEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.SubscriptionRecordEntity
import com.example.data.entity.UserEntity
import com.example.domain.PasswordHasher
import com.example.domain.RbacGuard
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object DatabaseSeeder {

    private const val OWNER_INITIAL_PASSCODE = "901786"
    private const val LEGACY_OWNER_PASSCODE = "123456"

    @Volatile
    private var seedReady = CompletableDeferred<Unit>()

    @Volatile
    private var seededSuccessfully = false

    private val seedMutex = Mutex()

    suspend fun awaitSeedReady() {
        seedReady.await()
    }

    suspend fun ensureSeeded(db: SahenSahDatabase) {
        if (!seedReady.isCompleted) {
            seedReady.await()
        }
        if (!seededSuccessfully || db.coreDao().getAllRolesSync().isEmpty()) {
            seedIfEmpty(db)
        }
    }

    private val legacySeededUserIds = listOf("usr_accountant", "usr_manager", "usr_auditor")
    private val legacySeededRoleIds = listOf(
        RbacGuard.ROLE_ADMIN_ID,
        RbacGuard.ROLE_ACCOUNTANT_ID,
        RbacGuard.ROLE_MANAGER_ID,
        RbacGuard.ROLE_AUDITOR_ID
    )

    private fun buildUser(
        id: String,
        username: String,
        fullName: String,
        phone: String,
        rawPin: String,
        roleId: String,
        branchCsv: String,
        createdAt: Long
    ): UserEntity {
        val salt = PasswordHasher.generateSalt()
        val hash = PasswordHasher.hashPasswordStrong(rawPin.toCharArray(), salt)
        return UserEntity(
            id = id,
            username = username,
            fullName = fullName,
            phone = phone,
            passwordHash = hash,
            passwordSalt = salt,
            roleId = roleId,
            assignedBranchIdsCsv = branchCsv,
            isActive = true,
            createdAt = createdAt
        )
    }

    private fun canonicalRoles(now: Long): List<RoleEntity> = listOf(
        RoleEntity(
            id = RbacGuard.ROLE_OWNER_ID,
            name = "Owner",
            description = "Full access for J.H. Medicine (Horinadighi Branch), including due entries, payments, reminders, users, and backups.",
            isSystemRole = true,
            permissionsCsv = RbacGuard.serializePermissions(RbacGuard.ownerPermissions),
            createdAt = now
        ),
        RoleEntity(
            id = RbacGuard.ROLE_VIEWER_ID,
            name = "Viewer",
            description = "Read-only access to view screens, medicine totals, and due balances without changing anything.",
            isSystemRole = true,
            permissionsCsv = RbacGuard.serializePermissions(RbacGuard.viewerPermissions),
            createdAt = now
        )
    )

    private suspend fun ensureTwoUserBaseline(db: SahenSahDatabase) {
        val coreDao = db.coreDao()
        val existingRoles = coreDao.getAllRolesSync()
        val existingUsers = coreDao.getAllUsersSync()
        val hasLegacyState = existingRoles.any { it.id in legacySeededRoleIds } ||
            existingUsers.any { it.id in legacySeededUserIds }
        if (!hasLegacyState) return

        val now = System.currentTimeMillis()
        db.withTransaction {
            coreDao.insertRoles(canonicalRoles(now))
            coreDao.deleteUsersByIds(legacySeededUserIds)
            if (coreDao.getUserByUsername("jashim") == null && coreDao.getUserById("usr_owner") == null) {
                coreDao.insertUser(
                    buildUser("usr_owner", "jashim", "Jashim Uddin", "01812901786", OWNER_INITIAL_PASSCODE, RbacGuard.ROLE_OWNER_ID, "br_main", now)
                )
            }
            if (coreDao.getUserByUsername("viewer") == null && coreDao.getUserById("usr_viewer") == null) {
                coreDao.insertUser(
                    buildUser("usr_viewer", "viewer", "Read-only Viewer", "", "123456", RbacGuard.ROLE_VIEWER_ID, "br_main", now)
                )
            }
            coreDao.deleteUnusedRolesByIds(legacySeededRoleIds)
        }
    }

    private suspend fun rotateLegacyOwnerDefaultPasscode(db: SahenSahDatabase) {
        val coreDao = db.coreDao()
        val owner = coreDao.getUserById("usr_owner") ?: return
        val usesLegacyDefault = withContext(Dispatchers.Default) {
            PasswordHasher.verifyPassword(
                LEGACY_OWNER_PASSCODE.toCharArray(),
                owner.passwordSalt,
                owner.passwordHash
            )
        }
        if (!usesLegacyDefault) return

        val (newSalt, newHash) = withContext(Dispatchers.Default) {
            val salt = PasswordHasher.generateSalt()
            salt to PasswordHasher.hashPasswordStrong(OWNER_INITIAL_PASSCODE.toCharArray(), salt)
        }
        db.withTransaction {
            val currentOwner = coreDao.getUserById("usr_owner") ?: return@withTransaction
            coreDao.updateUser(
                currentOwner.copy(
                    passwordSalt = newSalt,
                    passwordHash = newHash,
                    failedAttempts = 0,
                    lockedUntil = 0L
                )
            )
        }
    }

    suspend fun seedIfEmpty(db: SahenSahDatabase) {
        seedMutex.withLock {
            try {
                val coreDao = db.coreDao()
                if (coreDao.getAllRolesSync().isNotEmpty()) {
                    ensureTwoUserBaseline(db)
                    rotateLegacyOwnerDefaultPasscode(db)
                    seededSuccessfully = true
                    return
                }

                db.withTransaction {
                    val securityDao = db.securityDao()
                    val now = System.currentTimeMillis()

                    // 1. Single Branch (Horinadighi Branch)
                    val branches = listOf(
                        BranchEntity(
                            id = "br_main",
                            code = "HN-01",
                            name = "Horinadighi Branch",
                            address = "Solaiman Building, Harinadighi",
                            phone = "01812901786",
                            managerName = "Jashim Uddin",
                            isActive = true,
                            isHeadOffice = true,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                    coreDao.insertBranches(branches)

                    // 2. Roles (Owner and Read-only Viewer)
                    coreDao.insertRoles(canonicalRoles(now))

                    // 3. Users (Exactly two users: Owner Jashim and Read-only Viewer)
                    val users = listOf(
                        buildUser("usr_owner", "jashim", "Jashim Uddin", "01812901786", OWNER_INITIAL_PASSCODE, RbacGuard.ROLE_OWNER_ID, "br_main", now),
                        buildUser("usr_viewer", "viewer", "Read-only Viewer", "", "123456", RbacGuard.ROLE_VIEWER_ID, "br_main", now)
                    )
                    coreDao.insertUsers(users)

                    // 4. Single Horinadighi Collection Register (zero starting balance; no fake data)
                    val accounts = listOf(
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
                    coreDao.insertAccounts(accounts)

                    // 5. Internal Single-Branch Mode Config
                    securityDao.insertSubscription(
                        SubscriptionRecordEntity(
                            id = "sub_default",
                            planTier = "Internal",
                            billingCycle = "Free",
                            status = "Active",
                            amountPaisa = 0L,
                            maxBranches = 1,
                            isCommercialModeEnabled = false,
                            startedAt = now,
                            expiresAt = null,
                            graceEndsAt = null,
                            lastVerifiedRef = "INTERNAL-SINGLE-BRANCH",
                            updatedAt = now
                        )
                    )

                    // 6. Initial Tamper-Evident Audit Chain
                    val genesisHash = PasswordHasher.sha256Hex("GENESIS|JHMedicine|$now")
                    val initHash = PasswordHasher.sha256Hex("$genesisHash|SystemInitialization|br_main|usr_owner|$now")
                    securityDao.insertAuditLog(
                        AuditLogEntity(
                            branchId = "br_main",
                            userId = "usr_owner",
                            userName = "Jashim Uddin",
                            userRole = "Owner",
                            action = "Record creation",
                            entityType = "System",
                            entityId = "init_01",
                            summary = "Initialized digital due and collection register for J.H. Medicine (Horinadighi Branch).",
                            reason = "Initial database setup",
                            integrityHash = initHash,
                            previousHash = genesisHash,
                            createdAt = now
                        )
                    )
                }
            seededSuccessfully = true
        } catch (t: Throwable) {
            seededSuccessfully = false
            Log.e("DatabaseSeeder", "Failed to seed database", t)
        } finally {
            if (!seedReady.isCompleted) {
                seedReady.complete(Unit)
            }
        }
    }
    }
}
