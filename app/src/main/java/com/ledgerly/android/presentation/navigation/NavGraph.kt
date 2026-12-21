package com.ledgerly.android.presentation.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.ledgerly.android.R
import com.ledgerly.android.presentation.inbox.NotificationInboxScreen
import com.ledgerly.android.presentation.ledger.LedgerScreen
import com.ledgerly.android.presentation.onboarding.LanguageSelectionScreen
import com.ledgerly.android.presentation.onboarding.NotificationPermissionScreen
import com.ledgerly.android.presentation.reports.ReportsScreen
import com.ledgerly.android.presentation.settings.SettingsScreen
import com.ledgerly.android.presentation.settings.SettingsViewModel

@Composable
fun NavGraph(
    navController: NavHostController,
    startDestination: String
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in setOf(
        Screen.Ledger.route,
        Screen.NotificationInbox.route,
        Screen.Settings.route
    )

    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val pendingInboxCount by settingsViewModel.pendingInboxCount.collectAsState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    val itemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    NavigationBarItem(
                        selected = currentRoute == Screen.Ledger.route,
                        onClick = { navigateToTab(navController, Screen.Ledger.route) },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.AccountBalanceWallet,
                                contentDescription = stringResource(R.string.nav_ledger)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.nav_ledger),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = itemColors
                    )

                    NavigationBarItem(
                        selected = currentRoute == Screen.NotificationInbox.route,
                        onClick = { navigateToTab(navController, Screen.NotificationInbox.route) },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (pendingInboxCount > 0) {
                                        Badge {
                                            Text(
                                                text = if (pendingInboxCount > 99) "99+" else pendingInboxCount.toString()
                                            )
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Inbox,
                                    contentDescription = stringResource(R.string.nav_inbox)
                                )
                            }
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.nav_inbox),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = itemColors
                    )

                    NavigationBarItem(
                        selected = currentRoute == Screen.Settings.route,
                        onClick = { navigateToTab(navController, Screen.Settings.route) },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = stringResource(R.string.nav_settings)
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.nav_settings),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        colors = itemColors
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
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
                            navigateToTab(navController, Screen.NotificationInbox.route)
                        },
                        onNavigateToReports = {
                            navController.navigate(Screen.Reports.route)
                        }
                    )
                }

                composable(Screen.Reports.route) {
                    ReportsScreen(
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }

                composable(Screen.NotificationInbox.route) {
                    NotificationInboxScreen(
                        onNavigateBack = {
                            navigateToTab(navController, Screen.Ledger.route)
                        }
                    )
                }

                composable(Screen.Settings.route) {
                    SettingsScreen(
                        onNavigateToLanguageSelection = {
                            navController.navigate(Screen.Onboarding.route)
                        }
                    )
                }
            }
        }
    }
}

private fun navigateToTab(navController: NavHostController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
