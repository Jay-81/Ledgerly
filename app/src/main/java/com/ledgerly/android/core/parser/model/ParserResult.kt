package com.ledgerly.android.core.parser.model

/**
 * Exhaustive sealed hierarchy of normalization engine outcomes.
 */
sealed interface ParserResult {

    /**
     * Successfully parsed via deterministic grammar rule.
     * Note: Transaction status may be SUCCESS, PENDING, FAILED, or UNKNOWN based on settlement evidence.
     */
    data class Success(
        val transaction: ParsedTransaction,
        val explanation: String
    ) : ParserResult

    /**
     * Notification contains contradictory or indeterminate transaction signals.
     * Financial Safety Invariant: Ambiguous results must NEVER enter the confirmed ledger automatically.
     */
    data class Ambiguous(
        val reason: AmbiguityReason,
        val rawPayload: NotificationPayload,
        val extractedCandidates: List<CandidateTransaction> = emptyList(),
        val explanation: String
    ) : ParserResult

    /**
     * Notification is classified as a non-ledger event (OTP, balance enquiry, promotion, bill reminder).
     * Discarded safely with zero ledger side effects.
     */
    data class NonTransactional(
        val category: NonTransactionalCategory,
        val diagnosticInfo: NonTransactionalDiagnostics,
        val explanation: String
    ) : ParserResult

    /**
     * Notification format is unrecognized or malformed.
     * Preserved with failure diagnostics; never converted into a transaction.
     */
    data class Unrecognized(
        val rawPayload: NotificationPayload,
        val failureReason: UnrecognizedReason,
        val explanation: String
    ) : ParserResult
}

/**
 * Root cause for ambiguous classification.
 */
enum class AmbiguityReason {
    /** Both credit and debit keywords present in conflicting contexts */
    CONTRADICTORY_DIRECTION_KEYWORDS,

    /** Multiple distinct monetary amounts found with no definitive primary sum */
    MULTIPLE_DISCORDANT_AMOUNTS,

    /** Monetary amount present but no explicit credit or debit direction indicator */
    MISSING_DIRECTION_INDICATOR,

    /** Grammar order is suspicious (e.g. payment request vs completed transfer) */
    SUSPICIOUS_WORD_ORDER,

    /** Explicit failed or cancelled transaction notice (non-settled) */
    FAILED_TRANSACTION,

    /** Explicit pending or in-flight transaction notice (non-settled) */
    PENDING_TRANSACTION,

    /** Explicit reversal or refund notice (must not be treated as a new sale or expense) */
    REVERSAL_OR_REFUND
}

/**
 * Categories of non-transactional notifications.
 */
enum class NonTransactionalCategory {
    OTP_OR_SECURITY_ALERT,
    BALANCE_ENQUIRY,
    PROMOTIONAL_OFFER,
    BILL_REMINDER,
    SYSTEM_NOTIFICATION
}

/**
 * Diagnostic failure reasons for unrecognized payloads.
 */
enum class UnrecognizedReason {
    NO_MATCHING_RULE,
    INVALID_AMOUNT_FORMAT,
    EMPTY_OR_MALFORMED_TEXT
}

/**
 * Partial candidate data extracted during an ambiguous outcome.
 */
data class CandidateTransaction(
    val possibleDirection: TransactionDirection?,
    val possibleAmountInPaise: Long?,
    val candidateReference: String?
)

/**
 * Diagnostic summary for non-transactional notifications.
 * Sensitive data (e.g., OTP codes, card CVVs, full account digits) MUST be redacted.
 */
data class NonTransactionalDiagnostics(
    val timestamp: Long,
    val sourcePackage: String?,
    val matchedPatternRule: String,
    val sanitizedExcerpt: String
)
