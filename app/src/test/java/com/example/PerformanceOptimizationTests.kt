package com.example

import android.content.ComponentCallbacks2
import com.example.core.format.Formatters
import com.example.core.network.SyncBackoffPolicy
import com.example.core.performance.BoundedMemoryCache
import com.example.core.performance.DeviceCapabilities
import com.example.core.performance.PerformanceClassifier
import com.example.core.performance.PerformanceTier
import com.example.data.db.DatabaseMigrations
import com.example.data.entity.BudgetRecordEntity
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialAccountEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.domain.AccountingEngine
import com.example.domain.TransactionTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceOptimizationTests {

    private fun baseCapabilities(
        totalRamMb: Long,
        availableRamMb: Long = totalRamMb / 2,
        cpuCores: Int = 8,
        isLowRamDevice: Boolean = false,
        isSystemLowMemory: Boolean = false,
        isPowerSaveMode: Boolean = false,
        batteryPercent: Int = 85,
        isCharging: Boolean = false,
        reducedMotionEnabled: Boolean = false
    ) = DeviceCapabilities(
        totalRamMb = totalRamMb,
        availableRamMb = availableRamMb,
        isLowRamDevice = isLowRamDevice,
        isSystemLowMemory = isSystemLowMemory,
        cpuCores = cpuCores,
        apiLevel = 34,
        densityDpi = 420,
        screenWidthPx = 1080,
        screenHeightPx = 2400,
        availableStorageMb = 8192L,
        isPowerSaveMode = isPowerSaveMode,
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        reducedMotionEnabled = reducedMotionEnabled
    )

    @Test
    fun `device classifier adapts correctly across 2GB 3GB 4GB 6GB and 8GB RAM devices`() {
        val ram2Gb = PerformanceClassifier.classify(baseCapabilities(totalRamMb = 2048L, cpuCores = 4))
        assertEquals(PerformanceTier.LOW_RAM, ram2Gb.tier)
        assertFalse(ram2Gb.enableSoftShadows)
        assertFalse(ram2Gb.enableBlurMask)
        assertFalse(ram2Gb.enableAnimations)
        assertEquals(40, ram2Gb.listPageSize)
        assertEquals(14, ram2Gb.chartSampleLimit)

        val ram3Gb = PerformanceClassifier.classify(baseCapabilities(totalRamMb = 3072L, cpuCores = 4))
        assertEquals(PerformanceTier.LOW_RAM, ram3Gb.tier)
        assertFalse(ram3Gb.enableSoftShadows)
        assertFalse(ram3Gb.enableAnimations)

        val ram4Gb = PerformanceClassifier.classify(baseCapabilities(totalRamMb = 4096L, cpuCores = 6))
        assertEquals(PerformanceTier.BALANCED, ram4Gb.tier)
        assertTrue(ram4Gb.enableSoftShadows)
        assertFalse(ram4Gb.enableBlurMask)
        assertTrue(ram4Gb.enableAnimations)
        assertEquals(80, ram4Gb.listPageSize)

        val ram6Gb = PerformanceClassifier.classify(baseCapabilities(totalRamMb = 6144L, cpuCores = 8))
        assertEquals(PerformanceTier.BALANCED, ram6Gb.tier)
        assertTrue(ram6Gb.enableSoftShadows)
        assertFalse(ram6Gb.enableBlurMask)

        val ram8Gb = PerformanceClassifier.classify(baseCapabilities(totalRamMb = 8192L, cpuCores = 8))
        assertEquals(PerformanceTier.HIGH_PERFORMANCE, ram8Gb.tier)
        assertTrue(ram8Gb.enableSoftShadows)
        assertTrue(ram8Gb.enableBlurMask)
        assertTrue(ram8Gb.enableAnimations)
        assertEquals(150, ram8Gb.listPageSize)
        assertEquals(60, ram8Gb.chartSampleLimit)
    }

    @Test
    fun `classifier degrades under memory pressure low battery power save and reduced motion`() {
        val highCaps = baseCapabilities(totalRamMb = 8192L, cpuCores = 8)

        val trimmed = PerformanceClassifier.classify(highCaps, trimLevel = ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(PerformanceTier.LOW_RAM, trimmed.tier)
        assertFalse(trimmed.enableSoftShadows)
        assertFalse(trimmed.enableBlurMask)

        val powerSave = PerformanceClassifier.classify(highCaps.copy(isPowerSaveMode = true))
        assertEquals(PerformanceTier.HIGH_PERFORMANCE, powerSave.tier)
        assertFalse(powerSave.enableSoftShadows)
        assertFalse(powerSave.enableBlurMask)
        assertFalse(powerSave.enableAnimations)

        val lowBattery = PerformanceClassifier.classify(highCaps.copy(batteryPercent = 12, isCharging = false))
        assertFalse(lowBattery.enableSoftShadows)
        assertFalse(lowBattery.enableBlurMask)
        assertFalse(lowBattery.enableAnimations)

        val reducedMotion = PerformanceClassifier.classify(highCaps.copy(reducedMotionEnabled = true))
        assertTrue(reducedMotion.enableSoftShadows)
        assertFalse(reducedMotion.enableAnimations)

        val lowRamFlag = PerformanceClassifier.classify(highCaps.copy(isLowRamDevice = true))
        assertEquals(PerformanceTier.LOW_RAM, lowRamFlag.tier)
    }

    @Test
    fun `bounded memory cache enforces LRU eviction resize and trim`() {
        val cache = BoundedMemoryCache<String, Int>(maxEntries = 3)
        cache.put("a", 1)
        cache.put("b", 2)
        cache.put("c", 3)
        // Touch "a" so "b" becomes least-recently used
        assertEquals(1, cache.get("a"))
        cache.put("d", 4)

        assertEquals(3, cache.size())
        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(3, cache.get("c"))
        assertEquals(4, cache.get("d"))

        cache.resize(2)
        assertEquals(2, cache.size())

        cache.trimToHalf()
        assertEquals(1, cache.size())

        cache.clear()
        assertEquals(0, cache.size())
    }

    @Test
    fun `sync backoff policy enforces exponential delay cap and manual override`() {
        assertEquals(0L, SyncBackoffPolicy.computeDelayMs(0))
        assertEquals(30_000L, SyncBackoffPolicy.computeDelayMs(1))
        assertEquals(60_000L, SyncBackoffPolicy.computeDelayMs(2))
        assertEquals(120_000L, SyncBackoffPolicy.computeDelayMs(3))
        assertEquals(SyncBackoffPolicy.MAX_DELAY_MS, SyncBackoffPolicy.computeDelayMs(10))

        val now = 10_000_000L
        assertFalse(SyncBackoffPolicy.isEligibleForRetry("Synced", 0, now - 100_000L, now, false))
        assertFalse(SyncBackoffPolicy.isEligibleForRetry("Conflict", 0, now - 100_000L, now, true))
        assertTrue(SyncBackoffPolicy.isEligibleForRetry("PendingSync", 0, now, now, false))
        assertFalse(SyncBackoffPolicy.isEligibleForRetry("Failed", 1, now - 5_000L, now, false))
        assertTrue(SyncBackoffPolicy.isEligibleForRetry("Failed", 1, now - 35_000L, now, false))
        assertFalse(SyncBackoffPolicy.isEligibleForRetry("Failed", SyncBackoffPolicy.MAX_RETRY_COUNT, now - 900_000L, now, false))
        assertTrue(SyncBackoffPolicy.isEligibleForRetry("Failed", SyncBackoffPolicy.MAX_RETRY_COUNT, now, now, true))
    }

    @Test
    fun `migration 1 to 2 adds expected non-destructive indexes only`() {
        val statements = DatabaseMigrations.MIGRATION_1_2_INDEX_STATEMENTS
        assertEquals(9, statements.size)
        statements.forEach { sql ->
            assertTrue(sql.startsWith("CREATE INDEX IF NOT EXISTS"))
            assertFalse(sql.contains("DROP", ignoreCase = true))
            assertFalse(sql.contains("ALTER", ignoreCase = true))
        }
    }

    @Test
    fun `accounting engine processes large datasets accurately within tight latency`() {
        val now = System.currentTimeMillis()
        val month = Formatters.currentYearMonth()
        val accounts = listOf(
            FinancialAccountEntity("a1", "br_main", "Cash", "Cash", "01", 1_000_000L, 1_000_000L, true, now)
        )
        val transactions = List(5_000) { idx ->
            FinancialTransactionEntity(
                id = "tx_$idx",
                referenceNo = "REV-$idx",
                branchId = if (idx % 2 == 0) "br_main" else "br_station",
                accountId = "a1",
                transactionType = TransactionTypes.RECOGNIZED_REVENUE,
                category = "Counter",
                partyName = "Customer $idx",
                partyPhone = "01700000000",
                amountPaisa = 10_000L,
                cogsPaisa = 6_000L,
                isCogsVerified = true,
                isVerified = true,
                isFinalized = true,
                outstandingPaisa = 0L,
                paymentMethod = "Cash",
                notes = "",
                transactionDate = now - (idx % 14) * 86_400_000L,
                createdByUserId = "u1",
                syncStatus = "Synced",
                idempotencyKey = "k_$idx",
                createdAt = now,
                updatedAt = now
            )
        }
        val expenses = List(3_000) { idx ->
            ExpenseRecordEntity(
                id = "exp_$idx",
                branchId = if (idx % 2 == 0) "br_main" else "br_station",
                accountId = "a1",
                category = if (idx % 3 == 0) "Electricity" else "Supplies",
                amountPaisa = 2_000L,
                expenseDate = now - (idx % 14) * 86_400_000L,
                description = "Op $idx",
                referenceNo = "EXP-$idx",
                paymentMethod = "Cash",
                paymentStatus = "Paid",
                attachmentUri = null,
                attachmentName = null,
                isFinalized = true,
                createdByUserId = "u1",
                createdByName = "Owner",
                idempotencyKey = "ek_$idx",
                createdAt = now,
                updatedAt = now
            )
        }
        val budgets = List(25) { idx ->
            BudgetRecordEntity(
                id = "b_$idx",
                branchId = if (idx % 2 == 0) "br_main" else "br_station",
                title = "Budget $idx",
                category = if (idx % 3 == 0) "Electricity" else null,
                periodMonth = month,
                limitAmountPaisa = 5_000_000L,
                alertThresholdPercent = 80,
                isActive = true,
                createdByUserId = "u1",
                createdAt = now,
                updatedAt = now
            )
        }

        val startNs = System.nanoTime()
        val profit = AccountingEngine.computeProfit(transactions, expenses, now - 30L * 86_400_000L, now + 1000L)
        val cash = AccountingEngine.computeCashSummary(accounts, transactions, expenses, now - 30L * 86_400_000L, now + 1000L)
        val trend = AccountingEngine.buildDailyTrendPoints(transactions, expenses, days = 14)
        val budgetUtils = AccountingEngine.computeBudgetUtilizations(budgets, expenses)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(50_000_000L, profit.netRecognizedRevenuePaisa)
        assertEquals(30_000_000L, profit.costOfGoodsSoldPaisa)
        assertEquals(6_000_000L, profit.operatingExpensesPaisa)
        assertEquals(14_000_000L, profit.netProfitPaisa)
        assertEquals(50_000_000L, cash.totalCashInflowPaisa)
        assertEquals(6_000_000L, cash.totalCashOutflowPaisa)
        assertEquals(14, trend.size)
        assertEquals(25, budgetUtils.size)
        assertTrue("Expected < 2000ms for 8k records, took ${elapsedMs}ms", elapsedMs < 2000L)
    }
}
