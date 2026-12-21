package com.ledgerly.android.presentation.reports

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.core.reports.PdfReportGenerator
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReportPeriodType
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import com.ledgerly.android.domain.repository.TransactionRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: TransactionRepository
    private lateinit var pdfGenerator: PdfReportGenerator

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk(relaxed = true)
        pdfGenerator = mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun selectPeriodType_andStepPeriod_updatesReportFromRangeQuery() = runTest(testDispatcher) {
        val sampleTx = Transaction(
            id = 1L,
            amountInPaise = 25_000L,
            type = TransactionType.CREDIT,
            paymentMode = PaymentMode.UPI,
            partyName = "Customer",
            timestamp = System.currentTimeMillis()
        )
        every { repository.getTransactionsInRange(any(), any()) } returns flowOf(listOf(sampleTx))

        val viewModel = ReportsViewModel(repository, pdfGenerator)

        viewModel.uiState.test {
            val initial = awaitItem()
            val loaded = if (initial.isLoading) awaitItem() else initial
            assertThat(loaded.selection.type).isEqualTo(ReportPeriodType.DAILY)
            assertThat(loaded.report.totalCreditPaise).isEqualTo(25_000L)

            viewModel.selectPeriodType(ReportPeriodType.WEEKLY)
            val weekly = awaitItem()
            assertThat(weekly.selection.type).isEqualTo(ReportPeriodType.WEEKLY)
            assertThat(weekly.report.buckets).hasSize(7)

            viewModel.selectPeriodType(ReportPeriodType.YEARLY)
            val yearly = awaitItem()
            assertThat(yearly.selection.type).isEqualTo(ReportPeriodType.YEARLY)
            assertThat(yearly.report.buckets).hasSize(12)

            cancelAndIgnoreRemainingEvents()
        }
    }
}
