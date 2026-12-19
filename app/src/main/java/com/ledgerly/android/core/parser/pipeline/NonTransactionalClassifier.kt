package com.ledgerly.android.core.parser.pipeline

import com.ledgerly.android.core.parser.model.NonTransactionalCategory
import com.ledgerly.android.core.parser.model.NonTransactionalDiagnostics
import com.ledgerly.android.core.parser.model.NotificationPayload
import com.ledgerly.android.core.parser.model.ParserResult

/**
 * Evaluates inbound notifications to identify and safely triage non-ledger messages:
 * - OTP / 2FA Security alerts
 * - Available balance enquiries
 * - Promotional offers and advertisements
 * - Bill due reminders
 *
 * Invariant: Non-transactional messages NEVER produce confirmed ledger entries
 * and sensitive authentication tokens are redacted immediately.
 */
object NonTransactionalClassifier {

    private val OTP_PATTERNS = listOf(
        Regex("(?i)\\b(otp|one\\s*time\\s*password)\\b"),
        Regex("(?i)\\b(verification|security|secret)\\s*code\\b"),
        Regex("(?i)\\bdo\\s*not\\s*share\\b"),
        Regex("(?i)\\bvalid\\s*for\\s*\\d+\\s*(mins?|minutes?)\\b")
    )

    private val BALANCE_ENQUIRY_PATTERNS = listOf(
        Regex("(?i)\\bavail(able)?\\s*bal(ance)?\\b"),
        Regex("(?i)\\bbal(ance)?\\s*in\\s*a/c\\b"),
        Regex("(?i)\\bacct?\\s*bal(ance)?\\s*is\\b"),
        Regex("(?i)\\bclear\\s*balance\\b"),
        Regex("(?i)\\bbalance\\s*enquiry\\b")
    )

    private val PROMOTIONAL_PATTERNS = listOf(
        Regex("(?i)\\b(flat|upto|up\\s*to)?\\s*(?:rs\\.?|inr|₹)?\\s*\\d+\\s*cashback\\b"),
        Regex("(?i)\\b(discount|cashback|promo|voucher|coupon|free)\\b"),
        Regex("(?i)\\b(recharge|order|shop|book)\\s*now\\b"),
        Regex("(?i)\\bpre-?approved\\b"),
        Regex("(?i)\\bwin\\s*(?:rs\\.?|inr|₹)?\\s*\\d+\\b"),
        Regex("(?i)\\buse\\s*code\\b")
    )

    private val BILL_REMINDER_PATTERNS = listOf(
        Regex("(?i)\\bbill\\s*generated\\b"),
        Regex("(?i)\\bdue\\s*date\\s*is\\b"),
        Regex("(?i)\\bpayment\\s*due\\b"),
        Regex("(?i)\\bminimum\\s*(amount)?\\s*due\\b"),
        Regex("(?i)\\bstatement\\s*generated\\b")
    )

    // Transaction verbs that indicate an actual movement of money rather than a pure balance inquiry
    private val TRANSACTION_VERBS = listOf(
        Regex("(?i)\\b(is\\s+)?credited(\\s+with|\\s+by)?\\b"),
        Regex("(?i)\\b(is\\s+)?debited(\\s+for|\\s+by|\\s+with)?\\b"),
        Regex("(?i)\\b(received\\s+(?:rs\\.?|inr|₹)?\\s*\\d+|received\\s+from)\\b"),
        Regex("(?i)\\b(paid\\s+(?:rs\\.?|inr|₹)?\\s*\\d+|paid\\s+to)\\b"),
        Regex("(?i)\\btransferred\\s+(to|from)\\b"),
        Regex("(?i)\\bwithdrawn\\b")
    )

    fun classify(payload: NotificationPayload): ParserResult.NonTransactional? {
        val combinedText = TokenizerAndSanitizer.sanitize("${payload.title} ${payload.text} ${payload.subText ?: ""}")

        // 1. Check OTP / Security Alert
        if (OTP_PATTERNS.any { it.containsMatchIn(combinedText) }) {
            val sanitized = TokenizerAndSanitizer.redactSensitiveData(combinedText)
            return ParserResult.NonTransactional(
                category = NonTransactionalCategory.OTP_OR_SECURITY_ALERT,
                diagnosticInfo = NonTransactionalDiagnostics(
                    timestamp = payload.postTimestamp,
                    sourcePackage = payload.sourcePackage,
                    matchedPatternRule = "OTP_OR_SECURITY_ALERT_PATTERN",
                    sanitizedExcerpt = sanitized
                ),
                explanation = "Notification contains OTP or authentication credentials and was discarded for security."
            )
        }

        // 2. Check Promotional Offers
        if (PROMOTIONAL_PATTERNS.any { it.containsMatchIn(combinedText) }) {
            return ParserResult.NonTransactional(
                category = NonTransactionalCategory.PROMOTIONAL_OFFER,
                diagnosticInfo = NonTransactionalDiagnostics(
                    timestamp = payload.postTimestamp,
                    sourcePackage = payload.sourcePackage,
                    matchedPatternRule = "PROMOTIONAL_OFFER_PATTERN",
                    sanitizedExcerpt = combinedText.take(100)
                ),
                explanation = "Notification contains promotional marketing or cashback offer language."
            )
        }

        // 3. Check Bill Reminders
        if (BILL_REMINDER_PATTERNS.any { it.containsMatchIn(combinedText) }) {
            return ParserResult.NonTransactional(
                category = NonTransactionalCategory.BILL_REMINDER,
                diagnosticInfo = NonTransactionalDiagnostics(
                    timestamp = payload.postTimestamp,
                    sourcePackage = payload.sourcePackage,
                    matchedPatternRule = "BILL_REMINDER_PATTERN",
                    sanitizedExcerpt = combinedText.take(100)
                ),
                explanation = "Notification is a bill reminder or statement notification."
            )
        }

        // 4. Check Balance Enquiry
        // Ensure there is no transaction verb (e.g., "A/c credited... Bal is 500" is a credit alert, not a pure balance enquiry)
        val hasTransactionVerb = TRANSACTION_VERBS.any { it.containsMatchIn(combinedText) }
        if (!hasTransactionVerb && BALANCE_ENQUIRY_PATTERNS.any { it.containsMatchIn(combinedText) }) {
            return ParserResult.NonTransactional(
                category = NonTransactionalCategory.BALANCE_ENQUIRY,
                diagnosticInfo = NonTransactionalDiagnostics(
                    timestamp = payload.postTimestamp,
                    sourcePackage = payload.sourcePackage,
                    matchedPatternRule = "BALANCE_ENQUIRY_PATTERN",
                    sanitizedExcerpt = combinedText.take(100)
                ),
                explanation = "Notification is a balance enquiry or account status report without fund movement."
            )
        }

        return null
    }
}
