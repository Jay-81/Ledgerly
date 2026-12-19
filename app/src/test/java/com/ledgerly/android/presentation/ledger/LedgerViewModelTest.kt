package com.ledgerly.android.presentation.ledger

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.domain.model.LedgerSummary
import com.ledgerly.android.domain.model.NotificationInboxItem
import com.ledgerly.android.domain.repository.NotificationInboxRepository
import com.ledgerly.android.domain.repository.TransactionRepository
import com.ledgerly.android.core.parser.model.TransactionStatus
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val transactionRepository: TransactionRepository = mockk(relaxed = true)
    private val inboxRepository: NotificationInboxRepository = mockk(relaxed = true)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { transactionRepository.getTransactions() } returns flowOf(emptyList())
        every { transactionRepository.getLedgerSummary() } returns flowOf(LedgerSummary())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun pendingInboxCount_emitsCountFromNotificationInboxRepository() = runTest {
        val pendingFlow = MutableStateFlow<List<NotificationInboxItem>>(emptyList())
        every { inboxRepository.getPendingReviewItems() } returns pendingFlow

        val viewModel = LedgerViewModel(transactionRepository, inboxRepository)

        viewModel.pendingInboxCount.test {
            assertThat(awaitItem()).isEqualTo(0)

            pendingFlow.value = listOf(
                NotificationInboxItem(
                    id = 1L,
                    postTimestamp = 1000L,
                    sourcePackage = "com.google.android.apps.nbu.paisa.user",
                    direction = null,
                    amountInPaise = 10000L,
                    partyName = null,
                    paymentMode = null,
                    dedupToken = null,
                    status = TransactionStatus.SUCCESS,
                    parseResultType = "SUCCESS",
                    explanation = "Ok"
                )
            )
            assertThat(awaitItem()).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
