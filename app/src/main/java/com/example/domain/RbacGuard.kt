package com.example.domain

import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity

enum class AppPermission(val label: String) {
    VIEW_DASHBOARD("View financial overview"),
    VIEW_ACCOUNTING("View accounting and profit"),
    MANAGE_ACCOUNTING("Create and finalize accounting records"),
    VIEW_EXPENSES("View expense ledger"),
    MANAGE_EXPENSES("Create and edit expense records"),
    APPROVE_SENSITIVE("Approve finalized records and reversals"),
    VIEW_CASH_SUMMARY("View cash and account summaries"),
    VIEW_RECONCILIATION("View payment reconciliation"),
    MANAGE_RECONCILIATION("Reconcile and adjust payments"),
    EXPORT_REPORTS("Generate and export financial reports"),
    VIEW_ANALYTICS("View analytics"),
    MANAGE_BUDGETS("Create and edit budgets"),
    SEND_REMINDERS("Send payment reminders"),
    VIEW_BRANCHES("View branch summaries"),
    MANAGE_BRANCHES("Manage branches and assignments"),
    MANAGE_BACKUPS("Create and verify backups"),
    RESTORE_BACKUPS("Restore database from backup"),
    MANAGE_USERS("Manage users and custom roles"),
    VIEW_AUDIT_LOGS("View audit trail"),
    VIEW_CUSTOMERS("View customer directory"),
    MANAGE_CUSTOMERS("Add, import, and edit customers"),
    MANAGE_PAYMENTS("Configure payment providers"),
    MANAGE_SETTINGS("Manage system settings and subscriptions")
}

class RbacAuthorizationException(message: String) : SecurityException(message)

data class AuthenticatedSession(
    val user: UserEntity,
    val role: RoleEntity,
    val permissions: Set<AppPermission>,
    val allowedBranchIds: Set<String>,
    val sessionStartedAt: Long,
    val lastActiveAt: Long
) {
    fun hasPermission(permission: AppPermission): Boolean = permission in permissions

    fun canAccessBranch(branchId: String): Boolean {
        if (role.id == RbacGuard.ROLE_OWNER_ID) return true
        return branchId in allowedBranchIds
    }

    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val idleExpired = nowMillis - lastActiveAt > RbacGuard.SESSION_IDLE_TIMEOUT_MS
        val absoluteExpired = nowMillis - sessionStartedAt > RbacGuard.SESSION_ABSOLUTE_TIMEOUT_MS
        return idleExpired || absoluteExpired
    }
}

object RbacGuard {
    const val ROLE_OWNER_ID = "role_owner"
    const val ROLE_VIEWER_ID = "role_viewer"
    const val ROLE_ADMIN_ID = "role_administrator"
    const val ROLE_ACCOUNTANT_ID = "role_accountant"
    const val ROLE_MANAGER_ID = "role_manager"
    const val ROLE_AUDITOR_ID = "role_auditor"

    const val MAX_LEDGER_PAISA = 1_000_000_000_00L // 100 Crore BDT upper safety bound
    const val SESSION_IDLE_TIMEOUT_MS = 30L * 60_000L // 30 minutes idle timeout
    const val SESSION_ABSOLUTE_TIMEOUT_MS = 12L * 60 * 60_000L // 12 hours absolute timeout

    val ownerPermissions: Set<AppPermission> = AppPermission.entries.toSet()

    val viewerPermissions: Set<AppPermission> = setOf(
        AppPermission.VIEW_DASHBOARD,
        AppPermission.VIEW_ACCOUNTING,
        AppPermission.VIEW_EXPENSES,
        AppPermission.VIEW_CASH_SUMMARY,
        AppPermission.VIEW_RECONCILIATION,
        AppPermission.VIEW_ANALYTICS,
        AppPermission.VIEW_BRANCHES,
        AppPermission.VIEW_AUDIT_LOGS,
        AppPermission.VIEW_CUSTOMERS
    )

    val adminPermissions: Set<AppPermission> = setOf(
        AppPermission.VIEW_DASHBOARD,
        AppPermission.VIEW_ACCOUNTING,
        AppPermission.MANAGE_ACCOUNTING,
        AppPermission.VIEW_EXPENSES,
        AppPermission.MANAGE_EXPENSES,
        AppPermission.VIEW_CASH_SUMMARY,
        AppPermission.VIEW_RECONCILIATION,
        AppPermission.MANAGE_RECONCILIATION,
        AppPermission.EXPORT_REPORTS,
        AppPermission.VIEW_ANALYTICS,
        AppPermission.MANAGE_BUDGETS,
        AppPermission.SEND_REMINDERS,
        AppPermission.VIEW_BRANCHES,
        AppPermission.MANAGE_BRANCHES,
        AppPermission.MANAGE_BACKUPS,
        AppPermission.MANAGE_USERS,
        AppPermission.VIEW_AUDIT_LOGS,
        AppPermission.VIEW_CUSTOMERS,
        AppPermission.MANAGE_CUSTOMERS
    )

    val accountantPermissions: Set<AppPermission> = setOf(
        AppPermission.VIEW_DASHBOARD,
        AppPermission.VIEW_ACCOUNTING,
        AppPermission.MANAGE_ACCOUNTING,
        AppPermission.VIEW_EXPENSES,
        AppPermission.MANAGE_EXPENSES,
        AppPermission.VIEW_CASH_SUMMARY,
        AppPermission.VIEW_RECONCILIATION,
        AppPermission.MANAGE_RECONCILIATION,
        AppPermission.EXPORT_REPORTS,
        AppPermission.VIEW_ANALYTICS,
        AppPermission.MANAGE_BUDGETS,
        AppPermission.SEND_REMINDERS,
        AppPermission.VIEW_CUSTOMERS,
        AppPermission.MANAGE_CUSTOMERS
    )

    val managerPermissions: Set<AppPermission> = setOf(
        AppPermission.VIEW_DASHBOARD,
        AppPermission.VIEW_ACCOUNTING,
        AppPermission.VIEW_EXPENSES,
        AppPermission.MANAGE_EXPENSES,
        AppPermission.VIEW_CASH_SUMMARY,
        AppPermission.VIEW_RECONCILIATION,
        AppPermission.VIEW_ANALYTICS,
        AppPermission.VIEW_BRANCHES,
        AppPermission.SEND_REMINDERS,
        AppPermission.EXPORT_REPORTS,
        AppPermission.VIEW_CUSTOMERS,
        AppPermission.MANAGE_CUSTOMERS
    )

    val auditorPermissions: Set<AppPermission> = viewerPermissions

    fun parsePermissions(csv: String): Set<AppPermission> {
        if (csv.isBlank()) return emptySet()
        return csv.split(",")
            .mapNotNull { token ->
                val trimmed = token.trim()
                AppPermission.entries.firstOrNull { it.name == trimmed }
            }
            .toSet()
    }

    fun serializePermissions(permissions: Set<AppPermission>): String {
        return permissions.joinToString(",") { it.name }
    }

    fun parseBranchIds(csv: String): Set<String> {
        if (csv.isBlank()) return emptySet()
        return csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun requirePermission(session: AuthenticatedSession?, permission: AppPermission) {
        if (session == null) {
            throw RbacAuthorizationException("Authentication required to perform this action.")
        }
        if (!session.user.isActive) {
            throw RbacAuthorizationException("Account is inactive.")
        }
        if (!session.hasPermission(permission)) {
            throw RbacAuthorizationException("Permission denied for ${permission.label}.")
        }
    }

    fun requireBranchAccess(session: AuthenticatedSession?, branchId: String) {
        if (session == null) {
            throw RbacAuthorizationException("Authentication required for branch access.")
        }
        if (!session.canAccessBranch(branchId)) {
            throw RbacAuthorizationException("Branch access denied for $branchId.")
        }
    }

    fun requireOwnerOnly(session: AuthenticatedSession?, actionLabel: String) {
        if (session == null || session.role.id != ROLE_OWNER_ID) {
            throw RbacAuthorizationException("Owner authorization required for $actionLabel.")
        }
    }
}
