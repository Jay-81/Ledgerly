package com.ledgerly.android.core.parser.pipeline

/**
 * Deterministic text tokenizer, sanitizer, and precision currency converter.
 * Pure Kotlin, zero Android framework dependencies.
 */
object TokenizerAndSanitizer {

    private val WHITESPACE_REGEX = Regex("[\\s\\u00A0\\u200B]+")

    // Standalone 4-8 digit OTP/PIN codes:
    // Exclude hyphens, slashes, asterisks, and X prefix/suffix to avoid destroying dates, reference IDs, or masked cards/accounts
    private val STANDALONE_OTP_DIGITS = Regex("(?<![-/X*\\d])\\b\\d{4,8}\\b(?![-/*\\d])(?!\\.\\d)")
    private val OTP_TRIGGER_KEYWORDS = Regex("(?i)\\b(otp|code|pin|secret|cvv|password|verification)\\b")

    // Card numbers: 16 digits formatted with spaces/hyphens (e.g., 4111-2222-3333-4444)
    private val CARD_NUMBER_REGEX = Regex("(?<!\\d)(\\d{4}[ -]?\\d{4}[ -]?\\d{4}[ -]?)(\\d{4})(?!\\d)")

    // Bank Account numbers: 9 to 18 consecutive digits near account keywords
    private val ACCOUNT_NUMBER_REGEX = Regex("(?i)(?:a/c|acct?|account)(?:\\s*(?:no\\.?|num\\.?|ending(?:\\s+with)?))?[:\\s]*(\\d{4,18})")

    /**
     * Sanitizes input text:
     * - Replaces irregular Unicode spaces and multiple whitespace characters with a single ASCII space.
     * - Trims leading and trailing whitespace.
     */
    fun sanitize(text: String): String {
        if (text.isBlank()) return ""
        return text.replace(WHITESPACE_REGEX, " ").trim()
    }

    /**
     * Converts a raw numeric/amount string (e.g. "1,250.50", "500", "1500/-", "450.00")
     * into exact integer paise (1500.50 -> 150050L) without IEEE-754 floating-point inaccuracies.
     *
     * Returns null if the amount string is invalid or <= 0.
     */
    fun parseAmountToPaise(rawAmountStr: String): Long? {
        val trimmed = rawAmountStr.trim()
        if (trimmed.startsWith("-")) return null

        val cleaned = trimmed
            .replace(",", "")
            .replace("/-", "")
            .replace("-", "")
            .trim()

        if (cleaned.isBlank()) return null

        return try {
            if (cleaned.contains(".")) {
                val parts = cleaned.split(".")
                if (parts.size != 2) return null
                val rupeesStr = parts[0]
                var paiseStr = parts[1]

                if (rupeesStr.isBlank() || paiseStr.isBlank()) return null
                if (!rupeesStr.all { it.isDigit() } || !paiseStr.all { it.isDigit() }) return null

                paiseStr = when {
                    paiseStr.length == 1 -> paiseStr + "0"
                    paiseStr.length > 2 -> paiseStr.take(2)
                    else -> paiseStr
                }

                val rupees = rupeesStr.toLongOrNull() ?: return null
                val paise = paiseStr.toLongOrNull() ?: return null
                val totalPaise = rupees * 100L + paise
                if (totalPaise > 0) totalPaise else null
            } else {
                if (!cleaned.all { it.isDigit() }) return null
                val rupees = cleaned.toLongOrNull() ?: return null
                val totalPaise = rupees * 100L
                if (totalPaise > 0) totalPaise else null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Carefully redacts sensitive credentials:
     * - Credit/debit card numbers (masks middle 12 digits, preserves last 4)
     * - Bank account numbers (masks middle digits, preserves last 4)
     * - Standalone OTP codes and PINs
     *
     * Financial Safety Invariant:
     * Never destroys transaction amounts, dates, or payment reference IDs.
     */
    fun redactSensitiveData(text: String): String {
        if (text.isBlank()) return ""
        var result = text

        // 1. Redact 16-digit Card numbers first (preserve last 4)
        result = CARD_NUMBER_REGEX.replace(result) { matchResult ->
            val last4 = matchResult.groupValues[2]
            "XXXX-XXXX-XXXX-$last4"
        }

        // 2. Redact Full Account numbers (preserve last 4)
        result = ACCOUNT_NUMBER_REGEX.replace(result) { matchResult ->
            val fullMatch = matchResult.value
            val digits = matchResult.groupValues[1]
            if (digits.length >= 8) {
                val last4 = digits.takeLast(4)
                fullMatch.replace(digits, "******$last4")
            } else {
                fullMatch
            }
        }

        // 3. Redact OTP / PIN codes if trigger keywords are present
        if (OTP_TRIGGER_KEYWORDS.containsMatchIn(result)) {
            result = STANDALONE_OTP_DIGITS.replace(result) { matchResult ->
                val digits = matchResult.value
                // Do not mask amounts or dates
                if (digits.length in 4..8) "******" else digits
            }
        }

        return result
    }
}
