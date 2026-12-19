package com.ledgerly.android.debug

import com.ledgerly.android.core.notification.DefaultNotificationSourceFilter
import com.ledgerly.android.core.notification.NotificationSourceFilter
import com.ledgerly.android.core.notification.SourceCategory
import com.ledgerly.android.core.notification.SupportedNotificationSource

/**
 * Debug-only [NotificationSourceFilter] wrapper.
 * Keeps [DefaultNotificationSourceFilter.DEFAULT_SOURCES] untouched while allowing
 * notifications posted by Ledgerly's own debug test generator (`com.ledgerly.android`).
 */
class DebugNotificationSourceFilter(
    private val delegate: NotificationSourceFilter = DefaultNotificationSourceFilter()
) : NotificationSourceFilter {

    override fun isSupported(packageName: String?): Boolean {
        if (delegate.isSupported(packageName)) return true
        return packageName?.trim().equals(DEBUG_PACKAGE, ignoreCase = true)
    }

    override fun getSupportedSources(): List<SupportedNotificationSource> {
        return delegate.getSupportedSources() + SupportedNotificationSource(
            packageName = DEBUG_PACKAGE,
            providerLabel = "Ledgerly [TEST]",
            category = SourceCategory.UPI_APP
        )
    }

    companion object {
        const val DEBUG_PACKAGE = "com.ledgerly.android"
    }
}
