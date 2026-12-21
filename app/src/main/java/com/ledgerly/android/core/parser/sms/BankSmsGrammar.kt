package com.ledgerly.android.core.parser.sms

import com.ledgerly.android.core.parser.model.ParsedPaymentMode
import com.ledgerly.android.core.parser.model.SettlementEvidence
import com.ledgerly.android.core.parser.model.TransactionDirection
import com.ledgerly.android.core.sms.header.SmsHeaderCategory

enum class ExtractionConfidence {
    HIGH,
    MEDIUM
}

enum class BankSmsPaymentChannel {
    UPI,
    IMPS,
    NEFT,
    RTGS,
    ATM,
    POS,
    CARD,
    NACH,
    CHEQUE;

    fun toParsedPaymentMode(): ParsedPaymentMode = when (this) {
        UPI -> ParsedPaymentMode.UPI
        IMPS, NEFT, RTGS, ATM, NACH, CHEQUE -> ParsedPaymentMode.BANK_TRANSFER
        POS, CARD -> ParsedPaymentMode.DEBIT_CARD
    }
}

data class BankSmsContext(
    val bankId: String,
    val sourceId: String,
    val displayLabel: String,
    val headerCategory: SmsHeaderCategory?,
    val receiptTimestampMillis: Long
)

/**
 * Structured transaction candidate extracted by a bank-specific SMS grammar.
 *
 * Financial & privacy invariants:
 * - [transactionDate] preserves the bank-provided date string when present, or null.
 * - [transactionTime] preserves the bank-provided time string ONLY when explicitly present, or null.
 * - [transactionTimestampMillis] is populated ONLY when both explicit date and explicit time are
 *   present in the SMS body (never invented midnight); [receiptTimestampMillis] is retained separately.
 * - [referenceId] is transient only for keyed HMAC deduplication and must never be persisted or logged.
 * - [availableBalanceMinorUnits] is informational only and must never enter ledger amounts.
 */
data class BankSmsTransactionCandidate(
    val bankId: String,
    val direction: TransactionDirection,
    val amountMinorUnits: Long,
    val currencyCode: String = "INR",
    val transactionDate: String? = null,
    val transactionTime: String? = null,
    val transactionTimestampMillis: Long?,
    val receiptTimestampMillis: Long,
    val paymentChannel: BankSmsPaymentChannel?,
    val counterparty: String?,
    val accountLastFour: String?,
    val referenceId: String?,
    val availableBalanceMinorUnits: Long?,
    val settlementEvidence: SettlementEvidence,
    val grammarId: String,
    val confidence: ExtractionConfidence
)

enum class NonSettledKind {
    FAILED,
    PENDING,
    REVERSAL_OR_REFUND
}

sealed interface BankSmsParseResult {
    data class Transaction(
        val candidate: BankSmsTransactionCandidate
    ) : BankSmsParseResult

    data class NonSettled(
        val kind: NonSettledKind,
        val direction: TransactionDirection?,
        val amountMinorUnits: Long?,
        val reason: String
    ) : BankSmsParseResult

    data class NonTransactional(
        val reason: String
    ) : BankSmsParseResult

    data class Ambiguous(
        val reason: String
    ) : BankSmsParseResult

    data object Unrecognized : BankSmsParseResult
}

interface BankSmsGrammar {
    val bankId: String
    val grammarId: String

    fun parse(
        normalizedBody: String,
        context: BankSmsContext
    ): BankSmsParseResult
}
