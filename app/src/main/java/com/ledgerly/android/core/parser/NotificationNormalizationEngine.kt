package com.ledgerly.android.core.parser

import com.ledgerly.android.core.parser.model.AmbiguityReason
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParserResult
import com.ledgerly.android.core.parser.model.UnrecognizedReason
import com.ledgerly.android.core.parser.pipeline.FinancialSafetyValidator
import com.ledgerly.android.core.parser.pipeline.NonTransactionalClassifier
import com.ledgerly.android.core.parser.pipeline.TokenizerAndSanitizer
import com.ledgerly.android.core.parser.rules.GrammarRule
import com.ledgerly.android.core.parser.rules.SyntheticBankSmsCreditRule
import com.ledgerly.android.core.parser.rules.SyntheticBankSmsDebitRule
import com.ledgerly.android.core.parser.rules.SyntheticUpiPushRule

/**
 * Public entry-point interface for the Notification Normalization Engine.
 * 100% pure Kotlin, zero Android UI or Notification framework dependencies.
 */
interface NotificationNormalizationEngine {
    fun parse(payload: NotificationPayload): ParserResult
}

/**
 * Standard implementation of [NotificationNormalizationEngine].
 *
 * Coordinates execution through deterministic pipeline stages:
 * 1. Sanitization & input validation.
 * 2. Non-transactional triage filter (OTPs, balance enquiries, promos, bill alerts).
 * 3. Ambiguity detector (contradictory credit/debit indicators).
 * 4. Priority-ordered grammar rules.
 * 5. Financial safety validation.
 */
class DefaultNotificationNormalizationEngine(
    private val rules: List<GrammarRule> = listOf(
        SyntheticBankSmsCreditRule(), // Priority: Bank SMS credit specifically anchors on credited
        SyntheticUpiPushRule(),
        SyntheticBankSmsDebitRule()
    ).sortedByDescending { it.priority }
) : NotificationNormalizationEngine {

    override fun parse(payload: NotificationPayload): ParserResult {
        // Stage 1: Basic validation and sanitization
        val sanitizedText = TokenizerAndSanitizer.sanitize("${payload.title} ${payload.text}")
        if (sanitizedText.isBlank() || sanitizedText.length < 5) {
            return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.EMPTY_OR_MALFORMED_TEXT,
                explanation = "Notification payload text is empty or too short to contain transaction data."
            )
        }

        // Malformed incomplete patterns (e.g. "Paid to ...", "Payment Paid to ...", "Received ...")
        if (sanitizedText.contains("paid to ...", ignoreCase = true) ||
            sanitizedText.equals("Payment", ignoreCase = true) ||
            sanitizedText.matches(Regex("(?i)^(payment\\s+)?(paid\\s+to|received)\\s*\\.{0,3}$"))) {
            return ParserResult.Unrecognized(
                rawPayload = payload,
                failureReason = UnrecognizedReason.EMPTY_OR_MALFORMED_TEXT,
                explanation = "Notification contains incomplete or truncated payment phrase with no amount."
            )
        }

        // Stage 2: Non-Transactional Triage Filter
        val nonTransactionalResult = NonTransactionalClassifier.classify(payload)
        if (nonTransactionalResult != null) {
            return nonTransactionalResult
        }

        // Stage 3: Contradictory Direction Guard
        if (FinancialSafetyValidator.hasContradictoryDirectionTokens(sanitizedText)) {
            return ParserResult.Ambiguous(
                reason = AmbiguityReason.CONTRADICTORY_DIRECTION_KEYWORDS,
                rawPayload = payload,
                explanation = "Notification contains conflicting debit and credit indicators without clear sentence priority."
            )
        }

        // Stage 4: Priority Grammar Rule Evaluation
        for (rule in rules) {
            if (rule.canHandle(payload)) {
                val result = rule.evaluate(payload)
                if (result !is ParserResult.Unrecognized || result.failureReason != UnrecognizedReason.NO_MATCHING_RULE) {
                    return result
                }
            }
        }

        // Stage 5: Unrecognized Fallback
        return ParserResult.Unrecognized(
            rawPayload = payload,
            failureReason = UnrecognizedReason.NO_MATCHING_RULE,
            explanation = "No registered grammar rule could parse this notification format."
        )
    }
}
