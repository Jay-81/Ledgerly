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
 * Synthetic / Illustrative grammar rule modeled on common Indian UPI push notifications
 * (e.g., GPay-style, PhonePe-style, Paytm-style patterns).
 *
 * Caveat: This is a synthetic rule fixture for deterministic validation.
 * No claim of live production provider compatibility is made without field validation.
 */
class SyntheticUpiPushRule : GrammarRule {

    override val ruleId: String = "SYNTHETIC_UPI_PUSH_RULE"
    override val description: String = "Parses synthetic UPI app push notifications for credit and debit payments"
    override val priority: Int = 100

    private val UPI_PACKAGES = setOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "in.org.npci.upiapp"
    )

    private val AMOUNT_REGEX = Regex("(?i)(?:₹|rs\\.?|inr)\\s*([\\d,]+(?:\\.\\d{1,2})?)")
    private val REF_REGEX = Regex("(?i)(?:ref(?:\\s*no|\\s*id)?|txn(?:\\s*id)?|utr)[:\\s]+([a-zA-Z0-9]+)")

    override fun canHandle(payload: NotificationPayload): Boolean {
        val pkg = payload.sourcePackage
        if (pkg != null && UPI_PACKAGES.contains(pkg)) return true

        val text = "${payload.title} ${payload.text}"
        if (text.contains("a/c ending", ignoreCase = true) || text.contains("your a/c", ignoreCase = true)) {
            return false
        }

        return text.contains("UPI", ignoreCase = true) ||
                text.contains("received", ignoreCase = true) ||
                text.contains("paid", ignoreCase = true) ||
                text.contains("payment of", ignoreCase = true)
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

        // 2. Extract Amount
        val amountMatch = AMOUNT_REGEX.find(sanitized)
            ?: return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Could not extract a valid monetary amount from the notification."
            )

        val rawAmountStr = amountMatch.groupValues[1]
        val amountInPaise = TokenizerAndSanitizer.parseAmountToPaise(rawAmountStr)
            ?: return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.INVALID_AMOUNT_FORMAT,
                explanation = "Extracted amount could not be parsed into non-negative paise."
            )

        // 3. Determine Direction
        val isCredit = sanitized.contains("received", ignoreCase = true) ||
                payload.title.contains("received", ignoreCase = true)
        val isDebit = sanitized.contains("paid", ignoreCase = true) ||
                sanitized.contains("payment of", ignoreCase = true) ||
                payload.title.contains("sent", ignoreCase = true)

        if (!isCredit && !isDebit) {
            return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.NO_MATCHING_RULE,
                explanation = "Not a recognized UPI push direction pattern."
            )
        }

        val direction = if (isCredit) TransactionDirection.CREDIT else TransactionDirection.DEBIT

        // 4. Determine Settlement Evidence & Status
        val (evidence, status) = when {
            sanitized.contains("failed", ignoreCase = true) || sanitized.contains("declined", ignoreCase = true) ->
                Pair(SettlementEvidence.FAILED_SETTLEMENT, TransactionStatus.FAILED)
            sanitized.contains("pending", ignoreCase = true) || sanitized.contains("in process", ignoreCase = true) ->
                Pair(SettlementEvidence.PENDING_SETTLEMENT, TransactionStatus.PENDING)
            isCredit && (sanitized.contains("received", ignoreCase = true)) ->
                Pair(SettlementEvidence.EXPLICIT_SETTLED, TransactionStatus.SUCCESS)
            isDebit && (sanitized.contains("paid", ignoreCase = true) || payload.title.contains("payment sent", ignoreCase = true)) ->
                Pair(SettlementEvidence.EXPLICIT_SETTLED, TransactionStatus.SUCCESS)
            else ->
                Pair(SettlementEvidence.INSUFFICIENT_EVIDENCE, TransactionStatus.UNKNOWN)
        }

        // 5. Extract Party Name
        val partyName = extractPartyName(sanitized, isCredit)

        // 6. Extract Reference ID
        val refMatch = REF_REGEX.find(sanitized)
        val referenceId = refMatch?.groupValues?.get(1)?.trim()

        val candidate = ParsedTransaction(
            direction = direction,
            amountInPaise = amountInPaise,
            currency = "INR",
            partyName = partyName,
            paymentMode = ParsedPaymentMode.UPI,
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

    private fun extractPartyName(text: String, isCredit: Boolean): String? {
        return if (isCredit) {
            val fromRegex = Regex("(?i)received\\s+from\\s+([^.(]+?)(?:\\s+via|\\s*\\(ref|\\s*ref|\\.|$)")
            val altRegex = Regex("(?i)from\\s+([^.(]+?)(?:\\s+via|\\s*\\(ref|\\s*ref|\\.|$)")
            val match = fromRegex.find(text) ?: altRegex.find(text)
            val name = match?.groupValues?.get(1)?.trim()
            if (!name.isNullOrBlank() && !name.equals("account", ignoreCase = true)) name else null
        } else {
            val toRegex = Regex("(?i)(?:paid|payment\\s+of)\\s+.*?\\bto\\s+([^.(]+?)(?:\\s+on\\b|\\s+is\\s+pending|\\s+failed|\\.\\s*txn|\\s+txn|\\s+ref|\\.|$)")
            val match = toRegex.find(text)
            val name = match?.groupValues?.get(1)?.trim()
            if (!name.isNullOrBlank()) name else null
        }
    }
}
