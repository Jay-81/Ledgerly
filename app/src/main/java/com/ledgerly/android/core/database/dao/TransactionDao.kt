package com.ledgerly.android.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ledgerly.android.core.database.entity.TransactionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    fun getAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE timestamp >= :startInclusiveMs AND timestamp < :endExclusiveMs ORDER BY timestamp DESC")
    fun getTransactionsInRange(startInclusiveMs: Long, endExclusiveMs: Long): Flow<List<TransactionEntity>>

    @Query("SELECT SUM(amount_in_paise) FROM transactions WHERE type = 'CREDIT'")
    fun getTotalCreditPaise(): Flow<Long?>

    @Query("SELECT SUM(amount_in_paise) FROM transactions WHERE type = 'DEBIT'")
    fun getTotalDebitPaise(): Flow<Long?>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC")
    suspend fun getAllTransactionsSnapshot(): List<TransactionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: TransactionEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactionAbortOnConflict(transaction: TransactionEntity): Long

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Update
    suspend fun updateTransaction(transaction: TransactionEntity)

    @Delete
    suspend fun deleteTransaction(transaction: TransactionEntity)
}
