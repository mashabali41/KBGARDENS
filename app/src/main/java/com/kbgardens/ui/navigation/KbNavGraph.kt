package com.kbgardens.ui.navigation

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kbgardens.R
import com.kbgardens.data.model.Complaint
import com.kbgardens.data.model.User
import com.kbgardens.notifications.KbNotificationHelper
import com.kbgardens.notifications.KbNotificationTargetType
import com.kbgardens.notifications.NotificationsViewModel
import com.kbgardens.ui.ai.AiAssistantViewModel
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import com.kbgardens.ui.auth.AppDestinationState
import com.kbgardens.ui.auth.AuthViewModel
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import com.kbgardens.ui.payments.ResidentPaymentsViewModel
import com.kbgardens.ui.screens.AdminAnnouncementsScreen
import com.kbgardens.ui.screens.AdminBillsScreen
import com.kbgardens.ui.screens.AdminComplaintsScreen
import com.kbgardens.ui.screens.AdminHomeScreen
import com.kbgardens.ui.screens.AdminPaymentSettingsScreen
import com.kbgardens.ui.screens.AdminPaymentsScreen
import com.kbgardens.ui.screens.AdminResidentPaymentsScreen
import com.kbgardens.ui.screens.AdminResidentsScreen
import com.kbgardens.ui.screens.AiAssistantScreen
import com.kbgardens.ui.screens.BillDetailScreen
import com.kbgardens.ui.screens.InvestScreen
import com.kbgardens.ui.screens.LoginScreen
import com.kbgardens.ui.screens.MissingProfileErrorScreen
import com.kbgardens.ui.screens.NotificationsScreen
import com.kbgardens.ui.screens.PayBillScreen
import com.kbgardens.ui.screens.ResidentBillsScreen
import com.kbgardens.ui.screens.ResidentComplaintsScreen
import com.kbgardens.ui.screens.ResidentHomeScreen
import com.kbgardens.ui.screens.ResidentPaymentHistoryScreen
import com.kbgardens.ui.screens.SocietyMapScreen
import com.kbgardens.ui.screens.SplashScreen
import com.kbgardens.ui.settings.AppPreferencesViewModel
import com.kbgardens.ui.settings.kbString

/**
 * Top-level navigation routes for KB Gardens.
 */
object KbRoutes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val MISSING_PROFILE_ERROR = "missing_profile_error"
    const val RESIDENT_HOME = "resident_home"
    const val RESIDENT_BILLS = "resident_bills"
    const val RESIDENT_BILL_DETAIL = "resident_bill_detail/{billId}"
    const val RESIDENT_PAY_BILL = "resident_pay_bill/{billId}"
    const val RESIDENT_PAYMENT_HISTORY = "resident_payment_history"
    const val RESIDENT_COMPLAINTS = "resident_complaints"
    const val RESIDENT_AI_CHAT = "resident_ai_chat"
    const val SOCIETY_MAP = "society_map"
    const val INVEST = "invest"
    const val ADMIN_HOME = "admin_home"
    const val ADMIN_RESIDENTS = "admin_residents"
    const val ADMIN_RESIDENT_PAYMENTS = "admin_resident_payments?uid={uid}&plotId={plotId}&name={name}"
    const val ADMIN_BILLS = "admin_bills"
    const val ADMIN_PAYMENTS = "admin_payments"
    const val ADMIN_PAYMENT_SETTINGS = "admin_payment_settings"
    const val ADMIN_COMPLAINTS = "admin_complaints"
    const val ADMIN_ANNOUNCEMENTS = "admin_announcements"
    const val NOTIFICATIONS = "notifications"

    fun residentBillDetail(billId: String): String = "resident_bill_detail/$billId"

    fun residentPayBill(billId: String): String = "resident_pay_bill/$billId"

    fun adminResidentPayments(uid: String, plotId: String, name: String): String =
        "admin_resident_payments?uid=${Uri.encode(uid)}&plotId=${Uri.encode(plotId)}&name=${Uri.encode(name)}"
}

private data class BottomNavTab(
    val route: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
    val badgeCount: Int = 0
)

/**
 * Single-Activity Compose navigation graph handling session persistence,
 * role-based routing, 5-tab bottom navigation (Home, Bills, Complaints, Map, Invest),
 * and all resident/admin feature screens.
 */
@Composable
fun KbNavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    appPreferencesViewModel: AppPreferencesViewModel = viewModel(),
    authViewModel: AuthViewModel = viewModel(),
    residentBillsViewModel: ResidentBillsViewModel = viewModel(),
    residentPaymentsViewModel: ResidentPaymentsViewModel = viewModel(),
    residentComplaintsViewModel: ResidentComplaintsViewModel = viewModel(),
    announcementsViewModel: AnnouncementsViewModel = viewModel(),
    aiAssistantViewModel: AiAssistantViewModel = viewModel(),
    notificationsViewModel: NotificationsViewModel = viewModel(),
    pendingNotificationIntent: Intent? = null,
    onConsumeNotificationIntent: () -> Unit = {}
) {
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val preferences by appPreferencesViewModel.state.collectAsStateWithLifecycle()
    val residentBillsState by residentBillsViewModel.uiState.collectAsStateWithLifecycle()
    val residentPaymentsState by residentPaymentsViewModel.uiState.collectAsStateWithLifecycle()
    val residentComplaintsState by residentComplaintsViewModel.uiState.collectAsStateWithLifecycle()
    val announcementsState by announcementsViewModel.uiState.collectAsStateWithLifecycle()
    val notificationsState by notificationsViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        notificationsViewModel.refreshPermissionState()
    }

    val authenticatedUser = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
    val isAdmin = authenticatedUser?.role == User.ROLE_ADMIN
    val authenticatedResident = authenticatedUser?.takeIf { it.role == User.ROLE_RESIDENT }

    LaunchedEffect(authenticatedUser?.uid, authenticatedUser?.role) {
        notificationsViewModel.bindUserSession(authenticatedUser)
        announcementsViewModel.observeForSignedInUser(authenticatedUser?.uid)
        if (authenticatedUser != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(authenticatedResident?.uid, authenticatedResident?.plotId) {
        residentBillsViewModel.observePlotBills(authenticatedResident?.plotId)
        residentPaymentsViewModel.observeForResident(authenticatedResident)
        residentComplaintsViewModel.observeForUser(authenticatedResident)
    }

    LaunchedEffect(
        authenticatedResident,
        residentBillsState.isLoading,
        residentBillsState.errorMessage,
        residentBillsState.allBills
    ) {
        if (authenticatedResident != null && !residentBillsState.isLoading && residentBillsState.errorMessage == null) {
            notificationsViewModel.onResidentBillsUpdated(authenticatedResident, residentBillsState.allBills)
        }
    }

    LaunchedEffect(
        authenticatedResident,
        residentPaymentsState.isLoading,
        residentPaymentsState.errorMessage,
        residentPaymentsState.allPayments
    ) {
        if (authenticatedResident != null && !residentPaymentsState.isLoading && residentPaymentsState.errorMessage == null) {
            notificationsViewModel.onResidentPaymentsUpdated(authenticatedResident, residentPaymentsState.allPayments)
        }
    }

    LaunchedEffect(
        authenticatedResident,
        residentComplaintsState.isLoading,
        residentComplaintsState.errorMessage,
        residentComplaintsState.allComplaints
    ) {
        if (authenticatedResident != null && !residentComplaintsState.isLoading && residentComplaintsState.errorMessage == null) {
            notificationsViewModel.onResidentComplaintsUpdated(authenticatedResident, residentComplaintsState.allComplaints)
        }
    }

    LaunchedEffect(
        authenticatedUser,
        announcementsState.isLoading,
        announcementsState.errorMessage,
        announcementsState.announcements
    ) {
        if (authenticatedUser != null && !announcementsState.isLoading && announcementsState.errorMessage == null) {
            notificationsViewModel.onAnnouncementsUpdated(authenticatedUser, announcementsState.announcements)
        }
    }

    LaunchedEffect(
        authenticatedResident,
        residentBillsState.allBills,
        residentPaymentsState.allPayments,
        residentPaymentsState.paymentSettings,
        residentComplaintsState.allComplaints,
        announcementsState.announcements,
        preferences.language
    ) {
        aiAssistantViewModel.updateGroundedContext(
            resident = authenticatedResident,
            bills = residentBillsState.allBills,
            complaints = residentComplaintsState.allComplaints,
            languageCode = preferences.language.code,
            payments = residentPaymentsState.allPayments,
            paymentSettings = residentPaymentsState.paymentSettings,
            announcements = announcementsState.announcements
        )
    }

    LaunchedEffect(uiState.destinationState) {
        val targetRoute = when (val state = uiState.destinationState) {
            AppDestinationState.Checking,
            is AppDestinationState.SetupError -> KbRoutes.SPLASH
            AppDestinationState.NeedsLogin -> KbRoutes.LOGIN
            is AppDestinationState.MissingUserProfile -> KbRoutes.MISSING_PROFILE_ERROR
            is AppDestinationState.Authenticated -> {
                if (state.user.role == User.ROLE_ADMIN) {
                    KbRoutes.ADMIN_HOME
                } else {
                    KbRoutes.RESIDENT_HOME
                }
            }
        }

        val currentRoute = navController.currentBackStackEntry?.destination?.route
        val stayingInAdminSubRoute = targetRoute == KbRoutes.ADMIN_HOME &&
            currentRoute in setOf(
                KbRoutes.ADMIN_RESIDENTS,
                KbRoutes.ADMIN_RESIDENT_PAYMENTS,
                KbRoutes.ADMIN_BILLS,
                KbRoutes.ADMIN_PAYMENTS,
                KbRoutes.ADMIN_PAYMENT_SETTINGS,
                KbRoutes.ADMIN_COMPLAINTS,
                KbRoutes.ADMIN_ANNOUNCEMENTS,
                KbRoutes.NOTIFICATIONS,
                KbRoutes.SOCIETY_MAP,
                KbRoutes.INVEST
            )
        val stayingInResidentSubRoute = targetRoute == KbRoutes.RESIDENT_HOME &&
            currentRoute in setOf(
                KbRoutes.RESIDENT_BILLS,
                KbRoutes.RESIDENT_BILL_DETAIL,
                KbRoutes.RESIDENT_PAY_BILL,
                KbRoutes.RESIDENT_PAYMENT_HISTORY,
                KbRoutes.RESIDENT_COMPLAINTS,
                KbRoutes.RESIDENT_AI_CHAT,
                KbRoutes.NOTIFICATIONS,
                KbRoutes.SOCIETY_MAP,
                KbRoutes.INVEST
            )

        if (currentRoute != targetRoute &&
            !stayingInAdminSubRoute &&
            !stayingInResidentSubRoute
        ) {
            navController.navigate(targetRoute) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val openComplaintsCount = residentComplaintsState.allComplaints.count {
        it.status != Complaint.STATUS_RESOLVED
    }

    val bottomTabs = if (isAdmin) {
        listOf(
            BottomNavTab(KbRoutes.ADMIN_HOME, R.string.nav_home, Icons.Default.Home),
            BottomNavTab(KbRoutes.ADMIN_BILLS, R.string.nav_bills, Icons.AutoMirrored.Filled.ReceiptLong),
            BottomNavTab(KbRoutes.ADMIN_COMPLAINTS, R.string.nav_complaints, Icons.Default.ReportProblem),
            BottomNavTab(KbRoutes.SOCIETY_MAP, R.string.nav_map, Icons.Default.Map),
            BottomNavTab(KbRoutes.INVEST, R.string.nav_invest, Icons.AutoMirrored.Filled.TrendingUp)
        )
    } else {
        listOf(
            BottomNavTab(KbRoutes.RESIDENT_HOME, R.string.nav_home, Icons.Default.Home),
            BottomNavTab(
                route = KbRoutes.RESIDENT_BILLS,
                labelRes = R.string.nav_bills,
                icon = Icons.AutoMirrored.Filled.ReceiptLong,
                badgeCount = residentBillsState.unpaidBills.size
            ),
            BottomNavTab(
                route = KbRoutes.RESIDENT_COMPLAINTS,
                labelRes = R.string.nav_complaints,
                icon = Icons.Default.ReportProblem,
                badgeCount = openComplaintsCount
            ),
            BottomNavTab(KbRoutes.SOCIETY_MAP, R.string.nav_map, Icons.Default.Map),
            BottomNavTab(KbRoutes.INVEST, R.string.nav_invest, Icons.AutoMirrored.Filled.TrendingUp)
        )
    }

    val showBottomBar = authenticatedUser != null &&
        currentRoute in bottomTabs.map { it.route }

    val homeRoute = if (isAdmin) KbRoutes.ADMIN_HOME else KbRoutes.RESIDENT_HOME

    LaunchedEffect(authenticatedUser?.uid, pendingNotificationIntent) {
        if (authenticatedUser != null && pendingNotificationIntent != null) {
            val deepLink = KbNotificationHelper.extractDeepLink(pendingNotificationIntent, isAdmin)
            if (deepLink != null) {
                deepLink.notificationId?.let(notificationsViewModel::markAsRead)
                navigateToNotificationTarget(
                    navController = navController,
                    targetType = deepLink.targetType,
                    targetId = deepLink.targetId,
                    isAdmin = isAdmin,
                    homeRoute = homeRoute
                )
            }
            onConsumeNotificationIntent()
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                        bottomTabs.forEach { tab ->
                            val label = kbString(tab.labelRes)
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    if (currentRoute != tab.route) {
                                        navController.navigate(tab.route) {
                                            popUpTo(homeRoute) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (tab.badgeCount > 0) {
                                                Badge {
                                                    Text(if (tab.badgeCount > 99) "99+" else tab.badgeCount.toString())
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = label
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { outerPadding ->
        NavHost(
            navController = navController,
            startDestination = KbRoutes.SPLASH,
            enterTransition = { fadeIn(animationSpec = tween(180)) },
            exitTransition = { fadeOut(animationSpec = tween(180)) },
            popEnterTransition = { fadeIn(animationSpec = tween(180)) },
            popExitTransition = { fadeOut(animationSpec = tween(180)) },
            modifier = Modifier.padding(bottom = outerPadding.calculateBottomPadding())
        ) {
            composable(KbRoutes.SPLASH) {
                SplashScreen(
                    destinationState = uiState.destinationState,
                    onRetry = { authViewModel.bootstrapSession(withSplashDelay = false) }
                )
            }

            composable(KbRoutes.LOGIN) {
                LoginScreen(authViewModel = authViewModel)
            }

            composable(KbRoutes.MISSING_PROFILE_ERROR) {
                val missing = uiState.destinationState as? AppDestinationState.MissingUserProfile
                MissingProfileErrorScreen(
                    uid = missing?.uid.orEmpty(),
                    email = missing?.email,
                    onRetry = { authViewModel.bootstrapSession(withSplashDelay = false) },
                    onSignOut = authViewModel::signOut
                )
            }

            composable(KbRoutes.RESIDENT_HOME) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                ResidentHomeScreen(
                    currentUser = user,
                    preferences = preferences,
                    appPreferencesViewModel = appPreferencesViewModel,
                    residentBillsViewModel = residentBillsViewModel,
                    residentComplaintsViewModel = residentComplaintsViewModel,
                    announcementsViewModel = announcementsViewModel,
                    onOpenBills = {
                        navController.navigate(KbRoutes.RESIDENT_BILLS) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenBillDetail = { billId ->
                        navController.navigate(KbRoutes.residentBillDetail(billId))
                    },
                    onPayBill = { billId ->
                        navController.navigate(KbRoutes.residentPayBill(billId))
                    },
                    onOpenPaymentHistory = {
                        navController.navigate(KbRoutes.RESIDENT_PAYMENT_HISTORY)
                    },
                    onOpenSocietyMap = {
                        navController.navigate(KbRoutes.SOCIETY_MAP) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenComplaints = {
                        navController.navigate(KbRoutes.RESIDENT_COMPLAINTS) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenAiAssistant = {
                        navController.navigate(KbRoutes.RESIDENT_AI_CHAT)
                    },
                    onOpenNotifications = {
                        navController.navigate(KbRoutes.NOTIFICATIONS)
                    },
                    unreadNotificationsCount = notificationsState.unreadCount,
                    onSignOut = authViewModel::signOut
                )
            }

            composable(KbRoutes.RESIDENT_BILLS) {
                ResidentBillsScreen(
                    residentBillsViewModel = residentBillsViewModel,
                    residentPaymentsViewModel = residentPaymentsViewModel,
                    onOpenBillDetail = { billId ->
                        navController.navigate(KbRoutes.residentBillDetail(billId))
                    },
                    onPayNow = { billId ->
                        navController.navigate(KbRoutes.residentPayBill(billId))
                    },
                    onOpenPaymentHistory = {
                        navController.navigate(KbRoutes.RESIDENT_PAYMENT_HISTORY)
                    },
                    onNavigateBack = null
                )
            }

            composable(
                route = KbRoutes.RESIDENT_BILL_DETAIL,
                arguments = listOf(navArgument("billId") { type = NavType.StringType })
            ) { backStackEntry ->
                val billId = backStackEntry.arguments?.getString("billId").orEmpty()
                BillDetailScreen(
                    billId = billId,
                    residentBillsViewModel = residentBillsViewModel,
                    residentPaymentsViewModel = residentPaymentsViewModel,
                    onPayNow = { targetBillId ->
                        navController.navigate(KbRoutes.residentPayBill(targetBillId))
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(
                route = KbRoutes.RESIDENT_PAY_BILL,
                arguments = listOf(navArgument("billId") { type = NavType.StringType })
            ) { backStackEntry ->
                val billId = backStackEntry.arguments?.getString("billId").orEmpty()
                PayBillScreen(
                    billId = billId,
                    residentBillsViewModel = residentBillsViewModel,
                    residentPaymentsViewModel = residentPaymentsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(KbRoutes.RESIDENT_PAYMENT_HISTORY) {
                ResidentPaymentHistoryScreen(
                    residentPaymentsViewModel = residentPaymentsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(KbRoutes.RESIDENT_COMPLAINTS) {
                ResidentComplaintsScreen(
                    complaintsViewModel = residentComplaintsViewModel,
                    onNavigateBack = null
                )
            }

            composable(KbRoutes.RESIDENT_AI_CHAT) {
                AiAssistantScreen(
                    aiAssistantViewModel = aiAssistantViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenBills = {
                        navController.navigate(KbRoutes.RESIDENT_BILLS) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onPayBill = { billId ->
                        navController.navigate(KbRoutes.residentPayBill(billId))
                    },
                    onOpenPaymentHistory = {
                        navController.navigate(KbRoutes.RESIDENT_PAYMENT_HISTORY)
                    },
                    onOpenComplaints = {
                        navController.navigate(KbRoutes.RESIDENT_COMPLAINTS) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenSocietyMap = {
                        navController.navigate(KbRoutes.SOCIETY_MAP) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenInvest = {
                        navController.navigate(KbRoutes.INVEST) {
                            popUpTo(KbRoutes.RESIDENT_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable(KbRoutes.ADMIN_HOME) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                AdminHomeScreen(
                    currentUser = user,
                    preferences = preferences,
                    appPreferencesViewModel = appPreferencesViewModel,
                    isSeedingPlots = uiState.isSeedingPlots,
                    plotSeedStatus = uiState.plotSeedStatus,
                    onOpenResidents = {
                        navController.navigate(KbRoutes.ADMIN_RESIDENTS)
                    },
                    onOpenBills = {
                        navController.navigate(KbRoutes.ADMIN_BILLS) {
                            popUpTo(KbRoutes.ADMIN_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenPayments = {
                        navController.navigate(KbRoutes.ADMIN_PAYMENTS)
                    },
                    onOpenPaymentSettings = {
                        navController.navigate(KbRoutes.ADMIN_PAYMENT_SETTINGS)
                    },
                    onOpenComplaints = {
                        navController.navigate(KbRoutes.ADMIN_COMPLAINTS) {
                            popUpTo(KbRoutes.ADMIN_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenAnnouncements = {
                        navController.navigate(KbRoutes.ADMIN_ANNOUNCEMENTS)
                    },
                    onOpenSocietyMap = {
                        navController.navigate(KbRoutes.SOCIETY_MAP) {
                            popUpTo(KbRoutes.ADMIN_HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenNotifications = {
                        navController.navigate(KbRoutes.NOTIFICATIONS)
                    },
                    unreadNotificationsCount = notificationsState.unreadCount,
                    onSeedPlots = authViewModel::seedPlotsIfNeeded,
                    onSignOut = authViewModel::signOut
                )
            }

            composable(KbRoutes.ADMIN_RESIDENTS) {
                AdminResidentsScreen(
                    onNavigateBack = { navController.popBackStack() },
                    onOpenResidentPayments = { item ->
                        navController.navigate(
                            KbRoutes.adminResidentPayments(
                                uid = item.user.uid.orEmpty(),
                                plotId = item.user.plotId.orEmpty(),
                                name = item.user.name?.takeIf { it.isNotBlank() } ?: item.user.email.orEmpty()
                            )
                        )
                    }
                )
            }

            composable(
                route = KbRoutes.ADMIN_RESIDENT_PAYMENTS,
                arguments = listOf(
                    navArgument("uid") { type = NavType.StringType; defaultValue = "" },
                    navArgument("plotId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("name") { type = NavType.StringType; defaultValue = "" }
                )
            ) { backStackEntry ->
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                val uid = backStackEntry.arguments?.getString("uid").orEmpty()
                val plotId = backStackEntry.arguments?.getString("plotId").orEmpty()
                val name = backStackEntry.arguments?.getString("name").orEmpty()
                AdminResidentPaymentsScreen(
                    residentUid = uid,
                    plotId = plotId,
                    residentName = name,
                    currentAdmin = user,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(KbRoutes.ADMIN_BILLS) {
                AdminBillsScreen(onNavigateBack = null)
            }

            composable(KbRoutes.ADMIN_PAYMENTS) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                AdminPaymentsScreen(
                    currentUser = user,
                    onOpenPaymentSettings = {
                        navController.navigate(KbRoutes.ADMIN_PAYMENT_SETTINGS)
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(KbRoutes.ADMIN_PAYMENT_SETTINGS) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                AdminPaymentSettingsScreen(
                    currentUser = user,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(KbRoutes.ADMIN_COMPLAINTS) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                AdminComplaintsScreen(
                    currentUser = user,
                    onNavigateBack = null
                )
            }

            composable(KbRoutes.ADMIN_ANNOUNCEMENTS) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                AdminAnnouncementsScreen(
                    currentUser = user,
                    announcementsViewModel = announcementsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(KbRoutes.SOCIETY_MAP) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                SocietyMapScreen(
                    currentUser = user,
                    onNavigateBack = null
                )
            }

            composable(KbRoutes.INVEST) {
                val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
                InvestScreen(
                    currentUser = user,
                    onOpenSocietyMap = {
                        navController.navigate(KbRoutes.SOCIETY_MAP) {
                            popUpTo(homeRoute) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable(KbRoutes.NOTIFICATIONS) {
                NotificationsScreen(
                    notificationsViewModel = notificationsViewModel,
                    onOpenNotificationTarget = { item ->
                        navigateToNotificationTarget(
                            navController = navController,
                            targetType = item.targetType,
                            targetId = item.targetId,
                            isAdmin = isAdmin,
                            homeRoute = homeRoute
                        )
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}

private fun navigateToNotificationTarget(
    navController: NavHostController,
    targetType: KbNotificationTargetType,
    targetId: String?,
    isAdmin: Boolean,
    homeRoute: String
) {
    when (targetType) {
        KbNotificationTargetType.BILL_DETAIL -> {
            if (!isAdmin && !targetId.isNullOrBlank()) {
                navController.navigate(KbRoutes.residentBillDetail(targetId)) {
                    launchSingleTop = true
                }
            } else {
                val route = if (isAdmin) KbRoutes.ADMIN_BILLS else KbRoutes.RESIDENT_BILLS
                navController.navigate(route) {
                    popUpTo(homeRoute) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
        KbNotificationTargetType.BILLS_LIST -> {
            val route = if (isAdmin) KbRoutes.ADMIN_BILLS else KbRoutes.RESIDENT_BILLS
            navController.navigate(route) {
                popUpTo(homeRoute) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        KbNotificationTargetType.PAYMENT_HISTORY -> {
            val route = if (isAdmin) KbRoutes.ADMIN_PAYMENTS else KbRoutes.RESIDENT_PAYMENT_HISTORY
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
        KbNotificationTargetType.ADMIN_PAYMENTS -> {
            val route = if (isAdmin) KbRoutes.ADMIN_PAYMENTS else KbRoutes.RESIDENT_PAYMENT_HISTORY
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
        KbNotificationTargetType.RESIDENT_COMPLAINTS -> {
            val route = if (isAdmin) KbRoutes.ADMIN_COMPLAINTS else KbRoutes.RESIDENT_COMPLAINTS
            navController.navigate(route) {
                popUpTo(homeRoute) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        KbNotificationTargetType.ADMIN_COMPLAINTS -> {
            val route = if (isAdmin) KbRoutes.ADMIN_COMPLAINTS else KbRoutes.RESIDENT_COMPLAINTS
            navController.navigate(route) {
                popUpTo(homeRoute) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        KbNotificationTargetType.ANNOUNCEMENTS_FEED -> {
            val route = if (isAdmin) KbRoutes.ADMIN_ANNOUNCEMENTS else KbRoutes.RESIDENT_HOME
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
        KbNotificationTargetType.INVEST_INQUIRIES -> {
            navController.navigate(KbRoutes.INVEST) {
                popUpTo(homeRoute) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
        KbNotificationTargetType.HOME -> {
            navController.navigate(homeRoute) {
                popUpTo(homeRoute) { inclusive = false }
                launchSingleTop = true
            }
        }
    }
}
