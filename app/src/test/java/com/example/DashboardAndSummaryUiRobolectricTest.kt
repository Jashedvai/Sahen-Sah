package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.core.format.Formatters
import com.example.core.performance.PerformanceClassifier
import com.example.core.performance.PerformanceTier
import com.example.data.entity.ExpenseRecordEntity
import com.example.data.entity.FinancialTransactionEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.domain.AuthenticatedSession
import com.example.domain.DashboardDateRangePreset
import com.example.domain.DashboardTransactionFilter
import com.example.domain.DashboardTransactionFilterCriteria
import com.example.domain.MedicinePeriodStats
import com.example.domain.MonthlyBreakdownCalculator
import com.example.domain.RbacGuard
import com.example.domain.TransactionSummaryFormatter
import com.example.domain.TransactionTypes
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.theme.SahenSahTheme
import com.example.ui.viewmodel.AuthUiState
import com.example.ui.viewmodel.DashboardUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar
import java.util.Locale
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DashboardAndSummaryUiRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun ownerSession(): AuthenticatedSession {
        val now = 1_750_000_000_000L
        return AuthenticatedSession(
            user = UserEntity(
                id = "usr_owner",
                username = "jashim",
                fullName = "Jashim Uddin",
                phone = "01812901786",
                passwordHash = "v2\$100000\$stub",
                passwordSalt = "stub",
                roleId = RbacGuard.ROLE_OWNER_ID,
                assignedBranchIdsCsv = "br_main",
                isActive = true,
                createdAt = now
            ),
            role = RoleEntity(
                id = RbacGuard.ROLE_OWNER_ID,
                name = "Owner",
                description = "Owner",
                isSystemRole = true,
                permissionsCsv = RbacGuard.serializePermissions(RbacGuard.ownerPermissions),
                createdAt = now
            ),
            permissions = RbacGuard.ownerPermissions,
            allowedBranchIds = setOf("br_main"),
            sessionStartedAt = now,
            lastActiveAt = now
        )
    }

    private fun sampleTransactions(count: Int): List<FinancialTransactionEntity> {
        val base = 1_750_000_000_000L
        return (1..count).map { idx ->
            val isPayment = idx % 3 == 0
            FinancialTransactionEntity(
                id = "tx_$idx",
                referenceNo = if (isPayment) "PAY-100$idx" else "MED-100$idx",
                branchId = "br_main",
                accountId = "acc_cash_main",
                transactionType = if (isPayment) TransactionTypes.CASH_INFLOW else TransactionTypes.RECOGNIZED_REVENUE,
                category = if (isPayment) "Collection payment" else "Medicine due",
                partyName = "Patient $idx",
                partyPhone = "0171100000$idx",
                amountPaisa = idx * 10_000L,
                cogsPaisa = null,
                isCogsVerified = true,
                isVerified = true,
                isFinalized = false,
                outstandingPaisa = if (isPayment) 0L else idx * 5_000L,
                paymentMethod = "Cash",
                notes = if (isPayment) "Installment $idx" else "Prescription $idx",
                transactionDate = base + idx * 86_400_000L,
                createdByUserId = "usr_owner",
                syncStatus = "PendingSync",
                idempotencyKey = "idem_$idx",
                createdAt = base + idx * 86_400_000L,
                updatedAt = base + idx * 86_400_000L
            )
        }
    }

    @Test
    fun `TransactionSummaryFormatter formats empty and populated registers accurately`() {
        val emptyReport = TransactionSummaryFormatter.generate(emptyList(), generatedAtMillis = 1_750_000_000_000L)
        assertEquals(0, emptyReport.totalActiveTransactions)
        assertEquals(0L, emptyReport.totalMedicineCostPaisa)
        assertTrue(emptyReport.formattedText.contains("No financial transactions recorded yet."))
        assertTrue(emptyReport.formattedText.contains("Copyright © 2026 Jashed"))

        val txs = sampleTransactions(4) + FinancialTransactionEntity(
            id = "tx_rev_1",
            referenceNo = "RVS-MED-1001",
            branchId = "br_main",
            accountId = "acc_cash_main",
            transactionType = TransactionTypes.REVERSAL,
            category = "Reversal",
            partyName = "Patient 1",
            partyPhone = "01711000001",
            amountPaisa = 10_000L,
            cogsPaisa = null,
            isCogsVerified = true,
            isVerified = true,
            isFinalized = true,
            outstandingPaisa = 0L,
            paymentMethod = "Cash",
            notes = "Entry correction",
            transactionDate = 1_750_500_000_000L,
            createdByUserId = "usr_owner",
            syncStatus = "PendingSync",
            idempotencyKey = "idem_rev",
            createdAt = 1_750_500_000_000L,
            updatedAt = 1_750_500_000_000L
        )
        val report = TransactionSummaryFormatter.generate(txs, generatedAtMillis = 1_750_600_000_000L)
        assertEquals(3, report.totalActiveTransactions)
        assertEquals(2, report.reversedEntryCount)
        assertTrue(report.formattedText.contains("MED-1002"))
        assertTrue(report.formattedText.contains("PAY-1003"))
        assertTrue(report.formattedText.contains("MED-1004"))
        assertFalse(report.formattedText.contains("MED-1001 |"))
        assertTrue(report.formattedText.contains("Reversed entries excluded from totals: 2"))
    }

    @Test
    fun `LoginScreen masks password field without revealing passcode in UI`() {
        var submittedUser = ""
        var submittedPass = ""

        composeTestRule.setContent {
            SahenSahTheme(
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                LoginScreen(
                    uiState = AuthUiState(),
                    hasAnyUsers = true,
                    onLogin = { u, p ->
                        submittedUser = u
                        submittedPass = p
                    }
                )
            }
        }
        composeTestRule.waitForIdle()

        assertTrue(composeTestRule.onAllNodesWithText("901786", substring = true).fetchSemanticsNodes().isEmpty())
        val passwordInput = composeTestRule.onNode(
            hasAnyAncestor(hasTestTag("login_password_input")) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Password) and
                hasSetTextAction()
        )
        passwordInput.assertExists()
        passwordInput.performTextInput("901786")
        composeTestRule.onNodeWithTag("login_submit_button").performClick()
        composeTestRule.waitForIdle()

        assertEquals("jashim", submittedUser)
        assertEquals("901786", submittedPass)
    }

    @Test
    fun `DashboardScreen shows recent transactions FloatingActionButton and formatted summary report of all transactions`() {
        val allTxs = sampleTransactions(10).sortedByDescending { it.transactionDate }
        val recentTxs = allTxs.take(3)
        var navigatedRoute: String? = null

        composeTestRule.setContent {
            SahenSahTheme(
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                DashboardScreen(
                    state = DashboardUiState(
                        isLoading = false,
                        medicineStats = MedicinePeriodStats(370_000L, 185_000L, 185_000L, 7, 3),
                        recentTransactions = recentTxs,
                        allTransactions = allTxs,
                        snapshotTimestamp = 1_750_900_000_000L
                    ),
                    session = ownerSession(),
                    onNavigateRoute = { navigatedRoute = it },
                    onCollectPartyPayment = { _, _, _, _, _, _ -> }
                )
            }
        }
        composeTestRule.waitForIdle()

        // FAB is displayed and navigates to log new entry
        composeTestRule.onNodeWithTag("dashboard_add_entry_fab").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertEquals(AppRoutes.TRANSACTION_ENTRY, navigatedRoute)

        // Recent financial transactions list displays the latest entry (Patient 10)
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasText("Patient 10", substring = true))

        // Open formatted summary report dialog and confirm ALL 10 transactions (even #1 beyond recent 3) appear
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_summary_report_button"))
        composeTestRule.onNodeWithTag("dashboard_summary_report_button")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("summary_report_dialog").assertIsDisplayed()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("summary_report_text").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("summary_report_text")
            .assertTextContains("All financial transactions (10)", substring = true)
        composeTestRule.onNodeWithTag("summary_report_text")
            .assertTextContains("MED-1001", substring = true)
        composeTestRule.onNodeWithTag("summary_report_text")
            .assertTextContains("MED-10010", substring = true)
    }

    @Test
    fun `DashboardTransactionFilter filters accurately by search query, category, and date range`() {
        val anchorNow = 1_750_900_000_000L
        val dayMs = 86_400_000L
        val todayTx = sampleTransactions(1).first().copy(
            id = "tx_today",
            referenceNo = "MED-TODAY",
            category = "Medicine due",
            partyName = "Rahim Mia",
            partyPhone = "+8801711223344",
            notes = "Antibiotic course",
            transactionDate = anchorNow
        )
        val fiveDaysAgoPay = sampleTransactions(1).first().copy(
            id = "tx_5d",
            referenceNo = "PAY-5D",
            transactionType = TransactionTypes.CASH_INFLOW,
            category = "Due collection",
            partyName = "Karim Uddin",
            partyPhone = "01811223344",
            outstandingPaisa = 0L,
            notes = "Cash installment",
            transactionDate = anchorNow - 5 * dayMs
        )
        val fortyDaysAgoMed = sampleTransactions(1).first().copy(
            id = "tx_40d",
            referenceNo = "MED-40D",
            category = "Prescription refill",
            partyName = "Salma Begum",
            partyPhone = "01911223344",
            notes = "Monthly insulin",
            transactionDate = anchorNow - 40 * dayMs
        )
        val allTxs = listOf(todayTx, fiveDaysAgoPay, fortyDaysAgoMed)

        val categories = DashboardTransactionFilter.extractCategories(allTxs)
        assertEquals(listOf("Due collection", "Medicine due", "Prescription refill"), categories)

        val todayOnly = DashboardTransactionFilter.apply(
            allTransactions = allTxs,
            fallbackRecentTransactions = allTxs,
            criteria = DashboardTransactionFilterCriteria(datePreset = DashboardDateRangePreset.TODAY),
            referenceNowMillis = anchorNow
        )
        assertEquals(listOf("MED-TODAY"), todayOnly.matchingTransactions.map { it.referenceNo })

        val last7Days = DashboardTransactionFilter.apply(
            allTransactions = allTxs,
            fallbackRecentTransactions = allTxs,
            criteria = DashboardTransactionFilterCriteria(datePreset = DashboardDateRangePreset.LAST_7_DAYS),
            referenceNowMillis = anchorNow
        )
        assertEquals(listOf("MED-TODAY", "PAY-5D"), last7Days.matchingTransactions.map { it.referenceNo })

        val categoryMatch = DashboardTransactionFilter.apply(
            allTransactions = allTxs,
            fallbackRecentTransactions = allTxs,
            criteria = DashboardTransactionFilterCriteria(selectedCategory = "Prescription refill"),
            referenceNowMillis = anchorNow
        )
        assertEquals(listOf("MED-40D"), categoryMatch.matchingTransactions.map { it.referenceNo })

        val customRange = DashboardTransactionFilter.apply(
            allTransactions = allTxs,
            fallbackRecentTransactions = allTxs,
            criteria = DashboardTransactionFilterCriteria(
                datePreset = DashboardDateRangePreset.CUSTOM,
                customStartMillis = anchorNow - 41 * dayMs,
                customEndMillis = anchorNow - 39 * dayMs
            ),
            referenceNowMillis = anchorNow
        )
        assertEquals(listOf("MED-40D"), customRange.matchingTransactions.map { it.referenceNo })

        val searchByPhoneAndNote = DashboardTransactionFilter.apply(
            allTransactions = allTxs,
            fallbackRecentTransactions = allTxs,
            criteria = DashboardTransactionFilterCriteria(searchQuery = "01711223344"),
            referenceNowMillis = anchorNow
        )
        assertEquals(listOf("MED-TODAY"), searchByPhoneAndNote.matchingTransactions.map { it.referenceNo })
    }

    @Test
    fun `DashboardScreen filter interface filters transactions by category, date range, and search query`() {
        val anchorNow = 1_750_900_000_000L
        val dayMs = 86_400_000L
        val txs = sampleTransactions(10).mapIndexed { index, tx ->
            // Place items 0..9 across dates so #10 (idx 9) is Today, #9 (idx 8) is 2 days ago, older items are 15+ days ago
            val daysBack = if (index >= 8) (9 - index).toLong() else (15 + (7 - index)).toLong()
            tx.copy(
                transactionDate = Formatters.startOfDayMillis(anchorNow - daysBack * dayMs) + 3_600_000L
            )
        }.sortedByDescending { it.transactionDate }

        composeTestRule.setContent {
            SahenSahTheme(
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                DashboardScreen(
                    state = DashboardUiState(
                        isLoading = false,
                        medicineStats = MedicinePeriodStats(370_000L, 185_000L, 185_000L, 7, 3),
                        recentTransactions = txs.take(3),
                        allTransactions = txs,
                        snapshotTimestamp = anchorNow
                    ),
                    session = ownerSession(),
                    onNavigateRoute = {},
                    onCollectPartyPayment = { _, _, _, _, _, _ -> }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Scroll to filter card and filter by category "Collection payment"
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_filter_card"))
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_category_chip_collection_payment"))
        composeTestRule.onNodeWithTag("dashboard_category_chip_collection_payment")
            .performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dashboard_filtered_summary_text")
            .assertTextContains("Matched 3 of 10 entries", substring = true)
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_tx_item_PAY-1003"))
        composeTestRule.onNodeWithTag("dashboard_tx_item_PAY-1003").assertIsDisplayed()
        assertTrue(
            composeTestRule.onAllNodesWithText("MED-10010", substring = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Switch back to All categories, then filter by Today date range
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_filter_card"))
        composeTestRule.onNodeWithTag("dashboard_category_chip_all").performClick()
        composeTestRule.onNodeWithTag("dashboard_date_chip_TODAY").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dashboard_filtered_summary_text")
            .assertTextContains("Matched 1 of 10 entries", substring = true)
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_tx_item_MED-10010"))
        composeTestRule.onNodeWithTag("dashboard_tx_item_MED-10010").assertIsDisplayed()

        // Search input narrows to empty state, then Reset restores default view
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_filter_card"))
        val searchField = composeTestRule.onNode(
            hasAnyAncestor(hasTestTag("dashboard_tx_search_input")) and hasSetTextAction()
        )
        searchField.performTextInput("UnmatchedPartyXYZ")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_empty_reset_filters"))
        composeTestRule.onNodeWithTag("dashboard_empty_reset_filters").performClick()
        composeTestRule.waitForIdle()
        assertTrue(
            composeTestRule.onAllNodesWithTag("dashboard_filtered_summary_banner")
                .fetchSemanticsNodes().isEmpty()
        )

        // Custom date range button opens Material 3 DateRangePickerDialog cleanly
        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_filter_card"))
        composeTestRule.onNodeWithTag("dashboard_date_chip_CUSTOM").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_date_range_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_date_range_cancel").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `MonthlyBreakdownCalculator aggregates monthly income and expenses excluding reversals`() {
        val cal = Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
            set(2026, Calendar.NOVEMBER, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val novMillis = cal.timeInMillis
        val octMillis = Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
            timeInMillis = novMillis
            add(Calendar.MONTH, -1)
        }.timeInMillis

        val txs = listOf(
            // Nov income: 500 collected from medicine entry + 300 cash inflow = 800
            sampleTransactions(1).first().copy(
                id = "tx_nov_med",
                referenceNo = "MED-NOV-1",
                transactionType = TransactionTypes.RECOGNIZED_REVENUE,
                amountPaisa = 100_000L,
                outstandingPaisa = 50_000L,
                cogsPaisa = 20_000L,
                transactionDate = novMillis
            ),
            sampleTransactions(1).first().copy(
                id = "tx_nov_pay",
                referenceNo = "PAY-NOV-1",
                transactionType = TransactionTypes.CASH_INFLOW,
                amountPaisa = 30_000L,
                outstandingPaisa = 0L,
                transactionDate = novMillis
            ),
            // Oct outflow + reversed tx (excluded)
            sampleTransactions(1).first().copy(
                id = "tx_oct_out",
                referenceNo = "OUT-OCT-1",
                transactionType = TransactionTypes.CASH_OUTFLOW,
                amountPaisa = 40_000L,
                outstandingPaisa = 0L,
                transactionDate = octMillis
            ),
            sampleTransactions(1).first().copy(
                id = "tx_oct_rev_target",
                referenceNo = "PAY-OCT-REV",
                transactionType = TransactionTypes.CASH_INFLOW,
                amountPaisa = 99_000L,
                outstandingPaisa = 0L,
                transactionDate = octMillis
            ),
            sampleTransactions(1).first().copy(
                id = "tx_oct_rev",
                referenceNo = "RVS-PAY-OCT-REV",
                transactionType = TransactionTypes.REVERSAL,
                amountPaisa = 99_000L,
                outstandingPaisa = 0L,
                transactionDate = octMillis
            )
        )
        val expenses = listOf(
            ExpenseRecordEntity(
                id = "exp_oct_1",
                branchId = "br_main",
                accountId = "acc_cash_main",
                category = "Electricity",
                amountPaisa = 15_000L,
                expenseDate = octMillis,
                description = "Oct bill",
                referenceNo = "EXP-1001",
                paymentMethod = "Cash",
                paymentStatus = "Paid",
                attachmentUri = null,
                attachmentName = null,
                isFinalized = true,
                createdByUserId = "usr_owner",
                createdByName = "Jashim Uddin",
                idempotencyKey = "idem_exp_1",
                createdAt = octMillis,
                updatedAt = octMillis
            )
        )

        val points = MonthlyBreakdownCalculator.buildMonthlyBreakdown(
            transactions = txs,
            expenses = expenses,
            months = 6,
            anchorMillis = novMillis
        )
        assertEquals(6, points.size)

        val novPoint = points.last()
        assertEquals("2026-11", novPoint.yearMonth)
        assertEquals(80_000L, novPoint.incomePaisa)
        assertEquals(20_000L, novPoint.expensePaisa)
        assertEquals(60_000L, novPoint.netPaisa)

        val octPoint = points[points.lastIndex - 1]
        assertEquals("2026-10", octPoint.yearMonth)
        assertEquals(0L, octPoint.incomePaisa)
        assertEquals(55_000L, octPoint.expensePaisa)
        assertEquals(-55_000L, octPoint.netPaisa)
    }

    @Test
    fun `DashboardScreen displays monthly income vs expenses bar chart and updates selection on month tap`() {
        val novMillis = Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
            set(2026, Calendar.NOVEMBER, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val octMillis = Calendar.getInstance(Formatters.DHAKA_TIMEZONE, Locale.US).apply {
            timeInMillis = novMillis
            add(Calendar.MONTH, -1)
        }.timeInMillis

        val txs = listOf(
            sampleTransactions(1).first().copy(
                id = "tx_m_nov",
                referenceNo = "PAY-NOV",
                transactionType = TransactionTypes.CASH_INFLOW,
                amountPaisa = 60_000L,
                outstandingPaisa = 0L,
                transactionDate = novMillis
            ),
            sampleTransactions(1).first().copy(
                id = "tx_m_oct",
                referenceNo = "OUT-OCT",
                transactionType = TransactionTypes.CASH_OUTFLOW,
                amountPaisa = 25_000L,
                outstandingPaisa = 0L,
                transactionDate = octMillis
            )
        )
        val monthly = MonthlyBreakdownCalculator.buildMonthlyBreakdown(
            transactions = txs,
            months = 6,
            anchorMillis = novMillis
        )

        composeTestRule.setContent {
            SahenSahTheme(
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                DashboardScreen(
                    state = DashboardUiState(
                        isLoading = false,
                        medicineStats = MedicinePeriodStats(0L, 60_000L, 0L, 0, 1),
                        monthlyIncomeExpense = monthly,
                        recentTransactions = txs,
                        allTransactions = txs,
                        snapshotTimestamp = novMillis
                    ),
                    session = ownerSession(),
                    onNavigateRoute = {},
                    onCollectPartyPayment = { _, _, _, _, _, _ -> }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_monthly_bar_chart_card"))
        composeTestRule.onNodeWithTag("dashboard_monthly_bar_chart_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("monthly_bar_chart_canvas").assertIsDisplayed()
        composeTestRule.onNodeWithTag("monthly_bar_selected_month_label")
            .assertTextContains("Nov 2026", substring = true)

        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("monthly_bar_month_2026-10"))
        composeTestRule.onNodeWithTag("monthly_bar_month_2026-10").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("monthly_bar_selected_month_label")
            .assertTextContains("Oct 2026", substring = true)
    }
}
