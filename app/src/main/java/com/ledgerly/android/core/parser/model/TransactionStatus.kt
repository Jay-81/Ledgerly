package com.ledgerly.android.core.parser.model

/**
 * Financial settlement status of a parsed transaction notification.
 */
enum class TransactionStatus {
    /**
     * Explicitly confirmed settled transaction.
     */
    SUCCESS,

    /**
     * Transaction initiated, awaiting banking clearance, or pending merchant approval.
     */
    PENDING,

    /**
     * Transaction declined, rejected, reversed, or failed.
     */
    FAILED,

    /**
     * Transaction context exists, but settlement outcome is unverified or inconclusive.
     */
    UNKNOWN
}
