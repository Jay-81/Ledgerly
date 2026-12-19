package com.ledgerly.android.core.parser.model

/**
 * Payment rail or mode extracted from the notification payload.
 */
enum class ParsedPaymentMode {
    UPI,
    BANK_TRANSFER, // NEFT / RTGS / IMPS
    DEBIT_CARD,
    CREDIT_CARD,
    NET_BANKING,
    WALLET
}
