package com.ledgerly.android.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.ledgerly.android.presentation.inbox.NotificationInboxScreen
import com.ledgerly.android.presentation.ledger.LedgerScreen
import com.ledgerly.android.presentation.onboarding.LanguageSelectionScreen
import com.ledgerly.android.presentation.onboarding.NotificationPermissionScreen

@Composable
fun NavGraph(
    navController: NavHostController,
    startDestination: String
) {
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(Screen.Onboarding.route) {
            LanguageSelectionScreen(
                onLanguageSelected = { isInitialOnboarding ->
                    if (isInitialOnboarding) {
                        navController.navigate(Screen.NotificationPermission.route) {
                            popUpTo(Screen.Onboarding.route) { inclusive = true }
                        }
                    } else {
                        navController.navigate(Screen.Ledger.route) {
                            popUpTo(Screen.Onboarding.route) { inclusive = true }
                        }
                    }
                }
            )
        }

        composable(Screen.NotificationPermission.route) {
            NotificationPermissionScreen(
                onContinueToLedger = {
                    navController.navigate(Screen.Ledger.route) {
                        popUpTo(Screen.NotificationPermission.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Ledger.route) {
            LedgerScreen(
                onNavigateToLanguageSelection = {
                    navController.navigate(Screen.Onboarding.route)
                },
                onNavigateToInbox = {
                    navController.navigate(Screen.NotificationInbox.route)
                }
            )
        }

        composable(Screen.NotificationInbox.route) {
            NotificationInboxScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
