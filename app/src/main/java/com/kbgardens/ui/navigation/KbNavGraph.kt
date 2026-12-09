package com.kbgardens.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kbgardens.BuildConfig
import com.kbgardens.data.model.User
import com.kbgardens.ui.announcements.AnnouncementsViewModel
import com.kbgardens.ui.auth.AppDestinationState
import com.kbgardens.ui.auth.AuthViewModel
import com.kbgardens.ui.bills.ResidentBillsViewModel
import com.kbgardens.ui.complaints.ResidentComplaintsViewModel
import com.kbgardens.ui.screens.AdminAnnouncementsScreen
import com.kbgardens.ui.screens.AdminBillsScreen
import com.kbgardens.ui.screens.AdminComplaintsScreen
import com.kbgardens.ui.screens.AdminHomeScreen
import com.kbgardens.ui.screens.AdminResidentsScreen
import com.kbgardens.ui.screens.BillDetailScreen
import com.kbgardens.ui.screens.FirstAdminSetupScreen
import com.kbgardens.ui.screens.LoginScreen
import com.kbgardens.ui.screens.MissingProfileErrorScreen
import com.kbgardens.ui.screens.ResidentBillsScreen
import com.kbgardens.ui.screens.ResidentComplaintsScreen
import com.kbgardens.ui.screens.ResidentHomeScreen
import com.kbgardens.ui.screens.SplashScreen

/**
 * Top-level navigation routes for KB Gardens.
 */
object KbRoutes {
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val DEBUG_ADMIN_SETUP = "debug_admin_setup"
    const val MISSING_PROFILE_ERROR = "missing_profile_error"
    const val RESIDENT_HOME = "resident_home"
    const val RESIDENT_BILLS = "resident_bills"
    const val RESIDENT_BILL_DETAIL = "resident_bill_detail/{billId}"
    const val RESIDENT_COMPLAINTS = "resident_complaints"
    const val ADMIN_HOME = "admin_home"
    const val ADMIN_RESIDENTS = "admin_residents"
    const val ADMIN_BILLS = "admin_bills"
    const val ADMIN_COMPLAINTS = "admin_complaints"
    const val ADMIN_ANNOUNCEMENTS = "admin_announcements"

    fun residentBillDetail(billId: String): String = "resident_bill_detail/$billId"
}

/**
 * Single-Activity Compose navigation graph handling session persistence,
 * login, missing-profile error recovery, debug-only first-admin setup,
 * role-based routing, and resident/admin feature screens.
 */
@Composable
fun KbNavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    authViewModel: AuthViewModel = viewModel(),
    residentBillsViewModel: ResidentBillsViewModel = viewModel(),
    residentComplaintsViewModel: ResidentComplaintsViewModel = viewModel(),
    announcementsViewModel: AnnouncementsViewModel = viewModel()
) {
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val authenticatedUser = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
    val authenticatedResident = authenticatedUser?.takeIf { it.role == User.ROLE_RESIDENT }

    LaunchedEffect(authenticatedUser?.uid) {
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
        residentComplaintsViewModel.observeForUser(authenticatedResident)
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
        val stayingInDebugSetup = BuildConfig.DEBUG &&
            targetRoute == KbRoutes.LOGIN &&
            currentRoute == KbRoutes.DEBUG_ADMIN_SETUP
        val stayingInAdminSubRoute = targetRoute == KbRoutes.ADMIN_HOME &&
            currentRoute in setOf(
                KbRoutes.ADMIN_RESIDENTS,
                KbRoutes.ADMIN_BILLS,
                KbRoutes.ADMIN_COMPLAINTS,
                KbRoutes.ADMIN_ANNOUNCEMENTS
            )
        val stayingInResidentSubRoute = targetRoute == KbRoutes.RESIDENT_HOME &&
            currentRoute in setOf(
                KbRoutes.RESIDENT_BILLS,
                KbRoutes.RESIDENT_BILL_DETAIL,
                KbRoutes.RESIDENT_COMPLAINTS
            )

        if (currentRoute != targetRoute &&
            !stayingInDebugSetup &&
            !stayingInAdminSubRoute &&
            !stayingInResidentSubRoute
        ) {
            navController.navigate(targetRoute) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = KbRoutes.SPLASH,
        modifier = modifier
    ) {
        composable(KbRoutes.SPLASH) {
            SplashScreen(
                destinationState = uiState.destinationState,
                onRetry = { authViewModel.bootstrapSession(withSplashDelay = false) }
            )
        }

        composable(KbRoutes.LOGIN) {
            LoginScreen(
                authViewModel = authViewModel,
                onOpenDebugAdminSetup = {
                    if (BuildConfig.DEBUG) {
                        authViewModel.clearError()
                        navController.navigate(KbRoutes.DEBUG_ADMIN_SETUP)
                    }
                }
            )
        }

        if (BuildConfig.DEBUG) {
            composable(KbRoutes.DEBUG_ADMIN_SETUP) {
                FirstAdminSetupScreen(
                    authViewModel = authViewModel,
                    onNavigateBack = {
                        authViewModel.clearError()
                        navController.popBackStack()
                    }
                )
            }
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
                residentBillsViewModel = residentBillsViewModel,
                residentComplaintsViewModel = residentComplaintsViewModel,
                announcementsViewModel = announcementsViewModel,
                onOpenBills = {
                    navController.navigate(KbRoutes.RESIDENT_BILLS)
                },
                onOpenBillDetail = { billId ->
                    navController.navigate(KbRoutes.residentBillDetail(billId))
                },
                onOpenComplaints = {
                    navController.navigate(KbRoutes.RESIDENT_COMPLAINTS)
                },
                onSignOut = authViewModel::signOut
            )
        }

        composable(KbRoutes.RESIDENT_BILLS) {
            ResidentBillsScreen(
                residentBillsViewModel = residentBillsViewModel,
                onOpenBillDetail = { billId ->
                    navController.navigate(KbRoutes.residentBillDetail(billId))
                },
                onNavigateBack = { navController.popBackStack() }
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
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(KbRoutes.RESIDENT_COMPLAINTS) {
            ResidentComplaintsScreen(
                complaintsViewModel = residentComplaintsViewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(KbRoutes.ADMIN_HOME) {
            val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
            AdminHomeScreen(
                currentUser = user,
                isSeedingPlots = uiState.isSeedingPlots,
                plotSeedStatus = uiState.plotSeedStatus,
                onOpenResidents = {
                    navController.navigate(KbRoutes.ADMIN_RESIDENTS)
                },
                onOpenBills = {
                    navController.navigate(KbRoutes.ADMIN_BILLS)
                },
                onOpenComplaints = {
                    navController.navigate(KbRoutes.ADMIN_COMPLAINTS)
                },
                onOpenAnnouncements = {
                    navController.navigate(KbRoutes.ADMIN_ANNOUNCEMENTS)
                },
                onSeedPlots = authViewModel::seedPlotsIfNeeded,
                onSignOut = authViewModel::signOut
            )
        }

        composable(KbRoutes.ADMIN_RESIDENTS) {
            AdminResidentsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(KbRoutes.ADMIN_BILLS) {
            AdminBillsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(KbRoutes.ADMIN_COMPLAINTS) {
            val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
            AdminComplaintsScreen(
                currentUser = user,
                onNavigateBack = { navController.popBackStack() }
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
    }
}
