package com.ledgerly.android.core.parser.model

/**
 * Indicates whether a monetary transaction represents an inflow (CREDIT)
 * or an outflow (DEBIT).
 */
enum class TransactionDirection {
    CREDIT, // Money received / Inflow
    DEBIT   // Money paid / Outflow
}
