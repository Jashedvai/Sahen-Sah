package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.network.NetworkMonitor
import com.example.core.performance.DevicePerformanceMonitor
import com.example.core.performance.PerformanceClassifier
import com.example.core.performance.PerformanceTier
import com.example.data.db.DatabaseSeeder
import com.example.data.db.SahenSahDatabase
import com.example.data.entity.CustomerEntity
import com.example.data.entity.RoleEntity
import com.example.data.entity.UserEntity
import com.example.data.repository.AccountingRepository
import com.example.data.repository.AuthRepository
import com.example.data.repository.NotesRepository
import com.example.data.repository.OperationsRepository
import com.example.data.repository.SecurityRepository
import com.example.domain.AuthenticatedSession
import com.example.domain.MedicinePeriodStats
import com.example.domain.PartyDueStatus
import com.example.domain.PartyDueSummary
import com.example.domain.RbacGuard
import com.example.domain.ReportExporter
import com.example.ui.navigation.AppRoutes
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.SahenSahTheme
import com.example.ui.viewmodel.AccountingActionFeedback
import com.example.ui.viewmodel.AccountingViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ContactPickerViewModel
import com.example.ui.viewmodel.DashboardUiState
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.NotesViewModel
import com.example.ui.viewmodel.OperationsViewModel
import com.example.ui.viewmodel.SecurityViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NavigationDockAndPartiesRobolectricTest {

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

    @Test
    fun `bottom dock Overview button returns to Dashboard from Payments Settings Parties and Reminders`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SahenSahDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val viewModelStore = ViewModelStore()
        val perfMonitor = DevicePerformanceMonitor(context)
        val networkMonitor = NetworkMonitor(context)
        val settingsPrefs = SettingsPreferences(context)
        val contactsRepo = PhoneContactsRepository(context, perfMonitor)
        val reportExporter = ReportExporter(context)
        val authRepo = AuthRepository(db)
        val accountingRepo = AccountingRepository(db, authRepo)
        val opsRepo = OperationsRepository(db, authRepo)
        val secRepo = SecurityRepository(context, db, authRepo, networkMonitor)
        val notesRepo = NotesRepository(db.noteDao(), ioDispatcher = Dispatchers.Unconfined)

        try {
            val session = runBlocking {
                DatabaseSeeder.ensureSeeded(db)
                authRepo.login("jashim", "901786").getOrThrow()
            }

            fun <T : ViewModel> obtain(key: String, clazz: Class<T>, create: () -> T): T {
                return ViewModelProvider(
                    viewModelStore,
                    object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <VM : ViewModel> create(modelClass: Class<VM>): VM = create() as VM
                    }
                )[key, clazz]
            }

            val authViewModel = obtain("auth", AuthViewModel::class.java) {
                AuthViewModel(authRepo, opsRepo)
            }
            val dashboardViewModel = obtain("dash", DashboardViewModel::class.java) {
                DashboardViewModel(authRepo, accountingRepo, opsRepo, secRepo)
            }
            val accountingViewModel = obtain("acc", AccountingViewModel::class.java) {
                AccountingViewModel(authRepo, accountingRepo, opsRepo, reportExporter, secRepo)
            }
            val operationsViewModel = obtain("ops", OperationsViewModel::class.java) {
                OperationsViewModel(authRepo, opsRepo, reportExporter)
            }
            val securityViewModel = obtain("sec", SecurityViewModel::class.java) {
                SecurityViewModel(authRepo, secRepo, settingsPrefs, perfMonitor, context)
            }
            val contactPickerViewModel = obtain("cp", ContactPickerViewModel::class.java) {
                ContactPickerViewModel(contactsRepo, settingsPrefs, perfMonitor)
            }
            val notesViewModel = obtain("notes", NotesViewModel::class.java) {
                NotesViewModel(notesRepo, workDispatcher = Dispatchers.Default, callbackDispatcher = Dispatchers.Unconfined)
            }

            composeTestRule.setContent {
                SahenSahTheme(
                    performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
                ) {
                    val navController = rememberNavController()
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.DASHBOARD
                    MainScaffoldContent(
                        session = session,
                        isNetworkOnline = true,
                        hardwareTierLabel = "Balanced",
                        effectiveTierLabel = "Low RAM",
                        contactsRepository = contactsRepo,
                        currentRoute = currentRoute,
                        showMenuButton = true,
                        showBottomBar = true,
                        onOpenMenu = {},
                        onNavigate = { route ->
                            navigateToAppRoute(
                                navController = navController,
                                session = session,
                                requestedRoute = route,
                                fallbackCurrentRoute = currentRoute
                            )
                        },
                        navController = navController,
                        authViewModel = authViewModel,
                        dashboardViewModel = dashboardViewModel,
                        accountingViewModel = accountingViewModel,
                        operationsViewModel = operationsViewModel,
                        securityViewModel = securityViewModel,
                        contactPickerViewModel = contactPickerViewModel,
                        notesViewModel = notesViewModel
                    )
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

            // Navigate to Payments -> tap Overview in bottom dock -> back on Dashboard
            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.ACCOUNTING}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("accounting_screen").assertIsDisplayed()

            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.DASHBOARD}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

            // Navigate to Settings -> tap Overview in bottom dock -> back on Dashboard
            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.SETTINGS}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("settings_screen").assertIsDisplayed()

            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.DASHBOARD}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

            // Navigate to Parties -> tap Overview in bottom dock -> back on Dashboard
            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.CUSTOMERS}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("customers_screen").assertIsDisplayed()

            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.DASHBOARD}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()

            // Navigate to Reminders -> tap Overview in bottom dock -> back on Dashboard
            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.REMINDERS}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("reminders_screen").assertIsDisplayed()

            composeTestRule.onNodeWithTag("bottom_nav_${AppRoutes.DASHBOARD}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("dashboard_screen").assertIsDisplayed()
        } finally {
            runBlocking {
                viewModelStore.clear()
                notesRepo.persistenceScope.coroutineContext[Job]?.cancelAndJoin()
                db.close()
            }
        }
    }

    @Test
    fun `CustomersScreen displays Import contacts and Add party even when branches list is empty`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val perfMonitor = DevicePerformanceMonitor(context)
        val contactsRepo = PhoneContactsRepository(context, perfMonitor)
        val contactPickerVm = ContactPickerViewModel(
            contactsRepo,
            SettingsPreferences(context),
            perfMonitor
        )

        composeTestRule.setContent {
            SahenSahTheme(
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                CustomersScreen(
                    session = ownerSession(),
                    branches = emptyList(),
                    customers = emptyList(),
                    partySummaries = emptyList(),
                    feedback = AccountingActionFeedback(),
                    contactsRepository = contactsRepo,
                    contactPickerViewModel = contactPickerVm,
                    onSaveCustomer = { _, _, _, _, _, _, _, _, _, _ -> },
                    onSyncCustomer = {},
                    onArchiveCustomer = {},
                    onCollectPartyPayment = { _, _, _, _, _, _, _ -> },
                    onOpenReminders = {},
                    onClearFeedback = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("import_phone_contacts_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_customer_manual_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Save party").assertIsDisplayed()
    }

    @Test
    fun `DashboardScreen shows Parties section with Import contacts Add party and saved parties even with zero dues`() {
        val now = 1_750_000_000_000L
        val savedCustomer = CustomerEntity(
            id = "cus_saved_1",
            branchId = "br_main",
            name = "Karim Pharmacy",
            displayPhone = "01712345678",
            normalizedPhone = "+8801712345678",
            phoneType = "Mobile",
            email = null,
            sourceContactId = "101",
            sourceLookupKey = null,
            notes = "",
            isActive = true,
            createdByUserId = "usr_owner",
            syncStatus = "PendingSync",
            createdAt = now,
            updatedAt = now
        )
        val partySummary = PartyDueSummary(
            partyKey = "cus:cus_saved_1",
            displayName = "Karim Pharmacy",
            phone = "01712345678",
            customer = savedCustomer,
            totalCostPaisa = 0L,
            totalPaidPaisa = 0L,
            totalDuePaisa = 0L,
            status = PartyDueStatus.NO_ENTRIES,
            openTransactions = emptyList(),
            allTransactions = emptyList(),
            lastActivityAt = now
        )
        var navigatedTo: String? = null

        composeTestRule.setContent {
            SahenSahTheme(
                performanceConfig = PerformanceClassifier.defaultConfigFor(PerformanceTier.LOW_RAM)
            ) {
                DashboardScreen(
                    state = DashboardUiState(
                        isLoading = false,
                        medicineStats = MedicinePeriodStats(0L, 0L, 0L, 0, 0),
                        partySummaries = listOf(partySummary),
                        openDueParties = emptyList(),
                        snapshotTimestamp = now
                    ),
                    session = ownerSession(),
                    customers = listOf(savedCustomer),
                    onNavigateRoute = { navigatedTo = it },
                    onCollectPartyPayment = { _, _, _, _, _, _ -> }
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_parties_section"))
        composeTestRule.onNodeWithTag("dashboard_import_contacts_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_add_party_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_open_customers").assertIsDisplayed()

        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_party_card_cus:cus_saved_1"))
        composeTestRule.onNodeWithTag("dashboard_party_card_cus:cus_saved_1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("dashboard_screen")
            .performScrollToNode(hasTestTag("dashboard_open_customers"))
        composeTestRule.onNodeWithTag("dashboard_open_customers").performClick()
        composeTestRule.waitForIdle()
        assertEquals(AppRoutes.CUSTOMERS, navigatedTo)
    }
}
