package de.maxim.docscan.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.maxim.docscan.ui.screens.HomeScreen
import de.maxim.docscan.ui.screens.ReviewScreen
import de.maxim.docscan.ui.screens.SettingsScreen
import de.maxim.docscan.ui.viewmodel.ScanViewModel

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object Review : Screen("review")
    object Settings : Screen("settings")
}

@Composable
fun NavGraph(
    navController: NavHostController = rememberNavController()
) {
    val activity = LocalContext.current as androidx.activity.ComponentActivity
    val scanViewModel: ScanViewModel = hiltViewModel(activity)

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToReview = {
                    navController.navigate(Screen.Review.route) {
                        launchSingleTop = true
                    }
                },
                viewModel = scanViewModel
            )
        }

        composable(Screen.Review.route) {
            ReviewScreen(
                onNavigateBack = {
                    navController.popBackStack()
                },
                onScanAgain = {
                    navController.popBackStack()
                },
                viewModel = scanViewModel
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
