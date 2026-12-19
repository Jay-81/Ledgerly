package com.ledgerly.android.core.notification

import com.ledgerly.android.core.parser.model.NotificationPayload
import java.security.MessageDigest

/**
 * Notification-delivery-level deduplicator.
 *
 * Strategy:
 * Android may re-deliver the same active notification multiple times on `onNotificationPosted`
 * (e.g., UI refresh, badge update, listener reconnection). This component maintains a bounded,
 * thread-safe cache keyed by Android's notification delivery key (`sbn.key` or package|id|tag)
 * mapped to a SHA-256 content fingerprint + delivery timestamp.
 *
 * Distinction from financial transaction deduplication:
 * - A repeated delivery with the *same* delivery key AND *identical* content fingerprint within
 *   [dedupWindowMs] is suppressed as an OS re-delivery.
 * - If the *same* notification ID/key arrives with *different* content (e.g., an app reuses
 *   notification ID 1001 for a new payment, or updates Pending -> Paid), the fingerprint differs
 *   and the payload is allowed through to the parser and financial [DuplicateDetector].
 * - Separate notification keys are never suppressed, even if amounts match.
 */
class NotificationDeliveryDeduplicator(
    private val dedupWindowMs: Long = DEFAULT_DEDUP_WINDOW_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    private data class DeliveryRecord(
        val contentFingerprint: String,
        val recordedAtMs: Long
    )

    private val lock = Any()
    private val recentDeliveries = object : LinkedHashMap<String, DeliveryRecord>(maxEntries, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DeliveryRecord>?): Boolean {
            return size > maxEntries
        }
    }

    /**
     * Returns `true` if this notification delivery should be processed, or `false` if it is
     * an identical re-delivery of the same notification within [dedupWindowMs].
     */
    fun shouldProcess(deliveryKey: String?, payload: NotificationPayload): Boolean {
        val normalizedKey = deliveryKey?.trim()?.takeIf { it.isNotEmpty() } ?: return true
        val fingerprint = computeFingerprint(payload)
        val now = clock()

        synchronized(lock) {
            val existing = recentDeliveries[normalizedKey]
            if (existing != null &&
                existing.contentFingerprint == fingerprint &&
                (now - existing.recordedAtMs) in 0L..dedupWindowMs
            ) {
                return false
            }

            recentDeliveries[normalizedKey] = DeliveryRecord(
                contentFingerprint = fingerprint,
                recordedAtMs = now
            )
            return true
        }
    }

    fun clear() {
        synchronized(lock) {
            recentDeliveries.clear()
        }
    }

    private fun computeFingerprint(payload: NotificationPayload): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val canonical = "${payload.sourcePackage.orEmpty()}|${payload.channelId.orEmpty()}|" +
            "${payload.title}|${payload.text}|${payload.subText.orEmpty()}"
        val bytes = digest.digest(canonical.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DEFAULT_DEDUP_WINDOW_MS = 5 * 60 * 1000L // 5 minutes
        const val DEFAULT_MAX_ENTRIES = 200
    }
}
