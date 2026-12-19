package com.ledgerly.android.core.parser.rules

import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.ParsedTransaction
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.model.TransactionStatus
import com.ledgerly.android.core.parser.model.UnrecognizedReason
import com.ledgerly.android.core.parser.pipeline.FinancialSafetyValidator
import com.ledgerly.android.core.parser.pipeline.TokenizerAndSanitizer

/**
 * Synthetic / Illustrative rule for parsing bank debit notifications and SMS alerts
 * (e.g. SBI-style alerts).
 *
 * Caveat: Synthetic fixture for deterministic testing; not verified against live bank feeds.
 */
class SyntheticBankSmsDebitRule : GrammarRule {

    override val ruleId: String = "SYNTHETIC_BANK_SMS_DEBIT_RULE"
    override val description: String = "Parses synthetic bank debit alerts with withdrawal, debit, or paid indicators"
    override val priority: Int = 80

    private val DEBIT_AMOUNT_REGEX = Regex("(?i)(?:debited\\s+(?:by|for|with)?|paid)\\s*(?:inr|rs\\.?|₹)?\\s*([\\d,]+(?:\\.\\d{1,2})?)")
    private val GENERIC_REF_REGEX = Regex("(?i)(?:ref(?:\\s*no)?|utr|txn(?:\\s*id)?)[:\\s]+([a-zA-Z0-9]+)")
    private val TRANSFER_TO_PARTY_REGEX = Regex("(?i)(?:transfer\\s+to|paid\\s+.*?\\bto)\\s+([^.(]+?)(?:\\s+on|\\s*\\.\\s*ref|\\s*ref|\\s*bal|\\.|$)")

    override fun canHandle(payload: NotificationPayload): Boolean {
        val combined = "${payload.title} ${payload.text}"
        return combined.contains("debited", ignoreCase = true) ||
                combined.contains("paid", ignoreCase = true) ||
                combined.contains("withdrawn", ignoreCase = true)
    }

    override fun evaluate(payload: NotificationPayload): ParserResult {
        val sanitized = TokenizerAndSanitizer.sanitize("${payload.title} ${payload.text}")

        // 1. Safety check for contradictory directions
        if (FinancialSafetyValidator.hasContradictoryDirectionTokens(sanitized)) {
            return ParserResult.Ambiguous(
                reason = AmbiguityReason.CONTRADICTORY_DIRECTION_KEYWORDS,
                rawPayload = payload,
                explanation = "Notification contains contradictory credit and debit indicators."
            )
        }

        // 2. Extract debit amount anchored to debit verb
        val amountMatch = DEBIT_AMOUNT_REGEX.find(sanitized)
            ?: return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Could not find debited amount anchored to debit keyword."
            )

        val rawAmountStr = amountMatch.groupValues[1]
        val amountInPaise = TokenizerAndSanitizer.parseAmountToPaise(rawAmountStr)
            ?: return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Debit amount could not be parsed into non-negative paise."
            )

        // 3. Extract Party Name
        val partyMatch = TRANSFER_TO_PARTY_REGEX.find(sanitized)
        val rawParty = partyMatch?.groupValues?.get(1)?.trim()
        val partyName = if (!rawParty.isNullOrBlank() && !rawParty.equals("account", ignoreCase = true)) rawParty else null

        // 4. Extract Reference ID
        val refMatch = GENERIC_REF_REGEX.find(sanitized)
        val referenceId = refMatch?.groupValues?.get(1)?.trim()

        // 5. Payment Mode
        val paymentMode = if (sanitized.contains("UPI", ignoreCase = true)) {
            ParsedPaymentMode.UPI
        } else {
            ParsedPaymentMode.BANK_TRANSFER
        }

        // 6. Direction & Settlement Evidence
        val direction = TransactionDirection.DEBIT
        val (evidence, status) = when {
            sanitized.contains("pending", ignoreCase = true) ->
                Pair(SettlementEvidence.PENDING_SETTLEMENT, TransactionStatus.PENDING)
            sanitized.contains("failed", ignoreCase = true) ->
                Pair(SettlementEvidence.FAILED_SETTLEMENT, TransactionStatus.FAILED)
            sanitized.contains("debited", ignoreCase = true) || sanitized.contains("paid", ignoreCase = true) ->
                Pair(SettlementEvidence.EXPLICIT_SETTLED, TransactionStatus.SUCCESS)
            else ->
                Pair(SettlementEvidence.INSUFFICIENT_EVIDENCE, TransactionStatus.UNKNOWN)
        }

        val candidate = ParsedTransaction(
            direction = direction,
            amountInPaise = amountInPaise,
            currency = "INR",
            partyName = partyName,
            paymentMode = paymentMode,
            referenceId = referenceId,
            timestamp = payload.postTimestamp,
            status = status,
            sourceApp = payload.sourcePackage,
            rawPayload = payload,
            ruleIdentifier = ruleId,
            settlementEvidence = evidence
        )

        return FinancialSafetyValidator.validateParsedTransaction(candidate, payload)
    }
}
