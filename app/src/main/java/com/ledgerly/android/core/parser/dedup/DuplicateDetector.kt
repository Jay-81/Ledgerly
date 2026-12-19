package com.ledgerly.android.core.parser.dedup

import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParsedTransaction
import kotlin.math.abs

/**
 * Deterministic multi-strategy duplicate detector.
 *
 * Rules:
 * 1. Strong reference ID match (UTR / RRN) -> HIGH_CONFIDENCE_EXACT.
 * 2. Cross-channel convergence (App push + Bank SMS within 60s) -> SUSPECTED_CROSS_CHANNEL (requires review).
 * 3. Multi-attribute fingerprint within sliding window (<= 180s) -> SUSPECTED_FINGERPRINT (requires review).
 * 4. STRICT INVARIANT: Amount-only matching is prohibited. Two transactions with same amount
 *    to different parties, or same amount at different times without matching signatures,
 *    are NEVER flagged as duplicates.
 * 5. STRICT INVARIANT: Probabilistic matches are never automatically merged.
 */
object DuplicateDetector {

    private const val FINGERPRINT_WINDOW_MS = 180_000L // 3 minutes
    private const val CROSS_CHANNEL_WINDOW_MS = 60_000L  // 60 seconds

    fun evaluate(
        candidate: ParsedTransaction,
        history: List<ParsedTransaction>
    ): DuplicateDetectionResult {
        if (history.isEmpty()) {
            return noDuplicateResult()
        }

        // Strategy 1: Strong Reference ID Match
        if (!candidate.referenceId.isNullOrBlank()) {
            val candidateRef = candidate.referenceId.trim()
            val match = history.firstOrNull { existing ->
                !existing.referenceId.isNullOrBlank() &&
                        existing.referenceId.trim().equals(candidateRef, ignoreCase = true) &&
                        existing.currency.equals(candidate.currency, ignoreCase = true)
            }

            if (match != null) {
                return DuplicateDetectionResult(
                    isDuplicate = true,
                    confidence = DuplicateMatchConfidence.HIGH_CONFIDENCE_EXACT,
                    matchedExistingReferenceId = match.referenceId,
                    matchingStrategy = "STRATEGY_1_EXACT_REFERENCE_ID",
                    explanation = "High-confidence duplicate: Identical transaction reference ID '${candidate.referenceId}' found in history.",
                    requiresReview = false,
                    canAutoMerge = true
                )
            }
        }

        // Strategy 2: Cross-Channel Convergence (App Push vs Bank SMS within 60s)
        // Evaluated when candidate and existing have different payment modes / delivery channels
        for (existing in history) {
            val timeDiff = abs(candidate.timestamp - existing.timestamp)
            if (timeDiff > CROSS_CHANNEL_WINDOW_MS) continue
            if (candidate.amountInPaise != existing.amountInPaise) continue
            if (candidate.direction != existing.direction) continue

            val isCrossChannel = (candidate.paymentMode == ParsedPaymentMode.UPI && existing.paymentMode == ParsedPaymentMode.BANK_TRANSFER) ||
                    (candidate.paymentMode == ParsedPaymentMode.BANK_TRANSFER && existing.paymentMode == ParsedPaymentMode.UPI)

            if (isCrossChannel) {
                val partyMatch = if (!candidate.partyName.isNullOrBlank() && !existing.partyName.isNullOrBlank()) {
                    candidate.partyName.trim().contains(existing.partyName.trim(), ignoreCase = true) ||
                            existing.partyName.trim().contains(candidate.partyName.trim(), ignoreCase = true)
                } else {
                    true
                }

                if (partyMatch) {
                    return DuplicateDetectionResult(
                        isDuplicate = true,
                        confidence = DuplicateMatchConfidence.SUSPECTED_CROSS_CHANNEL,
                        matchedExistingReferenceId = existing.referenceId,
                        matchingStrategy = "STRATEGY_3_CROSS_CHANNEL_CONVERGENCE",
                        explanation = "Suspected cross-channel duplicate: App push and Bank SMS detected for same amount (₹${candidate.amountInPaise / 100}) within 60 seconds.",
                        requiresReview = true,
                        canAutoMerge = false
                    )
                }
            }
        }

        // Strategy 3: Multi-Attribute Fingerprint (Same channel / App within 180s)
        for (existing in history) {
            val timeDiff = abs(candidate.timestamp - existing.timestamp)
            if (timeDiff > FINGERPRINT_WINDOW_MS) continue
            if (candidate.amountInPaise != existing.amountInPaise) continue
            if (candidate.direction != existing.direction) continue

            // If both parties present
            if (!candidate.partyName.isNullOrBlank() && !existing.partyName.isNullOrBlank()) {
                val party1 = candidate.partyName.trim()
                val party2 = existing.partyName.trim()
                if (party1.equals(party2, ignoreCase = true)) {
                    return DuplicateDetectionResult(
                        isDuplicate = true,
                        confidence = DuplicateMatchConfidence.SUSPECTED_FINGERPRINT,
                        matchedExistingReferenceId = existing.referenceId,
                        matchingStrategy = "STRATEGY_2_FINGERPRINT_PARTY_MATCH",
                        explanation = "Suspected duplicate: Identical amount (₹${candidate.amountInPaise / 100}), direction (${candidate.direction}), and party ('$party1') within 3 minutes.",
                        requiresReview = true,
                        canAutoMerge = false
                    )
                } else {
                    // Different parties with same amount -> NEVER duplicate!
                    continue
                }
            }

            // If one or both party names missing, check source package and title
            val sameSource = !candidate.sourceApp.isNullOrBlank() &&
                    !existing.sourceApp.isNullOrBlank() &&
                    candidate.sourceApp.equals(existing.sourceApp, ignoreCase = true)

            val sameTitle = candidate.rawPayload.title.equals(existing.rawPayload.title, ignoreCase = true)

            if (sameSource && sameTitle) {
                return DuplicateDetectionResult(
                    isDuplicate = true,
                    confidence = DuplicateMatchConfidence.SUSPECTED_FINGERPRINT,
                    matchedExistingReferenceId = existing.referenceId,
                    matchingStrategy = "STRATEGY_2_FINGERPRINT_SOURCE_AND_TITLE",
                    explanation = "Suspected duplicate: Identical amount, direction, source app ('${candidate.sourceApp}'), and title within 3 minutes.",
                    requiresReview = true,
                    canAutoMerge = false
                )
            }
        }

        return noDuplicateResult()
    }

    private fun noDuplicateResult() = DuplicateDetectionResult(
        isDuplicate = false,
        confidence = DuplicateMatchConfidence.NONE,
        matchedExistingReferenceId = null,
        matchingStrategy = "NO_MATCH",
        explanation = "No duplicate pattern detected; transaction appears unique.",
        requiresReview = false,
        canAutoMerge = false
    )
}
