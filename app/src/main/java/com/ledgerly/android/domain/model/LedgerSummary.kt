package com.ledgerly.android.domain.model

/**
 * Aggregated summary of merchant ledger totals in paise.
 */
data class LedgerSummary(
    val totalCreditPaise: Long = 0L,
    val totalDebitPaise: Long = 0L,
    val netBalancePaise: Long = 0L
)
