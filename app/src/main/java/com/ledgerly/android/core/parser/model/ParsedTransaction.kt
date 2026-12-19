package com.ledgerly.android.core.parser.model

/**
 * Deterministically parsed transaction representation.
 *
 * Financial Safety Invariant:
 * Missing optional fields (partyName, paymentMode, referenceId, sourceApp) MUST remain null.
 * Values must never be guessed, assumed, or defaulted to non-null placeholders.
 *
 * @param direction Flow of funds: CREDIT (money in) or DEBIT (money out)
 * @param amountInPaise Exact monetary amount represented in integer paise (₹ 15.50 = 1550L)
 * @param currency Currency code, defaults to "INR"
 * @param partyName Identified counterparty (sender for CREDIT, recipient for DEBIT), or null
 * @param paymentMode Payment rail detected (UPI, BANK_TRANSFER, etc.), or null
 * @param referenceId External transaction reference (UTR, RRN, Txn ID), or null
 * @param timestamp Epoch millisecond timestamp of the transaction
 * @param status Conclusive settlement status (SUCCESS, PENDING, FAILED, UNKNOWN)
 * @param sourceApp Originating application package name or channel descriptor, or null
 * @param rawPayload Original notification payload for auditability
 * @param ruleIdentifier Unique identifier of the grammar rule that produced this result
 * @param settlementEvidence Explicit evidence categorization used to verify settlement
 */
data class ParsedTransaction(
    val direction: TransactionDirection,
    val amountInPaise: Long,
    val currency: String = "INR",
    val partyName: String?,
    val paymentMode: ParsedPaymentMode?,
    val referenceId: String?,
    val timestamp: Long,
    val status: TransactionStatus,
    val sourceApp: String?,
    val rawPayload: NotificationPayload,
    val ruleIdentifier: String,
    val settlementEvidence: SettlementEvidence
)
