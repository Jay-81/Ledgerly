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
 * Synthetic / Illustrative rule for parsing bank credit SMS notifications
 * (e.g. HDFC-style, ICICI-style alerts).
 *
 * Caveat: Synthetic fixture for deterministic testing; not verified against live bank feeds.
 */
class SyntheticBankSmsCreditRule : GrammarRule {

    override val ruleId: String = "SYNTHETIC_BANK_SMS_CREDIT_RULE"
    override val description: String = "Parses synthetic bank credit SMS notifications with account and settlement anchors"
    override val priority: Int = 110 // Evaluated before generic push rule for bank-style credit alerts

    private val CREDIT_AMOUNT_REGEX = Regex("(?i)credited\\s+(?:with|by|for)?\\s*(?:inr|rs\\.?|₹)?\\s*([\\d,]+(?:\\.\\d{1,2})?)")
    private val UPI_CR_DESCRIPTOR_REGEX = Regex("(?i)UPI/CR/([a-zA-Z0-9]+)/([^/\\s.]+)")
    private val GENERIC_REF_REGEX = Regex("(?i)(?:ref(?:\\s*no)?|utr)[:\\s]+([a-zA-Z0-9]+)")

    override fun canHandle(payload: NotificationPayload): Boolean {
        val combined = "${payload.title} ${payload.text}"
        return combined.contains("credited", ignoreCase = true) ||
                (combined.contains("a/c", ignoreCase = true) && combined.contains("received", ignoreCase = true))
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

        // 2. Extract transaction amount anchored to credit verb
        val amountMatch = CREDIT_AMOUNT_REGEX.find(sanitized)
            ?: return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Could not find credited amount anchored to credit keyword."
            )

        val rawAmountStr = amountMatch.groupValues[1]
        val amountInPaise = TokenizerAndSanitizer.parseAmountToPaise(rawAmountStr)
            ?: return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Credit amount could not be parsed into non-negative paise."
            )

        // 3. Extract Reference ID & Party Name from UPI descriptor if available
        var referenceId: String? = null
        var partyName: String? = null
        var paymentMode = ParsedPaymentMode.BANK_TRANSFER

        val upiDescriptorMatch = UPI_CR_DESCRIPTOR_REGEX.find(sanitized)
        if (upiDescriptorMatch != null) {
            referenceId = upiDescriptorMatch.groupValues[1].trim()
            partyName = upiDescriptorMatch.groupValues[2].trim()
            paymentMode = ParsedPaymentMode.UPI
        } else {
            val refMatch = GENERIC_REF_REGEX.find(sanitized)
            if (refMatch != null) {
                referenceId = refMatch.groupValues[1].trim()
            }
            if (sanitized.contains("UPI", ignoreCase = true)) {
                paymentMode = ParsedPaymentMode.UPI
            }
        }

        // 4. Direction & Settlement Evidence
        val direction = TransactionDirection.CREDIT
        val (evidence, status) = when {
            sanitized.contains("pending", ignoreCase = true) ->
                Pair(SettlementEvidence.PENDING_SETTLEMENT, TransactionStatus.PENDING)
            sanitized.contains("failed", ignoreCase = true) ->
                Pair(SettlementEvidence.FAILED_SETTLEMENT, TransactionStatus.FAILED)
            sanitized.contains("credited", ignoreCase = true) ->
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
