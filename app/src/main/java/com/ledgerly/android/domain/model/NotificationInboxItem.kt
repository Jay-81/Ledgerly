package com.ledgerly.android.domain.model

import com.ledgerly.android.core.parser.dedup.DuplicateMatchConfidence
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus

/**
 * Domain entity representing a privacy-minimized item in the notification review inbox.
 *
 * Invariants:
 * - Never retains raw notification text, OTPs, account numbers, or original reference IDs.
 * - Unconfirmed inbox items never affect ledger totals.
 */
data class NotificationInboxItem(
    val id: Long = 0,
    val postTimestamp: Long,
    val sourcePackage: String?,
    val direction: TransactionDirection?,
    val amountInPaise: Long?,
    val currency: String = "INR",
    val partyName: String?,
    val paymentMode: ParsedPaymentMode?,
    val dedupToken: String? = null,
    val status: TransactionStatus,
    val parseResultType: String,
    val reviewStatus: ReviewStatus = ReviewStatus.PENDING_REVIEW,
    val associatedTransactionId: Long? = null,
    val ruleIdentifier: String? = null,
    val settlementEvidence: String? = null,
    val explanation: String,
    val createdAt: Long = System.currentTimeMillis(),
    val duplicateConfidence: DuplicateMatchConfidence = DuplicateMatchConfidence.NONE,
    val duplicateStrategy: String? = null
)

enum class ReviewStatus {
    PENDING_REVIEW,
    CONFIRMED,
    DISMISSED
}
