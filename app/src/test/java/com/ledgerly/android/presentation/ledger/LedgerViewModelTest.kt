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

    @Test
    fun parseRupeesToPaise_usesBigDecimalWithoutFloatingPointTruncation() {
        assertThat(LedgerViewModel.parseRupeesToPaise("19.99")).isEqualTo(1999L)
        assertThat(LedgerViewModel.parseRupeesToPaise("1,250.50")).isEqualTo(125050L)
        assertThat(LedgerViewModel.parseRupeesToPaise("0")).isNull()
        assertThat(LedgerViewModel.parseRupeesToPaise("-10")).isNull()
        assertThat(LedgerViewModel.parseRupeesToPaise("abc")).isNull()
    }

    @Test
    fun updateTransactionFromInput_preservesExistingIdAndCallsUpdate() = runTest {
        val existing = com.ledgerly.android.domain.model.Transaction(
            id = 42L,
            amountInPaise = 10000L,
            type = com.ledgerly.android.domain.model.TransactionType.CREDIT,
            partyName = "Old Name",
            note = "Old Note",
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.CASH,
            timestamp = 1_700_000_000_000L
        )
        val viewModel = LedgerViewModel(transactionRepository, inboxRepository)

        viewModel.updateTransactionFromInput(
            existing = existing,
            amountText = "19.99",
            type = com.ledgerly.android.domain.model.TransactionType.DEBIT,
            partyName = "New Name",
            note = "Updated",
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.UPI
        )
        testDispatcher.scheduler.advanceUntilIdle()

        io.mockk.coVerify(exactly = 1) {
            transactionRepository.updateTransaction(
                existing.copy(
                    amountInPaise = 1999L,
                    type = com.ledgerly.android.domain.model.TransactionType.DEBIT,
                    partyName = "New Name",
                    note = "Updated",
                    paymentMode = com.ledgerly.android.domain.model.PaymentMode.UPI
                )
            )
        }
        io.mockk.coVerify(exactly = 0) { transactionRepository.insertTransaction(any()) }
    }

    @Test
    fun recordAndEdit_preserveExplicitHistoricalTimestamp() = runTest {
        val pastTs = 1_700_000_000_000L
        val editedTs = 1_700_086_400_000L
        val viewModel = LedgerViewModel(transactionRepository, inboxRepository)

        viewModel.recordTransactionFromInput(
            amountText = "250.00",
            type = com.ledgerly.android.domain.model.TransactionType.CREDIT,
            partyName = "Past Customer",
            note = "Backdated",
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.CASH,
            timestampMillis = pastTs
        )
        testDispatcher.scheduler.advanceUntilIdle()

        io.mockk.coVerify(exactly = 1) {
            transactionRepository.insertTransaction(
                match { it.timestamp == pastTs && it.amountInPaise == 25_000L }
            )
        }

        val existing = com.ledgerly.android.domain.model.Transaction(
            id = 99L,
            amountInPaise = 25_000L,
            type = com.ledgerly.android.domain.model.TransactionType.CREDIT,
            partyName = "Past Customer",
            note = "Backdated",
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.CASH,
            timestamp = pastTs
        )
        viewModel.updateTransactionFromInput(
            existing = existing,
            amountText = "250.00",
            type = com.ledgerly.android.domain.model.TransactionType.CREDIT,
            partyName = "Past Customer",
            note = "Backdated",
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.CASH,
            timestampMillis = editedTs
        )
        testDispatcher.scheduler.advanceUntilIdle()

        io.mockk.coVerify(exactly = 1) {
            transactionRepository.updateTransaction(
                existing.copy(timestamp = editedTs)
            )
        }
    }

    @Test
    fun dateNavigation_defaultsToToday_preventsFutureDates_andCombinesHistoricalDateWithCurrentTime() = runTest {
        val viewModel = LedgerViewModel(transactionRepository, inboxRepository)
        val today = LedgerViewModel.todayStartMs()
        assertThat(viewModel.selectedDateStartMs.value).isEqualTo(today)

        // Stepping forward from today is blocked
        viewModel.stepDay(1)
        assertThat(viewModel.selectedDateStartMs.value).isEqualTo(today)

        // Selecting a future date is clamped to today
        viewModel.selectDate(today + 5 * 86_400_000L)
        assertThat(viewModel.selectedDateStartMs.value).isEqualTo(today)

        // Stepping backward moves to yesterday
        viewModel.stepDay(-1)
        assertThat(viewModel.selectedDateStartMs.value).isLessThan(today)

        // Default timestamp for historical date uses selected date + current time-of-day
        val nowCal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 15)
            set(java.util.Calendar.MINUTE, 42)
            set(java.util.Calendar.SECOND, 10)
        }
        val combined = viewModel.defaultTimestampForSelectedDate(nowCal.timeInMillis)
        val combinedCal = java.util.Calendar.getInstance().apply { timeInMillis = combined }
        val selectedCal = java.util.Calendar.getInstance().apply { timeInMillis = viewModel.selectedDateStartMs.value }
        assertThat(combinedCal.get(java.util.Calendar.YEAR)).isEqualTo(selectedCal.get(java.util.Calendar.YEAR))
        assertThat(combinedCal.get(java.util.Calendar.DAY_OF_YEAR)).isEqualTo(selectedCal.get(java.util.Calendar.DAY_OF_YEAR))
        assertThat(combinedCal.get(java.util.Calendar.HOUR_OF_DAY)).isEqualTo(15)
        assertThat(combinedCal.get(java.util.Calendar.MINUTE)).isEqualTo(42)

        viewModel.selectToday()
        assertThat(viewModel.selectedDateStartMs.value).isEqualTo(today)
    }

    @Test
    fun dailyTransactions_andDailySummary_reflectSelectedDateRange() = runTest {
        val today = LedgerViewModel.todayStartMs()
        val tx1 = com.ledgerly.android.domain.model.Transaction(
            id = 1L,
            amountInPaise = 50_000L,
            type = com.ledgerly.android.domain.model.TransactionType.CREDIT,
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.CASH,
            timestamp = today + 3_600_000L
        )
        val tx2 = com.ledgerly.android.domain.model.Transaction(
            id = 2L,
            amountInPaise = 15_000L,
            type = com.ledgerly.android.domain.model.TransactionType.DEBIT,
            paymentMode = com.ledgerly.android.domain.model.PaymentMode.UPI,
            timestamp = today + 7_200_000L
        )
        every { transactionRepository.getTransactionsInRange(any(), any()) } returns kotlinx.coroutines.flow.flowOf(listOf(tx1, tx2))

        val viewModel = LedgerViewModel(transactionRepository, inboxRepository)
        viewModel.dailySummary.test {
            val first = awaitItem()
            val summary = if (first.totalCreditPaise == 0L) awaitItem() else first
            assertThat(summary.totalCreditPaise).isEqualTo(50_000L)
            assertThat(summary.totalDebitPaise).isEqualTo(15_000L)
            assertThat(summary.netBalancePaise).isEqualTo(35_000L)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
