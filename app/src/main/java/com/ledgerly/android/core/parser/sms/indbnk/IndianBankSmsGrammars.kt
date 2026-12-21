package com.ledgerly.android.core.parser.sms.indbnk

import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.parser.pipeline.TokenizerAndSanitizer
import com.ledgerly.android.core.parser.sms.BankSmsContext
import com.ledgerly.android.core.parser.sms.BankSmsGrammar
import com.ledgerly.android.core.parser.sms.BankSmsParseResult
import com.ledgerly.android.core.parser.sms.BankSmsPaymentChannel
import com.ledgerly.android.core.parser.sms.BankSmsTransactionCandidate
import com.ledgerly.android.core.parser.sms.ExtractionConfidence
import com.ledgerly.android.core.parser.sms.NonSettledKind
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Deterministic Indian Bank (`INDBNK`) SMS grammar set based on observed formats:
 * 1. `INDBNK_CREDIT_V1`:
 *    "Your A/c *3272 is credited with Rs.1.00 on 13-12-26 by [NAME]. RRN [REFERENCE]. Available balance is Rs.135.50 - Indian Bank"
 * 2. `INDBNK_DEBIT_V1`:
 *    "Sent Rs.1.00 from A/c *3272 on 13-12-26 to [NAME]. RRN [REFERENCE]. Avl Bal Rs.134.50. Not you? SMS BLOCK... - Indian Bank"
 * 3. `INDBNK_ATM_CREDIT_V1`:
 *    "Rs.7,000 credited to Indian Bank A/c XX6327 through ATM:S1C003942 on 14-12-26 20:10. Avl Bal: Rs.7,634.50."
 */
class IndianBankSmsGrammarSet : BankSmsGrammar {

    override val bankId: String = "INDIAN_BANK"
    override val grammarId: String = "INDBNK_GRAMMAR_SET_V1"

    override fun parse(
        normalizedBody: String,
        context: BankSmsContext
    ): BankSmsParseResult {
        val cleaned = TokenizerAndSanitizer.sanitize(normalizedBody)
        if (cleaned.isBlank()) {
            return BankSmsParseResult.Unrecognized
        }

        // 1. Non-transactional triage first (never treat OTP, promo, or balance enquiry as txn)
        if (OTP_REGEX.containsMatchIn(cleaned)) {
            return BankSmsParseResult.NonTransactional("OTP")
        }
        if (PROMO_REGEX.containsMatchIn(cleaned)) {
            return BankSmsParseResult.NonTransactional("PROMOTIONAL")
        }

        // Strip standard "Not you? SMS BLOCK..." fraud footer before checking for mixed signals
        val bodyWithoutFooter = cleaned.replace(FRAUD_FOOTER_REGEX, "").trim()

        // 2. Non-final / failed / reversal / refund guards (extracted with distinct NonSettled kind)
        if (FAILED_REGEX.containsMatchIn(bodyWithoutFooter)) {
            return BankSmsParseResult.NonSettled(
                kind = NonSettledKind.FAILED,
                direction = detectNonSettledDirection(bodyWithoutFooter),
                amountMinorUnits = extractNonBalanceAmountPaise(bodyWithoutFooter),
                reason = "FAILED_OR_CANCELLED_NOT_SETTLED"
            )
        }
        if (PENDING_REGEX.containsMatchIn(bodyWithoutFooter)) {
            return BankSmsParseResult.NonSettled(
                kind = NonSettledKind.PENDING,
                direction = detectNonSettledDirection(bodyWithoutFooter),
                amountMinorUnits = extractNonBalanceAmountPaise(bodyWithoutFooter),
                reason = "PENDING_NON_SETTLED"
            )
        }
        if (REVERSAL_OR_REFUND_REGEX.containsMatchIn(bodyWithoutFooter)) {
            return BankSmsParseResult.NonSettled(
                kind = NonSettledKind.REVERSAL_OR_REFUND,
                direction = null, // Do not treat reversal/refund as an ordinary credit/debit
                amountMinorUnits = extractNonBalanceAmountPaise(bodyWithoutFooter),
                reason = "REVERSAL_OR_REFUND"
            )
        }

        val creditMatch = CREDIT_V1_REGEX.find(bodyWithoutFooter)
        val debitMatch = DEBIT_V1_REGEX.find(bodyWithoutFooter)
        val atmCreditMatch = ATM_CREDIT_V1_REGEX.find(bodyWithoutFooter)

        val matchedCount = listOfNotNull(creditMatch, debitMatch, atmCreditMatch).size
        if (matchedCount > 1) {
            return BankSmsParseResult.Ambiguous("COMBINED_OR_MULTIPLE_PATTERNS")
        }

        if (matchedCount == 0) {
            if (BALANCE_ENQUIRY_REGEX.containsMatchIn(bodyWithoutFooter)) {
                return BankSmsParseResult.NonTransactional("BALANCE_ENQUIRY")
            }
            return BankSmsParseResult.Unrecognized
        }

        // Check for contradictory opposite-direction verbs in the same message
        if (creditMatch != null || atmCreditMatch != null) {
            if (CONTRADICTORY_DEBIT_REGEX.containsMatchIn(bodyWithoutFooter)) {
                return BankSmsParseResult.Ambiguous("CONTRADICTORY_DIRECTION_KEYWORDS")
            }
        } else if (debitMatch != null) {
            if (CONTRADICTORY_CREDIT_REGEX.containsMatchIn(bodyWithoutFooter)) {
                return BankSmsParseResult.Ambiguous("CONTRADICTORY_DIRECTION_KEYWORDS")
            }
        }

        val availableBalancePaise = AVL_BAL_REGEX.find(bodyWithoutFooter)
            ?.groupValues?.getOrNull(1)
            ?.let { TokenizerAndSanitizer.parseAmountToPaise(it) }

        return when {
            creditMatch != null -> buildCreditV1(creditMatch, bodyWithoutFooter, availableBalancePaise, context)
            debitMatch != null -> buildDebitV1(debitMatch, bodyWithoutFooter, availableBalancePaise, context)
            atmCreditMatch != null -> buildAtmCreditV1(atmCreditMatch, bodyWithoutFooter, availableBalancePaise, context)
            else -> BankSmsParseResult.Unrecognized
        }
    }

    private fun buildCreditV1(
        match: MatchResult,
        body: String,
        availableBalancePaise: Long?,
        context: BankSmsContext
    ): BankSmsParseResult {
        val accountLastFour = match.groupValues[1]
        val amountPaise = TokenizerAndSanitizer.parseAmountToPaise(match.groupValues[2])
            ?: return BankSmsParseResult.Unrecognized
        if (amountPaise <= 0L) return BankSmsParseResult.Unrecognized

        val rawDateTime = match.groupValues[3].takeIf { it.isNotBlank() }
        val (txnDate, txnTime, txnTimestamp) = parseIndianBankDateAndTime(rawDateTime)
        val counterparty = match.groupValues[4].trim().takeIf { it.isNotBlank() }
        val refId = RRN_REGEX.find(body)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        val channel = detectExplicitChannel(body)

        return BankSmsParseResult.Transaction(
            BankSmsTransactionCandidate(
                bankId = bankId,
                direction = TransactionDirection.CREDIT,
                amountMinorUnits = amountPaise,
                currencyCode = "INR",
                transactionDate = txnDate,
                transactionTime = txnTime,
                transactionTimestampMillis = txnTimestamp,
                receiptTimestampMillis = context.receiptTimestampMillis,
                paymentChannel = channel,
                counterparty = counterparty,
                accountLastFour = accountLastFour,
                referenceId = refId,
                availableBalanceMinorUnits = availableBalancePaise,
                settlementEvidence = SettlementEvidence.EXPLICIT_SETTLED,
                grammarId = "INDBNK_CREDIT_V1",
                confidence = ExtractionConfidence.HIGH
            )
        )
    }

    private fun buildDebitV1(
        match: MatchResult,
        body: String,
        availableBalancePaise: Long?,
        context: BankSmsContext
    ): BankSmsParseResult {
        val amountPaise = TokenizerAndSanitizer.parseAmountToPaise(match.groupValues[1])
            ?: return BankSmsParseResult.Unrecognized
        if (amountPaise <= 0L) return BankSmsParseResult.Unrecognized

        val accountLastFour = match.groupValues[2]
        val rawDateTime = match.groupValues[3].takeIf { it.isNotBlank() }
        val (txnDate, txnTime, txnTimestamp) = parseIndianBankDateAndTime(rawDateTime)
        val counterparty = match.groupValues[4].trim().takeIf { it.isNotBlank() }
        val refId = RRN_REGEX.find(body)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        val channel = detectExplicitChannel(body)

        return BankSmsParseResult.Transaction(
            BankSmsTransactionCandidate(
                bankId = bankId,
                direction = TransactionDirection.DEBIT,
                amountMinorUnits = amountPaise,
                currencyCode = "INR",
                transactionDate = txnDate,
                transactionTime = txnTime,
                transactionTimestampMillis = txnTimestamp,
                receiptTimestampMillis = context.receiptTimestampMillis,
                paymentChannel = channel,
                counterparty = counterparty,
                accountLastFour = accountLastFour,
                referenceId = refId,
                availableBalanceMinorUnits = availableBalancePaise,
                settlementEvidence = SettlementEvidence.EXPLICIT_SETTLED,
                grammarId = "INDBNK_DEBIT_V1",
                confidence = ExtractionConfidence.HIGH
            )
        )
    }

    private fun buildAtmCreditV1(
        match: MatchResult,
        body: String,
        availableBalancePaise: Long?,
        context: BankSmsContext
    ): BankSmsParseResult {
        val amountPaise = TokenizerAndSanitizer.parseAmountToPaise(match.groupValues[1])
            ?: return BankSmsParseResult.Unrecognized
        if (amountPaise <= 0L) return BankSmsParseResult.Unrecognized

        val accountLastFour = match.groupValues[2]
        val atmReference = match.groupValues[3].trim().takeIf { it.isNotBlank() }
        val rawDateTime = match.groupValues[4].takeIf { it.isNotBlank() }
        val (txnDate, txnTime, txnTimestamp) = parseIndianBankDateAndTime(rawDateTime)

        return BankSmsParseResult.Transaction(
            BankSmsTransactionCandidate(
                bankId = bankId,
                direction = TransactionDirection.CREDIT,
                amountMinorUnits = amountPaise,
                currencyCode = "INR",
                transactionDate = txnDate,
                transactionTime = txnTime,
                transactionTimestampMillis = txnTimestamp,
                receiptTimestampMillis = context.receiptTimestampMillis,
                // Explicitly indicated channel is ATM; do not assume cash deposit
                paymentChannel = BankSmsPaymentChannel.ATM,
                counterparty = null,
                accountLastFour = accountLastFour,
                referenceId = atmReference,
                availableBalanceMinorUnits = availableBalancePaise,
                settlementEvidence = SettlementEvidence.EXPLICIT_SETTLED,
                grammarId = "INDBNK_ATM_CREDIT_V1",
                confidence = ExtractionConfidence.HIGH
            )
        )
    }

    private fun detectNonSettledDirection(body: String): TransactionDirection? {
        val hasCredit = CONTRADICTORY_CREDIT_REGEX.containsMatchIn(body)
        val hasDebit = CONTRADICTORY_DEBIT_REGEX.containsMatchIn(body)
        return when {
            hasCredit && !hasDebit -> TransactionDirection.CREDIT
            hasDebit && !hasCredit -> TransactionDirection.DEBIT
            else -> null
        }
    }

    private fun extractNonBalanceAmountPaise(body: String): Long? {
        val withoutBalance = body.replace(AVL_BAL_REGEX, "")
        val match = GENERIC_AMOUNT_REGEX.find(withoutBalance) ?: return null
        return TokenizerAndSanitizer.parseAmountToPaise(match.groupValues[1])?.takeIf { it > 0L }
    }

    private fun detectExplicitChannel(body: String): BankSmsPaymentChannel? {
        return when {
            Regex("\\bUPI\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) -> BankSmsPaymentChannel.UPI
            Regex("\\bIMPS\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) -> BankSmsPaymentChannel.IMPS
            Regex("\\bNEFT\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) -> BankSmsPaymentChannel.NEFT
            Regex("\\bRTGS\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) -> BankSmsPaymentChannel.RTGS
            Regex("\\bATM\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) -> BankSmsPaymentChannel.ATM
            else -> null
        }
    }

    private fun parseIndianBankDateAndTime(raw: String?): Triple<String?, String?, Long?> {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return Triple(null, null, null)
        val parts = trimmed.split(Regex("\\s+"))
        val datePart = parts.getOrNull(0) ?: return Triple(null, null, null)
        val timePart = parts.getOrNull(1)

        if (timePart != null) {
            val patterns = listOf("dd-MM-yy HH:mm", "dd-MM-yyyy HH:mm")
            for (pattern in patterns) {
                try {
                    val sdf = SimpleDateFormat(pattern, Locale.ROOT).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("Asia/Kolkata")
                    }
                    val parsed = sdf.parse("$datePart $timePart")
                    if (parsed != null) return Triple(datePart, timePart, parsed.time)
                } catch (_: Exception) {
                    // Try next pattern
                }
            }
            return Triple(null, null, null)
        }

        // Date-only SMS: preserve the bank-provided date string, keep time and epoch null
        // so midnight (00:00) is never invented as a transaction time.
        val datePatterns = listOf("dd-MM-yy", "dd-MM-yyyy")
        for (pattern in datePatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ROOT).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("Asia/Kolkata")
                }
                if (sdf.parse(datePart) != null) {
                    return Triple(datePart, null, null)
                }
            } catch (_: Exception) {
                // Try next pattern
            }
        }
        return Triple(null, null, null)
    }

    companion object {
        private val CREDIT_V1_REGEX = Regex(
            "(?i)Your\\s+A/c\\s+\\*{1,2}(\\d{4})\\s+is\\s+credited\\s+with\\s+(?:INR|Rs\\.?|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)(?:\\s+on\\s+(\\d{2}-\\d{2}-\\d{2,4}(?:\\s+\\d{2}:\\d{2})?))?(?:\\s+by\\s+([^.\\r\\n]+?))?(?=\\.\\s*(?:RRN|Avl\\s*Bal|Available\\s+balance|-\\s*Indian\\s+Bank|$)|\\s*-\\s*Indian\\s+Bank|$)"
        )

        private val DEBIT_V1_REGEX = Regex(
            "(?i)(?:^|(?<=\\.\\s))Sent\\s+(?:INR|Rs\\.?|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+from\\s+A/c\\s+\\*{1,2}(\\d{4})\\s+on\\s+(\\d{2}-\\d{2}-\\d{2,4}(?:\\s+\\d{2}:\\d{2})?)\\s+to\\s+([^.\\r\\n]+?)(?=\\.\\s*(?:RRN|Avl\\s*Bal|Available\\s+balance|Not\\s+you|-\\s*Indian\\s+Bank|$)|$)"
        )

        private val ATM_CREDIT_V1_REGEX = Regex(
            "(?i)(?:INR|Rs\\.?|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)\\s+credited\\s+to\\s+Indian\\s+Bank\\s+A/c\\s+(?:XX|\\*{1,2})(\\d{4})\\s+through\\s+ATM:([A-Za-z0-9]+)\\s+on\\s+(\\d{2}-\\d{2}-\\d{2,4}(?:\\s+\\d{2}:\\d{2})?)"
        )

        private val RRN_REGEX = Regex("(?i)\\bRRN\\s+([A-Za-z0-9]+)")
        private val GENERIC_AMOUNT_REGEX = Regex("(?i)(?:INR|Rs\\.?|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)")
        private val AVL_BAL_REGEX = Regex("(?i)(?:Available\\s+balance\\s+is|Avl\\s*Bal:?)\\s*(?:INR|Rs\\.?|₹)\\s*([\\d,]+(?:\\.\\d{1,2})?)")
        private val FRAUD_FOOTER_REGEX = Regex("(?i)Not\\s+you\\?\\s*SMS\\s+BLOCK.*$")

        private val OTP_REGEX = Regex("(?i)\\b(?:otp|one\\s*time\\s*password)\\b|do\\s+not\\s+share\\s+(?:this\\s+)?(?:code|otp)")
        private val PROMO_REGEX = Regex("(?i)(?:special\\s+offer|pre-?approved\\s+loan|apply\\s+now|interest\\s+rate|cashback\\s+offer)")
        private val BALANCE_ENQUIRY_REGEX = Regex("(?i)(?:available\\s+balance|avl\\s*bal)\\b")

        private val FAILED_REGEX = Regex("(?i)\\b(?:failed|declined|unsuccessful|cancelled|canceled)\\b")
        private val PENDING_REGEX = Regex("(?i)\\b(?:pending|processing|initiated|awaiting\\s+confirmation)\\b")
        private val REVERSAL_OR_REFUND_REGEX = Regex("(?i)\\b(?:reversed|reversal|refunded|refund)\\b")

        private val CONTRADICTORY_DEBIT_REGEX = Regex("(?i)\\b(?:debited|withdrawn|spent|paid)\\b|\\bsent\\s+(?:INR|Rs\\.?|₹)")
        private val CONTRADICTORY_CREDIT_REGEX = Regex("(?i)\\b(?:credited|received|deposited)\\b")
    }
}
