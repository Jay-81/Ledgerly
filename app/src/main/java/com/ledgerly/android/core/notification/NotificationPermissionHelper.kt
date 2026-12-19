package com.ledgerly.android.core.notification

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/**
 * Helper for checking Android Notification Listener permission state and opening
 * the system Notification Access settings screen without requesting unrelated permissions.
 */
object NotificationPermissionHelper {

    /**
     * Checks whether notification listener access is currently enabled for Ledgerly.
     */
    fun isNotificationAccessGranted(context: Context): Boolean {
        return try {
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Creates an [Intent] to open Android's Notification Listener Settings screen,
     * falling back to app details settings if the action is unavailable.
     */
    fun createNotificationListenerSettingsIntent(context: Context): Intent {
        val settingsIntent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val packageManager = context.packageManager
        return if (settingsIntent.resolveActivity(packageManager) != null) {
            settingsIntent
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
