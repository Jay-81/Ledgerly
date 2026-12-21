package com.ledgerly.android.data.repository

import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.data.mapper.toDomain
import com.ledgerly.android.data.mapper.toEntity
import com.ledgerly.android.domain.model.LedgerSummary
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.repository.TransactionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TransactionRepositoryImpl @Inject constructor(
    private val transactionDao: TransactionDao
) : TransactionRepository {

    override fun getTransactions(): Flow<List<Transaction>> {
        return transactionDao.getAllTransactions().map { entities ->
            entities.map { it.toDomain() }
        }
    }

    override fun getTransactionsInRange(
        startInclusiveMs: Long,
        endExclusiveMs: Long
    ): Flow<List<Transaction>> {
        return transactionDao.getTransactionsInRange(startInclusiveMs, endExclusiveMs)
            .map { entities -> entities.map { it.toDomain() } }
    }

    override fun getLedgerSummary(): Flow<LedgerSummary> {
        return combine(
            transactionDao.getTotalCreditPaise(),
            transactionDao.getTotalDebitPaise()
        ) { credit, debit ->
            val totalCredit = credit ?: 0L
            val totalDebit = debit ?: 0L
            LedgerSummary(
                totalCreditPaise = totalCredit,
                totalDebitPaise = totalDebit,
                netBalancePaise = totalCredit - totalDebit
            )
        }
    }

    override suspend fun insertTransaction(transaction: Transaction): Long {
        return transactionDao.insertTransaction(transaction.toEntity())
    }

    override suspend fun updateTransaction(transaction: Transaction) {
        transactionDao.updateTransaction(transaction.toEntity())
    }

    override suspend fun deleteTransaction(transaction: Transaction) {
        transactionDao.deleteTransaction(transaction.toEntity())
    }
}
