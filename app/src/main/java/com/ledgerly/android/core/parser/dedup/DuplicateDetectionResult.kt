package com.ledgerly.android.core.parser.dedup

/**
 * Outcome of a duplicate detection evaluation.
 *
 * Financial Safety Constraints:
 * - Probabilistic / suspected matches (fingerprint or cross-channel) must NEVER be automatically merged.
 * - Missing optional fields must not prevent matching, but amount-only matching is strictly barred.
 *
 * @param isDuplicate Whether candidate is determined to be a duplicate or suspected duplicate
 * @param confidence Confidence level of the match
 * @param matchedExistingReferenceId Reference ID of the matched transaction, if available
 * @param matchingStrategy Description of the matching rule that triggered
 * @param explanation Human-readable audit explanation
 * @param requiresReview True if the match requires merchant verification (all suspected duplicates)
 * @param canAutoMerge True only for HIGH_CONFIDENCE_EXACT matches where strong reference IDs align
 */
data class DuplicateDetectionResult(
    val isDuplicate: Boolean,
    val confidence: DuplicateMatchConfidence,
    val matchedExistingReferenceId: String? = null,
    val matchingStrategy: String,
    val explanation: String,
    val requiresReview: Boolean,
    val canAutoMerge: Boolean
)
