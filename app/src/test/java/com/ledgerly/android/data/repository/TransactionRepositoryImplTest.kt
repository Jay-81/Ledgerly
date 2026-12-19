package com.ledgerly.android.data.repository

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.database.dao.TransactionDao
import com.ledgerly.android.core.database.entity.TransactionEntity
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class TransactionRepositoryImplTest {

    private val transactionDao: TransactionDao = mockk(relaxed = true)
    private lateinit var repository: TransactionRepositoryImpl

    @Before
    fun setup() {
        repository = TransactionRepositoryImpl(transactionDao)
    }

    @Test
    fun getTransactions_emitsMappedDomainList() = runTest {
        val entities = listOf(
            TransactionEntity(
                id = 1L,
                amountInPaise = 50000L,
                type = "CREDIT",
                paymentMode = "CASH",
                partyName = "Murugan",
                note = "Rice bag",
                timestamp = 1000L
            )
        )

        every { transactionDao.getAllTransactions() } returns flowOf(entities)

        repository.getTransactions().test {
            val transactions = awaitItem()
            assertThat(transactions).hasSize(1)
            assertThat(transactions[0].partyName).isEqualTo("Murugan")
            assertThat(transactions[0].amountInPaise).isEqualTo(50000L)
            assertThat(transactions[0].type).isEqualTo(TransactionType.CREDIT)
            awaitComplete()
        }
    }

    @Test
    fun getLedgerSummary_combinesCreditAndDebitCorrectly() = runTest {
        every { transactionDao.getTotalCreditPaise() } returns flowOf(100000L) // 1000 INR
        every { transactionDao.getTotalDebitPaise() } returns flowOf(30000L)   // 300 INR

        repository.getLedgerSummary().test {
            val summary = awaitItem()
            assertThat(summary.totalCreditPaise).isEqualTo(100000L)
            assertThat(summary.totalDebitPaise).isEqualTo(30000L)
            assertThat(summary.netBalancePaise).isEqualTo(70000L) // 700 INR
            awaitComplete()
        }
    }

    @Test
    fun getLedgerSummary_handlesNullValuesGracefully() = runTest {
        every { transactionDao.getTotalCreditPaise() } returns flowOf(null)
        every { transactionDao.getTotalDebitPaise() } returns flowOf(null)

        repository.getLedgerSummary().test {
            val summary = awaitItem()
            assertThat(summary.totalCreditPaise).isEqualTo(0L)
            assertThat(summary.totalDebitPaise).isEqualTo(0L)
            assertThat(summary.netBalancePaise).isEqualTo(0L)
            awaitComplete()
        }
    }

    @Test
    fun insertTransaction_delegatesToDao() = runTest {
        val transaction = Transaction(
            amountInPaise = 25000L,
            type = TransactionType.CREDIT,
            paymentMode = PaymentMode.UPI,
            partyName = "Customer A"
        )

        coEvery { transactionDao.insertTransaction(any()) } returns 123L

        val generatedId = repository.insertTransaction(transaction)

        assertThat(generatedId).isEqualTo(123L)
        coVerify(exactly = 1) { transactionDao.insertTransaction(any()) }
    }
}
