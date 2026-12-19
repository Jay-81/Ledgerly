package com.ledgerly.android.core.notification

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.ledgerly.android.core.parser.model.NotificationPayload

/**
 * Defensively extracts a [NotificationPayload] from Android's [StatusBarNotification].
 * Reuses the existing [NotificationPayload] contract without introducing a competing model.
 */
class NotificationPayloadExtractor(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    /**
     * Extracts a [NotificationPayload] from a [StatusBarNotification], or returns null
     * if the notification is null, ongoing, a group summary, or lacks meaningful text.
     */
    fun extract(sbn: StatusBarNotification?): NotificationPayload? {
        if (sbn == null) return null
        val notification = sbn.notification ?: return null

        // Ignore ongoing service notifications and summary containers
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return null
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return null

        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notification.channelId
        } else {
            null
        }

        return extractFromFields(
            packageName = sbn.packageName,
            postTime = sbn.postTime,
            channelId = channelId,
            extras = notification.extras
        )
    }

    /**
     * Extracts a [NotificationPayload] from raw Android notification [Bundle] extras.
     */
    fun extractFromFields(
        packageName: String?,
        postTime: Long,
        channelId: String?,
        extras: Bundle?
    ): NotificationPayload? {
        val rawTitle = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val rawText = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val rawBigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val rawSubText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()

        return extractFromRawStrings(
            packageName = packageName,
            postTime = postTime,
            channelId = channelId,
            title = rawTitle,
            text = rawText,
            bigText = rawBigText,
            subText = rawSubText
        )
    }

    /**
     * Pure Kotlin extraction helper for normalizing raw notification strings into [NotificationPayload].
     * Prefers [bigText] over [text] when available so truncated expanded notifications are captured in full.
     */
    fun extractFromRawStrings(
        packageName: String?,
        postTime: Long,
        channelId: String?,
        title: String?,
        text: String?,
        bigText: String? = null,
        subText: String? = null
    ): NotificationPayload? {
        val normalizedPackage = packageName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalizedTitle = title?.trim().orEmpty()
        val normalizedBigText = bigText?.trim().orEmpty()
        val normalizedText = text?.trim().orEmpty()
        val primaryBody = normalizedBigText.ifEmpty { normalizedText }

        // Empty notifications carry no transactional value
        if (normalizedTitle.isEmpty() && primaryBody.isEmpty()) {
            return null
        }

        val normalizedSubText = subText?.trim()?.takeIf { it.isNotEmpty() }
        val normalizedChannel = channelId?.trim()?.takeIf { it.isNotEmpty() }
        val effectiveTimestamp = if (postTime > 0L) postTime else clock()

        return NotificationPayload(
            title = normalizedTitle,
            text = primaryBody,
            subText = normalizedSubText,
            postTimestamp = effectiveTimestamp,
            sourcePackage = normalizedPackage,
            channelId = normalizedChannel
        )
    }
}
