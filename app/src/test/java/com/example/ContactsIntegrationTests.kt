package com.example

import com.example.core.contacts.ContactProjectionHelper
import com.example.core.contacts.PhoneNumberNormalizer
import com.example.core.contacts.PhoneNumberOption
import com.example.data.db.DatabaseMigrations
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.domain.RbacAuthorizationException
import com.example.domain.RbacGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactsIntegrationTests {

    @Test
    fun `bangladesh phone variations normalize to identical canonical E164 key while preserving display`() {
        val local = PhoneNumberNormalizer.normalize("01712-345-678")
        val spaced = PhoneNumberNormalizer.normalize("+880 1712 345678")
        val doubleZero = PhoneNumberNormalizer.normalize("008801712345678")
        val leadingZeroAfterCode = PhoneNumberNormalizer.normalize("+88001712345678")
        val bareCode = PhoneNumberNormalizer.normalize("8801712345678")

        assertTrue(local.isValid)
        assertTrue(local.isBangladesh)
        assertEquals("01712-345-678", local.rawDisplay)
        assertEquals("+8801712345678", local.normalizedKey)
        assertEquals("8801712345678", local.messagingDigits)

        assertEquals(local.normalizedKey, spaced.normalizedKey)
        assertEquals(local.normalizedKey, doubleZero.normalizedKey)
        assertEquals(local.normalizedKey, leadingZeroAfterCode.normalizedKey)
        assertEquals(local.normalizedKey, bareCode.normalizedKey)
        assertTrue(PhoneNumberNormalizer.areEquivalent("01712-345-678", "+880 1712 345678"))
    }

    @Test
    fun `distinct international country codes remain separate and never collide`() {
        val us = PhoneNumberNormalizer.normalize("+1 (415) 555-0101")
        val uk = PhoneNumberNormalizer.normalize("+44 7700 900123")
        val india = PhoneNumberNormalizer.normalize("+91 98765 43210")
        val bd = PhoneNumberNormalizer.normalize("01812901786")

        assertTrue(us.isValid && !us.isBangladesh)
        assertTrue(uk.isValid && !uk.isBangladesh)
        assertTrue(india.isValid && !india.isBangladesh)
        assertTrue(bd.isValid && bd.isBangladesh)

        assertEquals("+14155550101", us.normalizedKey)
        assertEquals("+447700900123", uk.normalizedKey)
        assertEquals("+919876543210", india.normalizedKey)
        assertEquals("+8801812901786", bd.normalizedKey)

        assertFalse(PhoneNumberNormalizer.areEquivalent("+14155550101", "+444155550101"))
    }

    @Test
    fun `malformed or empty phone inputs are rejected cleanly`() {
        listOf("", "   ", "abc123", "123", "017123456", "01112345678", "12+345678").forEach { raw ->
            val res = PhoneNumberNormalizer.normalize(raw)
            assertFalse("Expected invalid for '$raw'", res.isValid)
            assertEquals("", res.normalizedKey)
        }
    }

    @Test
    fun `contact projection deduplicates duplicate numbers and prefers primary`() {
        val candidates = listOf(
            PhoneNumberOption("01712-345-678", "+8801712345678", "Other", isPrimary = false),
            PhoneNumberOption("+880 1712 345678", "+8801712345678", "Mobile", isPrimary = true),
            PhoneNumberOption("01812-000-111", "+8801812000111", "Work", isPrimary = false),
            PhoneNumberOption("   ", "", "Mobile", isPrimary = false)
        )
        val deduped = ContactProjectionHelper.deduplicatePhones(candidates)
        assertEquals(2, deduped.size)
        assertEquals("+880 1712 345678", deduped[0].displayNumber)
        assertEquals("Mobile", deduped[0].typeLabel)
        assertTrue(deduped[0].isPrimary)
        assertEquals("01812-000-111", deduped[1].displayNumber)
    }

    @Test
    fun `missing phone contact list deduplicates to empty without error and initials format cleanly`() {
        assertTrue(ContactProjectionHelper.deduplicatePhones(emptyList()).isEmpty())
        assertEquals("JU", PhoneNumberNormalizer.initials("Jashim Uddin"))
        assertEquals("CL", PhoneNumberNormalizer.initials("Clinic"))
        assertEquals("?", PhoneNumberNormalizer.initials("   "))
        assertEquals("8801712345678", PhoneNumberNormalizer.whatsappDigits("01712-345-678"))
    }

    @Test
    fun `migration 2 to 3 creates customers table and upgrades reminder records non-destructively`() {
        val cusStmts = DatabaseMigrations.MIGRATION_2_3_CUSTOMER_STATEMENTS
        assertTrue(cusStmts.first().startsWith("CREATE TABLE IF NOT EXISTS `customers`"))
        assertEquals(5, cusStmts.size)
        assertEquals(4, cusStmts.drop(1).count { it.startsWith("CREATE INDEX IF NOT EXISTS") })

        val remStmts = DatabaseMigrations.MIGRATION_2_3_REMINDER_STATEMENTS
        assertTrue(remStmts.any { it.contains("CREATE TABLE IF NOT EXISTS `reminder_records_new`") })
        assertTrue(remStmts.any { it.contains("INSERT INTO `reminder_records_new`") && it.contains("FROM `reminder_records`") })
        assertTrue(remStmts.any { it.contains("ALTER TABLE `reminder_records_new` RENAME TO `reminder_records`") })
    }

    @Test
    fun `rbac separates viewer customer read access from owner manage customer write access`() {
        val now = System.currentTimeMillis()
        val viewerRole = RoleEntity(
            RbacGuard.ROLE_VIEWER_ID,
            "Viewer",
            "Read-only",
            true,
            RbacGuard.serializePermissions(RbacGuard.viewerPermissions),
            now
        )
        val viewerUser = UserEntity(
            id = "usr_viewer",
            username = "viewer",
            fullName = "Read-only Viewer",
            phone = "",
            passwordHash = "h",
            passwordSalt = "s",
            roleId = viewerRole.id,
            assignedBranchIdsCsv = "br_main",
            isActive = true,
            createdAt = now
        )
        val viewerSession = AuthenticatedSession(viewerUser, viewerRole, RbacGuard.viewerPermissions, setOf("br_main"), now, now)

        RbacGuard.requirePermission(viewerSession, AppPermission.VIEW_CUSTOMERS)
        assertThrows(RbacAuthorizationException::class.java) {
            RbacGuard.requirePermission(viewerSession, AppPermission.MANAGE_CUSTOMERS)
        }

        val ownerRole = RoleEntity(
            RbacGuard.ROLE_OWNER_ID,
            "Owner",
            "Full access",
            true,
            RbacGuard.serializePermissions(RbacGuard.ownerPermissions),
            now
        )
        val ownerUser = UserEntity(
            id = "usr_owner",
            username = "jashim",
            fullName = "Jashim",
            phone = "",
            passwordHash = "h",
            passwordSalt = "s",
            roleId = ownerRole.id,
            assignedBranchIdsCsv = "br_main",
            isActive = true,
            createdAt = now
        )
        val ownerSession = AuthenticatedSession(ownerUser, ownerRole, RbacGuard.ownerPermissions, setOf("br_main"), now, now)

        RbacGuard.requirePermission(ownerSession, AppPermission.VIEW_CUSTOMERS)
        RbacGuard.requirePermission(ownerSession, AppPermission.MANAGE_CUSTOMERS)
    }

    @Test
    fun `normalization and deduplication handle large 5000 contact address books swiftly`() {
        val startNs = System.nanoTime()
        val normalized = ArrayList<String>(5_000)
        for (i in 0 until 5_000) {
            val suffix = (10_000_000 + i).toString()
            val phone = if (i % 2 == 0) "017$suffix" else "+880 18${suffix.take(2)}-${suffix.drop(2)}"
            normalized.add(PhoneNumberNormalizer.normalizedKeyOrEmpty(phone))
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertEquals(5_000, normalized.size)
        assertTrue(normalized.all { it.startsWith("+8801") })
        assertTrue("Expected < 1500ms for 5k contacts, took ${elapsedMs}ms", elapsedMs < 1500L)
    }
}
