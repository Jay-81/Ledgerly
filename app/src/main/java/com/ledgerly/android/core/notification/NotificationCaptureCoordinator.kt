package com.ledgerly.android.core.notification

import com.ledgerly.android.core.parser.NotificationNormalizationEngine
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates safe, offline ingestion of captured notifications into the Notification Inbox.
 *
 * Responsibilities:
 * 1. Enforce source application package allowlist filtering.
 * 2. Suppress repeated OS notification deliveries without suppressing distinct transactions.
 * 3. Invoke the deterministic [NotificationNormalizationEngine].
 * 4. Discard non-transactional outcomes without database persistence.
 * 5. Stage eligible results in [NotificationInboxRepository] (which applies redaction and
 *    financial duplicate detection; never writes to the authoritative ledger).
 *
 * Privacy invariant: Never logs raw notification content, OTPs, PINs, or account/card details.
 */
@Singleton
class NotificationCaptureCoordinator @Inject constructor(
    private val sourceFilter: NotificationSourceFilter,
    private val deliveryDeduplicator: NotificationDeliveryDeduplicator,
    private val normalizationEngine: NotificationNormalizationEngine,
    private val inboxRepository: NotificationInboxRepository
) {

    /**
     * Evaluates an extracted [NotificationPayload] and stages eligible results in the inbox.
     *
     * @return The inserted/matched inbox row ID if staged, or `null` if ignored, non-transactional,
     *         suppressed as a repeated delivery, or if storage was safely skipped on error.
     */
    suspend fun processNotification(
        deliveryKey: String?,
        payload: NotificationPayload
    ): Long? {
        if (!sourceFilter.isSupported(payload.sourcePackage)) {
            return null
        }

        if (payload.title.isBlank() && payload.text.isBlank()) {
            return null
        }

        if (!deliveryDeduplicator.shouldProcess(deliveryKey, payload)) {
            return null
        }

        return try {
            val parserResult = normalizationEngine.parse(payload)
            if (parserResult is ParserResult.NonTransactional ||
                parserResult is ParserResult.Unrecognized
            ) {
                // Privacy invariant: Non-transactional and unrecognized messages are never persisted
                return null
            }
            inboxRepository.recordParserResult(parserResult)
        } catch (_: Exception) {
            // Fail-safe: never crash the NotificationListenerService if DB or dependencies fail
            null
        }
    }
}
