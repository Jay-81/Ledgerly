package com.ledgerly.android.domain.model

/**
 * Domain entity representing a financial ledger entry.
 *
 * @param id Unique identifier
 * @param amountInPaise Monetary amount stored in paise to prevent floating-point inaccuracies
 * @param type CREDIT (Cash In) or DEBIT (Cash Out)
 * @param paymentMode CASH, UPI, or BANK
 * @param partyName Customer or supplier name
 * @param note Optional item or purpose description
 * @param timestamp Epoch millisecond timestamp of transaction
 */
data class Transaction(
    val id: Long = 0,
    val amountInPaise: Long,
    val type: TransactionType,
    val paymentMode: PaymentMode = PaymentMode.CASH,
    val partyName: String = "",
    val note: String = "",
    val timestamp: Long = System.currentTimeMillis()
)
