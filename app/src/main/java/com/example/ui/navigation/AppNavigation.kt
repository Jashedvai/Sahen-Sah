package com.example.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.performance.LocalPerformanceConfig
import com.example.domain.AppPermission
import com.example.domain.AuthenticatedSession
import com.example.ui.screens.AccountingScreen
import com.example.ui.screens.AuditLogsScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.CustomerDetailScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.RemindersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TransactionEntryScreen
import com.example.ui.screens.UsersRolesScreen
import com.example.ui.components.launchNoteShare
import com.example.ui.viewmodel.AccountingViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ContactPickerViewModel
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.NotesViewModel
import com.example.ui.viewmodel.OperationsViewModel
import com.example.ui.viewmodel.SecurityViewModel

object AppRoutes {
    const val DASHBOARD = "dashboard"
    const val CUSTOMERS = "customers"
    const val CUSTOMER_DETAIL_BASE = "customer_detail"
    const val CUSTOMER_DETAIL = "customer_detail/{partyKey}"
    const val TRANSACTION_ENTRY = "transaction_entry"
    const val TRANSACTION_ENTRY_WITH_PARTY = "transaction_entry?partyKey={partyKey}"
    const val ACCOUNTING = "accounting"
    const val REMINDERS = "reminders"
    const val BACKUP_RESTORE = "backup_restore"
    const val USERS_ROLES = "users_roles"
    const val AUDIT_LOGS = "audit_logs"
    const val SETTINGS = "settings"

    fun customerDetailRoute(partyKey: String): String {
        val encoded = java.net.URLEncoder.encode(partyKey, "UTF-8").replace("+", "%20")
        return "$CUSTOMER_DETAIL_BASE/$encoded"
    }

    fun transactionEntryRoute(partyKey: String? = null): String {
        return if (partyKey.isNullOrBlank()) {
            TRANSACTION_ENTRY
        } else {
            val encoded = java.net.URLEncoder.encode(partyKey, "UTF-8").replace("+", "%20")
            "$TRANSACTION_ENTRY?partyKey=$encoded"
        }
    }
}

data class NavDestinationMeta(
    val route: String,
    val title: String,
    val shortLabel: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    val requiredPermission: AppPermission?,
    val showInDrawer: Boolean = true,
    val showBackArrowOnPhone: Boolean = false
)

val allNavDestinations: List<NavDestinationMeta> = listOf(
    NavDestinationMeta(
        route = AppRoutes.DASHBOARD,
        title = "J.H. Medicine",
        shortLabel = "Overview",
        icon = Icons.Outlined.Dashboard,
        selectedIcon = Icons.Outlined.Dashboard,
        requiredPermission = AppPermission.VIEW_DASHBOARD
    ),
    NavDestinationMeta(
        route = AppRoutes.CUSTOMERS,
        title = "Parties",
        shortLabel = "Parties",
        icon = Icons.Outlined.Contacts,
        selectedIcon = Icons.Outlined.Contacts,
        requiredPermission = AppPermission.VIEW_CUSTOMERS
    ),
    NavDestinationMeta(
        route = AppRoutes.CUSTOMER_DETAIL_BASE,
        title = "Customer details",
        shortLabel = "Customer",
        icon = Icons.Outlined.PersonOutline,
        selectedIcon = Icons.Outlined.PersonOutline,
        requiredPermission = AppPermission.VIEW_CUSTOMERS,
        showInDrawer = false,
        showBackArrowOnPhone = true
    ),
    NavDestinationMeta(
        route = AppRoutes.TRANSACTION_ENTRY,
        title = "Add collection",
        shortLabel = "Add due",
        icon = Icons.Outlined.AddCircleOutline,
        selectedIcon = Icons.Outlined.AddCircleOutline,
        requiredPermission = AppPermission.MANAGE_ACCOUNTING,
        showInDrawer = true,
        showBackArrowOnPhone = true
    ),
    NavDestinationMeta(
        route = AppRoutes.ACCOUNTING,
        title = "Payments and history",
        shortLabel = "Payments",
        icon = Icons.Outlined.AccountBalance,
        selectedIcon = Icons.Outlined.AccountBalance,
        requiredPermission = AppPermission.VIEW_ACCOUNTING
    ),
    NavDestinationMeta(
        route = AppRoutes.REMINDERS,
        title = "Due reminders",
        shortLabel = "Reminders",
        icon = Icons.Outlined.NotificationsNone,
        selectedIcon = Icons.Outlined.NotificationsNone,
        requiredPermission = AppPermission.SEND_REMINDERS
    ),
    NavDestinationMeta(
        route = AppRoutes.BACKUP_RESTORE,
        title = "Backup and restore",
        shortLabel = "Backup",
        icon = Icons.Outlined.Backup,
        selectedIcon = Icons.Outlined.Backup,
        requiredPermission = AppPermission.MANAGE_BACKUPS,
        showBackArrowOnPhone = true
    ),
    NavDestinationMeta(
        route = AppRoutes.USERS_ROLES,
        title = "User access",
        shortLabel = "Users",
        icon = Icons.Outlined.PeopleOutline,
        selectedIcon = Icons.Outlined.PeopleOutline,
        requiredPermission = AppPermission.MANAGE_USERS,
        showBackArrowOnPhone = true
    ),
    NavDestinationMeta(
        route = AppRoutes.AUDIT_LOGS,
        title = "Audit log",
        shortLabel = "Audit",
        icon = Icons.Outlined.History,
        selectedIcon = Icons.Outlined.History,
        requiredPermission = AppPermission.VIEW_AUDIT_LOGS,
        showBackArrowOnPhone = true
    ),
    NavDestinationMeta(
        route = AppRoutes.SETTINGS,
        title = "Settings",
        shortLabel = "Settings",
        icon = Icons.Outlined.Settings,
        selectedIcon = Icons.Outlined.Settings,
        requiredPermission = null
    )
)

object NavigationSecurityGuard {
    private val metaByRoute = allNavDestinations.associateBy { it.route }

    private val primaryBottomOrder = listOf(
        AppRoutes.DASHBOARD,
        AppRoutes.CUSTOMERS,
        AppRoutes.ACCOUNTING,
        AppRoutes.REMINDERS,
        AppRoutes.SETTINGS
    )

    fun baseRoute(route: String): String = route.substringBefore('/').substringBefore('?')

    fun metaFor(route: String): NavDestinationMeta? = metaByRoute[baseRoute(route)]

    fun requiredPermissionFor(route: String): AppPermission? = metaByRoute[baseRoute(route)]?.requiredPermission

    fun canAccessRoute(session: AuthenticatedSession?, route: String): Boolean {
        if (session == null) return false
        val meta = metaByRoute[baseRoute(route)] ?: return false
        val perm = meta.requiredPermission ?: return true
        return session.hasPermission(perm)
    }

    fun sanitizeRoute(session: AuthenticatedSession?, requestedRoute: String): String {
        return if (canAccessRoute(session, requestedRoute)) {
            requestedRoute
        } else {
            AppRoutes.DASHBOARD
        }
    }

    fun authorizedDestinations(session: AuthenticatedSession?): List<NavDestinationMeta> {
        if (session == null) return emptyList()
        return allNavDestinations.filter { meta ->
            meta.requiredPermission == null || session.hasPermission(meta.requiredPermission)
        }
    }

    fun primaryBottomTabs(session: AuthenticatedSession?): List<NavDestinationMeta> {
        if (session == null) return emptyList()
        return primaryBottomOrder.mapNotNull { route ->
            val meta = metaByRoute[route] ?: return@mapNotNull null
            if (meta.requiredPermission == null || session.hasPermission(meta.requiredPermission)) meta else null
        }
    }
}

@Composable
private fun AuthorizedRouteGuard(
    session: AuthenticatedSession,
    route: String,
    navController: NavHostController,
    content: @Composable () -> Unit
) {
    if (NavigationSecurityGuard.canAccessRoute(session, route)) {
        content()
    } else {
        LaunchedEffect(route, session.role.id) {
            val popped = navController.popBackStack(AppRoutes.DASHBOARD, inclusive = false)
            if (!popped) {
                navController.navigate(AppRoutes.DASHBOARD) {
                    popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }
    }
}

@Composable
fun AppNavHost(
    navController: NavHostController,
    session: AuthenticatedSession,
    isNetworkOnline: Boolean,
    hardwareTierLabel: String,
    effectiveTierLabel: String,
    contactsRepository: PhoneContactsRepository,
    authViewModel: AuthViewModel,
    dashboardViewModel: DashboardViewModel,
    accountingViewModel: AccountingViewModel,
    operationsViewModel: OperationsViewModel,
    securityViewModel: SecurityViewModel,
    contactPickerViewModel: ContactPickerViewModel,
    notesViewModel: NotesViewModel,
    onNavigate: (String) -> Unit
) {
    val perfConfig = LocalPerformanceConfig.current
    val animationsEnabled = perfConfig.enableAnimations

    val enterAnim: () -> EnterTransition = {
        if (animationsEnabled) {
            fadeIn(animationSpec = tween(200)) + slideInHorizontally(animationSpec = tween(200)) { it / 16 }
        } else {
            EnterTransition.None
        }
    }
    val exitAnim: () -> ExitTransition = {
        if (animationsEnabled) {
            fadeOut(animationSpec = tween(160))
        } else {
            ExitTransition.None
        }
    }
    val popEnterAnim: () -> EnterTransition = {
        if (animationsEnabled) {
            fadeIn(animationSpec = tween(200))
        } else {
            EnterTransition.None
        }
    }
    val popExitAnim: () -> ExitTransition = {
        if (animationsEnabled) {
            fadeOut(animationSpec = tween(180)) + slideOutHorizontally(animationSpec = tween(180)) { it / 16 }
        } else {
            ExitTransition.None
        }
    }

    NavHost(
        navController = navController,
        startDestination = AppRoutes.DASHBOARD,
        enterTransition = { enterAnim() },
        exitTransition = { exitAnim() },
        popEnterTransition = { popEnterAnim() },
        popExitTransition = { popExitAnim() }
    ) {
        composable(AppRoutes.DASHBOARD) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
            val branches by accountingViewModel.branches.collectAsStateWithLifecycle()
            val customers by accountingViewModel.customers.collectAsStateWithLifecycle()
            val accFeedback by accountingViewModel.feedback.collectAsStateWithLifecycle()
            val notes by notesViewModel.notes.collectAsStateWithLifecycle()
            val noteEditorState by notesViewModel.editorState.collectAsStateWithLifecycle()
            val notesFeedback by notesViewModel.feedbackMessage.collectAsStateWithLifecycle()
            DashboardScreen(
                state = dashboardState,
                session = session,
                onNavigateRoute = onNavigate,
                onOpenCustomerDetail = { key -> onNavigate(AppRoutes.customerDetailRoute(key)) },
                onCollectPartyPayment = { partyName, partyPhone, collectedPaisa, notesText, paymentDate, allowOverpayment ->
                    accountingViewModel.collectPartyPayment(
                        partyName = partyName,
                        partyPhone = partyPhone,
                        collectedPaisa = collectedPaisa,
                        notes = notesText,
                        paymentDate = paymentDate,
                        allowOverpayment = allowOverpayment
                    )
                },
                branches = branches,
                customers = customers,
                contactPickerViewModel = contactPickerViewModel,
                customerFeedbackMessage = accFeedback.message,
                customerFeedbackIsError = accFeedback.isError,
                onSaveCustomer = { id, bId, name, phone, phoneType, email, srcId, srcLookup, notesText, overwriteDup ->
                    accountingViewModel.saveCustomer(
                        customerId = id,
                        branchId = bId,
                        name = name,
                        displayPhone = phone,
                        phoneType = phoneType,
                        email = email,
                        sourceContactId = srcId,
                        sourceLookupKey = srcLookup,
                        notes = notesText,
                        updateDuplicateIfFound = overwriteDup
                    )
                },
                onClearCustomerFeedback = { accountingViewModel.clearFeedback() },
                notes = notes,
                noteEditorState = noteEditorState,
                notesFeedbackMessage = notesFeedback,
                onCreateNewNote = { notesViewModel.openNewNote() },
                onOpenNote = { noteId -> notesViewModel.openExistingNote(noteId) },
                onNoteContentChanged = { content -> notesViewModel.onContentChanged(content) },
                onToggleNoteCompletion = { noteId -> notesViewModel.toggleNoteCompletion(noteId) },
                onToggleEditorNoteCompletion = { notesViewModel.toggleEditorCompletion() },
                onShareDashboardNote = { note ->
                    launchNoteShare(context, note.content) { msg ->
                        notesViewModel.reportFeedback(msg)
                    }
                },
                onShareEditorNote = {
                    notesViewModel.prepareShareCurrentNote { latestText ->
                        launchNoteShare(context, latestText) { msg ->
                            notesViewModel.reportFeedback(msg)
                        }
                    }
                },
                onCopyEditorNote = { notesViewModel.reportFeedback("Copied to clipboard.") },
                onRequestDeleteEditorNote = { notesViewModel.requestDeleteCurrentNote() },
                onConfirmDeleteEditorNote = { notesViewModel.confirmDeleteCurrentNote() },
                onDismissDeleteEditorNote = { notesViewModel.dismissDeleteConfirmation() },
                onFlushNoteBackground = { notesViewModel.flushCurrentNote() },
                onCloseNoteEditor = { notesViewModel.closeEditor() },
                onDismissNotesFeedback = { notesViewModel.clearFeedback() }
            )
        }

        composable(AppRoutes.CUSTOMERS) {
            AuthorizedRouteGuard(session, AppRoutes.CUSTOMERS, navController) {
                val branches by accountingViewModel.branches.collectAsStateWithLifecycle()
                val customers by accountingViewModel.customers.collectAsStateWithLifecycle()
                val partySummaries by accountingViewModel.partySummaries.collectAsStateWithLifecycle()
                val accFeedback by accountingViewModel.feedback.collectAsStateWithLifecycle()
                CustomersScreen(
                    session = session,
                    branches = branches,
                    customers = customers,
                    partySummaries = partySummaries,
                    feedback = accFeedback,
                    contactsRepository = contactsRepository,
                    contactPickerViewModel = contactPickerViewModel,
                    onSaveCustomer = { id, bId, name, phone, phoneType, email, srcId, srcLookup, notes, overwriteDup ->
                        accountingViewModel.saveCustomer(
                            customerId = id,
                            branchId = bId,
                            name = name,
                            displayPhone = phone,
                            phoneType = phoneType,
                            email = email,
                            sourceContactId = srcId,
                            sourceLookupKey = srcLookup,
                            notes = notes,
                            updateDuplicateIfFound = overwriteDup
                        )
                    },
                    onSyncCustomer = { cus ->
                        accountingViewModel.syncCustomerWithDevice(cus, contactsRepository)
                    },
                    onArchiveCustomer = { id -> accountingViewModel.archiveCustomer(id) },
                    onCollectPartyPayment = { partyName, partyPhone, collectedPaisa, notes, paymentDate, allowOverpayment, cusId ->
                        accountingViewModel.collectPartyPayment(
                            partyName = partyName,
                            partyPhone = partyPhone,
                            collectedPaisa = collectedPaisa,
                            notes = notes,
                            paymentDate = paymentDate,
                            allowOverpayment = allowOverpayment,
                            customerId = cusId
                        )
                    },
                    onOpenCustomerDetail = { key -> onNavigate(AppRoutes.customerDetailRoute(key)) },
                    onOpenReminders = { onNavigate(AppRoutes.REMINDERS) },
                    onOpenNewEntry = { onNavigate(AppRoutes.TRANSACTION_ENTRY) },
                    onClearFeedback = { accountingViewModel.clearFeedback() }
                )
            }
        }

        composable(
            route = AppRoutes.CUSTOMER_DETAIL,
            arguments = listOf(navArgument("partyKey") { type = NavType.StringType })
        ) { backStackEntry ->
            AuthorizedRouteGuard(session, AppRoutes.CUSTOMER_DETAIL_BASE, navController) {
                val rawKey = backStackEntry.arguments?.getString("partyKey").orEmpty()
                val partyKey = runCatching { java.net.URLDecoder.decode(rawKey, "UTF-8") }.getOrDefault(rawKey)
                val branches by accountingViewModel.branches.collectAsStateWithLifecycle()
                val customers by accountingViewModel.customers.collectAsStateWithLifecycle()
                val partySummaries by accountingViewModel.partySummaries.collectAsStateWithLifecycle()
                val accFeedback by accountingViewModel.feedback.collectAsStateWithLifecycle()
                CustomerDetailScreen(
                    partyKey = partyKey,
                    session = session,
                    branches = branches,
                    customers = customers,
                    partySummaries = partySummaries,
                    feedback = accFeedback,
                    contactsRepository = contactsRepository,
                    onAddMedicineEntryForCustomer = { key ->
                        onNavigate(AppRoutes.transactionEntryRoute(key))
                    },
                    onCollectPartyPayment = { partyName, partyPhone, collectedPaisa, notes, paymentDate, allowOverpayment, cusId ->
                        accountingViewModel.collectPartyPayment(
                            partyName = partyName,
                            partyPhone = partyPhone,
                            collectedPaisa = collectedPaisa,
                            notes = notes,
                            paymentDate = paymentDate,
                            allowOverpayment = allowOverpayment,
                            customerId = cusId
                        )
                    },
                    onSaveCustomer = { id, bId, name, phone, phoneType, email, srcId, srcLookup, notes, overwriteDup ->
                        accountingViewModel.saveCustomer(
                            customerId = id,
                            branchId = bId,
                            name = name,
                            displayPhone = phone,
                            phoneType = phoneType,
                            email = email,
                            sourceContactId = srcId,
                            sourceLookupKey = srcLookup,
                            notes = notes,
                            updateDuplicateIfFound = overwriteDup
                        )
                    },
                    onSyncCustomer = { cus ->
                        accountingViewModel.syncCustomerWithDevice(cus, contactsRepository)
                    },
                    onArchiveCustomer = { id ->
                        accountingViewModel.archiveCustomer(id) {
                            navController.popBackStack()
                        }
                    },
                    onPermanentlyDeleteCustomer = { cid, pName, pPhone, deleteTxs ->
                        accountingViewModel.permanentlyDeleteCustomer(
                            customerId = cid,
                            partyName = pName,
                            partyPhone = pPhone,
                            deleteTransactions = deleteTxs
                        ) {
                            navController.popBackStack()
                        }
                    },
                    onReverseTransaction = { id, reason -> accountingViewModel.reverseTransaction(id, reason) },
                    onOpenReminders = { onNavigate(AppRoutes.REMINDERS) },
                    onClearFeedback = { accountingViewModel.clearFeedback() },
                    onBack = {
                        if (!navController.popBackStack()) {
                            onNavigate(AppRoutes.CUSTOMERS)
                        }
                    }
                )
            }
        }

        composable(
            route = AppRoutes.TRANSACTION_ENTRY_WITH_PARTY,
            arguments = listOf(
                navArgument("partyKey") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            AuthorizedRouteGuard(session, AppRoutes.TRANSACTION_ENTRY, navController) {
                val branches by accountingViewModel.branches.collectAsStateWithLifecycle()
                val accounts by accountingViewModel.accounts.collectAsStateWithLifecycle()
                val customers by accountingViewModel.customers.collectAsStateWithLifecycle()
                val partySummaries by accountingViewModel.partySummaries.collectAsStateWithLifecycle()
                val autoSaveImported by securityViewModel.autoSaveImportedContacts.collectAsStateWithLifecycle()
                val initialPartyKey = backStackEntry.arguments?.getString("partyKey")?.let { raw ->
                    runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
                }
                TransactionEntryScreen(
                    session = session,
                    branches = branches,
                    accounts = accounts,
                    customers = customers,
                    partySummaries = partySummaries,
                    initialPartyKey = initialPartyKey,
                    autoSaveImportedContacts = autoSaveImported,
                    contactPickerViewModel = contactPickerViewModel,
                    onSubmitTransaction = { bId, aId, type, cat, party, phone, amt, cogs, outAmt, method, notes, txDate, cusId ->
                        accountingViewModel.createTransaction(
                            branchId = bId,
                            accountId = aId,
                            transactionType = type,
                            category = cat,
                            partyName = party,
                            partyPhone = phone,
                            amountPaisa = amt,
                            cogsPaisa = cogs,
                            outstandingPaisa = outAmt,
                            paymentMethod = method,
                            notes = notes,
                            transactionDate = txDate,
                            customerId = cusId
                        )
                    },
                    onSaveImportedCustomer = { bId, name, phone, phoneType, email, srcId, srcLookup ->
                        accountingViewModel.saveCustomer(
                            customerId = null,
                            branchId = bId,
                            name = name,
                            displayPhone = phone,
                            phoneType = phoneType,
                            email = email,
                            sourceContactId = srcId,
                            sourceLookupKey = srcLookup,
                            notes = "Added from collection entry",
                            updateDuplicateIfFound = false
                        )
                    },
                    onBack = {
                        if (!navController.popBackStack()) {
                            onNavigate(AppRoutes.ACCOUNTING)
                        }
                    }
                )
            }
        }

        composable(AppRoutes.ACCOUNTING) {
            AuthorizedRouteGuard(session, AppRoutes.ACCOUNTING, navController) {
                val branches by accountingViewModel.branches.collectAsStateWithLifecycle()
                val accounts by accountingViewModel.accounts.collectAsStateWithLifecycle()
                val transactions by accountingViewModel.transactions.collectAsStateWithLifecycle()
                val partySummaries by accountingViewModel.partySummaries.collectAsStateWithLifecycle()
                val accFeedback by accountingViewModel.feedback.collectAsStateWithLifecycle()
                AccountingScreen(
                    session = session,
                    branches = branches,
                    accounts = accounts,
                    transactions = transactions,
                    partySummaries = partySummaries,
                    feedback = accFeedback,
                    onOpenTransactionEntry = { onNavigate(AppRoutes.TRANSACTION_ENTRY) },
                    onOpenCustomerDetail = { key -> onNavigate(AppRoutes.customerDetailRoute(key)) },
                    onCollectPartyPayment = { partyName, partyPhone, collectedPaisa, notes, paymentDate, allowOverpayment ->
                        accountingViewModel.collectPartyPayment(
                            partyName = partyName,
                            partyPhone = partyPhone,
                            collectedPaisa = collectedPaisa,
                            notes = notes,
                            paymentDate = paymentDate,
                            allowOverpayment = allowOverpayment
                        )
                    },
                    onReverseTransaction = { id, reason -> accountingViewModel.reverseTransaction(id, reason) },
                    onClearFeedback = { accountingViewModel.clearFeedback() }
                )
            }
        }

        composable(AppRoutes.REMINDERS) {
            AuthorizedRouteGuard(session, AppRoutes.REMINDERS, navController) {
                val branches by accountingViewModel.branches.collectAsStateWithLifecycle()
                val partySummaries by accountingViewModel.partySummaries.collectAsStateWithLifecycle()
                val reminders by operationsViewModel.reminders.collectAsStateWithLifecycle()
                val opsFeedback by operationsViewModel.feedback.collectAsStateWithLifecycle()
                RemindersScreen(
                    session = session,
                    branches = branches,
                    partySummaries = partySummaries,
                    reminders = reminders,
                    feedback = opsFeedback,
                    contactPickerViewModel = contactPickerViewModel,
                    onSendPartyReminder = { cusId, partyName, partyPhone, outstandingPaisa, channel, lang, msg ->
                        operationsViewModel.sendPartyReminder(
                            customerId = cusId,
                            partyName = partyName,
                            partyPhone = partyPhone,
                            outstandingPaisa = outstandingPaisa,
                            channel = channel,
                            language = lang,
                            customMessage = msg
                        )
                    },
                    onSendBulkReminders = { recipients, channel, lang ->
                        operationsViewModel.sendBulkReminders(recipients, channel, lang)
                    },
                    onImportContactCustomer = { bId, name, phone, phoneType, email, srcId, srcLookup ->
                        accountingViewModel.saveCustomer(
                            customerId = null,
                            branchId = bId,
                            name = name,
                            displayPhone = phone,
                            phoneType = phoneType,
                            email = email,
                            sourceContactId = srcId,
                            sourceLookupKey = srcLookup,
                            notes = "Imported from due reminders",
                            updateDuplicateIfFound = false
                        )
                    },
                    onClearFeedback = { operationsViewModel.clearFeedback() }
                )
            }
        }

        composable(AppRoutes.BACKUP_RESTORE) {
            AuthorizedRouteGuard(session, AppRoutes.BACKUP_RESTORE, navController) {
                val backups by securityViewModel.backups.collectAsStateWithLifecycle()
                val restores by securityViewModel.restores.collectAsStateWithLifecycle()
                val syncQueue by securityViewModel.syncQueue.collectAsStateWithLifecycle()
                val autoBackup by securityViewModel.autoBackupEnabled.collectAsStateWithLifecycle()
                val retentionCount by securityViewModel.retentionCount.collectAsStateWithLifecycle()
                val secUiState by securityViewModel.uiState.collectAsStateWithLifecycle()
                BackupRestoreScreen(
                    session = session,
                    backups = backups,
                    restores = restores,
                    syncQueue = syncQueue,
                    autoBackupEnabled = autoBackup,
                    retentionCount = retentionCount,
                    uiState = secUiState,
                    isNetworkOnline = isNetworkOnline,
                    performanceTierLabel = effectiveTierLabel,
                    onCreateBackup = { securityViewModel.createBackup(it) },
                    onInspectBackup = { securityViewModel.inspectBackupForRestore(it) },
                    onConfirmRestore = { id, pass -> securityViewModel.confirmRestore(id, pass) },
                    onDismissPreview = { securityViewModel.dismissRestorePreview() },
                    onRunSync = { securityViewModel.runManualSync() },
                    onClearMessage = { securityViewModel.clearMessage() }
                )
            }
        }

        composable(AppRoutes.USERS_ROLES) {
            AuthorizedRouteGuard(session, AppRoutes.USERS_ROLES, navController) {
                val users by authViewModel.users.collectAsStateWithLifecycle()
                val roles by authViewModel.roles.collectAsStateWithLifecycle()
                val allBranches by operationsViewModel.allBranchesForAdmin.collectAsStateWithLifecycle()
                val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
                UsersRolesScreen(
                    session = session,
                    users = users,
                    roles = roles,
                    branches = allBranches,
                    uiState = authUiState,
                    onCreateUser = { u, f, p, pass, r, b -> authViewModel.createUser(u, f, p, pass, r, b) },
                    onUpdateUserAccess = { id, r, b, a -> authViewModel.updateUserAccess(id, r, b, a) },
                    onSaveCustomRole = { id, n, d, perms -> authViewModel.saveCustomRole(id, n, d, perms) },
                    onClearMessages = { authViewModel.clearMessages() }
                )
            }
        }

        composable(AppRoutes.AUDIT_LOGS) {
            AuthorizedRouteGuard(session, AppRoutes.AUDIT_LOGS, navController) {
                val auditLogs by securityViewModel.auditLogs.collectAsStateWithLifecycle()
                val secUiState by securityViewModel.uiState.collectAsStateWithLifecycle()
                AuditLogsScreen(
                    logs = auditLogs,
                    uiState = secUiState,
                    onVerifyChain = { securityViewModel.verifyAuditChain() },
                    onClearMessage = { securityViewModel.clearMessage() }
                )
            }
        }

        composable(AppRoutes.SETTINGS) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val secUiState by securityViewModel.uiState.collectAsStateWithLifecycle()
            val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
            val userConsents by authViewModel.currentUserConsents.collectAsStateWithLifecycle()
            val users by authViewModel.users.collectAsStateWithLifecycle()
            val storageStats by securityViewModel.storageStats.collectAsStateWithLifecycle()
            val themeMode by securityViewModel.themeMode.collectAsStateWithLifecycle()
            val compactDensity by securityViewModel.compactDensity.collectAsStateWithLifecycle()
            val language by securityViewModel.language.collectAsStateWithLifecycle()
            val dateFormat by securityViewModel.dateFormat.collectAsStateWithLifecycle()
            val performanceOverride by securityViewModel.performanceOverride.collectAsStateWithLifecycle()
            val lowMemoryMode by securityViewModel.lowMemoryMode.collectAsStateWithLifecycle()
            val reducedAnimations by securityViewModel.reducedAnimations.collectAsStateWithLifecycle()
            val autoSyncOnline by securityViewModel.autoSyncOnline.collectAsStateWithLifecycle()
            val notifyReminders by securityViewModel.notifyReminders.collectAsStateWithLifecycle()
            val notifyBackup by securityViewModel.notifyBackup.collectAsStateWithLifecycle()
            val notifySync by securityViewModel.notifySync.collectAsStateWithLifecycle()
            val autoSaveImportedContacts by securityViewModel.autoSaveImportedContacts.collectAsStateWithLifecycle()
            val appLockTimeoutMinutes by securityViewModel.appLockTimeoutMinutes.collectAsStateWithLifecycle()
            val autoBackup by securityViewModel.autoBackupEnabled.collectAsStateWithLifecycle()
            val retentionCount by securityViewModel.retentionCount.collectAsStateWithLifecycle()
            val partySummaries by accountingViewModel.partySummaries.collectAsStateWithLifecycle()
            val accFeedback by accountingViewModel.feedback.collectAsStateWithLifecycle()
            val activeOwnerCount = users.count {
                it.roleId == com.example.domain.RbacGuard.ROLE_OWNER_ID && it.isActive
            }.coerceAtLeast(if (session.role.id == com.example.domain.RbacGuard.ROLE_OWNER_ID) 1 else 0)

            LaunchedEffect(Unit) {
                securityViewModel.refreshStorageStats()
            }

            SettingsScreen(
                session = session,
                themeMode = themeMode,
                compactDensity = compactDensity,
                language = language,
                dateFormat = dateFormat,
                performanceOverride = performanceOverride,
                lowMemoryMode = lowMemoryMode,
                reducedAnimations = reducedAnimations,
                autoSyncOnline = autoSyncOnline,
                notifyReminders = notifyReminders,
                notifyBackup = notifyBackup,
                notifySync = notifySync,
                autoSaveImportedContacts = autoSaveImportedContacts,
                appLockTimeoutMinutes = appLockTimeoutMinutes,
                autoBackupEnabled = autoBackup,
                retentionCount = retentionCount,
                partySummaries = partySummaries,
                storageStats = storageStats,
                hardwareTierLabel = hardwareTierLabel,
                effectiveTierLabel = effectiveTierLabel,
                isNetworkOnline = isNetworkOnline,
                hasContactsPermission = contactsRepository.hasReadContactsPermission(),
                securityMessage = secUiState.message,
                securityMessageIsError = secUiState.isError,
                accountingFeedbackMessage = accFeedback.message,
                accountingFeedbackIsError = accFeedback.isError,
                authMessage = authUiState.errorMessage ?: authUiState.actionMessage,
                authMessageIsError = authUiState.errorMessage != null,
                userConsents = userConsents,
                activeOwnerCount = activeOwnerCount,
                onSetThemeMode = { securityViewModel.setThemeMode(it) },
                onSetCompactDensity = { securityViewModel.setCompactDensity(it) },
                onSetLanguage = { securityViewModel.setLanguage(it) },
                onSetDateFormat = { securityViewModel.setDateFormat(it) },
                onSetPerformanceOverride = { securityViewModel.setPerformanceOverride(it) },
                onSetLowMemoryMode = { securityViewModel.setLowMemoryMode(it) },
                onSetReducedAnimations = { securityViewModel.setReducedAnimations(it) },
                onSetAutoSyncOnline = { securityViewModel.setAutoSyncOnline(it) },
                onSetNotifyReminders = { securityViewModel.setNotifyReminders(it) },
                onSetNotifyBackup = { securityViewModel.setNotifyBackup(it) },
                onSetNotifySync = { securityViewModel.setNotifySync(it) },
                onSetAutoSaveImportedContacts = { securityViewModel.setAutoSaveImportedContacts(it) },
                onSetAppLockTimeoutMinutes = { securityViewModel.setAppLockTimeoutMinutes(it) },
                onToggleAutoBackup = { securityViewModel.setAutoBackup(it) },
                onSetRetentionCount = { securityViewModel.setRetentionCount(it) },
                onRefreshStorageStats = { securityViewModel.refreshStorageStats() },
                onClearCaches = { securityViewModel.clearAllCaches(contactsRepository) },
                onExportRegister = { asPdf ->
                    accountingViewModel.exportCustomerRegister(
                        partySummaries = partySummaries,
                        asPdf = asPdf,
                        shareAfter = true
                    )
                },
                onPurgeLedgerData = { paidOnly, passcode ->
                    accountingViewModel.purgeLedgerData(paidOnly, passcode) {
                        securityViewModel.refreshStorageStats()
                    }
                },
                onChangePasscode = { curr, next -> authViewModel.changePasscode(curr, next) },
                onSetMarketingConsent = { granted -> authViewModel.setMarketingConsent(granted) },
                onWithdrawLegalConsent = { type -> authViewModel.withdrawLegalConsent(type) },
                onDeleteAccount = { pass, wipe -> authViewModel.deleteOwnAccount(pass, wipe, context) },
                onNavigateRoute = onNavigate,
                onClearSecurityMessage = { securityViewModel.clearMessage() },
                onClearAccountingFeedback = { accountingViewModel.clearFeedback() },
                onClearAuthMessage = { authViewModel.clearMessages() },
                onLogout = { authViewModel.logout() }
            )
        }
    }
}
