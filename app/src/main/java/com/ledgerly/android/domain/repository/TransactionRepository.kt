package com.ledgerly.android.domain.repository

import com.ledgerly.android.domain.model.LedgerSummary
import com.ledgerly.android.domain.model.Transaction
import kotlinx.coroutines.flow.Flow

interface TransactionRepository {
    fun getTransactions(): Flow<List<Transaction>>
    fun getTransactionsInRange(startInclusiveMs: Long, endExclusiveMs: Long): Flow<List<Transaction>>
    fun getLedgerSummary(): Flow<LedgerSummary>
    suspend fun insertTransaction(transaction: Transaction): Long
    suspend fun updateTransaction(transaction: Transaction)
    suspend fun deleteTransaction(transaction: Transaction)
}
