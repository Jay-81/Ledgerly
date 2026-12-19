package com.ledgerly.android.core.parser.model

/**
 * Immutable, platform-independent representation of an inbound notification payload.
 * Fully decoupled from Android's android.app.Notification and StatusBarNotification.
 *
 * @param title Notification title text
 * @param text Notification body / primary text
 * @param subText Optional subtext or summary text
 * @param postTimestamp Timestamp when the notification was posted (epoch ms)
 * @param sourcePackage Originating application package name (e.g., com.phonepe.app), or null
 * @param channelId Android notification channel ID, or null
 */
data class NotificationPayload(
    val title: String,
    val text: String,
    val subText: String? = null,
    val postTimestamp: Long,
    val sourcePackage: String? = null,
    val channelId: String? = null
)
