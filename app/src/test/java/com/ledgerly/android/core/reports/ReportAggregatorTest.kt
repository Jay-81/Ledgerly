package com.ledgerly.android.core.reports

import com.google.common.truth.Truth.assertThat
import com.ledgerly.android.domain.model.PaymentMode
import com.ledgerly.android.domain.model.ReportPeriodType
import com.ledgerly.android.domain.model.Transaction
import com.ledgerly.android.domain.model.TransactionType
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class ReportAggregatorTest {

    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    @Test
    fun aggregate_computesExactPaiseTotalsAndModeBreakdowns() {
        val period = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.DAILY,
            anchorTimeMs = 1_797_830_400_000L,
            timeZone = ist,
            locale = Locale.US
        )
        val txns = listOf(
            Transaction(id = 1, amountInPaise = 150_50L, type = TransactionType.CREDIT, paymentMode = PaymentMode.CASH, timestamp = period.startInclusiveMs + 3_600_000L),
            Transaction(id = 2, amountInPaise = 750_00L, type = TransactionType.CREDIT, paymentMode = PaymentMode.UPI, timestamp = period.startInclusiveMs + 7_200_000L),
            Transaction(id = 3, amountInPaise = 300_25L, type = TransactionType.DEBIT, paymentMode = PaymentMode.BANK, timestamp = period.startInclusiveMs + 10_800_000L),
            Transaction(id = 4, amountInPaise = 50_00L, type = TransactionType.DEBIT, paymentMode = PaymentMode.CASH, timestamp = period.startInclusiveMs + 14_400_000L)
        )

        val report = ReportAggregator.aggregate(period, txns, ist, Locale.US)

        assertThat(report.totalCreditPaise).isEqualTo(900_50L)
        assertThat(report.totalDebitPaise).isEqualTo(350_25L)
        assertThat(report.netBalancePaise).isEqualTo(550_25L)
        assertThat(report.transactionCount).isEqualTo(4)

        val cash = report.paymentModeBreakdowns.first { it.mode == PaymentMode.CASH }
        assertThat(cash.creditPaise).isEqualTo(150_50L)
        assertThat(cash.debitPaise).isEqualTo(50_00L)
        assertThat(cash.transactionCount).isEqualTo(2)

        val upi = report.paymentModeBreakdowns.first { it.mode == PaymentMode.UPI }
        assertThat(upi.creditPaise).isEqualTo(750_00L)
        assertThat(upi.debitPaise).isEqualTo(0L)

        val bank = report.paymentModeBreakdowns.first { it.mode == PaymentMode.BANK }
        assertThat(bank.debitPaise).isEqualTo(300_25L)
        assertThat(report.transactions.map { it.id }).containsExactly(1L, 2L, 3L, 4L).inOrder()
    }

    @Test
    fun aggregate_handlesEmptyTransactionsGracefully() {
        val period = ReportPeriodCalculator.calculateRange(
            type = ReportPeriodType.WEEKLY,
            anchorTimeMs = 1_797_830_400_000L,
            timeZone = ist,
            locale = Locale.US
        )
        val report = ReportAggregator.aggregate(period, emptyList(), ist, Locale.US)

        assertThat(report.totalCreditPaise).isEqualTo(0L)
        assertThat(report.totalDebitPaise).isEqualTo(0L)
        assertThat(report.netBalancePaise).isEqualTo(0L)
        assertThat(report.transactionCount).isEqualTo(0)
        assertThat(report.buckets).hasSize(7)
    }
}
