package com.kbgardens.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kbgardens.data.model.User
import com.kbgardens.ui.auth.AppDestinationState
import com.kbgardens.ui.auth.AuthViewModel
import com.kbgardens.ui.screens.AdminHomeScreen
import com.kbgardens.ui.screens.FirstAdminSetupScreen
import com.kbgardens.ui.screens.LoginScreen
import com.kbgardens.ui.screens.ResidentHomeScreen
import com.kbgardens.ui.screens.SplashScreen

/**
 * Top-level navigation routes for KB Gardens.
 */
object KbRoutes {
    const val SPLASH = "splash"
    const val FIRST_ADMIN_SETUP = "first_admin_setup"
    const val LOGIN = "login"
    const val RESIDENT_HOME = "resident_home"
    const val ADMIN_HOME = "admin_home"
}

/**
 * Single-Activity Compose navigation graph handling first-launch admin setup,
 * Firebase Auth login, and role-based routing to Resident or Admin dashboards.
 */
@Composable
fun KbNavGraph(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    authViewModel: AuthViewModel = viewModel()
) {
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(uiState.destinationState) {
        val targetRoute = when (val state = uiState.destinationState) {
            AppDestinationState.Checking,
            is AppDestinationState.SetupError -> KbRoutes.SPLASH
            AppDestinationState.NeedsFirstAdminSetup -> KbRoutes.FIRST_ADMIN_SETUP
            AppDestinationState.NeedsLogin -> KbRoutes.LOGIN
            is AppDestinationState.Authenticated -> {
                if (state.user.role == User.ROLE_ADMIN) {
                    KbRoutes.ADMIN_HOME
                } else {
                    KbRoutes.RESIDENT_HOME
                }
            }
        }

        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if (currentRoute != targetRoute) {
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

        composable(KbRoutes.FIRST_ADMIN_SETUP) {
            FirstAdminSetupScreen(authViewModel = authViewModel)
        }

        composable(KbRoutes.LOGIN) {
            LoginScreen(authViewModel = authViewModel)
        }

        composable(KbRoutes.RESIDENT_HOME) {
            val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
            ResidentHomeScreen(
                currentUser = user,
                onSignOut = authViewModel::signOut
            )
        }

        composable(KbRoutes.ADMIN_HOME) {
            val user = (uiState.destinationState as? AppDestinationState.Authenticated)?.user
            AdminHomeScreen(
                currentUser = user,
                onSignOut = authViewModel::signOut
            )
        }
    }
}
