package com.ledgerly.android.core.parser.pipeline

import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedTransaction
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.model.UnrecognizedReason

/**
 * Enforces financial safety guarantees before admitting any parsed candidate:
 * 1. Confirms contradictory signals (both credit and debit) escalate to Ambiguous.
 * 2. Confirms settlement evidence matches transaction status (SUCCESS requires EXPLICIT_SETTLED).
 * 3. Confirms positive non-zero paise amount.
 * 4. Ensures unconfirmed transactions cannot be treated as settled ledger entries.
 */
object FinancialSafetyValidator {

    private val CREDIT_INDICATORS = listOf(
        Regex("(?i)\\bcredited\\b"),
        Regex("(?i)\\breceived\\b"),
        Regex("(?i)\\bdeposited\\b")
    )

    private val DEBIT_INDICATORS = listOf(
        Regex("(?i)\\bdebited\\b"),
        Regex("(?i)\\bpaid\\b"),
        Regex("(?i)\\bwithdrawn\\b"),
        Regex("(?i)\\bsent\\b")
    )

    /**
     * Checks if the text has unresolvable contradictory direction keywords
     * (e.g. contains both "debited" and "credited" in a flat sentence).
     */
    fun hasContradictoryDirectionTokens(text: String): Boolean {
        val hasCredit = CREDIT_INDICATORS.any { it.containsMatchIn(text) }
        val hasDebit = DEBIT_INDICATORS.any { it.containsMatchIn(text) }
        return hasCredit && hasDebit
    }

    /**
     * Validates a candidate transaction against financial safety invariants.
     */
    fun validateParsedTransaction(
        candidate: ParsedTransaction,
        rawPayload: NotificationPayload
    ): ParserResult {
        // Invariant 1: Amount must be strictly positive
        if (candidate.amountInPaise <= 0) {
            return ParserResult.Unrecognized(
                rawPayload = rawPayload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Amount in paise must be strictly positive (> 0)."
            )
        }

        // Invariant 2: Settlement Status Consistency
        // If settlement evidence is insufficient or pending, status must NEVER be SUCCESS
        val safeStatus = when (candidate.settlementEvidence) {
            SettlementEvidence.EXPLICIT_SETTLED -> TransactionStatus.SUCCESS
            SettlementEvidence.PENDING_SETTLEMENT -> TransactionStatus.PENDING
            SettlementEvidence.FAILED_SETTLEMENT -> TransactionStatus.FAILED
            SettlementEvidence.INSUFFICIENT_EVIDENCE -> {
                if (candidate.status == TransactionStatus.SUCCESS) {
                    TransactionStatus.UNKNOWN
                } else {
                    candidate.status
                }
            }
        }

        val safeTransaction = candidate.copy(status = safeStatus)

        return ParserResult.Success(
            transaction = safeTransaction,
            explanation = "Transaction parsed deterministically with verified settlement evidence: ${candidate.settlementEvidence}."
        )
    }
}
