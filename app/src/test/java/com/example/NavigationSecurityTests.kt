package com.example

import com.example.core.performance.PerformanceClassifier
import com.example.core.performance.PerformanceTier
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.RbacGuard
import com.example.ui.navigation.AppRoutes
import com.example.ui.navigation.NavigationSecurityGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationSecurityTests {

    private fun buildSession(
        roleId: String,
        roleName: String,
        permissions: Set<AppPermission>
    ): AuthenticatedSession {
        val now = 1_700_000_000_000L
        return AuthenticatedSession(
            user = UserEntity(
                id = "usr_$roleId",
                username = roleId,
                fullName = roleName,
                phone = "01700000000",
                passwordHash = "h",
                passwordSalt = "s",
                roleId = roleId,
                assignedBranchIdsCsv = "br_main",
                isActive = true,
                createdAt = now
            ),
            role = RoleEntity(
                id = roleId,
                name = roleName,
                description = roleName,
                isSystemRole = true,
                permissionsCsv = RbacGuard.serializePermissions(permissions),
                createdAt = now
            ),
            permissions = permissions,
            allowedBranchIds = setOf("br_main"),
            sessionStartedAt = now,
            lastActiveAt = now
        )
    }

    @Test
    fun `owner has full access to dashboard customers transaction entry and administration routes`() {
        val owner = buildSession(RbacGuard.ROLE_OWNER_ID, "Owner", RbacGuard.ownerPermissions)

        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.DASHBOARD))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.CUSTOMERS))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.TRANSACTION_ENTRY))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.ACCOUNTING))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.USERS_ROLES))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.BACKUP_RESTORE))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, AppRoutes.SETTINGS))

        assertEquals(AppRoutes.TRANSACTION_ENTRY, NavigationSecurityGuard.sanitizeRoute(owner, AppRoutes.TRANSACTION_ENTRY))
        assertEquals(AppRoutes.DASHBOARD, NavigationSecurityGuard.sanitizeRoute(owner, "unknown_route"))
    }

    @Test
    fun `viewer can view dashboard customers and accounting but is blocked from transaction entry and admin routes`() {
        val viewer = buildSession(RbacGuard.ROLE_VIEWER_ID, "Viewer", RbacGuard.viewerPermissions)

        assertTrue(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.DASHBOARD))
        assertTrue(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.CUSTOMERS))
        assertTrue(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.ACCOUNTING))
        assertTrue(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.SETTINGS))

        assertFalse(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.TRANSACTION_ENTRY))
        assertFalse(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.USERS_ROLES))
        assertFalse(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.BACKUP_RESTORE))
        assertFalse(NavigationSecurityGuard.canAccessRoute(viewer, AppRoutes.REMINDERS))

        assertEquals(AppRoutes.DASHBOARD, NavigationSecurityGuard.sanitizeRoute(viewer, AppRoutes.TRANSACTION_ENTRY))
        assertEquals(AppRoutes.DASHBOARD, NavigationSecurityGuard.sanitizeRoute(viewer, AppRoutes.USERS_ROLES))
        assertEquals(AppRoutes.DASHBOARD, NavigationSecurityGuard.sanitizeRoute(null, AppRoutes.CUSTOMERS))
    }

    @Test
    fun `primary bottom tabs include core screens cleanly for authenticated roles`() {
        val owner = buildSession(RbacGuard.ROLE_OWNER_ID, "Owner", RbacGuard.ownerPermissions)
        val tabs = NavigationSecurityGuard.primaryBottomTabs(owner).map { it.route }

        assertEquals(
            listOf(
                AppRoutes.DASHBOARD,
                AppRoutes.CUSTOMERS,
                AppRoutes.ACCOUNTING,
                AppRoutes.REMINDERS,
                AppRoutes.SETTINGS
            ),
            tabs
        )
        assertFalse(tabs.contains(AppRoutes.TRANSACTION_ENTRY))
    }

    @Test
    fun `performance user overrides respect low ram balanced and reduced motion preferences`() {
        val highBase = PerformanceClassifier.defaultConfigFor(PerformanceTier.HIGH_PERFORMANCE)

        val lowRamOverride = PerformanceClassifier.applyUserOverrides(
            base = highBase,
            overrideMode = "low_ram",
            lowMemoryMode = false,
            reducedAnimations = false
        )
        assertEquals(PerformanceTier.LOW_RAM, lowRamOverride.tier)
        assertFalse(lowRamOverride.enableAnimations)
        assertFalse(lowRamOverride.enableSoftShadows)
        assertEquals(40, lowRamOverride.listPageSize)

        val balancedOverride = PerformanceClassifier.applyUserOverrides(
            base = highBase,
            overrideMode = "balanced",
            lowMemoryMode = false,
            reducedAnimations = true
        )
        assertEquals(PerformanceTier.BALANCED, balancedOverride.tier)
        assertFalse(balancedOverride.enableAnimations)
        assertEquals(80, balancedOverride.listPageSize)

        val lowMemFlag = PerformanceClassifier.applyUserOverrides(
            base = highBase,
            overrideMode = "auto",
            lowMemoryMode = true,
            reducedAnimations = false
        )
        assertEquals(PerformanceTier.LOW_RAM, lowMemFlag.tier)
    }

    @Test
    fun `parameterized customer detail and prelinked collection routes enforce RBAC cleanly`() {
        val owner = buildSession(RbacGuard.ROLE_OWNER_ID, "Owner", RbacGuard.ownerPermissions)
        val viewer = buildSession(RbacGuard.ROLE_VIEWER_ID, "Viewer", RbacGuard.viewerPermissions)

        val detailRoute = AppRoutes.customerDetailRoute("cus:cus_123")
        val entryForCustomerRoute = AppRoutes.transactionEntryRoute("cus:cus_123")

        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, detailRoute))
        assertTrue(NavigationSecurityGuard.canAccessRoute(owner, entryForCustomerRoute))
        assertTrue(NavigationSecurityGuard.canAccessRoute(viewer, detailRoute))
        assertFalse(NavigationSecurityGuard.canAccessRoute(viewer, entryForCustomerRoute))
        assertEquals(AppRoutes.DASHBOARD, NavigationSecurityGuard.sanitizeRoute(viewer, entryForCustomerRoute))
    }

    @Test
    fun `regional date format preference switches rendered date format cleanly`() {
        val original = com.example.core.format.Formatters.currentDatePattern()
        try {
            val epoch = 1_768_456_800_000L // 15 Jan 2026 in Asia/Dhaka
            com.example.core.format.Formatters.setDatePattern("dd MMM yyyy")
            assertEquals("15 Jan 2026", com.example.core.format.Formatters.date(epoch))

            com.example.core.format.Formatters.setDatePattern("dd/MM/yyyy")
            assertEquals("15/01/2026", com.example.core.format.Formatters.date(epoch))

            com.example.core.format.Formatters.setDatePattern("yyyy-MM-dd")
            assertEquals("2026-01-15", com.example.core.format.Formatters.date(epoch))
        } finally {
            com.example.core.format.Formatters.setDatePattern(original)
        }
    }
}
