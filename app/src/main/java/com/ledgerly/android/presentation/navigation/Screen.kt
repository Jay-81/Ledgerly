package com.ledgerly.android.presentation.navigation

sealed class Screen(val route: String) {
    data object Onboarding : Screen("onboarding")
    data object NotificationPermission : Screen("notification_permission")
    data object Ledger : Screen("ledger")
    data object NotificationInbox : Screen("notification_inbox")
    data object Settings : Screen("settings")
    data object Reports : Screen("reports")
}
