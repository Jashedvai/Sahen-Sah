package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.contacts.PhoneContactsRepository
import com.example.core.format.Formatters
import com.example.core.network.OfflineSyncScheduler
import com.example.core.performance.PerformanceClassifier
import com.example.domain.AuthenticatedSession
import com.example.ui.components.LedgerCard
import com.example.ui.components.NeuButton
import com.example.ui.components.NeuTextField
import com.example.ui.components.StatusTag
import com.example.ui.components.StatusTone
import com.example.ui.components.appleGlassSurface
import com.example.ui.navigation.AppNavHost
import com.example.ui.navigation.AppRoutes
import com.example.ui.navigation.NavDestinationMeta
import com.example.ui.navigation.NavigationSecurityGuard
import com.example.ui.screens.LegalConsentGateScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.theme.LocalNeuPalette
import com.example.ui.theme.SahenSahTheme
import com.example.ui.viewmodel.AccountingViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.ContactPickerViewModel
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.NotesViewModel
import com.example.ui.viewmodel.OperationsViewModel
import com.example.ui.viewmodel.SecurityViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SahenSahApp).container

        setContent {
            val authViewModel: AuthViewModel = viewModel(
                factory = AuthViewModel.Factory(container.authRepository, container.operationsRepository)
            )
            val securityViewModel: SecurityViewModel = viewModel(
                factory = SecurityViewModel.Factory(
                    container.authRepository,
                    container.securityRepository,
                    container.settingsPreferences,
                    container.performanceMonitor,
                    applicationContext
                )
            )

            val themeMode by securityViewModel.themeMode.collectAsStateWithLifecycle()
            val accentKey by securityViewModel.accentKey.collectAsStateWithLifecycle()
            val compactDensity by securityViewModel.compactDensity.collectAsStateWithLifecycle()
            val language by securityViewModel.language.collectAsStateWithLifecycle()
            val dateFormat by securityViewModel.dateFormat.collectAsStateWithLifecycle()
            val performanceOverride by securityViewModel.performanceOverride.collectAsStateWithLifecycle()
            val lowMemoryMode by securityViewModel.lowMemoryMode.collectAsStateWithLifecycle()
            val reducedAnimations by securityViewModel.reducedAnimations.collectAsStateWithLifecycle()
            val autoSyncOnline by securityViewModel.autoSyncOnline.collectAsStateWithLifecycle()
            val appLockTimeoutMinutes by securityViewModel.appLockTimeoutMinutes.collectAsStateWithLifecycle()

            LaunchedEffect(dateFormat) {
                Formatters.setDatePattern(dateFormat)
            }

            val hardwarePerfConfig by container.performanceMonitor.config.collectAsStateWithLifecycle()
            val effectivePerfConfig = remember(
                hardwarePerfConfig,
                performanceOverride,
                lowMemoryMode,
                reducedAnimations
            ) {
                PerformanceClassifier.applyUserOverrides(
                    base = hardwarePerfConfig,
                    overrideMode = performanceOverride,
                    lowMemoryMode = lowMemoryMode,
                    reducedAnimations = reducedAnimations
                )
            }

            val networkStatus by container.networkMonitor.status.collectAsStateWithLifecycle()
            val session by authViewModel.session.collectAsStateWithLifecycle()
            val authUiState by authViewModel.uiState.collectAsStateWithLifecycle()
            val hasAnyUsers by authViewModel.hasAnyUsers.collectAsStateWithLifecycle()
            val hasRequiredConsents by authViewModel.hasRequiredConsents.collectAsStateWithLifecycle()

            val systemDark = isSystemInDarkTheme()
            val effectiveDarkTheme = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }

            LaunchedEffect(session?.user?.id, autoSyncOnline, networkStatus.isConnected) {
                if (session != null && autoSyncOnline && networkStatus.isConnected) {
                    OfflineSyncScheduler.schedulePendingSync(applicationContext)
                }
            }

            // Optional app lock timeout enforcement when returning from background
            val lifecycleOwner = LocalLifecycleOwner.current
            var backgroundedAtMs by remember { mutableLongStateOf(0L) }
            var isAppLocked by remember(session?.user?.id) { mutableStateOf(false) }

            DisposableEffect(lifecycleOwner, appLockTimeoutMinutes, session?.user?.id) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            if (session != null && appLockTimeoutMinutes > 0) {
                                backgroundedAtMs = System.currentTimeMillis()
                            }
                        }
                        Lifecycle.Event.ON_START -> {
                            if (session != null && appLockTimeoutMinutes > 0 && backgroundedAtMs > 0L) {
                                val elapsedMs = System.currentTimeMillis() - backgroundedAtMs
                                if (elapsedMs >= appLockTimeoutMinutes * 60_000L) {
                                    isAppLocked = true
                                }
                            }
                            backgroundedAtMs = 0L
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            SahenSahTheme(
                darkTheme = effectiveDarkTheme,
                accentKey = accentKey,
                compactDensity = compactDensity,
                language = language,
                performanceConfig = effectivePerfConfig
            ) {
                val currentSession = session
                if (currentSession == null) {
                    LoginScreen(
                        uiState = authUiState,
                        hasAnyUsers = hasAnyUsers,
                        onLogin = { u, p -> authViewModel.login(u, p) },
                        onSetupOwner = { u, n, ph, pw -> authViewModel.setupInitialOwner(u, n, ph, pw) }
                    )
                } else if (!hasRequiredConsents) {
                    LegalConsentGateScreen(
                        session = currentSession,
                        errorMessage = authUiState.errorMessage,
                        onSubmitDecisions = { terms, privacy, marketing ->
                            authViewModel.submitConsentGate(terms, privacy, marketing)
                        },
                        onDeclineAndSignOut = { authViewModel.declineConsentGateAndLogout() }
                    )
                } else {
                    val dashboardViewModel: DashboardViewModel = viewModel(
                        factory = DashboardViewModel.Factory(
                            container.authRepository,
                            container.accountingRepository,
                            container.operationsRepository,
                            container.securityRepository
                        )
                    )
                    val accountingViewModel: AccountingViewModel = viewModel(
                        factory = AccountingViewModel.Factory(
                            container.authRepository,
                            container.accountingRepository,
                            container.operationsRepository,
                            container.reportExporter,
                            container.securityRepository
                        )
                    )
                    val operationsViewModel: OperationsViewModel = viewModel(
                        factory = OperationsViewModel.Factory(
                            container.authRepository,
                            container.accountingRepository,
                            container.operationsRepository,
                            container.securityRepository,
                            container.reportExporter
                        )
                    )
                    val contactPickerViewModel: ContactPickerViewModel = viewModel(
                        factory = ContactPickerViewModel.Factory(
                            container.phoneContactsRepository,
                            container.settingsPreferences,
                            container.performanceMonitor
                        )
                    )
                    val notesViewModel: NotesViewModel = viewModel(
                        factory = NotesViewModel.Factory(container.notesRepository)
                    )
                    Box(modifier = Modifier.fillMaxSize()) {
                        AuthenticatedShell(
                            session = currentSession,
                            isNetworkOnline = networkStatus.isConnected,
                            hardwareTierLabel = hardwarePerfConfig.tier.label,
                            effectiveTierLabel = effectivePerfConfig.tier.label,
                            contactsRepository = container.phoneContactsRepository,
                            authViewModel = authViewModel,
                            dashboardViewModel = dashboardViewModel,
                            accountingViewModel = accountingViewModel,
                            operationsViewModel = operationsViewModel,
                            securityViewModel = securityViewModel,
                            contactPickerViewModel = contactPickerViewModel,
                            notesViewModel = notesViewModel
                        )

                        if (isAppLocked) {
                            AppLockOverlay(
                                userFullName = currentSession.user.fullName,
                                onVerifyPasscode = { pass, callback ->
                                    authViewModel.verifyCurrentPasscode(pass, callback)
                                },
                                onUnlocked = { isAppLocked = false },
                                onSignOut = {
                                    isAppLocked = false
                                    authViewModel.logout()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppLockOverlay(
    userFullName: String,
    onVerifyPasscode: (String, (Boolean) -> Unit) -> Unit,
    onUnlocked: () -> Unit,
    onSignOut: () -> Unit
) {
    val palette = LocalNeuPalette.current
    var passcode by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.mainBackground.copy(alpha = 0.96f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        LedgerCard(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(palette.accentSoft, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = "Session locked",
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "Session locked",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Verify passcode for $userFullName",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            NeuTextField(
                value = passcode,
                onValueChange = {
                    passcode = it
                    errorText = null
                },
                label = "Passcode",
                placeholder = "Enter current passcode",
                visualTransformation = PasswordVisualTransformation(),
                errorText = errorText,
                modifier = Modifier.testTag("app_lock_passcode_input")
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onSignOut) {
                    Text("Sign out")
                }
                NeuButton(
                    onClick = {
                        verifying = true
                        onVerifyPasscode(passcode) { valid ->
                            verifying = false
                            if (valid) {
                                passcode = ""
                                onUnlocked()
                            } else {
                                errorText = "Incorrect passcode."
                            }
                        }
                    },
                    enabled = passcode.isNotBlank() && !verifying,
                    primary = true,
                    modifier = Modifier.testTag("app_lock_unlock_button")
                ) {
                    Text("Unlock", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun AppleDrawerNavItem(
    item: NavDestinationMeta,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalNeuPalette.current
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) palette.accentSoft else palette.primarySurface.copy(alpha = 0f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(bg, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (selected) item.selectedIcon else item.icon,
            contentDescription = item.title,
            tint = if (selected) palette.accent else palette.secondaryText,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = item.shortLabel,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
            ),
            color = if (selected) palette.accent else palette.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedShell(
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
    notesViewModel: NotesViewModel
) {
    val palette = LocalNeuPalette.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.DASHBOARD

    val authorizedItems = remember(session.role.id, session.permissions) {
        NavigationSecurityGuard.authorizedDestinations(session).filter { it.showInDrawer }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    fun navigateTo(requestedRoute: String) {
        navigateToAppRoute(
            navController = navController,
            session = session,
            requestedRoute = requestedRoute,
            fallbackCurrentRoute = currentRoute
        )
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isExpanded = maxWidth >= 840.dp
        val currentBaseRoute = NavigationSecurityGuard.baseRoute(currentRoute)

        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier.width(280.dp),
                    drawerContainerColor = palette.primarySurface
                ) {
                    DrawerHeader(session)
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        authorizedItems.forEach { item ->
                            AppleDrawerNavItem(
                                item = item,
                                selected = currentBaseRoute == item.route,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    navigateTo(item.route)
                                },
                                modifier = Modifier.testTag("drawer_nav_${item.route}")
                            )
                        }
                    }
                }
            }
        ) {
            MainScaffoldContent(
                session = session,
                isNetworkOnline = isNetworkOnline,
                hardwareTierLabel = hardwareTierLabel,
                effectiveTierLabel = effectiveTierLabel,
                contactsRepository = contactsRepository,
                currentRoute = currentRoute,
                showMenuButton = true,
                showBottomBar = !isExpanded,
                onOpenMenu = { scope.launch { drawerState.open() } },
                onNavigate = ::navigateTo,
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
}

@Composable
private fun DrawerHeader(session: AuthenticatedSession) {
    val palette = LocalNeuPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = "J.H. Medicine",
            style = MaterialTheme.typography.titleMedium,
            color = palette.primaryText
        )
        Text(
            text = "Horinadighi Branch",
            style = MaterialTheme.typography.bodySmall,
            color = palette.secondaryText
        )
        Text(
            text = session.user.fullName,
            style = MaterialTheme.typography.bodySmall,
            color = palette.mutedText
        )
        Spacer(modifier = Modifier.height(4.dp))
        StatusTag(text = session.role.name, tone = StatusTone.Accent)
    }
}

internal fun navigateToAppRoute(
    navController: NavHostController,
    session: AuthenticatedSession,
    requestedRoute: String,
    fallbackCurrentRoute: String = AppRoutes.DASHBOARD
) {
    val safeRoute = NavigationSecurityGuard.sanitizeRoute(session, requestedRoute)
    val requestedBase = NavigationSecurityGuard.baseRoute(safeRoute)
    val liveRoute = navController.currentBackStackEntry?.destination?.route ?: fallbackCurrentRoute
    val liveBase = NavigationSecurityGuard.baseRoute(liveRoute)

    if (requestedBase == AppRoutes.DASHBOARD) {
        if (liveBase == AppRoutes.DASHBOARD) return
        val popped = navController.popBackStack(AppRoutes.DASHBOARD, inclusive = false)
        if (!popped) {
            navController.navigate(AppRoutes.DASHBOARD) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = true
                }
                launchSingleTop = true
            }
        }
        return
    }

    if (safeRoute == liveRoute) return
    val isPushDetail = requestedBase == AppRoutes.TRANSACTION_ENTRY ||
        requestedBase == AppRoutes.CUSTOMER_DETAIL_BASE
    if (isPushDetail) {
        navController.navigate(safeRoute) {
            launchSingleTop = true
        }
    } else {
        if (requestedBase == liveBase) return
        navController.navigate(safeRoute) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainScaffoldContent(
    session: AuthenticatedSession,
    isNetworkOnline: Boolean,
    hardwareTierLabel: String,
    effectiveTierLabel: String,
    contactsRepository: PhoneContactsRepository,
    currentRoute: String,
    showMenuButton: Boolean,
    showBottomBar: Boolean,
    onOpenMenu: () -> Unit,
    onNavigate: (String) -> Unit,
    navController: NavHostController,
    authViewModel: AuthViewModel,
    dashboardViewModel: DashboardViewModel,
    accountingViewModel: AccountingViewModel,
    operationsViewModel: OperationsViewModel,
    securityViewModel: SecurityViewModel,
    contactPickerViewModel: ContactPickerViewModel,
    notesViewModel: NotesViewModel
) {
    val palette = LocalNeuPalette.current
    val haptics = LocalHapticFeedback.current
    val currentBaseRoute = NavigationSecurityGuard.baseRoute(currentRoute)
    val currentMeta = NavigationSecurityGuard.metaFor(currentRoute)
    val bottomItems = remember(session.role.id, session.permissions) {
        NavigationSecurityGuard.primaryBottomTabs(session)
    }
    val showBackButton = currentMeta?.showBackArrowOnPhone == true
    val hideBottomForDetail = currentBaseRoute == AppRoutes.TRANSACTION_ENTRY ||
        currentBaseRoute == AppRoutes.CUSTOMER_DETAIL_BASE

    Scaffold(
        containerColor = palette.mainBackground,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .appleGlassSurface(cornerRadius = 24.dp)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showBackButton) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (!navController.popBackStack()) {
                                    onNavigate(AppRoutes.DASHBOARD)
                                }
                            },
                            modifier = Modifier.testTag("topbar_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Navigate back",
                                tint = palette.accent
                            )
                        }
                    } else if (showMenuButton) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenMenu()
                            },
                            modifier = Modifier.testTag("open_drawer_button")
                        ) {
                            Icon(
                                Icons.Outlined.Menu,
                                contentDescription = "Open navigation menu",
                                tint = palette.primaryText
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = currentMeta?.title ?: "J.H. Medicine",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusTag(text = session.role.name, tone = StatusTone.Neutral)
                    }

                    if (currentBaseRoute != AppRoutes.SETTINGS) {
                        IconButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigate(AppRoutes.SETTINGS)
                            },
                            modifier = Modifier.testTag("topbar_settings_button")
                        ) {
                            Icon(
                                Icons.Outlined.Settings,
                                contentDescription = "Settings",
                                tint = palette.secondaryText
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                }
            }
        },
        bottomBar = {
            if (showBottomBar && !hideBottomForDetail && bottomItems.size >= 2) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 540.dp)
                            .fillMaxWidth()
                            .appleGlassSurface(cornerRadius = 28.dp)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        bottomItems.forEach { item ->
                            val isSelected = currentBaseRoute == item.route
                            val pillShape = RoundedCornerShape(20.dp)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(pillShape)
                                    .background(
                                        if (isSelected) palette.accentSoft else Color.Transparent,
                                        pillShape
                                    )
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                width = 1.dp,
                                                color = palette.accent.copy(alpha = 0.25f),
                                                shape = pillShape
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .semantics {
                                        selected = isSelected
                                    }
                                    .clickable(role = Role.Tab) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onNavigate(item.route)
                                    }
                                    .padding(vertical = 8.dp)
                                    .testTag("bottom_nav_${item.route}"),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (isSelected) item.selectedIcon else item.icon,
                                    contentDescription = item.title,
                                    tint = if (isSelected) palette.accent else palette.secondaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = item.shortLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
                                    ),
                                    color = if (isSelected) palette.accent else palette.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (!showBottomBar && !hideBottomForDetail && bottomItems.size >= 2) {
                NavigationRail(
                    containerColor = palette.primarySurface,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    bottomItems.forEach { item ->
                        val isSelected = currentBaseRoute == item.route
                        NavigationRailItem(
                            selected = isSelected,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNavigate(item.route)
                            },
                            icon = {
                                Icon(
                                    imageVector = if (isSelected) item.selectedIcon else item.icon,
                                    contentDescription = item.title,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = item.shortLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = palette.accent,
                                selectedTextColor = palette.accent,
                                indicatorColor = palette.accentSoft,
                                unselectedIconColor = palette.secondaryText,
                                unselectedTextColor = palette.secondaryText
                            ),
                            modifier = Modifier.testTag("rail_nav_${item.route}")
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize()
                ) {
                    AppNavHost(
                        navController = navController,
                        session = session,
                        isNetworkOnline = isNetworkOnline,
                        hardwareTierLabel = hardwareTierLabel,
                        effectiveTierLabel = effectiveTierLabel,
                        contactsRepository = contactsRepository,
                        authViewModel = authViewModel,
                        dashboardViewModel = dashboardViewModel,
                        accountingViewModel = accountingViewModel,
                        operationsViewModel = operationsViewModel,
                        securityViewModel = securityViewModel,
                        contactPickerViewModel = contactPickerViewModel,
                        notesViewModel = notesViewModel,
                        onNavigate = onNavigate
                    )
                }
            }
        }
    }
}
