package com.ledgerly.android.core.parser.model

/**
 * Categorization of the explicit evidence found in the notification payload
 * regarding the settlement state of the transaction.
 */
enum class SettlementEvidence {
    /**
     * Notification contains unambiguous settlement confirmation (e.g., "credited successfully", "payment successful").
     */
    EXPLICIT_SETTLED,

    /**
     * Notification explicitly indicates incomplete or in-flight processing (e.g., "is pending", "processing").
     */
    PENDING_SETTLEMENT,

    /**
     * Notification explicitly indicates failure or cancellation (e.g., "payment failed", "declined").
     */
    FAILED_SETTLEMENT,

    /**
     * Notification lacks conclusive settlement verbs or finality confirmation.
     */
    INSUFFICIENT_EVIDENCE
}
