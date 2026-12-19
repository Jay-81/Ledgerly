package com.ledgerly.android.core.parser.dedup

/**
 * Degree of certainty in identifying a duplicate payment notification.
 */
enum class DuplicateMatchConfidence {
    /** No duplicate match found; transaction appears unique */
    NONE,

    /**
     * High-confidence match based on an identical non-null transaction reference ID
     * (e.g. UTR, RRN, or UPI Ref No).
     */
    HIGH_CONFIDENCE_EXACT,

    /**
     * Probabilistic match based on multi-attribute fingerprinting (amount, direction,
     * party or package signature within a sliding temporal window).
     * Constraint: Must NEVER auto-merge; must remain reviewable.
     */
    SUSPECTED_FINGERPRINT,

    /**
     * Probabilistic cross-channel match (e.g. app push alert and bank SMS arriving within 60s).
     * Constraint: Must NEVER auto-merge; must remain reviewable.
     */
    SUSPECTED_CROSS_CHANNEL
}
